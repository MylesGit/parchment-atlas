package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileRenderIterator;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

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
	/** Per tile: land, water or lava, so colors don't blend across coastlines and lava keeps to its rim. */
	private final Surface[] surfaces;
	/** Per tile: which biome it's drawn as (a hash of its id, 0 = none), so shading can glide across one biome's hills. */
	private final int @Nullable [] biomes;
	/** Per tile: its biome's {@link BiomeStyle}, or null when the map is drawn without colors. */
	private final BiomeStyle @Nullable [] styles;
	/**
	 * Per tile: its floor's height band ({@link io.github.mylesgit.parchmentatlas.tiles.TileElevation} ordinal) where
	 * the map draws cliffs at big drops ({@link BiomeStyle#cliffs}), or -1.
	 */
	private final byte[] cliffBands;

	// Package-private so tests can build a grid directly.
	TileGrid(int originX, int originZ, int step, int size, @Nullable TileTexture[] tiles, int @Nullable [] colors, Surface @Nullable [] surfaces) {
		this(originX, originZ, step, size, tiles, colors, surfaces, null, null, null);
	}

	/** Null {@code surfaces} are all land; null {@code cliffBands} draw no cliffs. */
	TileGrid(int originX, int originZ, int step, int size, @Nullable TileTexture[] tiles, int @Nullable [] colors, Surface @Nullable [] surfaces,
			 int @Nullable [] biomes, BiomeStyle @Nullable [] styles, byte @Nullable [] cliffBands) {
		this.originX = originX;
		this.originZ = originZ;
		this.step = step;
		this.size = size;
		this.tiles = tiles;
		this.colors = colors;
		this.surfaces = surfaces != null ? surfaces : filled(new Surface[tiles.length], Surface.LAND);
		this.biomes = biomes;
		this.styles = styles;
		if (cliffBands == null) {
			cliffBands = new byte[tiles.length];
			Arrays.fill(cliffBands, (byte) -1);
		}
		this.cliffBands = cliffBands;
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
		Surface[] surfaces = filled(new Surface[size * size], Surface.LAND);
		int[] biomes = withColors ? new int[size * size] : null;
		BiomeStyle[] styles = withColors ? filled(new BiomeStyle[size * size], BiomeStyle.PLAIN) : null;
		byte[] bands = new byte[size * size];
		Arrays.fill(bands, (byte) -1);
		for (int i = 0; i < tiles.length; i++) {
			if (tiles[i] == null) continue;
			TileKey key = atlas.getTileKey(originX + (i % size) * step, originZ + (i / size) * step, step);
			if (key == null) continue;
			// Lava is drawn as its own kind of ground over the biome: its art, its color, no cliffs or biome style.
			Identifier drawnAs = key.lava() ? BiomeTileProviders.LAVA : key.biome();
			BiomeStyle style = key.lava() ? BiomeStyle.PLAIN : BiomeTileProviders.style(key.biome());
			surfaces[i] = key.lava() ? Surface.LAVA : BiomeTileProviders.isWater(key.biome()) ? Surface.WATER : Surface.LAND;
			if (style.cliffs() && key.elevation() != null) bands[i] = (byte) key.elevation().ordinal();
			if (withColors) {
				colors[i] = BiomeColors.tileColor(atlas, key);
				biomes[i] = drawnAs.hashCode() | 1;
				styles[i] = style;
			}
		}
		bridgeDiagonalWater(tiles, colors, surfaces, biomes, size, originX / step, originZ / step);
		// Water and lava (bridged ones too) have no ground to draw cliffs on.
		for (int i = 0; i < bands.length; i++) if (surfaces[i].liquid()) bands[i] = -1;
		return new TileGrid(originX, originZ, step, size, tiles, colors, surfaces, biomes, styles, bands);
	}

	private static <T> T[] filled(T[] array, T value) {
		Arrays.fill(array, value);
		return array;
	}

	/** The height band of the tile containing this chunk where the map draws cliffs, or -1. */
	public int cliffBand(int chunkX, int chunkZ) {
		int i = index(chunkX, chunkZ);
		return i < 0 ? -1 : cliffBands[i];
	}

	public boolean isEmpty() {
		for (TileTexture t : tiles) if (t != null) return false;
		return true;
	}

	/** Every distinct texture in the grid, so their pixels can be loaded on the main thread first. */
	public Iterable<TileTexture> textures() {
		Set<TileTexture> set = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TileTexture t : tiles) if (t != null) set.add(t);
		return set;
	}

	public boolean hasColors() {
		return colors != null;
	}

	/** What the ground of the tile containing this chunk is; land outside the grid. */
	public Surface surface(int chunkX, int chunkZ) {
		int i = index(chunkX, chunkZ);
		return i < 0 ? Surface.LAND : surfaces[i];
	}

	/** Whether the tile containing this chunk has been explored. */
	public boolean isExplored(int chunkX, int chunkZ) {
		return getTile(chunkX, chunkZ) != null;
	}

	/** Which biome the tile containing this chunk is drawn as (equal values, same biome), or 0 for none or no colors. */
	public int getBiome(int chunkX, int chunkZ) {
		int i = index(chunkX, chunkZ);
		return biomes == null || i < 0 ? 0 : biomes[i];
	}

	/** The style of the biome of the tile containing this chunk; plain outside the grid or with no colors. */
	public BiomeStyle style(int chunkX, int chunkZ) {
		int i = index(chunkX, chunkZ);
		return styles == null || i < 0 ? BiomeStyle.PLAIN : styles[i];
	}

	/** The biome color of the tile containing this chunk, or 0 for none. */
	public int getColor(int chunkX, int chunkZ) {
		int i = index(chunkX, chunkZ);
		return colors == null || i < 0 ? 0 : colors[i];
	}

	/** The index of the tile containing this chunk, or -1 outside the grid. */
	private int index(int chunkX, int chunkZ) {
		int tx = Math.floorDiv(chunkX - originX, step);
		int tz = Math.floorDiv(chunkZ - originZ, step);
		if (tx < 0 || tz < 0 || tx >= size || tz >= size) return -1;
		return tz * size + tx;
	}

	/**
	 * Joins water that touches only at a corner. Tile art connects through shared sides, so a narrow river stepping
	 * diagonally would draw as a string of round ponds; one of the two land tiles at each such step becomes water
	 * too (copied from a water tile beside it). Which one is picked from world position, so neighboring regions,
	 * whose grids overlap, agree.
	 */
	static void bridgeDiagonalWater(@Nullable TileTexture[] tiles, int @Nullable [] colors, Surface[] surfaces, int @Nullable [] biomes, int size, int worldX, int worldZ) {
		int[] from = new int[tiles.length];
		Arrays.fill(from, -1);
		for (int z = 0; z < size - 1; z++) {
			for (int x = 0; x < size - 1; x++) {
				int a = z * size + x, b = a + 1, c = a + size, d = c + 1;
				if (tiles[a] == null || tiles[b] == null || tiles[c] == null || tiles[d] == null) continue;
				boolean wa = surfaces[a].liquid(), wb = surfaces[b].liquid(), wc = surfaces[c].liquid(), wd = surfaces[d].liquid();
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
		for (int i = 0; i < tiles.length; i++) {
			if (from[i] < 0) continue;
			tiles[i] = tiles[from[i]];
			surfaces[i] = surfaces[from[i]];
			if (colors != null) colors[i] = colors[from[i]];
			if (biomes != null) biomes[i] = biomes[from[i]];
		}
	}

	@Override
	public @Nullable TileTexture getTile(int chunkX, int chunkZ) {
		int i = index(chunkX, chunkZ);
		return i < 0 ? null : tiles[i];
	}
}
