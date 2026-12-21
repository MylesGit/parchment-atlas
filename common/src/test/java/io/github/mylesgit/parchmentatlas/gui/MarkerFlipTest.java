package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The order the marker editor turns through markers. */
class MarkerFlipTest {
	private static final Identifier POINT = Identifier.withDefaultNamespace("point");

	private static Marker at(int x, int z, String name) {
		return new Marker(x, z, POINT, name, false);
	}

	@Test
	void nearestComesFirst() {
		Marker far = at(100, 0, "Far"), near = at(5, 0, "Near"), middle = at(0, 40, "Middle");
		assertEquals(List.of(near, middle, far), MarkerFlip.order(List.of(far, near, middle), 0, 0));
	}

	@Test
	void stepsWrapRoundAtBothEnds() {
		List<Marker> order = List.of(at(0, 0, "A"), at(1, 0, "B"), at(2, 0, "C"));
		assertEquals("C", MarkerFlip.step(order, 0, -1).label());
		assertEquals("A", MarkerFlip.step(order, 2, 1).label());
		assertEquals("B", MarkerFlip.step(order, 0, 1).label());
	}

	@Test
	void findsAMarkerByIdAfterItWasEdited() {
		Marker m = at(3, 3, "Mine");
		List<Marker> order = List.of(at(0, 0, "A"), m.withNote("changed"));
		assertEquals(1, MarkerFlip.indexOf(order, m.id()));
		assertEquals(-1, MarkerFlip.indexOf(order, at(9, 9, "Other").id()));
	}
}
