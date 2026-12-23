package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The setup guide's made-up country has what its pictures need to show. */
class SampleMapTest {
	@Test
	void theCountryRepeatsInEveryDirection() {
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				assertEquals(SampleMap.letter(x, z), SampleMap.letter(x + 16, z - 16));
				assertTrue("FPDHW".indexOf(SampleMap.letter(x, z)) >= 0);
			}
		}
	}

	@Test
	void aCoastShowsBothLandAndWater() {
		// The paper and map color swatches look at the 5 by 3 chunks around block 368, 328.
		boolean land = false, water = false;
		for (int z = 19; z <= 21; z++) {
			for (int x = 21; x <= 25; x++) {
				if (SampleMap.letter(x, z) == 'W') water = true;
				else land = true;
			}
		}
		assertTrue(land && water);
	}

	@Test
	void theSmallestSwatchShowsTwoLandBiomesSideBySide() {
		// Biome Blend only mixes land with land: without a second biome in view it would change nothing.
		assertEquals("DP", "" + SampleMap.letter(22, 19) + SampleMap.letter(23, 19));
	}
}
