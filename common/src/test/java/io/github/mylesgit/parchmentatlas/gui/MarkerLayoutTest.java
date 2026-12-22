package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mylesgit.parchmentatlas.data.Marker;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class MarkerLayoutTest {
	private static final Identifier HOUSE = Identifier.fromNamespaceAndPath("parchment_atlas", "custom/house");
	private static final IntFunction<double[]> BADGE = count -> new double[]{-6, -6, 6, 6};

	private static MarkerLayout.Placed at(String name, double x, double y) {
		return new MarkerLayout.Placed(new Marker(0, 0, HOUSE, name, false), x, y);
	}

	@Test
	void overlappingMarkersGroupAndTheRestStayApart() {
		MarkerLayout.Placed a = at("a", 100, 100), b = at("b", 104, 100), far = at("far", 300, 300);
		MarkerLayout layout = MarkerLayout.of(List.of(a, b, far), true, m -> false, 9, 10, 4, BADGE);
		assertEquals(List.of(far), layout.singles());
		assertEquals(1, layout.groups().size());
		MarkerLayout.Group group = layout.groups().getFirst();
		assertEquals(List.of(a.marker(), b.marker()), group.members());
		assertEquals(102, group.x(), 1e-9, "drawn at the middle of its markers");
	}

	@Test
	void looseMarkersNeverGroupAndComeFirst() {
		MarkerLayout.Placed a = at("a", 100, 100), b = at("b", 104, 100);
		MarkerLayout layout = MarkerLayout.of(List.of(a, b), true, m -> m == b.marker(), 9, 10, 4, BADGE);
		assertEquals(List.of(b, a), layout.singles(), "the dragged one first, then a, which is alone now");
		assertTrue(layout.groups().isEmpty());
	}

	@Test
	void aGroupIsFoundUnderItsBadgeAndItsMarkersAreNot() {
		MarkerLayout layout = MarkerLayout.of(List.of(at("a", 100, 100), at("b", 104, 100)), true, m -> false, 9, 10, 4, BADGE);
		MarkerLayout.Under group = new MarkerLayout.Under.Many(layout.groups().getFirst());
		assertEquals(group, layout.at(102, 100));
		assertEquals(group, layout.at(100, 100), "on one of its markers");
		assertEquals(group, layout.at(109, 107), "a little past the badge still counts");
		assertNull(layout.at(120, 100));
		assertNull(MarkerLayout.EMPTY.at(102, 100));
	}

	@Test
	void theNearestMarkerWithinReachIsFound() {
		MarkerLayout.Placed a = at("a", 100, 100), b = at("b", 112, 100);
		MarkerLayout layout = MarkerLayout.of(List.of(a, b), false, m -> false, 9, 10, 4, BADGE);
		assertEquals(new MarkerLayout.Under.One(a.marker(), List.of(a.marker())), layout.at(105, 100));
		assertEquals(new MarkerLayout.Under.One(b.marker(), List.of(b.marker())), layout.at(107, 100));
		assertNull(layout.at(90, 100));
		assertEquals(b, layout.nearest(105, 100, a.marker().id()), "passing over the nearer one");
	}

	@Test
	void markersOnOneSpotAreAStackWhereNothingIsGrouped() {
		MarkerLayout.Placed a = at("a", 100, 100), b = at("b", 103, 100), c = at("c", 108, 100);
		MarkerLayout layout = MarkerLayout.of(List.of(a, b, c), false, m -> false, 9, 10, 4, BADGE);
		assertEquals(new MarkerLayout.Under.One(b.marker(), List.of(b.marker(), a.marker())), layout.at(103, 100), "the nearest first");
		assertEquals(new MarkerLayout.Under.One(c.marker(), List.of(c.marker())), layout.at(109, 100));
	}
}
