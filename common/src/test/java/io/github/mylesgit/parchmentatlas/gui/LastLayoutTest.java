package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.mylesgit.parchmentatlas.data.Marker;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** The kept layout is always the one that would be worked out afresh. */
class LastLayoutTest {
	private static final Identifier HOUSE = Identifier.fromNamespaceAndPath("parchment_atlas", "custom/house");
	private static final IntFunction<double[]> BADGE = count -> new double[] {-6, -6, 6, 6};

	private static MarkerLayout.Placed at(Marker marker, double x, double y) {
		return new MarkerLayout.Placed(marker, x, y);
	}

	private static Marker marker(String name) {
		return new Marker(0, 0, HOUSE, name, false);
	}

	@Test
	void theLayoutIsKeptWhileNothingChanges() {
		Marker a = marker("a"), b = marker("b");
		LastLayout last = new LastLayout();
		MarkerLayout first = last.of(List.of(at(a, 100, 100), at(b, 104, 100)), true, m -> false, 9, 10, 4, BADGE);
		assertEquals(1, first.groups().size());
		assertSame(first, last.of(new ArrayList<>(List.of(at(a, 100, 100), at(b, 104, 100))), true, m -> false, 9, 10, 4, BADGE));
	}

	@Test
	void anythingThatMattersMakesANewOne() {
		Marker a = marker("a"), b = marker("b");
		List<MarkerLayout.Placed> placed = List.of(at(a, 100, 100), at(b, 104, 100));
		LastLayout last = new LastLayout();
		MarkerLayout first = last.of(placed, true, m -> false, 9, 10, 4, BADGE);

		MarkerLayout dragged = last.of(placed, true, m -> m == a, 9, 10, 4, BADGE);
		assertNotSame(first, dragged);
		assertEquals(2, dragged.singles().size());

		MarkerLayout renamed = last.of(List.of(at(a, 100, 100), at(b.withTask(Marker.Task.OPEN), 104, 100)), true, m -> false, 9, 10, 4, BADGE);
		assertEquals(Marker.Task.OPEN, renamed.groups().getFirst().members().getLast().task());

		MarkerLayout moved = last.of(List.of(at(a, 100, 100), at(b, 200, 100)), true, m -> false, 9, 10, 4, BADGE);
		assertEquals(2, moved.singles().size());

		assertEquals(0, last.of(placed, false, m -> false, 9, 10, 4, BADGE).groups().size());
		assertEquals(0, last.of(placed, true, m -> false, 9, 1, 0, BADGE).groups().size());
		assertEquals(5, last.of(placed, true, m -> false, 5, 10, 4, BADGE).reach());
	}
}
