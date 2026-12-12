package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mylesgit.parchmentatlas.BackgroundWork;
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
import java.io.Writer;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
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
	private final Map<Identifier, List<Marker>> markers = new HashMap<>();
	private boolean markersDirty;
	private final AtomicBoolean markersSaveFailed = new AtomicBoolean();
	/** Dimensions with a map or markers, as last saved to dimensions.json (map file names can't be reliably read back). */
	private final Set<Identifier> savedDimensions = new LinkedHashSet<>();
	private Trails trails = new Trails();
	/** Undo/redo for marker changes made in the atlas, for this play session. */
	private final MarkerHistory history = new MarkerHistory();

	public MarkerHistory history() {
		return history;
	}

	AtlasStorage(String key, Path folder) {
		this.key = key;
		this.folder = folder;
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
	private static final List<Identifier> VANILLA_DIMENSIONS = List.of(Identifier.withDefaultNamespace("overworld"),
		Identifier.withDefaultNamespace("the_nether"), Identifier.withDefaultNamespace("the_end"));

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
		for (Identifier id : VANILLA_DIMENSIONS) if (Files.isRegularFile(dimensionFile(id))) savedDimensions.add(id);
	}

	/**
	 * Every dimension with something to show (explored chunks or markers), for the atlas's dimension tabs: the
	 * Overworld, the Nether and the End first, then any others by name.
	 */
	public List<Identifier> mappedDimensions() {
		Set<Identifier> all = new LinkedHashSet<>(savedDimensions);
		dimensions.forEach((id, atlas) -> { if (atlas.size() > 0) all.add(id); });
		markers.forEach((id, list) -> { if (!list.isEmpty()) all.add(id); });
		List<Identifier> sorted = new ArrayList<>(all);
		sorted.sort(Comparator.comparingInt((Identifier id) -> {
			int i = VANILLA_DIMENSIONS.indexOf(id);
			return i < 0 ? VANILLA_DIMENSIONS.size() : i;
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
	 * like dropping a shared map onto the atlas. Returns what was added, so it can be taken back out.
	 */
	public MapShare.Added mergeFrom(AtlasStorage other) {
		Map<Identifier, DimensionAtlas> maps = new HashMap<>();
		for (Identifier dimension : other.mappedDimensions()) {
			DimensionAtlas atlas = other.getDimension(dimension);
			if (atlas.size() > 0) maps.put(dimension, atlas);
		}
		return MapShare.merge(this, new MapShare.Shared(maps, other.markersSnapshot()));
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

	public List<Marker> getMarkers(Identifier dimension) {
		return markers.computeIfAbsent(dimension, d -> new ArrayList<>());
	}

	public void addMarker(Identifier dimension, Marker marker) {
		getMarkers(dimension).add(marker);
		markersDirty = true;
	}

	/** Replaces the marker with the same id as {@code replacement} (or adds it if it's gone). */
	public void replaceMarker(Identifier dimension, Marker replacement) {
		List<Marker> list = getMarkers(dimension);
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).id().equals(replacement.id())) {
				list.set(i, replacement);
				markersDirty = true;
				return;
			}
		}
		list.add(replacement);
		markersDirty = true;
	}

	/** A copy of every dimension's markers, e.g. for a marker file. */
	public Map<Identifier, List<Marker>> markersSnapshot() {
		Map<Identifier, List<Marker>> copy = new HashMap<>();
		markers.forEach((dimension, list) -> copy.put(dimension, List.copyOf(list)));
		return copy;
	}

	/** Adds the markers from a marker file that aren't here yet (see {@link MarkerShare#newOnes}); returns how many. */
	public int importMarkers(Map<Identifier, List<Marker>> incoming) {
		int added = 0;
		for (List<Marker> list : addMarkers(incoming).values()) added += list.size();
		return added;
	}

	/** Like {@link #importMarkers}, but returns the markers it added, by dimension. */
	public Map<Identifier, List<Marker>> addMarkers(Map<Identifier, List<Marker>> incoming) {
		Map<Identifier, List<Marker>> added = new HashMap<>();
		for (Map.Entry<Identifier, List<Marker>> e : incoming.entrySet()) {
			List<Marker> list = getMarkers(e.getKey());
			List<Marker> fresh = MarkerShare.newOnes(list, e.getValue());
			if (fresh.isEmpty()) continue;
			list.addAll(fresh);
			added.put(e.getKey(), fresh);
			markersDirty = true;
		}
		return added;
	}

	/** Removes every automatic death marker, in every dimension. */
	public void removeDeathMarkers() {
		for (List<Marker> list : markers.values()) {
			if (list.removeIf(Marker::death)) markersDirty = true;
		}
	}

	public void removeMarker(Identifier dimension, Marker marker) {
		if (getMarkers(dimension).removeIf(m -> m.id().equals(marker.id()))) markersDirty = true;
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
			if (version > MARKERS_FORMAT) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] {} is from a newer version of Parchment Atlas (format {}); not loading it", file, version);
				unreadable = true;
			}
			JsonObject root = unreadable ? new JsonObject() : json.has("version") ? json.getAsJsonObject("markers") : json;
			for (Map.Entry<String, JsonElement> dim : root.entrySet()) {
				Identifier dimension = Identifier.tryParse(dim.getKey());
				if (dimension == null) continue;
				List<Marker> list = getMarkers(dimension);
				for (JsonElement e : dim.getValue().getAsJsonArray()) {
					JsonObject o = e.getAsJsonObject();
					Identifier icon = Identifier.tryParse(o.get("icon").getAsString());
					if (icon == null) continue;
					boolean death = o.has("death") && o.get("death").getAsBoolean();
					String label = o.has("label") ? o.get("label").getAsString() : "";
					UUID id = parseId(o);
					if (id == null) {
						id = UUID.randomUUID(); // e.g. a hand-edited file: give it one and save it back
						markersDirty = true;
					}
					Marker.Task task = o.has("task") ? Marker.Task.byId(o.get("task").getAsString()) : Marker.Task.NONE;
					String note = o.has("note") ? o.get("note").getAsString() : "";
					int y = o.has("y") ? o.get("y").getAsInt() : Marker.NO_Y;
					list.add(new Marker(o.get("x").getAsInt(), o.get("z").getAsInt(), icon, label,
						o.has("colored") && o.get("colored").getAsBoolean(), death, task, id, note, y));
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
	 * Saves whatever changed. The data is copied here (a few milliseconds even for huge maps) and written to disk on a
	 * background thread, so saving never stutters the game. Writes go to a temp file first, so a crash mid-save keeps
	 * the previous file intact.
	 */
	public void save() {
		for (Map.Entry<Identifier, DimensionAtlas> e : dimensions.entrySet()) {
			DimensionAtlas atlas = e.getValue();
			SurfaceColors colors = atlas.surfaceColors();
			if (colors.isDirty()) {
				String json = GSON.toJson(colors.toJson());
				Path file = colorsFile(e.getKey());
				BackgroundWork.save(() -> {
					try {
						Files.createDirectories(folder);
						Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
						Files.writeString(tmp, json, StandardCharsets.UTF_8);
						Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
					} catch (IOException ex) {
						colors.markSaveFailed();
						ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save biome colors to {}", file, ex);
					}
				});
			}
			if (!atlas.isDirty()) continue;
			DimensionAtlas.Snapshot snapshot = atlas.snapshotForSave();
			Path file = dimensionFile(e.getKey());
			BackgroundWork.save(() -> {
				try {
					Files.createDirectories(folder);
					Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
					try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp))))) {
						DimensionAtlas.write(snapshot, out);
					}
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (IOException ex) {
					atlas.markSaveFailed();
					ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save the map to {}", file, ex);
				}
			});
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
			String json = GSON.toJson(index);
			BackgroundWork.save(() -> {
				Path file = folder.resolve("dimensions.json");
				try {
					Files.createDirectories(folder);
					Path tmp = folder.resolve("dimensions.json.tmp");
					Files.writeString(tmp, json, StandardCharsets.UTF_8);
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (IOException ex) {
					ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save {}", file, ex);
				}
			});
		}
		if (trails.isDirty()) {
			trails.markSaved();
			String json = GSON.toJson(trails.toJson());
			BackgroundWork.save(() -> {
				Path file = folder.resolve("trails.json");
				try {
					Files.createDirectories(folder);
					Path tmp = folder.resolve("trails.json.tmp");
					Files.writeString(tmp, json, StandardCharsets.UTF_8);
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (IOException ex) {
					ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save {}", file, ex);
				}
			});
		}
		if (markersDirty || markersSaveFailed.get()) {
			markersDirty = false;
			markersSaveFailed.set(false);
			String json = GSON.toJson(markersToJson());
			BackgroundWork.save(() -> {
				Path file = folder.resolve("markers.json");
				try {
					Files.createDirectories(folder);
					Path tmp = folder.resolve("markers.json.tmp");
					try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
						writer.write(json);
					}
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (IOException ex) {
					markersSaveFailed.set(true);
					ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save markers to {}", file, ex);
				}
			});
		}
	}

	private static @Nullable UUID parseId(JsonObject o) {
		if (!o.has("id")) return null;
		try {
			return UUID.fromString(o.get("id").getAsString());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Version of markers.json. Bump it when the layout changes, and read older layouts in {@link #loadMarkers}. */
	static final int MARKERS_FORMAT = 1;

	private JsonObject markersToJson() {
		JsonObject file = new JsonObject();
		file.addProperty("version", MARKERS_FORMAT);
		JsonObject root = new JsonObject();
		file.add("markers", root);
		markers.forEach((dimension, list) -> {
			if (list.isEmpty()) return;
			JsonArray array = new JsonArray();
			for (Marker m : list) {
				JsonObject o = new JsonObject();
				o.addProperty("x", m.x());
				o.addProperty("z", m.z());
				if (m.hasY()) o.addProperty("y", m.y());
				o.addProperty("icon", m.icon().toString());
				o.addProperty("label", m.label());
				if (m.colored()) o.addProperty("colored", true);
				if (m.death()) o.addProperty("death", true);
				if (m.isTodo()) o.addProperty("task", m.task().id());
				if (m.hasNote()) o.addProperty("note", m.note());
				o.addProperty("id", m.id().toString());
				array.add(o);
			}
			root.add(dimension.toString(), array);
		});
		return file;
	}

	public @Nullable Path folder() {
		return folder;
	}
}
