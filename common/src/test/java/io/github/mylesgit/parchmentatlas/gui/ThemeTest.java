package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The page's binder shading, laid over the colored map. */
class ThemeTest {
	@Test
	void plainPaperCastsNoShadeAndTheFoldDoes() {
		int paper = 0xFFE8D0A0, fold = 0xFF746850;
		int[] pixels = {paper, paper, paper, paper, fold, 0};
		assertEquals(0xE8D0A0, Theme.shadePixels(pixels), "plain paper is the most common color");
		assertEquals(0, pixels[0]);
		assertEquals(0, pixels[5], "transparent stays transparent");
		int alpha = pixels[4] >>> 24;
		assertEquals(0, pixels[4] & 0xFFFFFF, "shading is black");
		assertTrue(alpha > 100 && alpha < 160, "about half as dark: " + alpha);
		// Plain paper under the shade comes back to the fold's brightness.
		float keep = 1 - alpha / 255F;
		int brightness = Math.round(0xE8 * keep) + Math.round(0xD0 * keep) + Math.round(0xA0 * keep);
		assertTrue(Math.abs(brightness - (0x74 + 0x68 + 0x50)) < 12, "brightness " + brightness);
	}
}
