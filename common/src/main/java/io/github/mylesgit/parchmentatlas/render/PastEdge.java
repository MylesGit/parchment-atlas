package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.SubTile;
import org.jspecify.annotations.Nullable;

/**
 * What the map shows in a quarter of an unexplored tile, where the torn edge ({@link TornEdge}) bulges out past the last
 * explored tiles: the explored tiles it touches run on into it, outlines and all, until the tear cuts them off.
 * <p>
 * A quarter touches three tiles: one to its side, one at its end (above or below) and one at its corner. Where the first
 * two are both explored, each gets the half of the quarter nearest to it. A tile that only touches the corner fills the
 * quarter alone.
 * <p>
 * It depends on nothing but those three tiles, so regions meet without seams.
 *
 * @param side     whether the tile to the side is explored; {@code end} likewise
 * @param coast    whether both are and they differ in kind (land, water, lava, the void), so they need a line between them
 * @param tieToEnd which of the two gets the pixels as near to one as to the other, where that line goes: the one that
 *                 draws the coast between them in its own art, so water or lava before land, and land before the void
 */
record PastEdge(boolean side, boolean end, boolean coast, boolean tieToEnd) {
	/** One of the tiles a quarter touches. */
	enum Neighbor {SIDE, END, CORNER}

	/** The quarter between these three tiles, or null if none of them is explored. */
	static @Nullable PastEdge of(Ground side, Ground end, Ground corner) {
		if (!side.explored() && !end.explored() && !corner.explored()) return null;
		boolean both = side.explored() && end.explored();
		return new PastEdge(side.explored(), end.explored(), both && kind(side) != kind(end), kind(end) >= kind(side));
	}

	/** The kinds of ground that have a coast between them, in the order of {@link #tieToEnd}. */
	private static int kind(Ground tile) {
		// Without biome colors all land looks like the void here, which is fine: none of it needs a line.
		return !tile.surface().liquid() && tile.isVoid() ? -1 : tile.surface().ordinal();
	}

	/** Which tile's ground a pixel shows, by its distance in pixels from the quarter's explored side and end. */
	Neighbor at(int fromSide, int fromEnd) {
		if (side && end) return fromSide < fromEnd || (fromSide == fromEnd && !tieToEnd) ? Neighbor.SIDE : Neighbor.END;
		return side ? Neighbor.SIDE : end ? Neighbor.END : Neighbor.CORNER;
	}

	/**
	 * The shape that carries a tile's outline on into the quarter, or null if no outline runs into it.
	 *
	 * @param shape the shape of the tile's own quarter, next to this one
	 */
	static SubTile.@Nullable Shape runOn(Neighbor tile, SubTile.Shape shape) {
		// An inner corner bends round the third tile, so its line comes in from the side as well.
		SubTile.Shape along = tile == Neighbor.SIDE ? SubTile.Shape.HORIZONTAL : SubTile.Shape.VERTICAL;
		return tile != Neighbor.CORNER && (shape == along || shape == SubTile.Shape.CONCAVE) ? along : null;
	}
}
