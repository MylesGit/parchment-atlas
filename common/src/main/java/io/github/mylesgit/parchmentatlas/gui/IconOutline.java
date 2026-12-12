package io.github.mylesgit.parchmentatlas.gui;

/**
 * The paper halo behind marker icons: an icon's shape grown by a few pixels, as a white silhouette (tinted when
 * drawn). Pure pixel work, so it can be tested without the game.
 */
public final class IconOutline {
	/** How far the halo reaches past the icon's opaque pixels, in texture pixels. */
	public static final int GROW = 2;
	/** Pixels at or below this alpha don't count as part of the icon (soft shadows, stray specks). */
	private static final int SOLID = 40;

	private IconOutline() {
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
