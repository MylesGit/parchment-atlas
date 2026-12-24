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
	/** At 2560x1440 with GUI Scale 3, and at 3840x2160 with 5 and 4. */
	private static final int[] TALL = {53, 35, 801, 443, 427}, LESS_TALL = {50, 34, 718, 396, 384}, TALLEST = {55, 37, 905, 502, 480};
	private static final int[][] TALL_AREAS = {TALL, LESS_TALL, TALLEST};
	private static final int[][] AREAS = {USUAL, SMALLEST, BIG, TALL, LESS_TALL, TALLEST, {60, 30, 900, 480, 480}, {60, 30, 1860, 1040, 960}};

	@Test
	void theColumnsStayOnTheirPagesAndOffTheFold() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			assertTrue(l.left() > area[0] && l.left() + l.width() < area[4], "left page");
			assertTrue(l.right() > area[4] && l.right() + l.width() < area[2], "right page");
			assertTrue(l.top() > area[1] && l.bottom() < area[3]);
			assertTrue(l.width() <= (area[3] <= BIG[3] ? 340 : 404), "width " + l.width());
		}
	}

	@Test
	void picturesAndRowsShareThePageWithoutReachingTheButtons() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			for (int lines = 5; lines <= 12; lines++) {
				SetupLayout.Share share = l.share(l.room(), lines, l.width() / 2);
				assertTrue(share.rowsTop() + lines * share.pitch() <= l.room(), lines + " lines in " + l.room());
				assertTrue(share.art() == 0 || share.art() >= SetupLayout.MIN_ART);
			}
		}
	}

	@Test
	void theUsualBookShowsAPictureOverTheRowsOfEachPage() {
		SetupLayout l = SetupLayout.of(USUAL);
		int room = l.room();
		assertTrue(l.share(room, 6, 90).art() > 50, "The Page");
		assertTrue(l.share(room, 7, 90).art() > 40, "Markers");
	}

	@Test
	void aBigBooksPagesAreFilledAlmostToTheEdgesAndTheButtons() {
		SetupLayout l = SetupLayout.of(BIG);
		assertTrue(l.wide() && !SetupLayout.of(USUAL).wide());
		assertTrue(l.width() >= (BIG[4] - BIG[0]) * 85 / 100, "width " + l.width());
		SetupLayout.Share minimap = l.share(l.room() - SetupLayout.NAME_H, 6, l.maxShapeHeight());
		int used = SetupLayout.NAME_H + minimap.rowsTop() + 6 * minimap.pitch();
		assertTrue(l.room() - used <= 32, "left empty under the Minimap page: " + (l.room() - used));
		for (int lines = 6; lines <= 7; lines++) {
			SetupLayout.Share share = l.share(l.room(), lines, l.width() / 2);
			assertTrue(share.pitch() >= 17 && share.art() >= 100, lines + " lines: " + share);
			assertTrue(l.room() - share.rowsTop() - lines * share.pitch() <= 16, "left empty: " + share);
		}
	}

	@Test
	void aTallBooksPicturesAndRowsLeaveLittleEmpty() {
		for (int[] area : TALL_AREAS) {
			SetupLayout l = SetupLayout.of(area);
			SetupLayout.Share markers = l.share(l.room(), 7, l.width() / 2), minimap = l.minimapShare(6, markers);
			String shown = l.room() + ": " + markers + ", " + minimap;
			assertTrue(l.tall(), shown);
			assertTrue(markers.pitch() >= 23 && markers.pitch() <= 33, shown);
			assertTrue(markers.end(7) <= l.room() && l.room() - markers.end(7) <= 12, shown);
			// One row fewer than the page beside it, on the same lines.
			assertEquals(markers.pitch(), minimap.pitch(), shown);
			assertEquals(markers.rowsTop(), SetupLayout.NAME_H + minimap.rowsTop(), shown);
			assertEquals(markers.end(6), SetupLayout.NAME_H + minimap.end(6), shown);
			assertTrue(minimap.gap() <= 2 * minimap.pitch(), "a hole between the pictures and the rows: " + shown);
			assertTrue(minimap.art() <= l.shapeWidth() && minimap.art() >= l.shapeWidth() * 85 / 100, shown);
		}
	}

	@Test
	void theMinimapsRowsKeepTheirOwnPlaceWhereThePageIsntTall() {
		for (int[] area : new int[][] {USUAL, SMALLEST, BIG}) {
			SetupLayout l = SetupLayout.of(area);
			SetupLayout.Share own = l.share(l.room() - SetupLayout.NAME_H, 6, l.maxShapeHeight());
			assertEquals(own, l.minimapShare(6, l.share(l.room(), 7, l.width() / 2)));
			assertEquals(27, l.contentTop() - l.top());
		}
	}

	@Test
	void theMinimapsRowsNeverReachTheButtons() {
		for (int[] area : AREAS) {
			SetupLayout l = SetupLayout.of(area);
			for (int lines = 6; lines <= 12; lines++) {
				for (int beside = 5; beside <= 14; beside++) {
					SetupLayout.Share share = l.minimapShare(lines, l.share(l.room(), beside, l.width() / 2));
					assertTrue(SetupLayout.NAME_H + share.end(lines) <= l.room(), share + " in " + l.room());
				}
			}
		}
	}

	@Test
	void aTallBooksPlainTextStandsHalfwayDownWhatItLeaves() {
		for (int[] area : TALL_AREAS) {
			SetupLayout l = SetupLayout.of(area);
			int room = l.footerTop() - l.top() - 95; // under the bookmarks' names, which stay the same size
			SetupLayout.Text text = l.text(room, 6, 12);
			assertTrue(text.pitch() >= 26 && text.pitch() <= 34, text.toString());
			int under = room - text.gap() - 6 * text.pitch();
			assertTrue(Math.abs(text.gap() - under) <= 1 && under <= room / 4, text + ", under it " + under);
		}
	}

	@Test
	void theUsualBooksRowsStayAsCloseAsTheyWere() {
		SetupLayout l = SetupLayout.of(USUAL);
		int room = l.room();
		assertEquals(13, l.share(room, 6, 90).pitch());
		assertEquals(13, l.share(room, 7, 90).pitch());
		assertEquals(new SetupLayout.Text(0, 12), l.text(90, 6, 12));
	}

	@Test
	void plainTextFillsATallPageAndStaysOnIt() {
		SetupLayout l = SetupLayout.of(BIG);
		for (int lines = 5; lines <= 7; lines++) {
			for (int[] area : AREAS) {
				for (int room = lines * 12; room <= 400; room++) {
					SetupLayout.Text text = SetupLayout.of(area).text(room, lines, 12);
					assertTrue(text.gap() + lines * text.pitch() <= room, text + " in " + room);
				}
			}
			SetupLayout.Text big = l.text(183, lines, 12);
			assertTrue(183 - big.gap() - lines * big.pitch() <= 42, "left empty under " + lines + " lines: " + big);
		}
	}

	@Test
	void theSmallestBookShowsAPictureOnEveryPageOnceItsRowsTakeOneLine() {
		SetupLayout l = SetupLayout.of(SMALLEST);
		assertTrue(l.narrow() && !SetupLayout.of(USUAL).narrow());
		assertTrue(l.share(l.room(), 6, l.width() / 2).art() >= 44, "The Page");
		assertTrue(l.share(l.room(), 7, l.width() / 2).art() > 35, "Markers");
		assertEquals(l.shapeWidth(), l.share(l.room() - SetupLayout.NAME_H, 7, l.maxShapeHeight()).art(), "Minimap, square");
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
		SetupLayout.Share share = SetupLayout.of(USUAL).share(100, 9, 80);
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
