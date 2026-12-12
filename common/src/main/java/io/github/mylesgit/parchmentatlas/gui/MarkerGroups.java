package io.github.mylesgit.parchmentatlas.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Groups map points that would overlap on screen, so a cluster of markers draws as one icon with a count. A group is
 * drawn at the middle of its points ({@link #center}), and grouping repeats until nothing drawn, group or single
 * point, is within {@code radius} of anything else. Points are only taken in when they're near a group's middle,
 * not near any one of its members, so a line of markers doesn't chain into one group across the map.
 */
final class MarkerGroups {
	private MarkerGroups() {
	}

	/** Indices of the points in each group, in input order; points alone get a group of one. */
	static List<int[]> group(double[] xs, double[] ys, double radius) {
		List<int[]> groups = new ArrayList<>();
		for (int i = 0; i < xs.length; i++) groups.add(new int[]{i});
		// Each pass merges what is within radius of a group's middle. A merged group's middle moves, which can bring
		// it within reach of a point that was just outside, so pass again until a pass merges nothing.
		while (true) {
			List<int[]> merged = pass(groups, xs, ys, radius);
			if (merged.size() == groups.size()) return merged;
			groups = merged;
		}
	}

	/** The middle of a group's points, where it is drawn: {x, y}. */
	static double[] center(int[] group, double[] xs, double[] ys) {
		double x = 0, y = 0;
		for (int k : group) {
			x += xs[k];
			y += ys[k];
		}
		return new double[]{x / group.length, y / group.length};
	}

	private static List<int[]> pass(List<int[]> groups, double[] xs, double[] ys, double radius) {
		int n = groups.size();
		double[] cx = new double[n], cy = new double[n];
		for (int i = 0; i < n; i++) {
			double[] c = center(groups.get(i), xs, ys);
			cx[i] = c[0];
			cy[i] = c[1];
		}
		// Bucket groups into cells one radius wide, so each only checks its neighbors.
		Map<Long, List<Integer>> cells = new HashMap<>();
		for (int i = 0; i < n; i++) cells.computeIfAbsent(cell(cx[i], cy[i], radius), k -> new ArrayList<>()).add(i);
		// Bigger groups pick first, so a stray point joins the group beside it rather than starting its own.
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < n; i++) order.add(i);
		order.sort((a, b) -> Integer.compare(groups.get(b).length, groups.get(a).length));
		boolean[] taken = new boolean[n];
		List<int[]> result = new ArrayList<>();
		for (int i : order) {
			if (taken[i]) continue;
			taken[i] = true;
			List<Integer> members = new ArrayList<>();
			for (int k : groups.get(i)) members.add(k);
			int gx = (int) Math.floor(cx[i] / radius), gy = (int) Math.floor(cy[i] / radius);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int j : cells.getOrDefault(key(gx + dx, gy + dy), List.of())) {
						if (!taken[j] && Math.hypot(cx[j] - cx[i], cy[j] - cy[i]) < radius) {
							taken[j] = true;
							for (int k : groups.get(j)) members.add(k);
						}
					}
				}
			}
			members.sort(null);
			result.add(members.stream().mapToInt(Integer::intValue).toArray());
		}
		// Keep groups in input order (by first member), so what is drawn doesn't depend on merge order.
		result.sort((a, b) -> Integer.compare(a[0], b[0]));
		return result;
	}

	private static long cell(double x, double y, double radius) {
		return key((int) Math.floor(x / radius), (int) Math.floor(y / radius));
	}

	private static long key(int cx, int cy) {
		return ((long) cx << 32) | (cy & 0xFFFFFFFFL);
	}
}
