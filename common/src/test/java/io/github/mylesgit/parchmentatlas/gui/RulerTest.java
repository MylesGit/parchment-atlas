package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RulerTest {
	@Test
	void theDistanceFitsTheWholeBlocksAcrossAndDown() {
		Ruler ruler = new Ruler();
		ruler.start(0, 0);
		ruler.end(133.4, 100.4); // shown as 133 across and 100 down, which is 166 blocks; unrounded it would be 167
		assertEquals(166, ruler.distance());
	}

	@Test
	void theDistanceIsTheSameInEveryDirection() {
		Ruler ruler = new Ruler();
		ruler.measureFrom(10.25, -20.75);
		ruler.finish(7.25, -24.75);
		assertEquals(5, ruler.distance());
	}
}
