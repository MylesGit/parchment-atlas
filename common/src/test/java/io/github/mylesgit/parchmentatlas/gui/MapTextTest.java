package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MapTextTest {
	@Test
	void zoomLabelsAreRelativeToOnePixelPerBlock() {
		assertEquals("\u00D71", MapText.zoomLabel(1.0), "the default zoom");
		assertEquals("\u00D72", MapText.zoomLabel(2.0));
		assertEquals("\u00D74", MapText.zoomLabel(4.0), "the closest zoom");
		assertEquals("\u00D71/2", MapText.zoomLabel(0.5));
		assertEquals("\u00D71/32", MapText.zoomLabel(8.0 / (16 * 16)), "the furthest zoom: 8 px per 16 chunks");
	}

	@Test
	void facingFollowsMinecraftYaw() {
		assertEquals("s", MapText.facing(0));
		assertEquals("w", MapText.facing(90));
		assertEquals("n", MapText.facing(180));
		assertEquals("e", MapText.facing(270));
		assertEquals("e", MapText.facing(-90), "yaw can be negative");
		assertEquals("n", MapText.facing(-180));
		assertEquals("ne", MapText.facing(-135));
		assertEquals("s", MapText.facing(720 + 10), "and past a full turn");
		assertEquals("sw", MapText.facing(30), "rounds to the nearest of the eight");
	}
}
