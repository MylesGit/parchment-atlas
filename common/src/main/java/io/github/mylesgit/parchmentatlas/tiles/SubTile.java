package io.github.mylesgit.parchmentatlas.tiles;

/**
 * A quarter of a tile. Ported from Antique Atlas 4 (original by Hunternif).
 * <ul>
 * <li><b>texture</b> the tile sheet it is cut from</li>
 * <li><b>x, y</b> position on the subtile grid, starting at (0,0) top left</li>
 * <li><b>shape</b> which variant of the sheet to use, based on the neighbors</li>
 * <li><b>part</b> which corner of the whole tile this subtile is</li>
 * </ul>
 */
public class SubTile {
	public TileTexture texture;
	public int x, y;
	public Shape shape;
	public final Part part;

	public SubTile(Part part) {
		this.part = part;
	}

	/** Texture offset of this subtile in the sheet, in subtiles. */
	public int getTextureU() {
		return switch (shape) {
			case SINGLE_OBJECT -> part.u;
			case CONCAVE -> 2 + part.u;
			case VERTICAL, CONVEX -> part.u * 3;
			case HORIZONTAL, FULL -> 2 - part.u;
		};
	}

	/** Texture offset of this subtile in the sheet, in subtiles. */
	public int getTextureV() {
		return switch (shape) {
			case SINGLE_OBJECT, CONCAVE -> part.v;
			case CONVEX, HORIZONTAL -> 2 + part.v * 3;
			case FULL, VERTICAL -> 4 - part.v;
		};
	}

	public SubTile copy() {
		SubTile copy = new SubTile(part);
		copy.texture = this.texture;
		copy.x = this.x;
		copy.y = this.y;
		copy.shape = this.shape;
		return copy;
	}

	public enum Shape {
		CONVEX, CONCAVE, HORIZONTAL, VERTICAL, FULL, SINGLE_OBJECT
	}

	public enum Part {
		TOP_LEFT(0, 0), TOP_RIGHT(1, 0), BOTTOM_LEFT(0, 1), BOTTOM_RIGHT(1, 1);

		final int u, v;

		Part(int u, int v) {
			this.u = u;
			this.v = v;
		}
	}
}
