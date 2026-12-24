package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig.MinimapBorder;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The minimap's borders, pixel by pixel. */
class BorderPainterTest {
	private static final boolean[] BOTH = {false, true};

	private static BorderPainter painter(MinimapBorder border, boolean night) {
		return new BorderPainter(border, night, BorderPainter.PageEdge.BARE);
	}

	@Test
	void everyBorderMeetsTheMapWithoutAGap() {
		// The three sizes, two in between that the enlarge key can give, and the smallest in the setup guide.
		for (int size : new int[] {50, 64, 96, 128, 131, 192}) {
			for (MinimapBorder border : MinimapBorder.values()) {
				int width = BorderStyle.of(border, false).width(), side = size + 2 * width;
				Minimap.View view = new Minimap.View(20, 30, size, true, 0, 0, 1, 2, 0);
				int[] round = painter(border, false).frame(size, true), square = painter(border, false).frame(size, false);
				assertEquals(side * side, round.length);
				for (int y = 0; y < side; y++) {
					int[] map = view.chord(view.radius(), 30 - width + y), whole = view.chord(view.radius() + width, 30 - width + y);
					for (int x = 0; x < side; x++) {
						int at = 20 - width + x;
						boolean on = whole != null && at >= whole[0] && at < whole[1] && (map == null || at < map[0] || at >= map[1]);
						assertEquals(on, round[y * side + x] != 0, border + ", round " + size + " at " + x + ", " + y);
						boolean inside = x >= width && x < side - width && y >= width && y < side - width;
						int corner = Math.min(x, side - 1 - x) + Math.min(y, side - 1 - y);
						if (corner >= 3) assertEquals(!inside, square[y * side + x] != 0, border + ", square " + size + " at " + x + ", " + y);
					}
				}
			}
		}
	}

	@Test
	void everyPixelIsSolidOrClear() {
		for (MinimapBorder border : MinimapBorder.values()) {
			for (boolean night : BOTH) {
				BorderPainter painter = painter(border, night);
				for (int[] image : new int[][] {painter.frame(96, true), painter.frame(96, false), painter.badge(true), painter.badge(false), painter.plate(90)}) {
					for (int p : image) assertTrue(p == 0 || p >>> 24 == 0xFF, border + ": " + Integer.toHexString(p));
				}
			}
		}
	}

	@Test
	void noTwoBordersLookAlikeEvenInTheSetupGuide() {
		for (boolean round : BOTH) {
			Set<Integer> full = new HashSet<>(), small = new HashSet<>();
			for (MinimapBorder border : MinimapBorder.values()) {
				full.add(Arrays.hashCode(painter(border, false).frame(64, round)));
				small.add(Arrays.hashCode(painter(border, false).small(14, round, 2, 4)));
			}
			assertEquals(MinimapBorder.values().length, full.size());
			assertEquals(MinimapBorder.values().length, small.size());
		}
	}

	@Test
	void theLetteringStandsOutOnBothPapers() {
		for (MinimapBorder border : MinimapBorder.values()) {
			for (boolean night : BOTH) {
				BorderStyle style = BorderStyle.of(border, night);
				String which = border + (night ? " at night" : " by day");
				assertTrue(ThemeTest.contrast(style.text(), style.plate()) >= 4.5, which + ": coordinates");
				int[] badge = painter(border, night).badge(true);
				for (int y = 0; y < 7; y++) {
					for (int x = -3; x < 2; x++) {
						int under = badge[(BorderPainter.BADGE_Y + style.northLetter() + y) * BorderPainter.BADGE_W + BorderPainter.BADGE_X + x];
						assertTrue(ThemeTest.contrast(style.north(), under) >= 4.5, which + ": N at " + x + ", " + y);
					}
				}
			}
		}
	}

	@Test
	void theLetteringStandsOutOnASeeThroughPlate() {
		for (MinimapBorder border : MinimapBorder.values()) {
			for (boolean night : BOTH) {
				BorderStyle style = BorderStyle.of(border, night);
				for (int behind : new int[] {0xFF000000, 0xFFFFFFFF}) {
					int plate = over(style.plate(), behind, BorderStyle.SOLID);
					assertTrue(ThemeTest.contrast(style.text(), plate) >= 3, border + " over " + Integer.toHexString(behind));
				}
			}
		}
		assertTrue(ThemeTest.contrast(BorderStyle.GOLD, BorderStyle.GOLD_SHADOW) >= 4.5, "what fainter ones use instead");
	}

