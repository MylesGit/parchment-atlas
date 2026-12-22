package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The orders markers are stepped through: the editor's links and Tab on the map. */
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
	void readingOrderVisitsEveryMarkerEvenOnTheSameBlock() {
		Marker a = at(50, 0, "A"), b = at(10, 20, "B"), b2 = at(10, 20, "B2"), c = at(30, 20, "C");
		List<Marker> order = MarkerFlip.readingOrder(List.of(c, b2, a, b));
		assertEquals(a, order.getFirst());
		assertEquals(c, order.getLast());
		assertEquals(Set.of(b, b2), Set.copyOf(order.subList(1, 3)));
		assertEquals(order, MarkerFlip.readingOrder(List.of(b, a, b2, c)), "the same order every time");
		Marker at = a;
		Set<Marker> seen = new HashSet<>();
		for (int i = 0; i < 4; i++) {
			seen.add(at);
			at = MarkerFlip.step(order, MarkerFlip.indexOf(order, at.id()), 1);
		}
		assertEquals(4, seen.size());
		assertEquals(a, at, "back to the start");
	}

	@Test
	void fromASpotGoesToTheNextMarkerInReadingOrder() {
		Marker a = at(0, 0, "A"), b = at(10, 20, "B"), c = at(30, 20, "C");
		List<Marker> order = MarkerFlip.readingOrder(List.of(a, b, c));
		assertEquals(b, MarkerFlip.stepFrom(order, 100, 10, 1));
		assertEquals(a, MarkerFlip.stepFrom(order, 100, 10, -1));
		assertEquals(c, MarkerFlip.stepFrom(order, 20, 20.5, 1));
		assertEquals(b, MarkerFlip.stepFrom(order, 20, 20.5, -1));
		assertEquals(a, MarkerFlip.stepFrom(order, 0, 90, 1), "past the last one, round to the first");
		assertEquals(c, MarkerFlip.stepFrom(order, 0, -90, -1));
		assertEquals(c, MarkerFlip.stepFrom(order, 10.5, 20.5, 1), "on a marker, not that one again");
		assertEquals(a, MarkerFlip.stepFrom(order, 10.5, 20.5, -1));
		for (double off : new double[]{-1e-9, 1e-9}) {
			assertEquals(c, MarkerFlip.stepFrom(order, 10.5 + off, 20.5 + off, 1), "a rounding error off it");
			assertEquals(a, MarkerFlip.stepFrom(order, 10.5 + off, 20.5 + off, -1));
		}
	}

	@Test
	void findsAMarkerByIdAfterItWasEdited() {
		Marker m = at(3, 3, "Mine");
		List<Marker> order = List.of(at(0, 0, "A"), m.withNote("changed"));
		assertEquals(1, MarkerFlip.indexOf(order, m.id()));
		assertEquals(-1, MarkerFlip.indexOf(order, at(9, 9, "Other").id()));
	}
}
