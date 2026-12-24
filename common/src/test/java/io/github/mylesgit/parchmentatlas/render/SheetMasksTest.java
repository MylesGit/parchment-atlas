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
	void boldStrokesAtTheSeaAreTheSeas() {
		// The shore line and heavier waves past a beach's outline take the sea's ink, so no stroke right next to
		// the drawn sea is left with the sand's (it showed as specks of sand in the water).
		for (String beach : new String[]{"biome/wetland/beach/sand_shore_water_1", "biome/wetland/beach/sand_shore_water_2", "biome/wetland/beach/sand_shore_water_3"}) {
			int[] sheet = TestSheets.sheet(beach);
			byte[] mask = SheetMasks.of(sheet);
			for (SubTile.Part part : SubTile.Part.values()) {
				SubTile piece = new SubTile(part);
				piece.shape = SubTile.Shape.HORIZONTAL;
				int ox = piece.getTextureU() * 8, oy = piece.getTextureV() * 8, w = TileTexture.SHEET_WIDTH;
				for (int y = 0; y < 8; y++) {
					for (int x = 0; x < 8; x++) {
						int i = (oy + y) * w + ox + x;
						if ((sheet[i] >>> 24) < SheetMasks.LINE_ALPHA || (mask[i] & SheetMasks.DRAWN) != 0) continue;
						for (int dy = -1; dy <= 1; dy++) {
							for (int dx = -1; dx <= 1; dx++) {
								int nx = x + dx, ny = y + dy;
								if (nx < 0 || ny < 0 || nx > 7 || ny > 7) continue;
								assertEquals(0, mask[(oy + ny) * w + ox + nx] & SheetMasks.DRAWN,
									beach + " " + part + ": bold pixel " + x + "," + y + " touches the sea but isn't part of it");
							}
						}
					}
				}
			}
		}
	}

	@Test
	void innerCornersOfShoreArtAreLand() {
		// Rocks and trees filling an inner corner aren't ripples: the diagonal water tile draws that bit of shore.
		for (String shore : new String[]{"biome/wetland/stony_shore/stone_spikes_shore_water", "biome/wetland/swamp/mangrove/mangrove_shore_water_1", "biome/wetland/swamp/mangrove/mangrove_shore_water_2"}) {
			byte[] mask = SheetMasks.of(TestSheets.sheet(shore));
			for (SubTile.Part part : SubTile.Part.values()) {
				assertEquals(0, count(mask, part, SubTile.Shape.CONCAVE, (byte) (SheetMasks.DRAWN | SheetMasks.ALL_WATER)), shore + " inner corner " + part);
			}
		}
	}

	@Test
	void mangrovesDrawTheSeaPastTheirOutline() {
		for (String shore : new String[]{"biome/wetland/swamp/mangrove/mangrove_shore_water_1", "biome/wetland/swamp/mangrove/mangrove_shore_water_2"}) {
			byte[] mask = SheetMasks.of(TestSheets.sheet(shore));
			for (SubTile.Part part : SubTile.Part.values()) {
				assertTrue(count(mask, part, SubTile.Shape.HORIZONTAL, SheetMasks.DRAWN) > 0, shore + " edge " + part);
				assertTrue(count(mask, part, SubTile.Shape.VERTICAL, SheetMasks.DRAWN) > 0, shore + " side " + part);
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

	private static final SubTile.Shape[] EDGES = {SubTile.Shape.CONVEX, SubTile.Shape.HORIZONTAL, SubTile.Shape.VERTICAL, SubTile.Shape.SINGLE_OBJECT};

	/** Every edge piece of a sheet has one of the flags somewhere, so its outline was found. */
	private static void assertOutlines(String sheet, int flags) {
		byte[] mask = SheetMasks.of(TestSheets.sheet(sheet));
		for (SubTile.Shape shape : EDGES) {
			for (SubTile.Part part : SubTile.Part.values()) assertTrue(count(mask, part, shape, (byte) flags) > 0, sheet + " " + shape + " " + part);
		}
	}

	@Test
	void everyEdgeOfEveryCoastHasAnOutline() {
		// A piece without one is colored as land (or lava) out to the edge of its tile: a square coast.
		for (String shore : new String[]{"biome/wetland/beach/sand_shore_water_1", "biome/wetland/beach/sand_shore_water_2", "biome/wetland/beach/sand_shore_water_3",
			"biome/wetland/beach/snowy/snow_shore_water_1", "biome/wetland/beach/snowy/snow_shore_water_2", "biome/wetland/beach/snowy/snow_shore_water_3",
			"biome/wetland/stony_shore/stone_spikes_shore_water",
			"biome/wetland/swamp/mangrove/mangrove_shore_water_1", "biome/wetland/swamp/mangrove/mangrove_shore_water_2"}) {
			assertOutlines(shore, SheetMasks.DRAWN | SheetMasks.ALL_WATER);
		}
		for (String water : new String[]{"feature/water/water_1", "feature/water/water_2"}) assertOutlines(water, SheetMasks.BLANK);
		for (String lava : new String[]{"feature/lava/crater_lava_1", "feature/lava/crater_lava_2"}) assertOutlines(lava, SheetMasks.PAST_RIM);
	}

	@Test
	void rocksAlongAStonyShoreAreLand() {
		// Their outlines join up with the shore line, but followed all the way round they'd put water behind the rocks.
		byte[] mask = SheetMasks.of(TestSheets.sheet("biome/wetland/stony_shore/stone_spikes_shore_water"));
		for (SubTile.Part part : SubTile.Part.values()) {
			SubTile piece = new SubTile(part);
			piece.shape = SubTile.Shape.VERTICAL;
			boolean left = part == SubTile.Part.TOP_LEFT || part == SubTile.Part.BOTTOM_LEFT;
			for (int y = 0; y < 8; y++) {
				for (int x = left ? 4 : 0; x < (left ? 8 : 4); x++) {
					int i = (piece.getTextureV() * 8 + y) * TileTexture.SHEET_WIDTH + piece.getTextureU() * 8 + x;
					assertEquals(0, mask[i] & SheetMasks.DRAWN, part + ": sea on the land side at " + x + "," + y);
				}
			}
		}
	}
}
