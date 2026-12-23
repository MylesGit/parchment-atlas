package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The two colors the colored map draws a biome in, worked out from the biome's one color (its wash): the paper of its
 * bare ground and the ink of the drawing on it, by day and by night, always far enough apart to read.
 */
final class PaperInk {
	private PaperInk() {
	}

	/** Lava at night keeps glowing instead of dimming like the ground: a hot orange paper with a dark crust for ink. */
	private static final int LAVA_NIGHT_PAPER = 0xC2531A, LAVA_NIGHT_INK = 0x2E1206;

	/**
	 * A tile's paper color: what bare ground of that color is drawn as. At night lava keeps glowing, and vivid-night
	 * biomes ({@link BiomeStyle#vividNight}) keep their colors.
	 */
	static int paper(int wash, Surface surface, boolean vividNight, boolean dark) {
		if (!dark) return paper(wash, false);
		if (surface == Surface.LAVA) return LAVA_NIGHT_PAPER;
		return vividNight ? vividNightPaper(wash) : paper(wash, true);
	}

	/** A tile's ink color, on its {@code paper}: see {@link #ink(int, int, boolean)}. Lava at night gets a dark crust. */
	static int ink(int wash, int paper, Surface surface, boolean dark) {
		return dark && surface == Surface.LAVA ? LAVA_NIGHT_INK : ink(wash, paper, dark);
	}

	/** The paper color for a biome color: what bare ground in that biome is drawn as. */
	static int paper(int wash, boolean dark) {
		wash &= 0xFFFFFF;
		// Night: scaled in RGB (not HSL) so near-white snow dims to gray instead of picking up a hue.
		return dark ? scale(saturate(wash, PAPER_SATURATION), Math.min(0.5F, 0.3F / Math.max(0.01F, lightness(wash)))) : paperFor(wash);
	}

	/** How bright vivid-night paper is: the biome colors at this share of their day brightness. */
	private static final float VIVID_NIGHT = 0.55F;

	/**
	 * The Night theme's paper for {@link BiomeStyle#vividNight} biomes (the Nether's): their own colors dimmed, at
	 * full saturation. The usual night paper turns the wastes and crimson forests a near-black maroon, lost against
	 * the dark page.
	 */
	static int vividNightPaper(int wash) {
		return scale(wash & 0xFFFFFF, VIVID_NIGHT);
	}

	/** The ink color for a biome color: a deep shade of it by day, a pale one at night. */
	static int ink(int wash, int paper, boolean dark) {
		wash &= 0xFFFFFF;
		if (dark) return mix(saturate(wash, PAPER_SATURATION), 0xF2EAD8, 0.6F);
		// The ink is a deep shade of the ground's own color (dark green lines in a forest, navy at sea), so the
		// whole tile carries the color instead of brown lines on top of it.
		return dayInk(wash, paper);
	}

	/**
	 * The light theme's ink: a soft deep shade on light ground (sand, snow), going nearly black on darker ground
	 * (forest, ocean), so the drawing reads everywhere without the paper having to wash out.
	 */
	private static int dayInk(int wash, int paper) {
		// Measured by luminance, not HSL lightness: blues look lighter in HSL than they read.
		float t = Math.max(0, Math.min(1, (luminance(paper) - 0.3F) / 0.2F)); // 0 on dark ground, 1 on light
		return withLightness(wash, Math.min(0.08F + 0.12F * t, lightness(paper) * 0.3F), 0.6F);
	}

	/** Below 1 = a little calmer than the raw game color. */
	private static final float PAPER_SATURATION = 0.88F;
	private static final Map<Integer, Integer> PAPER_CACHE = new ConcurrentHashMap<>();

	/** How much brighter the paper is than the ink drawn on it, at least (WCAG's ratio for small text). */
	static final double MIN_INK_CONTRAST = 4.5;

