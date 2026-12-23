package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The setup guide's pictures tell the values of a setting apart. */
class SetupPreviewsTest {
	@Test
	void everyTrailLengthEndsSomewhereElseInThePicture() {
		// From a small picture zoomed in to the widest one zoomed out, in blocks.
		for (double wide : new double[] {48, 74, 87, 113, 226}) {
			double before = Math.max(0, 42 - wide / 2);
			for (int length = 0; length < 3; length++) {
				double reach = SetupPreviews.reach(length, wide);
				assertTrue(reach >= before + 8, wide + " blocks, length " + length + ": " + reach);
				before = reach;
			}
			assertTrue(before < 1.09 * (42 + Math.min(66, wide / 2)), "Long still ends inside the picture");
			assertEquals(Double.POSITIVE_INFINITY, SetupPreviews.reach(3, wide));
		}
	}
}
