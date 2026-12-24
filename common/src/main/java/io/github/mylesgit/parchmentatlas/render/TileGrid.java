package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.tiles.TileRenderIterator;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * An immutable copy of the tiles one region needs (the region plus a border), taken on the main thread so the
 * region can be painted on a background thread while the world keeps changing.
 */
public final class TileGrid implements TileRenderIterator.TileSource {
	/** Tiles copied on each side beyond the region; covers the painter's margins and the iterator's look-ahead. */
	static final int BORDER = 4;

	private final int originX, originZ, step, size;
	/** Row by row; {@link Ground#NONE} where nothing is explored. */
	private final Ground[] tiles;
	private final boolean colored;

	/** @param colored whether the tiles were captured with their biome colors, for the colored map style */
	TileGrid(int originX, int originZ, int step, int size, Ground[] tiles, boolean colored) {
		this.originX = originX;
		this.originZ = originZ;
		this.step = step;
		this.size = size;
		this.tiles = tiles;
		this.colored = colored;
	}

	/** @param withColors also record each tile's biome color, for the colored map style */
	public static TileGrid capture(DimensionAtlas atlas, int regionX, int regionZ, int step, boolean withColors) {
		int size = RegionPainter.REGION_TILES + 2 * BORDER;
		int originX = (regionX * RegionPainter.REGION_TILES - BORDER) * step;
		int originZ = (regionZ * RegionPainter.REGION_TILES - BORDER) * step;
		Ground[] tiles = new Ground[size * size];
		// A region has a few hundred tiles but only a handful of kinds: each kind's ground is worked out once.
		Map<TileKey, Ground> kinds = new IdentityHashMap<>();
		for (int i = 0; i < tiles.length; i++) {
			DimensionAtlas.Tile tile = atlas.tile(originX + (i % size) * step, originZ + (i / size) * step, step);
			if (tile == null || tile.art() == null) {
				tiles[i] = Ground.NONE;
				continue;
			}
			Ground kind = kinds.get(tile.key());
			if (kind == null) kinds.put(tile.key(), kind = Ground.of(tile.art(), tile.key(), atlas.surfaceColors(), withColors));
			tiles[i] = kind.with(tile.art());
		}
		bridgeDiagonalWater(tiles, size, originX / step, originZ / step);
		return new TileGrid(originX, originZ, step, size, tiles, withColors);
	}

	public boolean isEmpty() {
		for (Ground t : tiles) if (t.explored()) return false;
		return true;
	}

	/** Every distinct texture in the grid, so their pixels can be loaded on the main thread first. */
	public Iterable<TileTexture> textures() {
		Set<TileTexture> set = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Ground t : tiles) if (t.art() != null) set.add(t.art());
		return set;
	}

	/**
	 * These tiles for a map with the torn edge ({@link TornEdge}): the tear is the outline there, so a tile draws no edge
	 * of its own toward unexplored ground, but keeps the ones toward its explored neighbors. Lava keeps its rim even at
	 * the map's edge, so its color always stays inside the art.
	 */
	TileRenderIterator.TileSource torn() {
		Set<TileTexture> lava = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Ground t : tiles) if (t.surface() == Surface.LAVA) lava.add(t.art());
		return new TileRenderIterator.TileSource() {
			@Override
			public @Nullable TileTexture getTile(int chunkX, int chunkZ) {
				return at(chunkX, chunkZ).art();
			}

			@Override
			public boolean opensToUnexplored(TileTexture tile) {
				return !lava.contains(tile);
			}
		};
	}

	public boolean hasColors() {
		return colored;
	}

	/** The tile containing this chunk; {@link Ground#NONE} outside the grid. */
	Ground at(int chunkX, int chunkZ) {
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return Ground.NONE;
		return tiles[tz * size + tx];
	}

	/** Region ({@code regionX}, {@code regionZ})'s tiles row by row, with {@code ring} more tiles on every side. */
	Ground[] region(int regionX, int regionZ, int step, int ring) {
		int side = RegionPainter.REGION_TILES + 2 * ring;
		int firstX = regionX * RegionPainter.REGION_TILES - ring, firstZ = regionZ * RegionPainter.REGION_TILES - ring;
		Ground[] out = new Ground[side * side];
		for (int i = 0; i < out.length; i++) out[i] = at((firstX + i % side) * step, (firstZ + i / side) * step);
		return out;
	}

	/** Whether the tile containing this chunk has been explored. */
	public boolean isExplored(int chunkX, int chunkZ) {
		return at(chunkX, chunkZ).explored();
	}

	/**
	 * Joins water that touches only at a corner. Tile art connects through shared sides, so a narrow river stepping
	 * diagonally would draw as a string of round ponds; one of the two land tiles at each such step becomes water
	 * too (copied from a water tile beside it). Which one is picked from world position, so neighboring regions,
	 * whose grids overlap, agree.
	 */
	static void bridgeDiagonalWater(Ground[] tiles, int size, int worldX, int worldZ) {
		int[] from = new int[tiles.length];
		Arrays.fill(from, -1);
		for (int z = 0; z < size - 1; z++) {
			for (int x = 0; x < size - 1; x++) {
				int a = z * size + x, b = a + 1, c = a + size, d = c + 1;
				if (!tiles[a].explored() || !tiles[b].explored() || !tiles[c].explored() || !tiles[d].explored()) continue;
				boolean wa = tiles[a].surface().liquid(), wb = tiles[b].surface().liquid(), wc = tiles[c].surface().liquid(), wd = tiles[d].surface().liquid();
				boolean main = wa && wd && !wb && !wc;
				boolean anti = wb && wc && !wa && !wd;
				if (!main && !anti) continue;
				boolean first = Math.floorMod((worldX + x) * 31 + (worldZ + z) * 17, 2) == 0;
				if (main) {
					if (first) from[b] = a; else from[c] = a;
				} else {
					if (first) from[a] = b; else from[d] = b;
				}
			}
		}
		// Only land is replaced and only liquid copied, so the order doesn't matter.
		for (int i = 0; i < tiles.length; i++) if (from[i] >= 0) tiles[i] = tiles[from[i]];
	}

	@Override
	public @Nullable TileTexture getTile(int chunkX, int chunkZ) {
		return at(chunkX, chunkZ).art();
	}
}
