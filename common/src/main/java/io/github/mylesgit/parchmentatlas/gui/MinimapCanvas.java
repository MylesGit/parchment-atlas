package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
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
	private static @Nullable DynamicTexture texture;
	private static int imageSize;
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
		DynamicTexture tex = texture;
		if (img == null || tex == null || imageSize != size) {
			img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
			tex = new DynamicTexture(() -> "Parchment Atlas minimap", img);
			// Registering under the same id replaces (and frees) the old texture and its image.
			Minecraft.getInstance().getTextureManager().register(ID, tex);
			image = img;
			texture = tex;
			imageSize = size;
			lastRegions = null;
		}
		if (lastRegions == null || turn != lastTurn || originX != lastOriginX || originY != lastOriginY || paper != lastPaper || scale != lastScale
			|| gs != lastGuiScale || v.size() != lastMapSize || v.round() != lastRound || !Arrays.equals(regions, lastRegions)) {
			paint(img, v, regions, columns, originX, originY, scale, paper, turn);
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
		g.blit(RenderPipelines.GUI_TEXTURED, ID, v.x0(), v.y0(), 0.0F, 0.0F, v.size(), v.size(), v.size(), v.size(), alpha << 24 | 0xFFFFFF);
	}

	private static void paint(NativeImage image, Minimap.View v, int[] @Nullable [] regions, int columns, int originX, int originY, int scale, int paper,
		double turn) {
		int gs = v.gs(), size = v.size() * gs, region = RegionPainter.REGION_PX, regionSpan = region * scale;
		int rows = regions.length / columns;
		// A turned map: each screen pixel's middle is turned back by the same angle to find the map pixel under it.
		double cos = Math.cos(turn), sin = Math.sin(turn), half = size / 2.0;
		for (int guiRow = 0; guiRow < v.size(); guiRow++) {
			// A square map (drawn here when it's see-through) fills every row; a round one only its chord.
			int[] c = v.round() ? v.chord(v.radius(), v.y0() + guiRow) : new int[] {v.x0(), v.x0() + v.size()};
			int from = c == null ? 0 : (c[0] - v.x0()) * gs, to = c == null ? 0 : (c[1] - v.x0()) * gs;
			for (int y = guiRow * gs; y < (guiRow + 1) * gs; y++) {
				for (int x = 0; x < from; x++) image.setPixel(x, y, 0);
				for (int x = Math.max(0, to); x < size; x++) image.setPixel(x, y, 0);
				for (int x = Math.max(0, from); x < Math.min(size, to); x++) {
					int mx = x, my = y;
					if (turn != 0) {
						double dx = x + 0.5 - half, dy = y + 0.5 - half;
						mx = (int) Math.floor(half + dx * cos + dy * sin);
						my = (int) Math.floor(half - dx * sin + dy * cos);
					}
					int tx = mx - originX, ty = my - originY;
					int rx = Math.floorDiv(tx, regionSpan), ry = Math.floorDiv(ty, regionSpan);
					int[] pixels = rx >= 0 && rx < columns && ry >= 0 && ry < rows ? regions[ry * columns + rx] : null;
					int color = paper;
					if (pixels != null) color = over(pixels[(ty - ry * regionSpan) / scale * region + (tx - rx * regionSpan) / scale], paper);
					image.setPixel(x, y, color);
				}
			}
		}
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
