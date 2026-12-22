package io.github.mylesgit.parchmentatlas.render;

/**
 * What a tile's ground is, for the colored map: colors blend, and shores form, only between tiles of one surface.
 * Water and lava are liquids: their art draws a shore or rim, and their color stops at it.
 */
public enum Surface {
	LAND, WATER, LAVA;

	public boolean liquid() {
		return this != LAND;
	}
}
