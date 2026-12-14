package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mylesgit.parchmentatlas.data.Marker;
import java.util.List;
import java.util.Set;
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
		MarkerLayout layout = MarkerLayout.of(List.of(a, b, far), m -> false, 10, 4, BADGE);
		assertEquals(List.of(far), layout.singles());
		assertEquals(1, layout.groups().size());
		MarkerLayout.Group group = layout.groups().getFirst();
		assertEquals(List.of(a.marker(), b.marker()), group.members());
		assertEquals(102, group.x(), 1e-9, "drawn at the middle of its markers");
		assertEquals(Set.of(a.marker().id(), b.marker().id()), layout.groupedIds());
	}

	@Test
	void looseMarkersNeverGroupAndComeFirst() {
		MarkerLayout.Placed a = at("a", 100, 100), b = at("b", 104, 100);
		MarkerLayout layout = MarkerLayout.of(List.of(a, b), m -> m == b.marker(), 10, 4, BADGE);
		assertEquals(List.of(b, a), layout.singles(), "the dragged one first, then a, which is alone now");
		assertTrue(layout.groups().isEmpty());
	}

	@Test
	void groupsAreFoundUnderTheirBadge() {
		MarkerLayout layout = MarkerLayout.of(List.of(at("a", 100, 100), at("b", 104, 100)), m -> false, 10, 4, BADGE);
		assertNotNull(layout.groupAt(102, 100, BADGE));
		assertNotNull(layout.groupAt(109, 107, BADGE), "a little past the badge still counts");
		assertNull(layout.groupAt(120, 100, BADGE));
		assertNull(MarkerLayout.EMPTY.groupAt(102, 100, BADGE));
	}
}
