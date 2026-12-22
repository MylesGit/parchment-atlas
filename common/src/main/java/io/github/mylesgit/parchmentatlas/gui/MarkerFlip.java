package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The order the marker editor turns through a dimension's markers with its "previous" and "next" links: nearest
 * first, like the marker list. Free of game classes, so it can be tested.
 */
final class MarkerFlip {
	private MarkerFlip() {
	}

	/** The markers sorted nearest first to ({@code fromX}, {@code fromZ}); equally near ones keep a fixed order. */
	static List<Marker> order(List<Marker> markers, double fromX, double fromZ) {
		List<Marker> sorted = new ArrayList<>(markers);
		sorted.sort(Comparator.<Marker>comparingDouble(m -> Math.hypot(m.x() - fromX, m.z() - fromZ)).thenComparing(Marker::id));
		return sorted;
	}

	/** Where the marker with this id is in the order, or -1. */
	static int indexOf(List<Marker> order, UUID id) {
		for (int i = 0; i < order.size(); i++) if (order.get(i).id().equals(id)) return i;
		return -1;
	}

	/** The marker {@code step} places on from {@code index} (-1 back, 1 on), wrapping round at both ends. */
	static Marker step(List<Marker> order, int index, int step) {
		return order.get(Math.floorMod(index + step, order.size()));
	}
}
