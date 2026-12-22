package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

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

	/**
	 * The marker icons folder in common's resources, found from the test's working folder: common itself, a loader
	 * module beside it (the loaders run common's tests), or the project.
	 */
	private static Path markerFolder() {
		Path folder = Path.of("src/main/resources/assets/parchment_atlas/textures/atlas/marker");
		for (Path base : new Path[]{Path.of("."), Path.of("../common"), Path.of("common")}) {
			if (Files.isDirectory(base.resolve(folder))) return base.resolve(folder);
		}
		throw new IllegalStateException("marker icons not found from " + Path.of("").toAbsolutePath());
	}

	/**
	 * Colored marker icons stand out from the paper: on both papers (night ones converted as the game does), at least
	 * 70% of each icon's outer edge reaches 3:1, the WCAG minimum for graphics, either the edge pixel itself or the
	 * one just inside it (several icons have a light rim with a dark ink line inside). Highlights such as a bed's
	 * white sheet may stay light; a whole faint icon may not.
	 */
	@Test
	void coloredIconsStandOutOnBothPapers() throws IOException {
		List<Path> icons;
		try (Stream<Path> files = Files.walk(markerFolder())) {
			icons = files.filter(f -> f.toString().endsWith("_colored.png")).toList();
		}
		assertTrue(!icons.isEmpty(), "no colored icons found");
		for (Path icon : icons) {
			BufferedImage image = ImageIO.read(icon.toFile());
			for (boolean dark : new boolean[]{false, true}) {
				int paper = dark ? 0xFF282320 : 0xFFE7CC99;
				double share = edgeContrastShare(image, paper, dark);
				assertTrue(share >= 0.7, icon.getFileName() + " on " + (dark ? "night" : "day") + " paper: only "
					+ Math.round(share * 100) + "% of its edge reaches 3:1");
			}
		}
	}

	/** The share of an icon's outer edge pixels (or the pixel just inside each) with 3:1 contrast against {@code paper}. */
	private static double edgeContrastShare(BufferedImage image, int paper, boolean dark) {
		int size = Math.min(image.getWidth(), image.getHeight()); // the first frame or mip level only
		int edge = 0, ok = 0;
		int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				if (!solid(image, x, y, size)) continue;
				boolean onEdge = false;
				for (int[] d : steps) onEdge |= !solid(image, x + d[0], y + d[1], size);
				if (!onEdge) continue;
				edge++;
				boolean stands = contrast(shown(image.getRGB(x, y), paper, dark), paper) >= 3;
				for (int[] d : steps) {
					int nx = x + d[0], ny = y + d[1];
					if (!stands && solid(image, nx, ny, size)) stands = contrast(shown(image.getRGB(nx, ny), paper, dark), paper) >= 3;
				}
				if (stands) ok++;
			}
		}
		return edge == 0 ? 1 : (double) ok / edge;
	}

	/** Part of the icon's body: mostly opaque (soft shadows and specks don't count). */
	private static boolean solid(BufferedImage image, int x, int y, int size) {
		return x >= 0 && y >= 0 && x < size && y < size && image.getRGB(x, y) >>> 24 >= 150;
	}

	/** A pixel as it's seen: converted for night paper when {@code dark}, then laid over the paper. */
	private static int shown(int argb, int paper, boolean dark) {
		return over(dark ? Theme.ink(argb) : argb, paper);
	}
}