	/** {@code color} at this alpha over what's behind it. */
	private static int over(int color, int behind, int alpha) {
		int mixed = 0xFF;
		for (int shift = 16; shift >= 0; shift -= 8) mixed = mixed << 8 | ((color >> shift & 0xFF) * alpha + (behind >> shift & 0xFF) * (255 - alpha)) / 255;
		return mixed;
	}

	@Test
	void theNorthBadgeStaysOnTheScreen() {
		// The minimap keeps 4 pixels clear of the screen's edge, and the badge sticks out over the border.
		for (MinimapBorder border : MinimapBorder.values()) {
			BorderStyle style = BorderStyle.of(border, false);
			int[] badge = painter(border, false).badge(true);
			int first = 0;
			while (badge[first] == 0) first++;
			assertTrue(style.northOut() + BorderPainter.BADGE_Y - first / BorderPainter.BADGE_W <= style.width() + 4, border.toString());
		}
	}

	@Test
	void theSmallBorderLeavesTheMapClear() {
		for (int guiScale = 1; guiScale <= 6; guiScale++) {
			for (int shrink : new int[] {4, 5}) {
				for (MinimapBorder border : MinimapBorder.values()) {
					int size = 14, out = BorderPainter.smallWidth(BorderStyle.of(border, false).width(), guiScale, shrink), side = size * guiScale + 2 * out;
					int[] pixels = painter(border, false).small(size, false, guiScale, shrink);
					assertEquals(side * side, pixels.length);
					for (int y = 0; y < side; y++) {
						for (int x = 0; x < side; x++) {
							boolean map = x >= out && x < side - out && y >= out && y < side - out;
							if (map) assertEquals(0, pixels[y * side + x], border + " at GUI scale " + guiScale);
						}
					}
					assertTrue(pixels[(out - 1) * side + side / 2] >>> 24 == 0xFF, "the border touches the map");
				}
			}
		}
	}

	@Test
	void theSmallRoundBorderMeetsTheMapWithoutAGap() {
		for (int guiScale = 1; guiScale <= 6; guiScale++) {
			for (int size : new int[] {10, 14, 18}) {
				Minimap.View map = new Minimap.View(0, 0, size, true, 0, 0, 1, guiScale, 0);
				for (MinimapBorder border : MinimapBorder.values()) {
					int out = BorderPainter.smallWidth(BorderStyle.of(border, false).width(), guiScale, 4), side = size * guiScale + 2 * out;
					int[] pixels = painter(border, false).small(size, true, guiScale, 4);
					for (int y = out; y < side - out; y++) {
						int[] row = map.chord(map.radius(), (y - out) / guiScale);
						for (int x = out; x < side - out; x++) {
							int across = (x - out) / guiScale;
							if (row != null && across >= row[0] && across < row[1]) continue;
							if (Math.hypot(x + 0.5 - side / 2.0, y + 0.5 - side / 2.0) > size * guiScale / 2.0) continue;
							assertEquals(0xFF, pixels[y * side + x] >>> 24, border + " of " + size + " at GUI scale " + guiScale + ", " + x + ", " + y);
						}
					}
				}
			}
		}
	}

	@Test
	void thePageEdgeIsReadFromPicturesOfAnySharpness() {
		BufferedImage sharp = new BufferedImage(6, 2 * BorderPainter.PAGE_BANDS, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < sharp.getHeight(); y++) for (int x = 0; x < 6; x++) sharp.setRGB(x, y, 0xFF000000 | y / 2 << 8 | x / 2);
		BorderPainter.PageEdge edge = BorderPainter.PageEdge.of(sharp);
		assertEquals(3, edge.length());
		assertEquals(0xFF000902, edge.pixels()[9 * 3 + 2]);
		assertEquals(BorderPainter.PageEdge.BARE, BorderPainter.PageEdge.of(new BufferedImage(8, 3, BufferedImage.TYPE_INT_ARGB)), "too few rows");
	}
}
