package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * What each biome of a dimension really looks like from above: the running average color of the top blocks seen
 * there (grass, leaves, sand, water, snow...), as the game tints them. Fed by the chunk scanner, saved with the map.
 * <p>
 * A biome's color is "published" once it has enough samples, and republished only when it drifts noticeably, so
 * the map isn't repainted for every chunk. {@link #generation()} counts publishes.
 * <p>
 * Also which chunks are mostly lava seen from above (the Nether's lava sea and lava lakes), which the map draws
 * as lava (and the colored map paints lava-colored) instead of the biome.
 */
public final class SurfaceColors {
	/** Samples (16 per chunk) before a biome's color is trusted. */
	static final int MIN_SAMPLES = 48;
	/** Past this many samples, old ones are halved so the average can still follow resource-pack changes. */
	static final int CAP = 1 << 15;
	/** How far (0-255, any channel) the average must move before the map is repainted with it. */
	static final int DRIFT = 8;

	private final Map<Identifier, long[]> sums = new HashMap<>(); // r, g, b, count
	private final Map<Identifier, Integer> published = new HashMap<>();
	private int generation;
	private boolean dirty;
	/** Chunks that are mostly lava from above, packed with {@link DimensionAtlas#pack}. */
	private final LongOpenHashSet lavaSea = new LongOpenHashSet();

	public void add(Identifier biome, int rgb) {
		long[] s = sums.computeIfAbsent(biome, k -> new long[4]);
		s[0] += (rgb >> 16) & 0xFF;
		s[1] += (rgb >> 8) & 0xFF;
		s[2] += rgb & 0xFF;
		s[3]++;
		if (s[3] >= CAP) for (int i = 0; i < 4; i++) s[i] /= 2;
		dirty = true;
		if (s[3] >= MIN_SAMPLES) publish(biome, average(s));
	}

	private void publish(Identifier biome, int color) {
		Integer old = published.get(biome);
		if (old != null && distance(old, color) <= DRIFT) return;
		published.put(biome, color);
		generation++;
	}

	/** The biome's measured color (opaque ARGB), or 0 if it hasn't been seen enough yet. */
	public int get(Identifier biome) {
		Integer c = published.get(biome);
		return c == null ? 0 : 0xFF000000 | c;
	}

	/** Records whether a chunk is mostly lava from above; returns whether that changed. */
	public boolean setLavaSea(int chunkX, int chunkZ, boolean lava) {
		long pos = DimensionAtlas.pack(chunkX, chunkZ);
		boolean changed = lava ? lavaSea.add(pos) : lavaSea.remove(pos);
		if (changed) dirty = true;
		return changed;
	}

	public boolean isLavaSea(int chunkX, int chunkZ) {
		return lavaSea.contains(DimensionAtlas.pack(chunkX, chunkZ));
	}

	public int generation() {
		return generation;
	}

	public boolean isDirty() {
		return dirty;
	}

	public void markSaveFailed() {
		dirty = true;
	}

	private static int average(long[] s) {
		return (int) (s[0] / s[3]) << 16 | (int) (s[1] / s[3]) << 8 | (int) (s[2] / s[3]);
	}

	private static int distance(int a, int b) {
		return Math.max(Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF)),
			Math.max(Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF)), Math.abs((a & 0xFF) - (b & 0xFF))));
	}

	/** {"minecraft:plains": [r, g, b, samples], ...}; clears the dirty flag (call on the main thread). */
	/**
	 * Bump when the way colors are measured changes; older files are dropped and measured again (takes a few
	 * chunks per biome). 2: land biomes no longer count their water. 3: water biomes no longer count their banks.
	 * 4: snow layers count as the surface (they were skipped, so snowy biomes measured the ground under the snow).
	 */
	static final int FORMAT = 4;

	public JsonObject toJson() {
		dirty = false;
		JsonObject file = new JsonObject();
		file.addProperty("version", FORMAT);
		JsonObject root = new JsonObject();
		file.add("biomes", root);
		sums.forEach((biome, s) -> {
			if (s[3] == 0) return;
			int c = average(s);
			JsonArray a = new JsonArray();
			a.add((c >> 16) & 0xFF);
			a.add((c >> 8) & 0xFF);
			a.add(c & 0xFF);
			a.add(s[3]);
			root.add(biome.toString(), a);
		});
		if (!lavaSea.isEmpty()) {
			// Chunk x, z pairs.
			JsonArray lava = new JsonArray();
			for (LongIterator it = lavaSea.iterator(); it.hasNext(); ) {
				long pos = it.nextLong();
				lava.add((int) (pos >> 32));
				lava.add((int) pos);
			}
			file.add("lava_sea", lava);
		}
		return file;
	}

	public void readJson(JsonObject file) {
		if (!file.has("version") || file.get("version").getAsInt() != FORMAT || !file.has("biomes")) {
			dirty = true; // measured the old way: start over, and replace the file
			return;
		}
		JsonObject root = file.getAsJsonObject("biomes");
		for (Map.Entry<String, JsonElement> e : root.entrySet()) {
			Identifier biome = Identifier.tryParse(e.getKey());
			if (biome == null || !e.getValue().isJsonArray()) continue;
			JsonArray a = e.getValue().getAsJsonArray();
			if (a.size() != 4) continue;
			long n = Math.min(CAP - 1, Math.max(0, a.get(3).getAsLong()));
			if (n == 0) continue;
			long[] s = {a.get(0).getAsInt() * n, a.get(1).getAsInt() * n, a.get(2).getAsInt() * n, n};
			sums.put(biome, s);
			if (n >= MIN_SAMPLES) published.put(biome, average(s));
		}
		if (file.has("lava_sea") && file.get("lava_sea").isJsonArray()) {
			JsonArray lava = file.getAsJsonArray("lava_sea");
			for (int i = 0; i + 1 < lava.size(); i += 2) lavaSea.add(DimensionAtlas.pack(lava.get(i).getAsInt(), lava.get(i + 1).getAsInt()));
		}
		generation++;
	}
}
