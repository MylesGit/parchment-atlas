package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * The round minimap's map art, put together into one image with the circle already cut out, then drawn as a single
 * quad. Other minimaps get a round map by masking with the stencil buffer or an offscreen framebuffer; this does the
 * same job with one small texture, so there are no strips or clip bands whose seams could show as lines.
 * <p>
 * The image has one pixel per screen pixel, so the map scrolls as smoothly as the square minimap. The circle is cut
 * on whole GUI pixels (see {@link Minimap.View#chord}), the same circle the paper and leather rings are drawn from,
 * so every layer's edge meets the next exactly.
 */
final class MinimapCanvas {
	private static final Identifier ID = ParchmentAtlas.id("minimap");

	private static @Nullable NativeImage image;
	private static @Nullable GuiTexture texture;
	private static int imageSize;
	/** Where the image is put together, kept because a moving map needs it every frame. */
	private static int[] pixels = {};
	/** What the image shows now; it is only put together again when one of these changes. */
	private static int lastOriginX, lastOriginY, lastPaper, lastScale, lastGuiScale, lastMapSize;
	private static boolean lastRound;
	private static int[] @Nullable [] lastRegions;
	private static double lastTurn;

	private MinimapCanvas() {
	}

	/**
	 * Draws the map art for a round minimap, or for a square one that's see-through.
	 *
	 * @param regions the region images in rows ({@code columns} wide), null where a region is unexplored or not
	 *                painted yet
	 * @param originX where the first region's left edge is, in screen pixels from the map's left edge
	 * @param originY where its top edge is, in screen pixels from the map's top edge
	 * @param scale   screen pixels per region pixel (a whole number)
	 * @param turn    how far the map is turned clockwise round its middle, in radians
	 * @param alpha   how solid it's drawn, 0-255 (the Minimap Opacity setting)
	 */
	static void draw(GuiGraphicsExtractor g, Minimap.View v, int[] @Nullable [] regions, int columns, int originX, int originY, int scale, int paper,
		double turn, int alpha) {
		int gs = v.gs(), size = v.size() * gs;
		NativeImage img = image;
		GuiTexture tex = texture;
		if (img == null || tex == null || imageSize != size) {
			img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
			// Registering under the same id replaces (and frees) the old texture and its image.
			tex = GuiTexture.register(ID, img);
			image = img;
			texture = tex;
			imageSize = size;
			pixels = new int[size * size];
			lastRegions = null;
		}
		if (lastRegions == null || turn != lastTurn || originX != lastOriginX || originY != lastOriginY || paper != lastPaper || scale != lastScale
			|| gs != lastGuiScale || v.size() != lastMapSize || v.round() != lastRound || !Arrays.equals(regions, lastRegions)) {
			paint(pixels, v, regions, columns, originX, originY, scale, paper, turn);
			Pixels.write(img, pixels);
			lastTurn = turn;
			tex.upload();
			lastRegions = regions.clone();
			lastOriginX = originX;
			lastOriginY = originY;
			lastPaper = paper;
			lastScale = scale;
			lastGuiScale = gs;
			lastMapSize = v.size();
			lastRound = v.round();
		}
		GuiTexture.blit(g, ID, v.x0(), v.y0(), 0.0F, 0.0F, v.size(), v.size(), v.size(), v.size(), alpha << 24 | 0xFFFFFF);
	}

	/**
	 * Works out the image's pixels, in its own order (see {@link Pixels#swap}). The other parameters are {@link #draw}'s.
	 *
	 * @param pixels every pixel of the image; what was in it doesn't matter
	 */
	static void paint(int[] pixels, Minimap.View v, int[] @Nullable [] regions, int columns, int originX, int originY, int scale, int paper,
		double turn) {
		int gs = v.gs(), size = v.size() * gs;
		// Turned, a corner of the square looks at the map up to half its diagonal from the middle.
		int beyond = turn == 0 ? 0 : size / 2 + 2, rows = regions.length / columns;
		Axis across = Axis.of(originX, scale, beyond, size), down = Axis.of(originY, scale, beyond, size);
		int[] art = art(regions, columns, rows, across, down, paper);
		Arrays.fill(pixels, 0); // see-through where the map isn't
		double cos = Math.cos(turn), sin = Math.sin(turn), half = size / 2.0;
		int[] line = new int[size];
		int lineStart = -1; // where in art the row that line shows starts
		for (int guiRow = 0; guiRow < v.size(); guiRow++) {
			// A square map (drawn here when it's see-through) fills every row; a round one only its chord.
			int[] c = v.round() ? v.chord(v.radius(), v.y0() + guiRow) : new int[] {v.x0(), v.x0() + v.size()};
			if (c == null) continue;
			int from = Math.max(0, (c[0] - v.x0()) * gs), to = Math.min(size, (c[1] - v.x0()) * gs);
			for (int y = guiRow * gs; y < (guiRow + 1) * gs; y++) {
				if (turn == 0) {
					// Screen rows that cut through the same map pixels are the same.
					int start = down.texels[y] * across.count;
					if (start != lineStart) {
						lineStart = start;
						for (int x = 0; x < size; x++) line[x] = art[start + across.texels[x]];
					}
					System.arraycopy(line, from, pixels, y * size + from, to - from);
					continue;
				}
				// Each screen pixel's middle is turned back by the same angle to find the map pixel under it.
				double dy = y + 0.5 - half, acrossY = dy * sin, downY = dy * cos;
				for (int x = from; x < to; x++) {
					double dx = x + 0.5 - half;
					int mx = (int) Math.floor(half + dx * cos + acrossY), my = (int) Math.floor(half - dx * sin + downY);
					pixels[y * size + x] = art[down.texels[my + beyond] * across.count + across.texels[mx + beyond]];
				}
			}
		}
	}

	/**
	 * The map pixels in view along one direction.
	 *
	 * @param first  the first one in view, counted from the first region's edge
	 * @param count  how many are in view
	 * @param texels which of those each screen pixel lands on, from {@code beyond} screen pixels before the map's edge
	 *               to as far past the other one
	 */
	private record Axis(int first, int count, int[] texels) {
		static Axis of(int origin, int scale, int beyond, int size) {
			int first = Math.floorDiv(-beyond - origin, scale);
			int[] texels = new int[size + 2 * beyond];
			for (int i = 0; i < texels.length; i++) texels[i] = Math.floorDiv(i - beyond - origin, scale) - first;
			return new Axis(first, texels[texels.length - 1] + 1, texels);
		}
	}

	/** The map pixels in view, row by row, laid on paper and in the image's own order (see {@link Pixels#swap}). */
	private static int[] art(int[] @Nullable [] regions, int columns, int rows, Axis across, Axis down, int paper) {
		int region = RegionPainter.REGION_PX;
		int[] art = new int[across.count * down.count];
		Arrays.fill(art, Pixels.swap(paper));
		int fromX = Math.max(0, across.first), toX = Math.min(columns * region, across.first + across.count);
		int fromY = Math.max(0, down.first), toY = Math.min(rows * region, down.first + down.count);
		for (int y = fromY; y < toY; y++) {
			int out = (y - down.first) * across.count - across.first;
			for (int x = fromX, end; x < toX; x = end) {
				end = Math.min(toX, (x / region + 1) * region);
				int[] pixels = regions[y / region * columns + x / region];
				if (pixels == null) continue;
				int in = y % region * region - x / region * region;
				for (int i = x; i < end; i++) art[out + i] = Pixels.swap(over(pixels[in + i], paper));
			}
		}
		return art;
	}

	/** An ARGB color laid over an opaque one. */
	private static int over(int top, int under) {
		int a = top >>> 24;
		if (a == 0xFF) return top;
		if (a == 0) return under;
		int r = ((top >> 16 & 0xFF) * a + (under >> 16 & 0xFF) * (255 - a)) / 255;
		int gr = ((top >> 8 & 0xFF) * a + (under >> 8 & 0xFF) * (255 - a)) / 255;
		int b = ((top & 0xFF) * a + (under & 0xFF) * (255 - a)) / 255;
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}
}
