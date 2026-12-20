package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileRenderIterator;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.jspecify.annotations.Nullable;

/**
 * An immutable copy of the tiles one region needs (the region plus a border), taken on the main thread so the
 * region can be painted on a background thread while the world keeps changing.
 */
public final class TileGrid implements TileRenderIterator.TileSource {
	/** Tiles copied on each side beyond the region; covers the painter's margins and the iterator's look-ahead. */
	private static final int BORDER = 4;
	/** {@link #biomes} value for lava tiles: all lava counts as one biome. */
	private static final int LAVA_BIOME = 0x1A7A_0001;
	/** Bit set in a {@link #getBiome} value for biomes that meet others at a crisp line with Biome Blend off (the Nether's). */
	static final int CRISP = 2;

	private final int originX, originZ, step, size;
	private final @Nullable TileTexture[] tiles;
	/** Biome color per tile (0 = none), or null when the map is drawn without colors. */
	private final int @Nullable [] colors;
	/** Per tile: water (ocean, river) or land, so colors don't blend across coastlines. */
	private final boolean @Nullable [] water;
	/** Per tile: which biome (a hash of its id, 0 = none), so shading can glide across one biome's hills. */
	private final int @Nullable [] biomes;
	/**
	 * Per tile: its floor's height band ({@link io.github.mylesgit.parchmentatlas.tiles.TileElevation} ordinal) where
	 * the map draws cliffs at big drops (the Nether's biomes), or -1.
	 */
	private final byte[] cliffBand;

	// Package-private so tests can build a grid directly.
	TileGrid(int originX, int originZ, int step, int size, @Nullable TileTexture[] tiles, int @Nullable [] colors, boolean @Nullable [] water) {
		this(originX, originZ, step, size, tiles, colors, water, null);
	}

	// Package-private so tests can build a grid with biomes directly.
	TileGrid(int originX, int originZ, int step, int size, @Nullable TileTexture[] tiles, int @Nullable [] colors, boolean @Nullable [] water, int @Nullable [] biomes) {
		this.originX = originX;
		this.originZ = originZ;
		this.step = step;
		this.size = size;
		this.tiles = tiles;
		this.colors = colors;
		this.water = water;
		this.biomes = biomes;
		this.cliffBand = new byte[tiles.length];
		java.util.Arrays.fill(cliffBand, (byte) -1);
	}

	/** @param withColors also record each tile's biome color, for the colored map style */
	public static TileGrid capture(DimensionAtlas atlas, int regionX, int regionZ, int step, boolean withColors) {
		int size = RegionPainter.REGION_TILES + 2 * BORDER;
		int originX = (regionX * RegionPainter.REGION_TILES - BORDER) * step;
		int originZ = (regionZ * RegionPainter.REGION_TILES - BORDER) * step;
		TileTexture[] tiles = new TileTexture[size * size];
		for (int tz = 0; tz < size; tz++) {
			for (int tx = 0; tx < size; tx++) {
				tiles[tz * size + tx] = atlas.getTileTexture(originX + tx * step, originZ + tz * step, step);
			}
		}
		int[] colors = withColors ? new int[size * size] : null;
		boolean[] wet = new boolean[size * size];
		int[] biomes = withColors ? new int[size * size] : null;
		byte[] bands = new byte[size * size];
		java.util.Arrays.fill(bands, (byte) -1);
		for (int i = 0; i < tiles.length; i++) {
			if (tiles[i] == null) continue;
			TileKey key = atlas.getTileKey(originX + (i % size) * step, originZ + (i / size) * step, step);
			if (key == null) continue;
			int cx = originX + (i % size) * step, cz = originZ + (i / size) * step;
			if (atlas.isLavaSea(cx, cz, step)) {
				// Lava is drawn as lava, not as the trees or basalt of the ledges above it, so lava seas and lakes read
				// as one body with a rim. Like water, its color stops at that rim: past it is the shore's.
				TileTexture art = BiomeTileProviders.lavaTexture(cx, cz);
				if (art != null) tiles[i] = art;
				wet[i] = true;
				if (colors != null) colors[i] = BiomeColors.LAVA;
				if (biomes != null) biomes[i] = LAVA_BIOME;
				continue;
			}
			if (key.elevation() != null && Cliffs.drawsCliffs(key.biome())) bands[i] = (byte) key.elevation().ordinal();
			if (colors != null) colors[i] = BiomeColors.tileColor(atlas, key);
			wet[i] = BiomeTileProviders.isWater(key.biome());
			if (biomes != null) biomes[i] = (key.biome().hashCode() & ~CRISP) | 1 | (BiomeTileProviders.hasCrispBorder(key.biome()) ? CRISP : 0);
		}
		bridgeDiagonalWater(tiles, colors, wet, biomes, size, originX / step, originZ / step);
		boolean[] water = withColors ? wet : null;
		TileGrid grid = new TileGrid(originX, originZ, step, size, tiles, colors, water, biomes);
		// Bridged water (and lava) has no ground to draw cliffs on.
		for (int i = 0; i < bands.length; i++) if (wet[i]) bands[i] = -1;
		System.arraycopy(bands, 0, grid.cliffBand, 0, bands.length);
		return grid;
	}

