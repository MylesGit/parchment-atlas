package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mylesgit.parchmentatlas.BackgroundWork;
import io.github.mylesgit.parchmentatlas.Dimensions;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Everything the atlas knows about the world you're in: explored chunks per dimension and your markers.
 * Saved client-side under {@code .minecraft/parchment_atlas/<world>/}, one folder per singleplayer world or server.
 */
public final class AtlasStorage {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final String key;
	private final Path folder;
	private final Map<Identifier, DimensionAtlas> dimensions = new HashMap<>();
	private final Markers markers = new Markers();
	private final AtomicBoolean markersSaveFailed = new AtomicBoolean();
	/** Dimensions with a map or markers, as last saved to dimensions.json (map file names can't be reliably read back). */
	private final Set<Identifier> savedDimensions = new LinkedHashSet<>();
	private Trails trails = new Trails();
	/** This atlas's markers, with their undo history. */
	public Markers markers() {
		return markers;
	}

	AtlasStorage(String key, Path folder) {
		this.key = key;
		this.folder = folder;
		BackgroundWork.waitForSaves(); // it may be the atlas that was just closed
		loadMarkers();
		loadDimensionIndex();
		loadTrails();
	}

	/** Where you've walked, for the atlas's trail lines. */
	public Trails trails() {
		return trails;
	}

