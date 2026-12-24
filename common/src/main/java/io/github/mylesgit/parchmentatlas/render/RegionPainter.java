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
	/** The ink of the shore lines in water art. */
	private static final int SHORE_LINE = 0xBF330000;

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
	 * @param tornEdge tiles draw no outline toward unexplored ground, because {@link TornEdge} draws the edge instead
	 *                 ({@link TileGrid#torn}), and their outlines run on a little way past it ({@link PastEdge})
	 */
	public static int @Nullable [] paint(TileRenderIterator.TileSource source, int regionX, int regionZ, int step,
	                                     Function<TileTexture, int @Nullable []> sheets, byte @Nullable [] outlineMask, boolean tornEdge) {
		int minChunkX = regionX * REGION_TILES * step;
		int minChunkZ = regionZ * REGION_TILES * step;
		int maxChunkX = minChunkX + (REGION_TILES - 1) * step;
		int maxChunkZ = minChunkZ + (REGION_TILES - 1) * step;
		int[] pixels = null;
		Map<TileTexture, Sheet> loaded = new IdentityHashMap<>();
		Function<TileTexture, Sheet> sheetOf = texture -> loaded.computeIfAbsent(texture, t -> Sheet.of(t, sheets.apply(t)));
		int subtilesPerSide = REGION_TILES * 2;
		// The iterator only learns a tile's left/upper neighbors after walking past them, and with step > 1 it stops
		// before the last tile's right half. Walk two extra tiles before the region and one after, then crop, so
		// every subtile inside the region sees all its neighbors and regions meet without seams.
		int marginBefore = 2, marginAfter = 1;
		int offset = marginBefore * 2; // the region's first tile starts this many subtiles into the walk
		TileRenderIterator walk = new TileRenderIterator(tornEdge && source instanceof TileGrid grid ? grid.torn() : source,
			minChunkX - marginBefore * step, minChunkZ - marginBefore * step,
			maxChunkX + marginAfter * step, maxChunkZ + marginAfter * step, step);
		Ground[] grounds = new Ground[4]; // the tiles of the quartet: upper left, upper right, lower left, lower right
		SubTile[] drawn = new SubTile[4];
		for (SubTileQuartet quartet : walk) {
			int k = 0;
			boolean pastEdge = false;
			for (SubTile sub : quartet) {
				int sx = sub.x - offset, sy = sub.y - offset, at = k++;
				int tileChunkX = minChunkX + Math.floorDiv(sx, 2) * step, tileChunkZ = minChunkZ + Math.floorDiv(sy, 2) * step;
				if (source instanceof TileGrid grid) grounds[at] = grid.at(tileChunkX, tileChunkZ);
				drawn[at] = sub;
				if (sub.texture == null) {
					pastEdge = true;
					continue;
				}
				if (sub.shape != SubTile.Shape.FULL && source instanceof TileGrid grid && outlineMask != null
					&& amongLandOnly(grid, tileChunkX, tileChunkZ, step, sub.texture, tornEdge)) {
					// A soft-edged tile among colored land: the colors show the border, so its edge line (a
					// snowfield's box) would only read as a fence. The tile is drawn whole.
					drawn[at] = sub.copy();
					drawn[at].shape = SubTile.Shape.FULL;
				}
				if (sx < 0 || sy < 0 || sx >= subtilesPerSide || sy >= subtilesPerSide) continue;
				Sheet sheet = sheetOf.apply(sub.texture);
				if (sheet.pixels() == null) continue;
				if (pixels == null) pixels = new int[REGION_PX * REGION_PX];
				int src = sheetIndex(drawn[at]), dst = sy * SUB * REGION_PX + sx * SUB;
				for (int row = 0; row < SUB; row++) {
					int from = src + row * TileTexture.SHEET_WIDTH, to = dst + row * REGION_PX;
					System.arraycopy(sheet.pixels(), from, pixels, to, SUB);
					if (outlineMask != null) System.arraycopy(sheet.mask(), from, outlineMask, to, SUB);
				}
			}
			if (!pastEdge || !tornEdge || !(source instanceof TileGrid grid)) continue;
			// Each of the four next to another by its side is 1 away in this order, above or below 2, and at its corner 3.
			for (int at = 0; at < 4; at++) {
				int sx = drawn[at].x - offset, sy = drawn[at].y - offset;
				if (drawn[at].texture != null || sx < 0 || sy < 0 || sx >= subtilesPerSide || sy >= subtilesPerSide) continue;
				PastEdge edge = PastEdge.of(grounds[at ^ 1], grounds[at ^ 2], grounds[at ^ 3]);
				if (edge == null) continue;
				if (pixels == null) pixels = new int[REGION_PX * REGION_PX];
				drawPastEdge(pixels, outlineMask, sy * SUB * REGION_PX + sx * SUB, edge, at, drawn, grounds, sheetOf);
			}
		}
		return pixels;
	}

	/** Where a quarter-tile's piece starts in its sheet. */
	private static int sheetIndex(SubTile s) {
		return s.getTextureV() * SUB * TileTexture.SHEET_WIDTH + s.getTextureU() * SUB;
	}

	/**
	 * Carries the outlines of the tiles round an unexplored quarter-tile on into it, for {@link TornEdge} to cut off. Only
	 * outlines: trees and other marks stay inside their own tiles.
	 *
	 * @param dst     the quarter's first pixel
	 * @param at      which of the {@code quartet} it is; {@code grounds} are the quartet's tiles
	 */
	private static void drawPastEdge(int[] pixels, byte @Nullable [] outlineMask, int dst, PastEdge edge, int at, SubTile[] quartet, Ground[] grounds,
	                                 Function<TileTexture, Sheet> sheets) {
		Piece side = edge.side() ? Piece.runningOn(PastEdge.Neighbor.SIDE, quartet[at ^ 1], quartet[at].part, grounds[at ^ 1], sheets) : Piece.BLANK;
		Piece end = edge.end() ? Piece.runningOn(PastEdge.Neighbor.END, quartet[at ^ 2], quartet[at].part, grounds[at ^ 2], sheets) : Piece.BLANK;
		for (int y = 0; y < SUB; y++) {
			for (int x = 0; x < SUB; x++) {
				int fromSide = (at & 1) == 0 ? SUB - 1 - x : x, fromEnd = (at & 2) == 0 ? SUB - 1 - y : y, i = dst + y * REGION_PX + x;
				PastEdge.Neighbor tile = edge.at(fromSide, fromEnd);
				Piece piece = tile == PastEdge.Neighbor.SIDE ? side : tile == PastEdge.Neighbor.END ? end : Piece.BLANK;
				pixels[i] = piece.pixel(x, y);
				if (outlineMask != null) outlineMask[i] = piece.mask(x, y);
				// The line between water and land that meet here, but not where an outline already gave this ground away.
				if (edge.coast() && fromSide == fromEnd && !side.past(x, y) && !end.past(x, y)) pixels[i] = SHORE_LINE;
			}
		}
	}

	/** A quarter-tile's art in its sheet, or none. */
	private record Piece(@Nullable Sheet sheet, int first, Surface surface) {
		static final Piece BLANK = new Piece(null, 0, Surface.LAND);

		/** What carries a tile's outline on into the unexplored quarter {@code part} next to its own quarter {@code from}. */
		static Piece runningOn(PastEdge.Neighbor tile, SubTile from, SubTile.Part part, Ground ground, Function<TileTexture, Sheet> sheets) {
			SubTile.Shape shape = PastEdge.runOn(tile, from.shape);
			Sheet sheet = sheets.apply(from.texture);
			if (shape == null || sheet.pixels() == null) return BLANK;
			SubTile next = new SubTile(part);
			next.shape = shape;
			return new Piece(sheet, sheetIndex(next), ground.surface());
		}

		int pixel(int x, int y) {
			return sheet == null ? 0 : sheet.pixels()[first + y * TileTexture.SHEET_WIDTH + x];
		}

		byte mask(int x, int y) {
			return sheet == null ? SheetMasks.INSIDE : sheet.mask()[first + y * TileTexture.SHEET_WIDTH + x];
		}

		/** Whether a pixel lies past the outline, on ground that isn't the tile's. */
		boolean past(int x, int y) {
			return PixelOwners.givesAway(surface, mask(x, y), pixel(x, y), true);
		}
	}

	/** A tile sheet as this region uses it: its pixels and its outline flags, both null if it couldn't be loaded. */
	private record Sheet(int @Nullable [] pixels, byte @Nullable [] mask) {
		static Sheet of(TileTexture texture, int @Nullable [] pixels) {
			if (pixels == null) return new Sheet(pixels, null);
			byte[] mask = SheetMasks.of(pixels);
			if (SheetMasks.isShore(texture)) return new Sheet(pixels, mask);
			// Only shore art draws water; elsewhere light marks past an outline are just shading.
			byte[] shading = mask.clone();
			for (int i = 0; i < shading.length; i++) shading[i] &= SheetMasks.BLANK | SheetMasks.PAST_RIM;
			return new Sheet(pixels, shading);
		}
	}

	/**
	 * Whether a {@link TileTextures#SOFT_EDGE} tile has only colored land round it. Next to water, the void or
	 * unexplored ground it keeps its edges, which draw the coast or the map's ragged rim; with the torn edge on, the
	 * tear is the rim, so unexplored ground doesn't count.
	 */
	private static boolean amongLandOnly(TileGrid grid, int chunkX, int chunkZ, int step, TileTexture texture, boolean tornEdge) {
		if (!TileTextures.softEdge(texture)) return false;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				Ground tile = grid.at(chunkX + dx * step, chunkZ + dz * step);
				if (tornEdge && !tile.explored()) continue;
				if (!tile.colored() || tile.surface() == Surface.WATER) return false;
			}
		}
		return true;
	}
}