	/** For tests: a copy of this grid with these height bands (-1: no cliffs) for drawing cliffs. */
	TileGrid withCliffBands(byte[] bands) {
		TileGrid copy = new TileGrid(originX, originZ, step, size, tiles, colors, water, biomes);
		System.arraycopy(bands, 0, copy.cliffBand, 0, bands.length);
		return copy;
	}

	/** The height band of the tile containing this chunk where the map draws cliffs, or -1. */
	public int cliffBand(int chunkX, int chunkZ) {
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return -1;
		return cliffBand[tz * size + tx];
	}

	public boolean isEmpty() {
		for (TileTexture t : tiles) if (t != null) return false;
		return true;
	}

	/** Every distinct texture in the grid, so their pixels can be loaded on the main thread first. */
	public Iterable<TileTexture> textures() {
		java.util.Set<TileTexture> set = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		for (TileTexture t : tiles) if (t != null) set.add(t);
		return set;
	}

	public boolean hasColors() {
		return colors != null;
	}

	/** Whether the tile containing this chunk is ocean or river. */
	public boolean isWater(int chunkX, int chunkZ) {
		if (water == null) return false;
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return false;
		return water[tz * size + tx];
	}

	/** Whether the tile containing this chunk has been explored. */
	public boolean isExplored(int chunkX, int chunkZ) {
		return getTile(chunkX, chunkZ) != null;
	}

	/** Which biome the tile containing this chunk is (equal values, same biome), or 0 for none or no colors. */
	public int getBiome(int chunkX, int chunkZ) {
		if (biomes == null) return 0;
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return 0;
		return biomes[tz * size + tx];
	}

	/** The biome color of the tile containing this chunk, or 0 for none. */
	public int getColor(int chunkX, int chunkZ) {
		if (colors == null) return 0;
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return 0;
		return colors[tz * size + tx];
	}

	/**
	 * Joins water that touches only at a corner. Tile art connects through shared sides, so a narrow river stepping
	 * diagonally would draw as a string of round ponds; one of the two land tiles at each such step becomes water
	 * too (copied from a water tile beside it). Which one is picked from world position, so neighboring regions,
	 * whose grids overlap, agree.
	 */
	static void bridgeDiagonalWater(@Nullable TileTexture[] tiles, int @Nullable [] colors, boolean[] water, int @Nullable [] biomes, int size, int worldX, int worldZ) {
		int[] from = new int[tiles.length];
		java.util.Arrays.fill(from, -1);
		for (int z = 0; z < size - 1; z++) {
			for (int x = 0; x < size - 1; x++) {
				int a = z * size + x, b = a + 1, c = a + size, d = c + 1;
				if (tiles[a] == null || tiles[b] == null || tiles[c] == null || tiles[d] == null) continue;
				boolean main = water[a] && water[d] && !water[b] && !water[c];
				boolean anti = water[b] && water[c] && !water[a] && !water[d];
				if (!main && !anti) continue;
				boolean first = Math.floorMod((worldX + x) * 31 + (worldZ + z) * 17, 2) == 0;
				if (main) {
					if (first) from[b] = a; else from[c] = a;
				} else {
					if (first) from[a] = b; else from[d] = b;
				}
			}
		}
		for (int i = 0; i < tiles.length; i++) {
			if (from[i] < 0) continue;
			tiles[i] = tiles[from[i]];
			water[i] = true;
			if (colors != null) colors[i] = colors[from[i]];
			if (biomes != null) biomes[i] = biomes[from[i]];
		}
	}

	@Override
	public @Nullable TileTexture getTile(int chunkX, int chunkZ) {
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return null;
		return tiles[tz * size + tx];
	}
}
