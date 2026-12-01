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

	private final int originX, originZ, step, size;
	private final @Nullable TileTexture[] tiles;
	/** Biome color per tile (0 = none), or null when the map is drawn without colors. */
	private final int @Nullable [] colors;
	/** Per tile: water (ocean, river) or land, so colors don't blend across coastlines. */
	private final boolean @Nullable [] water;

	// Package-private so tests can build a grid directly.
	TileGrid(int originX, int originZ, int step, int size, @Nullable TileTexture[] tiles, int @Nullable [] colors, boolean @Nullable [] water) {
		this.originX = originX;
		this.originZ = originZ;
		this.step = step;
		this.size = size;
		this.tiles = tiles;
		this.colors = colors;
		this.water = water;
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
		int[] colors = null;
		boolean[] water = null;
		if (withColors) {
			colors = new int[size * size];
			water = new boolean[size * size];
			for (int i = 0; i < colors.length; i++) {
				if (tiles[i] == null) continue;
				TileKey key = atlas.getTileKey(originX + (i % size) * step, originZ + (i / size) * step, step);
				if (key == null) continue;
				colors[i] = BiomeColors.tileColor(atlas, key);
				water[i] = BiomeTileProviders.isWater(key.biome());
			}
		}
		return new TileGrid(originX, originZ, step, size, tiles, colors, water);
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

	/** The biome color of the tile containing this chunk, or 0 for none. */
	public int getColor(int chunkX, int chunkZ) {
		if (colors == null) return 0;
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return 0;
		return colors[tz * size + tx];
	}

	@Override
	public @Nullable TileTexture getTile(int chunkX, int chunkZ) {
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return null;
		return tiles[tz * size + tx];
	}
}
