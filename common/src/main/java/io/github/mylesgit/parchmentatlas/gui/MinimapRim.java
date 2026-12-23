package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.Arrays;

/**
 * The round minimap's leather rim as one small texture, a pixel per GUI pixel, drawn as a single quad. It looks the
 * same every frame, and drawn as fills it would take about a thousand of them.
 */
final class MinimapRim {
	private static final Identifier ID = ParchmentAtlas.id("minimap_rim");

	/** The map size (see {@link Minimap.View#size}) the texture was made for; 0 before there is one. */
	private static int madeFor;

	private MinimapRim() {
	}

	/**
	 * Draws the rim round the map.
	 *
	 * @param bands the colors of its one-pixel bands, from the outside in
	 * @param alpha how solid it's drawn, 0-255 (the Minimap Rim Opacity setting)
	 */
	static void draw(GuiGraphicsExtractor g, Minimap.View v, int[] bands, int alpha) {
		int side = v.size() + 2 * bands.length;
		if (madeFor != v.size()) {
			GuiTexture.register(ID, Pixels.image(paint(v, bands), side, side));
			madeFor = v.size();
		}
		GuiTexture.blit(g, ID, v.x0() - bands.length, v.y0() - bands.length, 0.0F, 0.0F, side, side, side, side, alpha << 24 | 0xFFFFFF);
	}

	/**
	 * The rim's pixels, see-through inside and outside it: a disc per band, each covering the middle of the one before,
	 * cut from the same {@link Minimap.View#chord}s as the map so they meet without a gap.
	 */
	static int[] paint(Minimap.View v, int[] bands) {
		int side = v.size() + 2 * bands.length, left = v.x0() - bands.length, top = v.y0() - bands.length;
		int[] pixels = new int[side * side];
		for (int band = 0; band <= bands.length; band++) {
			int color = band < bands.length ? bands[band] : 0;
			for (int y = 0; y < side; y++) {
				int[] c = v.chord(v.radius() + bands.length - band, top + y);
				if (c != null) Arrays.fill(pixels, y * side + c[0] - left, y * side + c[1] - left, color);
			}
		}
		return pixels;
	}
}
