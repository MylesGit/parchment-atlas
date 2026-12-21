package io.github.mylesgit.parchmentatlas.gui;

/**
 * The paper halo behind marker icons: an icon's shape grown by a few pixels, as a white silhouette (tinted when
 * drawn). Also finds how much of its image an icon fills. Pure pixel work, so it can be tested without the game.
 */
public final class IconOutline {
	/** How far the halo reaches past the icon's opaque pixels, in texture pixels. */
	public static final int GROW = 2;
	/** Pixels at or below this alpha don't count as part of the icon (soft shadows, stray specks). */
	private static final int SOLID = 40;

	private IconOutline() {
	}

	/** The part of an icon's image its drawing fills, in pixels from the image's top left ({@code x1}, {@code y1} just past it). */
	public record Bounds(int x0, int y0, int x1, int y1) {
		public int width() {
			return x1 - x0;
		}

		public int height() {
			return y1 - y0;
		}

		public float centerX() {
			return (x0 + x1) / 2.0F;
		}

		public float centerY() {
			return (y0 + y1) / 2.0F;
		}

		/** The smallest bounds around both. */
		public Bounds and(Bounds other) {
			return new Bounds(Math.min(x0, other.x0), Math.min(y0, other.y0), Math.max(x1, other.x1), Math.max(y1, other.y1));
		}
	}

	/**
	 * Where the opaque part of a {@code w} x {@code h} image is (rows {@code stride} pixels apart). The whole image
	 * if nothing in it is opaque.
	 */
	public static Bounds bounds(int[] argb, int stride, int w, int h) {
		int x0 = w, y0 = h, x1 = 0, y1 = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if ((argb[y * stride + x] >>> 24) <= SOLID) continue;
				x0 = Math.min(x0, x);
				y0 = Math.min(y0, y);
				x1 = Math.max(x1, x + 1);
				y1 = Math.max(y1, y + 1);
			}
		}
		return x1 == 0 ? new Bounds(0, 0, w, h) : new Bounds(x0, y0, x1, y1);
	}

	/**
	 * Grows the opaque part of a {@code w} x {@code h} image (rows {@code stride} pixels apart, so only the main
	 * image of a texture with extra mip levels beside it is read) by {@link #GROW} pixels with rounded corners.
	 * Returns ARGB pixels of size (w + 2 * GROW) x (h + 2 * GROW): opaque white inside the halo, clear elsewhere.
	 */
	public static int[] grow(int[] argb, int stride, int w, int h) {
		int ow = w + 2 * GROW, oh = h + 2 * GROW;
		int[] out = new int[ow * oh];
		int reach = GROW * GROW + GROW; // rounded: (GROW + 0.5)^2, in whole numbers
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if ((argb[y * stride + x] >>> 24) <= SOLID) continue;
				for (int dy = -GROW; dy <= GROW; dy++) {
					for (int dx = -GROW; dx <= GROW; dx++) {
						if (dx * dx + dy * dy > reach) continue;
						out[(y + GROW + dy) * ow + x + GROW + dx] = 0xFFFFFFFF;
					}
				}
			}
		}
		return out;
	}
}
