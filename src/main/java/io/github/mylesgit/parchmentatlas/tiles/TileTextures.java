package io.github.mylesgit.parchmentatlas.tiles;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.Reader;
import java.util.Collections;
import java.util.IdentityHashMap;
import javax.imageio.ImageIO;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads tile sheets from {@code assets/<ns>/textures/atlas/tile/<path>.png} and their tiling rules from
 * {@code assets/<ns>/atlas/tile/<path>.json}. The rules are the same as Antique Atlas 4's
 * {@code antique_atlas:tiling} metadata (parent, borderType, tags, tilesTo[Horizontal|Vertical], tilesToThis[...]),
 * just kept in a sidecar JSON instead of the .mcmeta file.
 */
public final class TileTextures {
	private static final FileToIdConverter TEXTURES = new FileToIdConverter("textures/atlas/tile", ".png");
	private static final FileToIdConverter RULES = FileToIdConverter.json("atlas/tile");

	private static Map<Identifier, TileTexture> textures = Map.of();
	/** Decoded ARGB pixels (32x48) of every tile sheet; read by the map painter thread, replaced whole on reload. */
	private static volatile Map<TileTexture, int[]> sheetPixels = Map.of();
	/**
	 * Tag for tiles whose edge line only marks where the biome ends (a snowfield's box). The colored style draws
	 * such a tile whole when only colored land is round it, since the change of color shows the border already.
	 */
	public static final Identifier SOFT_EDGE = ParchmentAtlas.id("soft_edge");
	private static volatile Set<TileTexture> softEdges = Set.of();

	private TileTextures() {
	}

	public static Map<Identifier, TileTexture> getTextures() {
		return textures;
	}

	/** Whether a tile is tagged {@link #SOFT_EDGE}. */
	public static boolean softEdge(@Nullable TileTexture texture) {
		return texture != null && softEdges.contains(texture);
	}

	public static @Nullable TileTexture get(Identifier id) {
		return textures.get(id);
	}

	/** The sheet's pixels, decoded during resource loading so opening the map never waits on PNG decoding. */
	public static int @Nullable [] pixels(TileTexture texture) {
		return sheetPixels.get(texture);
	}

	public static void reload(ResourceManager manager) {
		Map<Identifier, Meta> prepared = new HashMap<>();
		for (Identifier file : TEXTURES.listMatchingResources(manager).keySet()) {
			prepared.put(TEXTURES.fileToId(file), new Meta());
		}
		for (Map.Entry<Identifier, Resource> e : RULES.listMatchingResources(manager).entrySet()) {
			Identifier id = RULES.fileToId(e.getKey());
			if (!prepared.containsKey(id)) {
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Tiling rules {} have no matching texture, ignoring.", e.getKey());
				continue;
			}
			try (Reader reader = e.getValue().openAsReader()) {
				prepared.put(id, Meta.parse(JsonParser.parseReader(reader).getAsJsonObject()));
			} catch (Exception ex) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Failed to read tiling rules {}", e.getKey(), ex);
			}
		}

