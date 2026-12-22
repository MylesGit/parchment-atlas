package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The orders a dimension's markers are stepped through: nearest first, like the marker list, for the marker editor's
 * "previous" and "next" links; and reading order for Tab on the map. Free of game classes, so it can be tested.
 */
final class MarkerFlip {
	/** Blocks a point may be off a marker's middle and still count as on it: centering the map on one rounds a little. */
	private static final double SAME_SPOT = 0.01;

	private MarkerFlip() {
	}

	/** The markers sorted nearest first to ({@code fromX}, {@code fromZ}); equally near ones keep a fixed order. */
	static List<Marker> order(List<Marker> markers, double fromX, double fromZ) {
		List<Marker> sorted = new ArrayList<>(markers);
		sorted.sort(Comparator.<Marker>comparingDouble(m -> Math.hypot(m.x() - fromX, m.z() - fromZ)).thenComparing(Marker::id));
		return sorted;
	}

	/** The markers from north to south, then west to east; ones on the same block keep a fixed order. */
	static List<Marker> readingOrder(List<Marker> markers) {
		List<Marker> sorted = new ArrayList<>(markers);
		sorted.sort(Comparator.comparingInt(Marker::z).thenComparingInt(Marker::x).thenComparing(Marker::id));
		return sorted;
	}

	/**
	 * The first marker after the world point ({@code x}, {@code z}) in {@link #readingOrder}, or with {@code step} -1
	 * the last one before it, wrapping round at both ends.
	 */
	static Marker stepFrom(List<Marker> readingOrder, double x, double z, int step) {
		int before = 0;
		for (Marker m : readingOrder) {
			double dx = m.x() + 0.5 - x, dz = m.z() + 0.5 - z;
			if (dz < -SAME_SPOT || dz <= SAME_SPOT && dx <= (step > 0 ? SAME_SPOT : -SAME_SPOT)) before++;
		}
		return readingOrder.get(Math.floorMod(step > 0 ? before : before - 1, readingOrder.size()));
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
