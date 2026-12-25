package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The minimap shows, at every screen pixel, the map pixel that belongs there. */
class MinimapCanvasTest {
	private static final int REGION = RegionPainter.REGION_PX, PAPER = 0xFFE7CC99, SIZE = 80, GS = 2;

	/** Regions of solid and clear pixels; about one in five isn't painted yet. */
	private static int[] region(int x, int z) {
		Random random = new Random(x * 31L + z);
		if (random.nextInt(5) == 0) return null;
		return random.ints(REGION * REGION).map(c -> (c & 7) == 0 ? 0 : c | 0xFF000000).toArray();
	}

	private static int[][] painted(MinimapCanvas.Sheet sheet) {
		MapView.Regions touched = sheet.regions();
		int[][] regions = new int[(int) touched.count()][];
		int i = 0;
		for (int z = touched.minZ(); z <= touched.maxZ(); z++) {
			for (int x = touched.minX(); x <= touched.maxX(); x++) regions[i++] = region(x, z);
		}
		return regions;
	}

	private static Minimap.View view(double x, double z, boolean round, double turn) {
		return new Minimap.View(7, 9, SIZE, round, x, z, 1, GS, turn);
	}

	/** Checks every pixel of a view, drawn from a sheet, against the regions themselves. */
	private static void check(Minimap.View view, MinimapCanvas.Sheet sheet, int[] art) {
		MinimapCanvas.Place place = view.place(1);
		MinimapCanvas.Look look = MinimapCanvas.Look.of(view, place, sheet);
		MapView.Regions touched = sheet.regions();
		int[][] regions = painted(sheet);
		int size = SIZE * GS;
		double cos = Math.cos(view.turn()), sin = Math.sin(view.turn());
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double dx = x + 0.5 - size / 2.0, dy = y + 0.5 - size / 2.0;
				// A round map is cut to its circle, so its corners are never looked at.
				if (view.round() && Math.hypot(dx, dy) > size / 2.0 + GS) continue;
				double mapX = (size / 2.0 + dx * cos + dy * sin - place.originX()) / place.scale();
				double mapY = (size / 2.0 - dx * sin + dy * cos - place.originY()) / place.scale();
				// Right on the line between two map pixels either will do.
				if (Math.abs(mapX - Math.rint(mapX)) < 1e-3 || Math.abs(mapY - Math.rint(mapY)) < 1e-3) continue;
				int texelX = (int) Math.floor(mapX), texelY = (int) Math.floor(mapY);
				int[] region = regions[(Math.floorDiv(texelY, REGION) - touched.minZ()) * touched.columns() + Math.floorDiv(texelX, REGION) - touched.minX()];
				int color = region == null ? 0 : region[Math.floorMod(texelY, REGION) * REGION + Math.floorMod(texelX, REGION)];
				int column = (int) (look.across(x + 0.5, y + 0.5) * sheet.side()), row = (int) (look.down(x + 0.5, y + 0.5) * sheet.side());
				assertEquals(Pixels.swap(color == 0 ? PAPER : color), art[row * sheet.side() + column], x + ", " + y + " of " + view);
			}
		}
	}

	@Test
	void everyPixelComesFromTheMapUnderIt() {
		for (double[] at : new double[][] {{0, 0}, {250.3, -260.7}, {-29_999_900.4, 29_999_871.6}}) {
			for (boolean round : new boolean[] {true, false}) {
				for (double turn : new double[] {0, 0.8, -2.5, Math.PI}) {
					Minimap.View view = view(at[0], at[1], round, turn);
					MinimapCanvas.Sheet sheet = MinimapCanvas.Sheet.of(view, view.place(1));
					check(view, sheet, sheet.paint(painted(sheet), PAPER));
				}
			}
		}
	}

	@Test
	void aSheetServesTheMapWhileYouWalkALittle() {
		Minimap.View start = view(100, 100, false, 0.8);
		MinimapCanvas.Sheet sheet = MinimapCanvas.Sheet.of(start, start.place(1));
		int[] art = sheet.paint(painted(sheet), PAPER);
		int served = 0;
		for (double walked = 0; walked < 20; walked += 0.7) {
			for (int way = -1; way <= 1; way += 2) {
				Minimap.View view = view(100 + way * walked, 100 - way * walked, false, 0.8);
				if (!sheet.holds(MinimapCanvas.Sheet.of(view, view.place(1)))) continue;
				check(view, sheet, art);
				served++;
			}
		}
		assertTrue(served >= 2 * MinimapCanvas.MARGIN, "served " + served);
	}

	@Test
	void aSheetIsPutAsideAfterItsMarginOrForAnotherSize() {
		MinimapCanvas.Sheet sheet = new MinimapCanvas.Sheet(0, 0, 100);
		int margin = MinimapCanvas.MARGIN;
		assertTrue(sheet.holds(new MinimapCanvas.Sheet(margin, -margin, 100)));
		assertFalse(sheet.holds(new MinimapCanvas.Sheet(margin + 1, 0, 100)));
		assertFalse(sheet.holds(new MinimapCanvas.Sheet(0, -margin - 1, 100)));
		assertFalse(sheet.holds(new MinimapCanvas.Sheet(0, 0, 101)));
	}
}
