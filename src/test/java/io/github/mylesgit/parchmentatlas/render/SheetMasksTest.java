package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.SubTile;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which pixels of the tile art lie past an edge piece's outline. */
class SheetMasksTest {
	/** How many pixels of one piece have a flag set. */
	private static int count(byte[] mask, SubTile.Part part, SubTile.Shape shape, byte flag) {
		SubTile piece = new SubTile(part);
		piece.shape = shape;
		int ox = piece.getTextureU() * 8, oy = piece.getTextureV() * 8, n = 0;
		for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) if ((mask[(oy + y) * TileTexture.SHEET_WIDTH + ox + x] & flag) != 0) n++;
		return n;
	}

	@Test
	void waterLeavesBlankSpacePastItsShoreLine() {
		byte[] mask = SheetMasks.of(TestSheets.sheet("feature/water/water_1"));
		for (SubTile.Part part : SubTile.Part.values()) {
			assertTrue(count(mask, part, SubTile.Shape.CONVEX, SheetMasks.BLANK) > 0, "outer corner " + part);
			assertTrue(count(mask, part, SubTile.Shape.SINGLE_OBJECT, SheetMasks.BLANK) > 0, "one-tile pond " + part);
		}
	}

	@Test
	void beachesDrawTheSeaPastTheirOutline() {
		for (String beach : new String[]{"biome/wetland/beach/sand_shore_water_1", "biome/wetland/beach/sand_shore_water_2", "biome/wetland/beach/sand_shore_water_3"}) {
			byte[] mask = SheetMasks.of(TestSheets.sheet(beach));
			for (SubTile.Part part : SubTile.Part.values()) {
				assertTrue(count(mask, part, SubTile.Shape.HORIZONTAL, SheetMasks.DRAWN) > 0, beach + " edge " + part);
				int corner = count(mask, part, SubTile.Shape.CONVEX, SheetMasks.DRAWN) + count(mask, part, SubTile.Shape.CONVEX, SheetMasks.ALL_WATER);
				assertTrue(corner > 0, beach + " outer corner " + part);
				assertEquals(0, count(mask, part, SubTile.Shape.CONCAVE, (byte) (SheetMasks.DRAWN | SheetMasks.ALL_WATER)), beach + " inner corner is sand");
			}
		}
	}

	@Test
	void interiorPiecesAreAlwaysInside() {
		byte[] mask = SheetMasks.of(TestSheets.sheet("biome/wetland/beach/sand_shore_water_1"));
		for (SubTile.Part part : SubTile.Part.values()) {
			assertEquals(0, count(mask, part, SubTile.Shape.FULL, (byte) 0xFF), "interior " + part);
		}
	}

	@Test
	void onlyShoreArtCountsAsDrawingWater() {
		assertTrue(SheetMasks.isShore(TestSheets.texture("biome/wetland/beach/sand_shore_water_1")));
		assertFalse(SheetMasks.isShore(TestSheets.texture("feature/water/water_1")));
		assertFalse(SheetMasks.isShore(TestSheets.texture("base/grass")));
	}
}