		// Drop invalid parents
		prepared.forEach((id, meta) -> {
			if (meta.parent != null && !prepared.containsKey(meta.parent)) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Tile texture {} has missing parent {}", id, meta.parent);
				meta.parent = null;
			}
		});

		// Propagate fields from ancestors (guarding against cycles)
		prepared.forEach((id, meta) -> {
			Set<Identifier> seen = new HashSet<>();
			seen.add(id);
			Identifier parentId = meta.parent;
			while (parentId != null && seen.add(parentId)) {
				Meta parent = prepared.get(parentId);
				meta.inheritFrom(parent);
				parentId = parent.parent;
			}
		});

		// Tags -> members
		Map<Identifier, Set<Identifier>> tagMembers = new HashMap<>();
		prepared.forEach((id, meta) -> meta.tags.forEach(tag -> tagMembers.computeIfAbsent(tag, t -> new HashSet<>()).add(id)));

		// Resolve "#tag" entries into ids, and drop references to missing textures
		Map<Identifier, Resolved> resolved = new HashMap<>();
		prepared.forEach((id, meta) -> resolved.put(id, new Resolved(
			resolveEntries(id, meta.tilesTo, tagMembers, prepared.keySet()),
			resolveEntries(id, meta.tilesToHorizontal, tagMembers, prepared.keySet()),
			resolveEntries(id, meta.tilesToVertical, tagMembers, prepared.keySet()))));

		// tilesToThis: push this texture into the other textures' lists
		prepared.forEach((id, meta) -> {
			resolveEntries(id, meta.tilesToThis, tagMembers, prepared.keySet()).forEach(other -> resolved.get(other).tilesTo.add(id));
			resolveEntries(id, meta.tilesToThisHorizontal, tagMembers, prepared.keySet()).forEach(other -> resolved.get(other).tilesToHorizontal.add(id));
			resolveEntries(id, meta.tilesToThisVertical, tagMembers, prepared.keySet()).forEach(other -> resolved.get(other).tilesToVertical.add(id));
		});

		Map<Identifier, TileTexture> built = new HashMap<>();
		prepared.forEach((id, meta) -> built.put(id, TileTexture.empty(id, meta.innerBorder())));
		resolved.forEach((id, r) -> {
			TileTexture texture = built.get(id);
			r.tilesTo.forEach(o -> texture.tilesTo().add(built.get(o)));
			r.tilesToHorizontal.forEach(o -> texture.tilesToHorizontal().add(built.get(o)));
			r.tilesToVertical.forEach(o -> texture.tilesToVertical().add(built.get(o)));
		});
		textures = Map.copyOf(built);
		Set<TileTexture> soft = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
		tagMembers.getOrDefault(SOFT_EDGE, Set.of()).forEach(id -> soft.add(built.get(id)));
		softEdges = soft;
		Map<TileTexture, int[]> pixels = new IdentityHashMap<>();
		for (Map.Entry<Identifier, Resource> e : TEXTURES.listMatchingResources(manager).entrySet()) {
			TileTexture texture = built.get(TEXTURES.fileToId(e.getKey()));
			if (texture == null) continue;
			try (InputStream in = e.getValue().open()) {
				BufferedImage image = ImageIO.read(in);
				if (image == null || image.getWidth() < TileTexture.SHEET_WIDTH || image.getHeight() < TileTexture.SHEET_HEIGHT) {
					ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Tile sheet {} must be {}x{}", e.getKey(), TileTexture.SHEET_WIDTH, TileTexture.SHEET_HEIGHT);
					continue;
				}
				pixels.put(texture, image.getRGB(0, 0, TileTexture.SHEET_WIDTH, TileTexture.SHEET_HEIGHT, null, 0, TileTexture.SHEET_WIDTH));
			} catch (Exception ex) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read tile sheet {}", e.getKey(), ex);
			}
		}
		sheetPixels = Collections.unmodifiableMap(pixels);
		ParchmentAtlas.LOGGER.info("[Parchment Atlas] Loaded {} tile textures", textures.size());
	}

	private record Resolved(Set<Identifier> tilesTo, Set<Identifier> tilesToHorizontal, Set<Identifier> tilesToVertical) {
	}

	/** Entries are "#ns:tag" or "ns:id" strings; returns the texture ids they refer to. */
	private static Set<Identifier> resolveEntries(Identifier owner, Set<String> entries, Map<Identifier, Set<Identifier>> tags, Set<Identifier> known) {
		Set<Identifier> out = new HashSet<>();
		for (String entry : entries) {
			boolean isTag = entry.startsWith("#");
			Identifier id = Identifier.tryParse(isTag ? entry.substring(1) : entry);
			if (id == null) {
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Tile texture {} has invalid entry {}", owner, entry);
			} else if (isTag) {
				Set<Identifier> members = tags.get(id);
				if (members != null) out.addAll(members);
			} else if (known.contains(id)) {
				out.add(id);
			} else {
				ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Tile texture {} references missing texture {}", owner, id);
			}
		}
		return out;
	}

	private static final class Meta {
		@Nullable Identifier parent;
		@Nullable Boolean inner;
		final Set<Identifier> tags = new HashSet<>();
		final Set<String> tilesTo = new HashSet<>();
		final Set<String> tilesToHorizontal = new HashSet<>();
		final Set<String> tilesToVertical = new HashSet<>();
		final Set<String> tilesToThis = new HashSet<>();
		final Set<String> tilesToThisHorizontal = new HashSet<>();
		final Set<String> tilesToThisVertical = new HashSet<>();

		static Meta parse(JsonObject json) {
			Meta meta = new Meta();
			if (json.has("parent")) meta.parent = Identifier.tryParse(json.get("parent").getAsString());
			if (json.has("borderType")) meta.inner = json.get("borderType").getAsString().equalsIgnoreCase("inner");
			for (String tag : readStrings(json, "tags")) {
				Identifier id = Identifier.tryParse(tag);
				if (id != null) meta.tags.add(id);
			}
			meta.tilesTo.addAll(readStrings(json, "tilesTo"));
			meta.tilesToHorizontal.addAll(readStrings(json, "tilesToHorizontal"));
			meta.tilesToVertical.addAll(readStrings(json, "tilesToVertical"));
			meta.tilesToThis.addAll(readStrings(json, "tilesToThis"));
			meta.tilesToThisHorizontal.addAll(readStrings(json, "tilesToThisHorizontal"));
			meta.tilesToThisVertical.addAll(readStrings(json, "tilesToThisVertical"));
			return meta;
		}

		private static List<String> readStrings(JsonObject json, String key) {
			JsonElement element = json.get(key);
			if (!(element instanceof JsonArray array)) return List.of();
			List<String> out = new ArrayList<>();
			for (JsonElement e : array) out.add(e.getAsString());
			return out;
		}

		void inheritFrom(Meta other) {
			if (inner == null) inner = other.inner;
			tags.addAll(other.tags);
			tilesTo.addAll(other.tilesTo);
			tilesToHorizontal.addAll(other.tilesToHorizontal);
			tilesToVertical.addAll(other.tilesToVertical);
			tilesToThis.addAll(other.tilesToThis);
			tilesToThisHorizontal.addAll(other.tilesToThisHorizontal);
			tilesToThisVertical.addAll(other.tilesToThisVertical);
		}

		boolean innerBorder() {
			return inner != null && inner;
		}
	}
}
