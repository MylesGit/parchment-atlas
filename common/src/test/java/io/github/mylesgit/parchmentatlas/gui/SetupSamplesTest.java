package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Nothing in the setup guide's pictures covers anything else, and each size and corner of the minimap looks different. */
class SetupSamplesTest {
	private record Box(String name, int x0, int y0, int x1, int y1) {
		boolean covers(Box b) {
			return x0 < b.x1 && b.x0 < x1 && y0 < b.y1 && b.y0 < y1;
		}
	}

	/** What The Page's picture draws, with the backings the names have in the game's font, the wider of the two. */
	private static List<Box> page(int w, int h, boolean narrow) {
		SetupSamples.Page p = SetupSamples.page(w, h, narrow);
		return List.of(
			new Box("coordinates", p.tick() - 11, 0, p.tick() + 10, 16),
			new Box("arrow", p.arrowX() - 5, p.arrowY() - 5, p.arrowX() + 5, p.arrowY() + 5),
			new Box("home", p.homeX() - 6, p.homeY() - 6, p.homeX() + 6, p.homeY() + 6),
			new Box("home's name", p.homeX() - 14, p.homeY() + 8, p.homeX() + 13, p.homeY() + 18),
			new Box("scale bar", p.bar() - 3, h - 23, p.bar() + 51, h - 5));
	}

	@Test
	void nothingOnThePageCoversAnythingElse() {
		// Inside the frame: the smallest window, 1280x720 at GUI Scale 3, and 1920x1080 at 4 and 3.
		for (int[] size : new int[][] {{97, 40}, {148, 40}, {173, 56}, {226, 111}}) {
			List<Box> boxes = page(size[0], size[1], size[0] < 100);
			for (Box a : boxes) {
				assertTrue(a.x0 >= 0 && a.y0 >= 0 && a.x1 <= size[0] && a.y1 <= size[1], a + " in " + size[0]);
				for (Box b : boxes) assertFalse(a != b && a.covers(b), a + " over " + b + " in " + size[0] + "x" + size[1]);
			}
		}
	}

	@Test
	void theMarkersAndTheirNamesStayInASmallPictureZoomedIn() {
		// The markers are 25 blocks to each side of the middle, from 7 above it to 1 below; names are 13 pixels to each side.
		for (int[] size : new int[][] {{97, 34}, {148, 30}, {148, 36}, {161, 42}, {173, 56}}) {
			int spread = SetupSamples.markerSpread(size[0], size[1], 2);
			assertTrue(25 * spread + 13 <= size[0] / 2, "names in " + size[0]);
			assertTrue(size[1] / 2 - 7 * spread - 6 >= 0, "skull in " + size[1]);
		}
		assertEquals(2, SetupSamples.markerSpread(173, 56, 2));
	}

	@Test
	void theMarkersSpreadOutInABigPicture() {
		assertEquals(3, SetupSamples.markerSpread(336, 112, 2));
		assertEquals(2, SetupSamples.markerSpread(336, 112, 1));
	}

	/** The minimap's pictures, from the smallest window's to a big monitor's. */
	private static final int[][] PICTURES = {{27, 27}, {44, 32}, {51, 35}, {53, 38}, {70, 51}, {80, 60}, {87, 64}, {101, 75}, {107, 79}, {99, 86}, {107, 107}, {114, 114}, {128, 128}};

	@Test
	void theMinimapGrowsWithABigPicture() {
		assertEquals(46, SetupSamples.minimap(107, 79, 2, true, true, true).size());
		assertEquals(46, SetupSamples.minimap(400, 300, 2, true, true, true).size(), "no larger than the painted sample");
	}

	@Test
	void everySizeAndCornerOfTheMinimapLooksDifferent() {
		for (int[] picture : PICTURES) {
			int w = picture[0], h = picture[1], before = 0;
			for (int size = 0; size < 3; size++) {
				Set<SetupSamples.Spot> spots = new HashSet<>();
				for (int corner = 0; corner < 4; corner++) {
					SetupSamples.Spot s = SetupSamples.minimap(w, h, size, corner % 2 == 0, corner < 2, true);
					assertTrue(s.x() > 0 && s.y() > 0 && s.x() + s.size() < w && s.y() + s.size() + SetupSamples.PLATE * SetupSamples.plateGrowth(w, h) < h, s + " in " + w + "x" + h);
					spots.add(s);
				}
				assertEquals(4, spots.size());
				int top = SetupSamples.minimap(w, h, size, true, true, true).y(), bottom = SetupSamples.minimap(w, h, size, true, false, true).y();
				assertTrue(bottom - top >= SetupSamples.MOVE);
				int shown = spots.iterator().next().size();
				assertTrue(shown >= before + 2, "size " + size + " in " + w + "x" + h);
				before = shown;
				assertEquals(shown, SetupSamples.minimap(w, h, size, true, true, false).size(), "without the coordinates");
			}
		}
	}

	@Test
	void theMinimapsBorderStaysInThePicture() {
		for (int[] picture : PICTURES) {
			int margin = SetupSamples.minimap(picture[0], picture[1], 2, true, true, true).x();
			double widest = 0;
			for (AtlasConfig.MinimapBorder b : AtlasConfig.MinimapBorder.values()) widest = Math.max(widest, BorderStyle.of(b, false).width());
			assertTrue(widest / SetupSamples.borderShrink(picture[0], picture[1]) <= margin, picture[0] + "x" + picture[1]);
		}
	}

	@Test
	void theUsualPictureKeepsTheMinimapsUsualSizes() {
		assertEquals(new SetupSamples.Spot(3, 3, 14), SetupSamples.minimap(53, 38, 0, true, true, true));
		assertEquals(new SetupSamples.Spot(27, 7, 23), SetupSamples.minimap(53, 38, 2, false, false, true));
	}
}
