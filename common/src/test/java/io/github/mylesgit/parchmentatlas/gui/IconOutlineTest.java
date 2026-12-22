package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class IconOutlineTest {
	@Test
	void oneOpaquePixelGrowsIntoARoundedHalo() {
		int[] icon = new int[3 * 3];
		icon[4] = 0xFF000000; // the middle pixel
		int[] halo = IconOutline.grow(icon, 3, 3, 3);
		int w = 3 + 2 * IconOutline.GROW;
		assertEquals(w * w, halo.length);
		int c = w / 2;
		assertEquals(0xFFFFFFFF, halo[c * w + c], "under the pixel itself");
		assertEquals(0xFFFFFFFF, halo[c * w + c + IconOutline.GROW], "GROW pixels to the side");
		assertEquals(0, halo[c * w + c + IconOutline.GROW + 1], "no further");
		assertEquals(0, halo[(c - IconOutline.GROW) * w + c - IconOutline.GROW], "corners are rounded off");
	}

	@Test
	void faintPixelsAndMipLevelsAreIgnored() {
		// A 2x1 main image in a texture 4 pixels wide: the right half (a mip level) is opaque but must not count.
		int[] texture = {0x20000000, 0, 0xFF000000, 0xFF000000};
		int[] halo = IconOutline.grow(texture, 4, 2, 1);
		for (int p : halo) assertEquals(0, p);
	}

	@Test
	void boundsAreTheOpaquePart() {
		// A 3x2 main image in a texture 4 pixels wide: a faint speck and the mip level beside it don't count.
		int[] texture = {
			0x20000000, 0xFF000000, 0, 0xFF000000,
			0, 0xFF000000, 0xFF000000, 0xFF000000,
		};
		IconOutline.Bounds art = IconOutline.bounds(texture, 4, 3, 2);
		assertEquals(new IconOutline.Bounds(1, 0, 3, 2), art);
		assertEquals(2.0F, art.centerX());
		assertEquals(new IconOutline.Bounds(0, 0, 3, 2), art.and(new IconOutline.Bounds(0, 1, 1, 2)));
	}

	@Test
	void anEmptyImageCountsAsFull() {
		assertEquals(new IconOutline.Bounds(0, 0, 2, 2), IconOutline.bounds(new int[4], 2, 2, 2));
	}
}
