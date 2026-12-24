package io.github.mylesgit.parchmentatlas.tiles;

import io.github.mylesgit.parchmentatlas.tiles.SubTile.Part;
import io.github.mylesgit.parchmentatlas.tiles.SubTile.Shape;
import org.jspecify.annotations.Nullable;

import java.util.Iterator;

/**
 * Walks a rectangle of chunks and yields, for every tile corner, the 4 subtiles that meet there,
 * with the shape of each subtile chosen from its neighbors (autotiling).
 * Ported from Antique Atlas 4 (original by Hunternif).
 */
public class TileRenderIterator implements Iterator<SubTileQuartet>, Iterable<SubTileQuartet> {
	/** Looks up the tile texture for a chunk, or null if unexplored. */
	@FunctionalInterface
	public interface TileSource {
		@Nullable TileTexture getTile(int chunkX, int chunkZ);

		/** Whether a tile runs on into unexplored ground, as into its own kind, instead of drawing its edge there. */
		default boolean opensToUnexplored(TileTexture tile) {
			return false;
		}
	}

	private final TileSource tiles;
	/** How many chunks one tile spans when zoomed far out. */
	private final int step;
	private final int minX, minY, maxX, maxY;

	/**
	 * The group of adjacent tiles used while traversing:
	 * <pre>
	 *   a | b
	 * c d | e f
	 * ---------
	 * g h | i j
	 *   k | l
	 * </pre>
	 * 'i' is at (x, y). Each step yields the corner 'd-e-h-i'.
	 */
	private TileTexture a, b, c, d, e, f, g, h, i, j, k, l;

	private final SubTile _d = new SubTile(Part.BOTTOM_RIGHT),
		_e = new SubTile(Part.BOTTOM_LEFT),
		_h = new SubTile(Part.TOP_RIGHT),
		_i = new SubTile(Part.TOP_LEFT);
	private final SubTileQuartet quartet = new SubTileQuartet(_d, _e, _h, _i);

	private int chunkX, chunkY;
	private int subtileX = -1, subtileY = -1;

	public TileRenderIterator(TileSource tiles, int minX, int minY, int maxX, int maxY, int step) {
		this.tiles = tiles;
		this.minX = minX;
		this.minY = minY;
		this.maxX = maxX;
		this.maxY = maxY;
		this.step = Math.max(1, step);
		this.chunkX = minX;
		this.chunkY = minY;
	}

	@Override
	public Iterator<SubTileQuartet> iterator() {
		return this;
	}

	@Override
	public boolean hasNext() {
		return chunkX >= minX && chunkX <= maxX + 1 && chunkY >= minY && chunkY <= maxY + 1;
	}

	@Override
	public SubTileQuartet next() {
		a = b;
		b = tiles.getTile(chunkX, chunkY - step * 2);
		c = d;
		d = e;
		e = f;
		f = tiles.getTile(chunkX + step, chunkY - step);
		g = h;
		h = i;
		i = j;
		j = tiles.getTile(chunkX + step, chunkY);
		k = l;
		l = tiles.getTile(chunkX, chunkY + step);

		quartet.setCoords(subtileX, subtileY);
		_d.texture = d;
		_e.texture = e;
		_h.texture = h;
		_i.texture = i;

		// At first assume all convex:
		for (SubTile subtile : quartet) {
			subtile.shape = Shape.CONVEX;
		}

		// Connect horizontally:
		if (tilesToHorizontal(d, e)) applyTilingHorizontally(_d);
		if (tilesToHorizontal(e, d)) applyTilingHorizontally(_e);
		if (tilesToHorizontal(h, i)) applyTilingHorizontally(_h);
		if (tilesToHorizontal(i, h)) applyTilingHorizontally(_i);

		// Connect vertically:
		if (tilesToVertical(d, h)) {
			applyTilingVertically(_d);
			if (_d.shape == Shape.CONCAVE && tilesTo(d, i)) _d.shape = Shape.FULL;
		}
		if (tilesToVertical(h, d)) {
			applyTilingVertically(_h);
			if (_h.shape == Shape.CONCAVE && tilesTo(h, e)) _h.shape = Shape.FULL;
		}
		if (tilesToVertical(e, i)) {
			applyTilingVertically(_e);
			if (_e.shape == Shape.CONCAVE && tilesTo(e, h)) _e.shape = Shape.FULL;
		}
		if (tilesToVertical(i, e)) {
			applyTilingVertically(_i);
			if (_i.shape == Shape.CONCAVE && tilesTo(i, d)) _i.shape = Shape.FULL;
		}

		// For any convex subtile check for single-object:
		if (_d.shape == Shape.CONVEX && !tilesToVertical(d, a) && !tilesToHorizontal(d, c)) _d.shape = Shape.SINGLE_OBJECT;
		if (_e.shape == Shape.CONVEX && !tilesToVertical(e, b) && !tilesToHorizontal(e, f)) _e.shape = Shape.SINGLE_OBJECT;
		if (_h.shape == Shape.CONVEX && !tilesToHorizontal(h, g) && !tilesToVertical(h, k)) _h.shape = Shape.SINGLE_OBJECT;
		if (_i.shape == Shape.CONVEX && !tilesToHorizontal(i, j) && !tilesToVertical(i, l)) _i.shape = Shape.SINGLE_OBJECT;

		chunkX += step;
		subtileX += 2;
		if (chunkX > maxX + 1) {
			chunkX = minX;
			subtileX = -1;
			chunkY += step;
			subtileY += 2;
			a = null;
			b = null;
			c = null;
			d = null;
			e = null;
			f = tiles.getTile(chunkX, chunkY - step);
			g = null;
			h = null;
			i = null;
			j = tiles.getTile(chunkX, chunkY);
			k = null;
			l = null;
		}
		return quartet;
	}

	private boolean tilesTo(@Nullable TileTexture tile, @Nullable TileTexture to) {
		return tile != null && (to == null ? tiles.opensToUnexplored(tile) : tile.tiles(to));
	}

	private boolean tilesToHorizontal(@Nullable TileTexture tile, @Nullable TileTexture to) {
		return tile != null && (to == null ? tiles.opensToUnexplored(tile) : tile.tilesHorizontally(to));
	}

	private boolean tilesToVertical(@Nullable TileTexture tile, @Nullable TileTexture to) {
		return tile != null && (to == null ? tiles.opensToUnexplored(tile) : tile.tilesVertically(to));
	}

	private static void applyTilingHorizontally(SubTile subtile) {
		if (subtile.shape == Shape.VERTICAL) subtile.shape = Shape.CONCAVE;
		else if (subtile.shape == Shape.CONVEX) subtile.shape = Shape.HORIZONTAL;
	}

	private static void applyTilingVertically(SubTile subtile) {
		if (subtile.shape == Shape.HORIZONTAL) subtile.shape = Shape.CONCAVE;
		else if (subtile.shape == Shape.CONVEX) subtile.shape = Shape.VERTICAL;
	}
}
