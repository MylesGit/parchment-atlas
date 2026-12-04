package io.github.mylesgit.parchmentatlas.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Groups map points that would overlap on screen, so a cluster of markers draws as one icon with a count. Each group
 * is the points within {@code radius} of its first point (not chained), so groups stay small and predictable.
 */
final class MarkerGroups {
	private MarkerGroups() {
	}

	/** Indices of the points in each group, in input order; points alone get a group of one. */
	static List<int[]> group(double[] xs, double[] ys, double radius) {
		int n = xs.length;
		// Bucket points into cells one radius wide, so each point only checks its neighbors.
		Map<Long, List<Integer>> cells = new HashMap<>();
		for (int i = 0; i < n; i++) cells.computeIfAbsent(cell(xs[i], ys[i], radius), k -> new ArrayList<>()).add(i);
		boolean[] taken = new boolean[n];
		List<int[]> groups = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			if (taken[i]) continue;
			taken[i] = true;
			List<Integer> members = new ArrayList<>();
			members.add(i);
			int cx = (int) Math.floor(xs[i] / radius), cy = (int) Math.floor(ys[i] / radius);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int j : cells.getOrDefault(key(cx + dx, cy + dy), List.of())) {
						if (!taken[j] && Math.hypot(xs[j] - xs[i], ys[j] - ys[i]) < radius) {
							taken[j] = true;
							members.add(j);
						}
					}
				}
			}
			members.sort(null);
			groups.add(members.stream().mapToInt(Integer::intValue).toArray());
		}
		return groups;
	}

	private static long cell(double x, double y, double radius) {
		return key((int) Math.floor(x / radius), (int) Math.floor(y / radius));
	}

	private static long key(int cx, int cy) {
		return ((long) cx << 32) | (cy & 0xFFFFFFFFL);
	}
}
