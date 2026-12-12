package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The page's binder shading, laid over the colored map, and the contrast of the theme's ink. */
class ThemeTest {
	private static double luminance(int rgb) {
		double sum = 0;
		double[] weights = {0.2126, 0.7152, 0.0722};
		for (int i = 0; i < 3; i++) {
			double v = (rgb >> (16 - 8 * i) & 0xFF) / 255.0;
			v = v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
			sum += weights[i] * v;
		}
		return sum;
	}

	/** WCAG contrast ratio of two colors (alpha ignored). */
	static double contrast(int a, int b) {
		double la = luminance(a), lb = luminance(b);
		return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
	}

	/** {@code top} (with its alpha) laid over the opaque {@code base}. */
	private static int over(int top, int base) {
		float a = (top >>> 24) / 255F;
		int out = 0xFF000000;
		for (int shift = 16; shift >= 0; shift -= 8) {
			out |= Math.round((top >> shift & 0xFF) * a + (base >> shift & 0xFF) * (1 - a)) << shift;
		}
		return out;
	}

	@Test
	void textAndOutlinesStandOutOnBothPapers() {
		boolean was = AtlasConfig.get().darkMode;
		try {
			for (boolean dark : new boolean[]{false, true}) {
				AtlasConfig.get().darkMode = dark;
				String theme = dark ? "night" : "day";
				int paper = over(Theme.panel(), dark ? 0xFF282320 : 0xFFE7CC99);
				// Text: 4.5:1, the WCAG AA and Xbox Accessibility Guidelines minimum.
				assertTrue(contrast(Theme.ink(), paper) >= 4.5, theme + " ink");
				assertTrue(contrast(Theme.inkSoft(), paper) >= 4.5, theme + " soft ink");
				assertTrue(contrast(Theme.inkSoft(), over(Theme.hover(), paper)) >= 4.5, theme + " soft ink on a hovered row");
				assertTrue(contrast(Theme.ink(), over(Theme.selected(), paper)) >= 4.5, theme + " ink on a selected row");
				assertTrue(contrast(Theme.ink(), Theme.tooltipPaper()) >= 4.5, theme + " ink on a tooltip");
				assertTrue(contrast(Theme.inkSoft(), Theme.tooltipPaper()) >= 4.5, theme + " soft ink on a tooltip");
				assertTrue(contrast(InkButton.dangerInk(), paper) >= 4.5, theme + " red ink");
				// Outlines of buttons and panels: 3:1, the minimum for parts of the interface.
				assertTrue(contrast(Theme.panelBorder(), paper) >= 3, theme + " outlines");
			}
		} finally {
			AtlasConfig.get().darkMode = was;
		}
	}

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
