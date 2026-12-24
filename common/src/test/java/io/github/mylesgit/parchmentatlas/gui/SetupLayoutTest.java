package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The setup guide's pages fit the open book on small windows and stay readable on big ones. */
class SetupLayoutTest {
	/** The writable part of the book at 1920x1080 with GUI Scale 4, and at the smallest window, 320x240. */
	private static final int[] USUAL = {41, 26, 439, 238, 240}, SMALLEST = {39, 29, 281, 209, 160};
	/** At 3440x1440 with GUI Scale 4. */
	private static final int[] BIG = {45, 28, 815, 330, 430};
	private static final int[][] AREAS = {USUAL, SMALLEST, BIG, {60, 30, 900, 480, 480}};

	@Test
	void theColumnsStayOnTheirPagesAndOffTheFold() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			assertTrue(l.left() > area[0] && l.left() + l.width() < area[4], "left page");
			assertTrue(l.right() > area[4] && l.right() + l.width() < area[2], "right page");
			assertTrue(l.top() > area[1] && l.bottom() < area[3]);
			assertTrue(l.width() <= SetupLayout.MAX_WIDTH);
		}
	}

	@Test
	void picturesAndRowsShareThePageWithoutReachingTheButtons() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			for (int lines = 5; lines <= 12; lines++) {
				SetupLayout.Share share = SetupLayout.share(l.room(), lines, l.width() / 2);
				assertTrue(share.rowsTop() + lines * share.pitch() <= l.room(), lines + " lines in " + l.room());
				assertTrue(share.art() == 0 || share.art() >= SetupLayout.MIN_ART);
			}
		}
	}

	@Test
	void theUsualBookShowsAPictureOverTheRowsOfEachPage() {
		int room = SetupLayout.of(USUAL).room();
		assertTrue(SetupLayout.share(room, 6, 90).art() > 50, "The Page");
		assertTrue(SetupLayout.share(room, 7, 90).art() > 40, "Markers");
	}

	@Test
	void aBigBooksPagesAreFilledAlmostToTheEdgesAndTheButtons() {
		SetupLayout l = SetupLayout.of(BIG);
		assertTrue(l.wide() && !SetupLayout.of(USUAL).wide());
		assertTrue(l.width() >= (BIG[4] - BIG[0]) * 85 / 100, "width " + l.width());
		SetupLayout.Share minimap = SetupLayout.share(l.room() - SetupLayout.NAME_H, 6, l.maxShapeHeight());
		int used = SetupLayout.NAME_H + minimap.rowsTop() + 6 * minimap.pitch();
		assertTrue(l.room() - used <= 32, "left empty under the Minimap page: " + (l.room() - used));
		for (int lines = 6; lines <= 7; lines++) {
			SetupLayout.Share share = SetupLayout.share(l.room(), lines, l.width() / 2);
			assertTrue(share.pitch() >= 17 && share.art() >= 100, lines + " lines: " + share);
			assertTrue(l.room() - share.rowsTop() - lines * share.pitch() <= 16, "left empty: " + share);
		}
	}

	@Test
	void theUsualBooksRowsStayAsCloseAsTheyWere() {
		int room = SetupLayout.of(USUAL).room();
		assertEquals(13, SetupLayout.share(room, 6, 90).pitch());
		assertEquals(13, SetupLayout.share(room, 7, 90).pitch());
		assertEquals(new SetupLayout.Text(0, 12), SetupLayout.text(90, 6, 12));
	}

	@Test
	void plainTextFillsATallPageAndStaysOnIt() {
		for (int lines = 5; lines <= 7; lines++) {
			for (int room = lines * 12; room <= 400; room++) {
				SetupLayout.Text text = SetupLayout.text(room, lines, 12);
				assertTrue(text.gap() + lines * text.pitch() <= room, text + " in " + room);
			}
			SetupLayout.Text big = SetupLayout.text(183, lines, 12);
			assertTrue(183 - big.gap() - lines * big.pitch() <= 42, "left empty under " + lines + " lines: " + big);
		}
	}

	@Test
	void theSmallestBookShowsAPictureOnEveryPageOnceItsRowsTakeOneLine() {
		SetupLayout l = SetupLayout.of(SMALLEST);
		assertTrue(l.narrow() && !SetupLayout.of(USUAL).narrow());
		assertTrue(SetupLayout.share(l.room(), 6, l.width() / 2).art() >= 44, "The Page");
		assertTrue(SetupLayout.share(l.room(), 7, l.width() / 2).art() > 35, "Markers");
		assertEquals(l.shapeWidth(), SetupLayout.share(l.room() - SetupLayout.NAME_H, 7, l.maxShapeHeight()).art(), "Minimap, square");
	}

	@Test
	void theMinimapsPicturesFillTheColumnApartFromEachOther() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			assertEquals(l.left(), l.shapeX(0));
			assertEquals(l.left() + l.width(), l.shapeX(2) + l.shapeWidth());
			for (int i = 0; i < 2; i++) assertTrue(l.shapeX(i + 1) - l.shapeX(i) - l.shapeWidth() >= SetupLayout.SHAPE_GAP);
		}
	}

	@Test
	void squareFitsUnderTheSmallestPicture() {
		assertTrue(SetupLayout.nameRoom(SetupLayout.of(SMALLEST).shapeWidth()) >= 36);
	}

	@Test
	void thePictureGoesWhenTheRowsNeedTheRoom() {
		SetupLayout.Share share = SetupLayout.share(100, 9, 80);
		assertEquals(0, share.art());
		assertEquals(0, share.rowsTop());
	}

	@Test
	void theTwoPairsOfSwatchesFitAboveBiomeBlend() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			int pair = SetupLayout.HEADING_H + l.swatchHeight(14) + SetupLayout.NAME_H + SetupLayout.GAP / 2;
			assertTrue(2 * pair + 12 <= l.room() + 4, "room " + l.room());
		}
	}
}
