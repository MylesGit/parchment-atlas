package io.github.mylesgit.parchmentatlas.render;

import com.mojang.blaze3d.platform.NativeImage;

import java.nio.ByteOrder;

/** Turns pixels worked out in Java (ARGB, row by row) into the game's images, all at once instead of pixel by pixel. */
public final class Pixels {
	private Pixels() {
	}

	/** A new image of these pixels. Safe on any thread; whoever gets it closes it (a texture made from it does). */
	public static NativeImage image(int[] argb, int width, int height) {
		int[] swapped = new int[width * height];
		for (int i = 0; i < swapped.length; i++) swapped[i] = swap(argb[i]);
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
		write(image, swapped);
		return image;
	}

	/** Fills a whole image with pixels already in its own order, see {@link #swap}. */
	public static void write(NativeImage image, int[] swapped) {
		image.getPixelBytes().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(swapped);
	}

	/** An ARGB color in the images' order: red in the lowest byte, then green, blue and alpha. */
	public static int swap(int argb) {
		return argb & 0xFF00FF00 | argb >> 16 & 0xFF | (argb & 0xFF) << 16;
	}
}
