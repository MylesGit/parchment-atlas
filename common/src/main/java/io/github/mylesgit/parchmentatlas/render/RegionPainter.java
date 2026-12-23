package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.SubTile;
import io.github.mylesgit.parchmentatlas.tiles.SubTileQuartet;
import io.github.mylesgit.parchmentatlas.tiles.TileRenderIterator;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Paints one map region (16x16 tiles, each tile 16x16 pixels) into an ARGB pixel array, using the same
 * autotiling as the per-frame renderer. Pure Java, so it can run (and be tested) without the game.
 */
public final class RegionPainter {
	public static final int REGION_TILES = 16;
	public static final int TILE_PX = 16;
	public static final int REGION_PX = REGION_TILES * TILE_PX;
	private static final int SUB = TileTexture.SUBTILE_SIZE;

	private RegionPainter() {
	}

	/**
	 * @param source     tile lookup; with {@code step > 1} it must already pick a representative chunk per tile
	 * @param regionX    region index; the region's first tile starts at chunk {@code regionX * REGION_TILES * step}
	 * @param step       chunks per tile
	 * @param sheets     pixels (ARGB, 32x48) of a tile sheet, or null if it couldn't be loaded
	 * @return the region's pixels, or null if nothing in it has been explored
	 * @param outlineMask if given (one entry per pixel), filled with each pixel's {@link SheetMasks} flags: whether
	 *                    it lies past an edge piece's outline
	 */
	public static int @Nullable [] paint(TileRenderIterator.TileSource source, int regionX, int regionZ, int step,
	                                     Function<TileTexture, int @Nullable []> sheets, byte @Nullable [] outlineMask) {
		return paint(source, regionX, regionZ, step, sheets, outlineMask, false);
	}

	/**
	 * @param tornEdge tiles at the edge of the explored area are drawn whole, without their edge outline, because
	 *                 {@link TornEdge} draws the edge instead
	 */
	public static int @Nullable [] paint(TileRenderIterator.TileSource source, int regionX, int regionZ, int step,
	                                     Function<TileTexture, int @Nullable []> sheets, byte @Nullable [] outlineMask, boolean tornEdge) {
		int minChunkX = regionX * REGION_TILES * step;
		int minChunkZ = regionZ * REGION_TILES * step;
		int maxChunkX = minChunkX + (REGION_TILES - 1) * step;
		int maxChunkZ = minChunkZ + (REGION_TILES - 1) * step;
		int[] pixels = null;
		Map<TileTexture, Sheet> loaded = new IdentityHashMap<>();
		int subtilesPerSide = REGION_TILES * 2;
		// The iterator only learns a tile's left/upper neighbors after walking past them, and with step > 1 it stops
		// before the last tile's right half. Walk two extra tiles before the region and one after, then crop, so
		// every subtile inside the region sees all its neighbors and regions meet without seams.
		int marginBefore = 2, marginAfter = 1;
		int offset = marginBefore * 2; // the region's first tile starts this many subtiles into the walk
		TileRenderIterator walk = new TileRenderIterator(source,
			minChunkX - marginBefore * step, minChunkZ - marginBefore * step,
			maxChunkX + marginAfter * step, maxChunkZ + marginAfter * step, step);
		for (SubTileQuartet quartet : walk) {
			for (SubTile sub : quartet) {
				int sx = sub.x - offset, sy = sub.y - offset;
				if (sub.texture == null || sx < 0 || sy < 0 || sx >= subtilesPerSide || sy >= subtilesPerSide) continue;
				SubTile s = sub;
				int tileChunkX = minChunkX - marginBefore * step + sub.x / 2 * step;
				int tileChunkZ = minChunkZ - marginBefore * step + sub.y / 2 * step;
				if (s.shape != SubTile.Shape.FULL && source instanceof TileGrid grid
					&& ((outlineMask != null && amongLandOnly(grid, tileChunkX, tileChunkZ, step, s.texture))
						|| (tornEdge && nextToUnexplored(grid, tileChunkX, tileChunkZ, step) && grid.at(tileChunkX, tileChunkZ).surface() != Surface.LAVA))) {
					// A soft-edged tile among colored land: the colors show the border, so its edge line (a
					// snowfield's box) would only read as a fence. At the map's edge with the torn edge on, the
					// tear is the outline. Either way the tile is drawn whole. Lava keeps its rim even at the map's edge,
					// so its color always stays inside the art.
					s = new SubTile(sub.part);
					s.texture = sub.texture;
					s.shape = SubTile.Shape.FULL;
				}
				Sheet sheet = loaded.computeIfAbsent(s.texture, t -> Sheet.of(t, sheets.apply(t), outlineMask != null));
				if (sheet.pixels() == null) continue;
				if (pixels == null) pixels = new int[REGION_PX * REGION_PX];
				int srcX = s.getTextureU() * SUB, srcY = s.getTextureV() * SUB;
				int dstX = sx * SUB, dstY = sy * SUB;
				for (int row = 0; row < SUB; row++) {
					int from = (srcY + row) * TileTexture.SHEET_WIDTH + srcX, to = (dstY + row) * REGION_PX + dstX;
					System.arraycopy(sheet.pixels(), from, pixels, to, SUB);
					if (outlineMask != null) System.arraycopy(sheet.mask(), from, outlineMask, to, SUB);
				}
			}
		}
		return pixels;
	}

	/** A tile sheet as this region uses it: its pixels (null if they couldn't be loaded) and, if asked for, its outline flags. */
	private record Sheet(int @Nullable [] pixels, byte @Nullable [] mask) {
		static Sheet of(TileTexture texture, int @Nullable [] pixels, boolean masked) {
			if (pixels == null || !masked) return new Sheet(pixels, null);
			byte[] mask = SheetMasks.of(pixels);
			if (SheetMasks.isShore(texture)) return new Sheet(pixels, mask);
			// Only shore art draws water; elsewhere light marks past an outline are just shading.
			byte[] shading = mask.clone();
			for (int i = 0; i < shading.length; i++) shading[i] &= SheetMasks.BLANK | SheetMasks.PAST_RIM;
			return new Sheet(pixels, shading);
		}
	}

	/** Whether any of the 8 tiles round this one is unexplored. */
	private static boolean nextToUnexplored(TileGrid grid, int chunkX, int chunkZ, int step) {
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				if (!grid.isExplored(chunkX + dx * step, chunkZ + dz * step)) return true;
			}
		}
		return false;
	}

	/**
	 * Whether a {@link TileTextures#SOFT_EDGE} tile has only colored land round it. Next to water, the void or
	 * unexplored ground it keeps its edges, which draw the coast or the map's ragged rim.
	 */
	private static boolean amongLandOnly(TileGrid grid, int chunkX, int chunkZ, int step, TileTexture texture) {
		if (!TileTextures.softEdge(texture)) return false;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				Ground tile = grid.at(chunkX + dx * step, chunkZ + dz * step);
				if (!tile.colored() || tile.surface() == Surface.WATER) return false;
			}
		}
		return true;
	}
}