	/**
	 * The light theme's paper for a wash: the color softened slightly, and lifted toward a lighter shade of itself
	 * for darker ground (forest, ocean, jungle) until the ink drawn on it stands out at least
	 * {@link #MIN_INK_CONTRAST}:1, so the tile art always reads.
	 */
	static int paperFor(int wash) {
		Integer known = PAPER_CACHE.get(wash & 0xFFFFFF);
		if (known != null) return known;
		return PAPER_CACHE.computeIfAbsent(wash & 0xFFFFFF, w -> {
			// The game's color, softened slightly the way a map print would be. Dark ground (swamp, dark forest,
			// deep ocean) is lifted toward a lighter shade of its own color until the ink reads on it, so a swamp
			// stays dark olive green instead of going gray.
			int base = saturate(w, PAPER_SATURATION);
			int lighter = withLightness(base, 0.62F, 0.85F);
			// Lighter ground aims a little higher, so lifting keeps the order: a dark forest stays darker than a
			// forest, a deep ocean darker than an ocean.
			double target = MIN_INK_CONTRAST + 1.5 * luminance(base);
			if (contrast(base, dayInk(w, base)) >= target) return base;
			// The smallest lift that reaches the target (a binary search, so each biome lands right on its own
			// target and the order between biomes holds).
			float low = 0, high = 1;
			for (int i = 0; i < 14; i++) {
				float mid = (low + high) / 2;
				int p = mix(base, lighter, mid);
				if (contrast(p, dayInk(w, p)) >= target) high = mid;
				else low = mid;
			}
			return mix(base, lighter, high);
		});
	}

	/** WCAG contrast ratio between two colors (1 to 21). */
	static double contrast(int a, int b) {
		double la = luminance(a), lb = luminance(b);
		return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
	}

	// HSL helpers -------------------------------------------------------------------------------------------------

	static float lightness(int rgb) {
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		return (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 510F;
	}

	/** The same hue at another lightness, with its saturation scaled by {@code saturation}. */
	static int withLightness(int rgb, float lightness, float saturation) {
		float[] hsl = hsl(rgb);
		return fromHsl(hsl[0], Math.min(1, hsl[1] * saturation), Math.max(0, Math.min(1, lightness)));
	}

	private static int saturate(int rgb, float factor) {
		float[] hsl = hsl(rgb);
		return fromHsl(hsl[0], Math.min(1, hsl[1] * factor), hsl[2]);
	}

	private static float[] hsl(int rgb) {
		float r = ((rgb >> 16) & 0xFF) / 255F, g = ((rgb >> 8) & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), l = (max + min) / 2, d = max - min;
		if (d == 0) return new float[]{0, 0, l};
		float sat = d / (1 - Math.abs(2 * l - 1));
		float h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
		return new float[]{(h * 60 + 360) % 360, sat, l};
	}

	private static int fromHsl(float h, float s, float l) {
		float c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = l - c / 2;
		float r, g, b;
		if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; } else if (h < 180) { r = 0; g = c; b = x; }
		else if (h < 240) { r = 0; g = x; b = c; } else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
		return Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
	}

	/** Relative luminance (WCAG), 0-1. */
	static float luminance(int rgb) {
		return 0.2126F * LINEAR[(rgb >> 16) & 0xFF] + 0.7152F * LINEAR[(rgb >> 8) & 0xFF] + 0.0722F * LINEAR[rgb & 0xFF];
	}

	/** {@link #linear} of every channel value: finding a paper color asks for it hundreds of times. */
	private static final float[] LINEAR = new float[256];

	static {
		for (int c = 0; c < LINEAR.length; c++) LINEAR[c] = linear(c);
	}

	private static float linear(int c) {
		float s = c / 255F;
		return s <= 0.04045F ? s / 12.92F : (float) Math.pow((s + 0.055F) / 1.055F, 2.4F);
	}

	private static int scale(int rgb, float f) {
		return Math.round(((rgb >> 16) & 0xFF) * f) << 16 | Math.round(((rgb >> 8) & 0xFF) * f) << 8 | Math.round((rgb & 0xFF) * f);
	}

	static int mix(int from, int to, float t) {
		int r = round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
		int g = round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
		int b = round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
		return r << 16 | g << 8 | b;
	}

	/** A color channel to the nearest whole value. {@link Math#round(float)} also handles negatives, at several times the cost. */
	static int round(float channel) {
		return (int) (channel + 0.5F);
	}
}
