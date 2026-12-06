package io.github.mylesgit.parchmentatlas.marker;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads marker icons from {@code assets/<ns>/textures/atlas/marker/<path>.png}. An optional {@code <path>_colored.png}
 * is the icon's colored version (a marker can use either), and an optional {@code assets/<ns>/atlas/marker/<path>.json} can set
 * textureWidth, textureHeight, offsetX and offsetY (Antique Atlas 4 marker metadata).
 */
public final class MarkerTextures {
	private static final FileToIdConverter TEXTURES = new FileToIdConverter("textures/atlas/marker", ".png");
	private static final FileToIdConverter META = FileToIdConverter.json("atlas/marker");
	public static final Identifier DEFAULT = ParchmentAtlas.id("custom/point");

	private static Map<Identifier, MarkerTexture> textures = Map.of();
	private static List<MarkerTexture> sorted = List.of();

	private MarkerTextures() {
	}

	public static MarkerTexture get(Identifier id) {
		MarkerTexture t = textures.get(id);
		if (t == null) t = textures.get(DEFAULT);
		return t;
	}

	public static boolean has(Identifier id) {
		return textures.containsKey(id);
	}

	/** Structure icons first, then the rest, each alphabetical. */
	public static List<MarkerTexture> all() {
		return sorted;
	}

	public static void reload(ResourceManager manager) {
		Map<Identifier, Resource> files = TEXTURES.listMatchingResources(manager);
		Set<Identifier> ids = new java.util.HashSet<>();
		files.keySet().forEach(file -> ids.add(TEXTURES.fileToId(file)));

		Map<Identifier, JsonObject> meta = new HashMap<>();
		for (Map.Entry<Identifier, Resource> e : META.listMatchingResources(manager).entrySet()) {
			try (Reader reader = e.getValue().openAsReader()) {
				meta.put(META.fileToId(e.getKey()), JsonParser.parseReader(reader).getAsJsonObject());
			} catch (Exception ex) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read marker metadata {}", e.getKey(), ex);
			}
		}

		Map<Identifier, MarkerTexture> loaded = new LinkedHashMap<>();
		for (Map.Entry<Identifier, Resource> e : files.entrySet()) {
			Identifier id = TEXTURES.fileToId(e.getKey());
			if (id.getPath().endsWith("_colored") || id.getPath().endsWith("_accent")) continue;
			int[] size = readPngSize(e.getValue());
			if (size == null) continue;
			JsonObject m = meta.getOrDefault(id, new JsonObject());
			int width = m.has("textureWidth") ? m.get("textureWidth").getAsInt() : size[0];
			int height = m.has("textureHeight") ? m.get("textureHeight").getAsInt() : size[1];
			int offsetX = m.has("offsetX") ? m.get("offsetX").getAsInt() : -width / 2;
			int offsetY = m.has("offsetY") ? m.get("offsetY").getAsInt() : -height / 2;
			Identifier coloredId = id.withPath(id.getPath() + "_colored");
			Identifier colored = ids.contains(coloredId) ? TEXTURES.idToFile(coloredId) : null;
			loaded.put(id, new MarkerTexture(id, e.getKey(), colored, width, height, size[0], offsetX, offsetY));
		}
		textures = Map.copyOf(loaded);
		List<MarkerTexture> list = new ArrayList<>(loaded.values());
		list.sort(Comparator.comparing((MarkerTexture t) -> !t.isStructure()).thenComparing(t -> t.id().toString()));
		sorted = List.copyOf(list);
		ParchmentAtlas.LOGGER.info("[Parchment Atlas] Loaded {} marker icons", textures.size());
	}

	/** Reads width and height from a PNG header without decoding the image. */
	private static int[] readPngSize(Resource resource) {
		try (InputStream in = resource.open()) {
			byte[] header = in.readNBytes(24);
			if (header.length < 24) return null;
			int w = ((header[16] & 0xFF) << 24) | ((header[17] & 0xFF) << 16) | ((header[18] & 0xFF) << 8) | (header[19] & 0xFF);
			int h = ((header[20] & 0xFF) << 24) | ((header[21] & 0xFF) << 16) | ((header[22] & 0xFF) << 8) | (header[23] & 0xFF);
			return new int[]{w, h};
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read marker texture size", e);
			return null;
		}
	}
}