	private void loadTrails() {
		Path file = folder.resolve("trails.json");
		if (!Files.isRegularFile(file)) return;
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			trails = Trails.fromJson(JsonParser.parseReader(reader).getAsJsonObject());
		} catch (Exception e) {
			// Trails are a convenience: start fresh rather than set the file aside.
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't read {}; starting new trails", file, e);
		}
	}

	/** Version of dimensions.json. */
	static final int DIMENSIONS_FORMAT = 1;

	private void loadDimensionIndex() {
		Path file = folder.resolve("dimensions.json");
		if (Files.isRegularFile(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				for (JsonElement e : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("dimensions")) {
					Identifier id = Identifier.tryParse(e.getAsString());
					if (id != null) savedDimensions.add(id);
				}
			} catch (Exception e) {
				// Only an index: everything in it can be found again from the map files and markers below.
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't read {}; rebuilding it", file, e);
			}
		}
		for (Identifier id : Dimensions.VANILLA) if (Files.isRegularFile(dimensionFile(id))) savedDimensions.add(id);
	}

	/**
	 * Every dimension with something to show (explored chunks or markers), for the atlas's dimension tabs: the
	 * Overworld, the Nether and the End first, then any others by name.
	 */
	public List<Identifier> mappedDimensions() {
		Set<Identifier> all = new LinkedHashSet<>(savedDimensions);
		dimensions.forEach((id, atlas) -> { if (atlas.size() > 0) all.add(id); });
		all.addAll(markers.dimensions());
		List<Identifier> sorted = new ArrayList<>(all);
		sorted.sort(Comparator.comparingInt((Identifier id) -> {
			int i = Dimensions.VANILLA.indexOf(id);
			return i < 0 ? Dimensions.VANILLA.size() : i;
		}).thenComparing(Identifier::toString));
		return sorted;
	}

	/** The folder every world's atlas folder is in: {@code .minecraft/parchment_atlas/}. */
	public static Path root() {
		return Platform.get().gameDir().resolve(ParchmentAtlas.MOD_ID);
	}

	/** Storage for the world {@code level} belongs to, in its own folder (see {@link WorldIdentity}). */
	public static AtlasStorage forWorld(Minecraft client, @Nullable ClientLevel level) {
		return open(WorldIdentity.folderName(client, level));
	}

	/** Storage in the atlas folder {@code name} under {@link #root()}; see {@link WorldAtlases} for how it's picked. */
	public static AtlasStorage open(String name) {
		return new AtlasStorage(name, root().resolve(name));
	}

	/**
	 * Adds another atlas's explored chunks and markers that this one doesn't have (its trails stay where they are),
	 * like dropping a shared map onto the atlas. Death markers stay behind: they belong to the atlas they were made
	 * in. Returns what was added, so it can be taken back out.
	 */
	public MapShare.Added mergeFrom(AtlasStorage other) {
		Map<Identifier, DimensionAtlas> maps = new HashMap<>();
		for (Identifier dimension : other.mappedDimensions()) {
			DimensionAtlas atlas = other.getDimension(dimension);
			if (atlas.size() > 0) maps.put(dimension, atlas);
		}
		Map<Identifier, List<Marker>> kept = new HashMap<>();
		other.markers.snapshot().forEach((dimension, list) -> kept.put(dimension, list.stream().filter(m -> !m.death()).toList()));
		return MapShare.merge(this, new MapShare.Shared(maps, kept));
	}

	/** Puts back trails taken earlier with {@link Trails#copy} (Clear Trails' undo). */
	public void restoreTrails(Trails saved) {
		trails = saved;
		trails.markDirty();
	}

	/** The folder name identifying this world (changes when the client moves to another world). */
	public String key() {
		return key;
	}

	public DimensionAtlas getDimension(Identifier dimension) {
		return dimensions.computeIfAbsent(dimension, this::loadDimension);
	}

	private Path dimensionFile(Identifier dimension) {
		return folder.resolve("map_" + dimension.getNamespace() + "_" + dimension.getPath().replace('/', '_') + ".dat");
	}

	private Path colorsFile(Identifier dimension) {
		return folder.resolve("colors_" + dimension.getNamespace() + "_" + dimension.getPath().replace('/', '_') + ".json");
	}

	private DimensionAtlas loadDimension(Identifier dimension) {
		DimensionAtlas atlas = loadMap(dimension);
		Path colors = colorsFile(dimension);
		if (Files.isRegularFile(colors)) {
			try (Reader reader = Files.newBufferedReader(colors, StandardCharsets.UTF_8)) {
				atlas.surfaceColors().readJson(JsonParser.parseReader(reader).getAsJsonObject());
			} catch (Exception e) {
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't read biome colors from {}; they'll be measured again", colors, e);
			}
		}
		return atlas;
	}

	private DimensionAtlas loadMap(Identifier dimension) {
		Path file = dimensionFile(dimension);
		if (Files.isRegularFile(file)) {
			try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
				DimensionAtlas atlas = DimensionAtlas.read(in);
				ParchmentAtlas.LOGGER.info("[Parchment Atlas] Loaded {} explored chunks for {}", atlas.size(), dimension);
				return atlas;
			} catch (IOException e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read {}, starting a fresh map for {}", file, dimension, e);
				setAside(file);
			}
		}
		return new DimensionAtlas();
	}

	/**
	 * Renames a file that couldn't be read (damaged, or written by a newer version of the mod) so the next save
	 * doesn't overwrite it: it stays recoverable next to the new one.
	 */
	static void setAside(Path file) {
		Path aside = file.resolveSibling(file.getFileName() + ".unreadable");
		for (int n = 2; Files.exists(aside); n++) aside = file.resolveSibling(file.getFileName() + ".unreadable" + n);
		try {
			Files.move(file, aside);
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Kept the unreadable file as {}", aside);
		} catch (IOException e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't set aside {}; it may be overwritten", file, e);
		}
	}

	private void loadMarkers() {
		Path file = folder.resolve("markers.json");
		if (!Files.isRegularFile(file)) return;
		boolean unreadable = false;
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
			// {"version": 1, "markers": {dimension: [...]}}; files from before versioning are the bare dimension map.
			int version = json.has("version") ? json.get("version").getAsInt() : 1;
			if (version > MarkerJson.FORMAT) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] {} is from a newer version of Parchment Atlas (format {}); not loading it", file, version);
				unreadable = true;
			}
			JsonObject root = unreadable ? new JsonObject() : json.has("version") ? json.getAsJsonObject("markers") : json;
			for (Map.Entry<String, JsonElement> dim : root.entrySet()) {
				Identifier dimension = Identifier.tryParse(dim.getKey());
				if (dimension == null) continue;
				for (JsonElement e : dim.getValue().getAsJsonArray()) {
					JsonObject o = e.getAsJsonObject();
					Marker marker = MarkerJson.read(o);
					if (marker == null) continue;
					if (!MarkerJson.hasId(o)) markers.markDirty(); // e.g. a hand-edited file: save the new id back
					markers.load(dimension, marker);
				}
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read markers from {}", file, e);
			unreadable = true;
		}
		if (unreadable) {
			markers.clear(); // nothing half-read; start clean and keep the file for recovery
			setAside(file);
		}
	}

	/**
	 * Saves whatever changed. The data is only copied here, and turned into a file on a background thread, so saving
	 * never stutters the game.
	 */
	public void save() {
		for (Map.Entry<Identifier, DimensionAtlas> e : dimensions.entrySet()) {
			DimensionAtlas atlas = e.getValue();
			SurfaceColors colors = atlas.surfaceColors();
			if (colors.isDirty()) {
				JsonObject json = colors.toJson();
				saveJson("biome colors", colorsFile(e.getKey()), () -> json, colors::markSaveFailed);
			}
			if (!atlas.isDirty()) continue;
			DimensionAtlas.Snapshot snapshot = atlas.snapshotForSave();
			save("the map", dimensionFile(e.getKey()), tmp -> {
				try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp))))) {
					DimensionAtlas.write(snapshot, out);
				}
			}, atlas::markSaveFailed);
		}
		Set<Identifier> mapped = new LinkedHashSet<>(mappedDimensions());
		if (!mapped.equals(savedDimensions)) {
			savedDimensions.clear();
			savedDimensions.addAll(mapped);
			JsonObject index = new JsonObject();
			index.addProperty("version", DIMENSIONS_FORMAT);
			JsonArray list = new JsonArray();
			mapped.forEach(id -> list.add(id.toString()));
			index.add("dimensions", list);
			saveJson("the list of dimensions", folder.resolve("dimensions.json"), () -> index, () -> { });
		}
		if (trails.isDirty()) {
			trails.markSaved();
			Trails.Snapshot walked = trails.snapshot();
			saveJson("trails", folder.resolve("trails.json"), walked::toJson, () -> { });
		}
		if (markers.isDirty() || markersSaveFailed.get()) {
			markers.markSaved();
			markersSaveFailed.set(false);
			Map<Identifier, List<Marker>> all = markers.snapshot();
			saveJson("markers", folder.resolve("markers.json"), () -> MarkerJson.file(all), () -> markersSaveFailed.set(true));
		}
	}

	/** Writes a file's contents to the path it's given. */
	@FunctionalInterface
	private interface Contents {
		void write(Path to) throws IOException;
	}

	/** Like {@link #save(String, Path, Contents, Runnable)}, for a JSON file; {@code json} is asked for on the saving thread. */
	private void saveJson(String what, Path file, Supplier<JsonObject> json, Runnable failed) {
		save(what, file, tmp -> Files.writeString(tmp, GSON.toJson(json.get()), StandardCharsets.UTF_8), failed);
	}

	/**
	 * Writes a file on the saving thread, to a temp file first so that a crash halfway keeps the previous one intact.
	 * {@code failed} runs, on that thread, if it couldn't be written.
	 */
	private void save(String what, Path file, Contents contents, Runnable failed) {
		BackgroundWork.save(() -> {
			try {
				Files.createDirectories(folder);
				Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
				contents.write(tmp);
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException | RuntimeException e) {
				failed.run();
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save {} to {}", what, file, e);
			}
		});
	}

	public @Nullable Path folder() {
		return folder;
	}
}
