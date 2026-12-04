package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class PortalOverlayTest {
	private static final Identifier END = Identifier.withDefaultNamespace("the_end");

	@Test
	void onlyTheOverworldAndTheNetherArePartners() {
		assertEquals(PortalOverlay.NETHER, PortalOverlay.partner(PortalOverlay.OVERWORLD));
		assertEquals(PortalOverlay.OVERWORLD, PortalOverlay.partner(PortalOverlay.NETHER));
		assertNull(PortalOverlay.partner(END), "no overlay in the End");
		assertNull(PortalOverlay.partner(Identifier.fromNamespaceAndPath("somemod", "sky")), "no overlay in modded dimensions");
	}

	@Test
	void positionsFollowTheEightToOneRule() {
		// An Overworld portal at (800, -1600) links to Nether (100, -200), and back.
		assertEquals(100.0, 800 * PortalOverlay.factor(PortalOverlay.NETHER), 1e-9);
		assertEquals(-200.0, -1600 * PortalOverlay.factor(PortalOverlay.NETHER), 1e-9);
		assertEquals(800.0, 100 * PortalOverlay.factor(PortalOverlay.OVERWORLD), 1e-9);
		assertEquals(1.0, PortalOverlay.factor(PortalOverlay.NETHER) * PortalOverlay.factor(PortalOverlay.OVERWORLD), 1e-9);
	}

	@Test
	void stepGivesAboutOneImagePixelPerScreenPixel() {
		// One region image pixel covers `step` blocks, so it is drawn step * ppb screen pixels wide.
		for (double ppb : new double[] {16, 8, 4, 1, 0.5, 1.0 / 8, 1.0 / 16, 1.0 / 64}) {
			int step = PortalOverlay.step(ppb);
			double screenPixelsPerImagePixel = step * ppb;
			boolean coarsestAllowed = step == 16;
			if (!coarsestAllowed) {
				assertEquals(true, screenPixelsPerImagePixel > 0.5, "ppb " + ppb + " step " + step + " too coarse");
			}
			assertEquals(true, step == 1 || screenPixelsPerImagePixel <= 1.0, "ppb " + ppb + " step " + step + " too fine to need");
			assertEquals(0, Integer.bitCount(step) - 1, "step is a power of two");
		}
		assertEquals(1, PortalOverlay.step(8), "Nether enlarged 8x on the Overworld map: full detail");
		assertEquals(8, PortalOverlay.step(1.0 / 8), "Overworld shrunk to 1/8 on the Nether map at 1 px/block");
		assertEquals(16, PortalOverlay.step(1.0 / 1024), "never coarser than the cache's widest step");
	}
}
