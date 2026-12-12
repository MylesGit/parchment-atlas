package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MapLetteringTest {
	private static final int INK = 0xFF3B2412, HALO = 0xFFE7CC99;

	@Test
	void lettersOnlyWhatItHasGlyphsFor() {
		assertTrue(MapLettering.canLetter("Base camp 2"));
		assertTrue(MapLettering.canLetter("Bob's farm (old) #3 - north!"));
		assertFalse(MapLettering.canLetter("Café"), "accented letters fall back to the game's font");
		assertFalse(MapLettering.canLetter("基地"), "and so does any other script");
		assertFalse(MapLettering.canLetter("   "), "nothing to letter");
	}

	@Test
	void widthCountsGlyphsAndTracking() {
		// I (3) and i (1), two pixels apart.
		assertEquals(3 + 2 + 1, MapLettering.width("Ii"));
		// A space is three pixels plus tracking on both sides.
		assertEquals(1 + 2 + 3 + 2 + 1, MapLettering.width("i i"));
		assertEquals(0, MapLettering.width(""));
	}

	@Test
	void longNamesAreShortenedWithAnEllipsis() {
		assertEquals("Home", MapLettering.fit("Home", 90));
		String fitted = MapLettering.fit("The very long name of a faraway place", 90);
		assertTrue(fitted.endsWith("…"));
		assertTrue(MapLettering.width(fitted) <= 90);
		assertTrue(MapLettering.width(fitted + "x") > 0);
	}

	@Test
	void paintsInkInsideAHalo() {
		String text = "Hi";
		int w = MapLettering.width(text) + 2 * MapLettering.HALO, h = MapLettering.LINE_H + 2 * MapLettering.HALO;
		int[] pixels = MapLettering.paint(text, INK, HALO);
		assertEquals(w * h, pixels.length);
		int ink = 0, halo = 0;
		for (int p : pixels) {
			if (p == INK) ink++;
			else if (p == HALO) halo++;
			else assertEquals(0, p, "everything else is transparent");
		}
		assertTrue(ink > 0 && halo > ink, "a halo surrounds the ink");
		// The capital H's top-left pixel sits at (HALO, HALO); the small i is two rows lower.
		assertEquals(INK, pixels[MapLettering.HALO * w + MapLettering.HALO]);
		int iX = MapLettering.HALO + 5 + 2;
		assertEquals(HALO, pixels[MapLettering.HALO * w + iX], "small capitals are shorter");
		assertEquals(INK, pixels[(MapLettering.HALO + 2) * w + iX]);
		// The corners of the image are beyond the halo's reach.
		assertEquals(0, pixels[0]);
	}
}
