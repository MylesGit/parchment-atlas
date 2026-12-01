package io.github.mylesgit.parchmentatlas.tiles;

import java.util.Arrays;
import java.util.Iterator;

/**
 * The 4 subtiles meeting at a corner between 4 tiles, each from a different tile:
 * <pre>
 *  a b
 *  c d
 * </pre>
 * Ported from Antique Atlas 4 (original by Hunternif).
 */
public class SubTileQuartet implements Iterable<SubTile> {
	private final SubTile[] array;

	public SubTileQuartet(SubTile a, SubTile b, SubTile c, SubTile d) {
		array = new SubTile[]{a, b, c, d};
	}

	/** Set the grid position of the top left subtile; the rest follow. */
	public void setCoords(int x, int y) {
		array[0].x = x;
		array[1].x = x + 1;
		array[2].x = x;
		array[3].x = x + 1;
		array[0].y = y;
		array[1].y = y;
		array[2].y = y + 1;
		array[3].y = y + 1;
	}

	@Override
	public Iterator<SubTile> iterator() {
		return Arrays.asList(array).iterator();
	}
}
