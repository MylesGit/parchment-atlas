package io.github.mylesgit.parchmentatlas.data;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Where did I see a cherry grove?": the biomes you've explored in a dimension, each split into separate areas
 * (chunks of that biome touching each other), so the atlas can jump to the nearest one, then the next.
 *
 * <p>Built from the whole map, so build it once per map change ({@link DimensionAtlas#version()}), then call
 * {@link #nearest} as often as you like.
 */
public final class BiomeFinder {
	/** Chunks closer than this (in chunks) count as the same area, so a river broken by a bridge stays one river. */
	private static final int JOIN_GAP = 2;

	/** One connected area of a biome, as its chunks (packed with {@link DimensionAtlas#pack}). */
	public record Area(long[] chunks) {
		/** The chunk of this area nearest to a block position, as {x, z} block coordinates of its center. */
		public int[] nearestBlock(double fromX, double fromZ) {
			long best = chunks[0];
			double bestD = Double.MAX_VALUE;
			for (long c : chunks) {
				double dx = ((int) (c >> 32) * 16 + 8) - fromX, dz = ((int) c * 16 + 8) - fromZ;
				double d = dx * dx + dz * dz;
				if (d < bestD) {
					bestD = d;
					best = c;
				}
			}
			return new int[]{(int) (best >> 32) * 16 + 8, (int) best * 16 + 8};
		}
	}

	/** A biome with its areas sorted nearest first, and how far away the nearest one is. */
	public record Result(Identifier biome, int chunkCount, List<Area> areas, List<int[]> targets, double distance) {
	}

	private final Map<Identifier, List<Area>> areas;
	private final Map<Identifier, Integer> counts;
	private final int version;

	private BiomeFinder(Map<Identifier, List<Area>> areas, Map<Identifier, Integer> counts, int version) {
		this.areas = areas;
		this.counts = counts;
		this.version = version;
	}

	/** The {@link DimensionAtlas#version()} this was built from. */
	public int version() {
		return version;
	}

	/** Every chunk of one biome, or an empty list. */
	public List<Area> areas(Identifier biome) {
		return areas.getOrDefault(biome, List.of());
	}

	/**
	 * Step one, on the thread that owns the atlas: every explored chunk grouped by biome (a quick copy). Skips the
	 * given pseudo-biomes. Then call {@link Collected#split()}, which is slower and safe on any thread.
	 */
	public static Collected collect(DimensionAtlas atlas, Set<Identifier> skip) {
		Map<Identifier, LongArrayList> byBiome = new HashMap<>();
		atlas.forEachChunk((x, z, key) -> {
			if (!skip.contains(key.biome())) byBiome.computeIfAbsent(key.biome(), b -> new LongArrayList()).add(DimensionAtlas.pack(x, z));
		});
		return new Collected(byBiome, atlas.version());
	}

	/** A copy of the map's chunks by biome, taken at {@link #version}. */
	public record Collected(Map<Identifier, LongArrayList> byBiome, int version) {
		public BiomeFinder split() {
			Map<Identifier, List<Area>> areas = new HashMap<>();
			Map<Identifier, Integer> counts = new HashMap<>();
			byBiome.forEach((biome, chunks) -> {
				areas.put(biome, BiomeFinder.split(chunks));
				counts.put(biome, chunks.size());
			});
			return new BiomeFinder(areas, counts, version);
		}
	}

	/** Both steps at once, for tests. */
	public static BiomeFinder build(DimensionAtlas atlas, Set<Identifier> skip) {
		return collect(atlas, skip).split();
	}

	/** Flood fill over chunks within {@link #JOIN_GAP} of each other. */
	private static List<Area> split(LongArrayList chunks) {
		Set<Long> remaining = new HashSet<>(chunks.size() * 2);
		for (int i = 0; i < chunks.size(); i++) remaining.add(chunks.getLong(i));
		List<Area> out = new ArrayList<>();
		ArrayDeque<Long> queue = new ArrayDeque<>();
		for (int i = 0; i < chunks.size(); i++) {
			long start = chunks.getLong(i);
			if (!remaining.remove(start)) continue;
			LongArrayList area = new LongArrayList();
			queue.add(start);
			while (!queue.isEmpty()) {
				long c = queue.poll();
				area.add(c);
				int cx = (int) (c >> 32), cz = (int) c;
				for (int dx = -JOIN_GAP; dx <= JOIN_GAP; dx++) {
					for (int dz = -JOIN_GAP; dz <= JOIN_GAP; dz++) {
						long n = DimensionAtlas.pack(cx + dx, cz + dz);
						if ((dx != 0 || dz != 0) && remaining.remove(n)) queue.add(n);
					}
				}
			}
			out.add(new Area(area.toLongArray()));
		}
		return out;
	}

	public Set<Identifier> biomes() {
		return Collections.unmodifiableSet(areas.keySet());
	}

	/** Every biome, nearest first from a block position, each with its areas nearest first. */
	public List<Result> nearest(double fromX, double fromZ) {
		List<Result> results = new ArrayList<>();
		areas.forEach((biome, list) -> {
			List<int[]> targets = new ArrayList<>(list.size());
			List<Area> sorted = new ArrayList<>(list);
			Map<Area, int[]> target = new HashMap<>();
			for (Area a : sorted) target.put(a, a.nearestBlock(fromX, fromZ));
			sorted.sort(Comparator.comparingDouble(a -> distance(target.get(a), fromX, fromZ)));
			for (Area a : sorted) targets.add(target.get(a));
			results.add(new Result(biome, counts.get(biome), sorted, targets, distance(targets.get(0), fromX, fromZ)));
		});
		results.sort(Comparator.comparingDouble(Result::distance));
		return results;
	}

	private static double distance(int[] block, double fromX, double fromZ) {
		return Math.hypot(block[0] - fromX, block[1] - fromZ);
	}
}
