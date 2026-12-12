package io.github.mylesgit.parchmentatlas.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Groups map points whose icons would overlap on screen, so a cluster of markers draws as one icon with a count.
 * Each point's icon covers a square {@code half} either side of it; a group is drawn at the middle of its points
 * ({@link #center}) and also covers its count badge, plus a clear margin so a lone icon never sits against it.
 * Grouping repeats until nothing drawn, group or single icon, overlaps anything else. Only what overlaps a group as drawn joins it, so a line of markers doesn't chain into one
 * group across the map.
 */
final class MarkerGroups {
	private MarkerGroups() {
	}

	/**
	 * Indices of the points in each group, in input order; points alone get a group of one.
	 *
	 * @param half  how far an icon reaches from its point in each direction
	 * @param gap   how much clear space a group keeps round its icon and badge
	 * @param badge for a group of the given size, where its count badge reaches relative to its point:
	 *              {left, top, right, bottom}
	 */
	static List<int[]> group(double[] xs, double[] ys, double half, double gap, IntFunction<double[]> badge) {
		List<int[]> groups = new ArrayList<>();
		for (int i = 0; i < xs.length; i++) groups.add(new int[]{i});
		// A merged group's middle moves and it gains a badge, which can make it overlap an icon it was clear of, so
		// pass again until a pass merges nothing.
		while (true) {
			List<int[]> merged = pass(groups, xs, ys, half, gap, badge);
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

	/** What a group covers as drawn: {left, top, right, bottom}. */
	static double[] box(int[] group, double[] xs, double[] ys, double half, double gap, IntFunction<double[]> badge) {
		double[] c = center(group, xs, ys);
		double[] box = {c[0] - half, c[1] - half, c[0] + half, c[1] + half};
		if (group.length > 1) {
			double[] b = badge.apply(group.length);
			box[0] = Math.min(box[0], c[0] + b[0]);
			box[1] = Math.min(box[1], c[1] + b[1]);
			box[2] = Math.max(box[2], c[0] + b[2]);
			box[3] = Math.max(box[3], c[1] + b[3]);
			box[0] -= gap;
			box[1] -= gap;
			box[2] += gap;
			box[3] += gap;
		}
		return box;
	}

	static boolean overlap(double[] a, double[] b) {
		return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
	}

	private static List<int[]> pass(List<int[]> groups, double[] xs, double[] ys, double half, double gap, IntFunction<double[]> badge) {
		int n = groups.size();
		double[][] boxes = new double[n][];
		double[] cx = new double[n], cy = new double[n];
		// Cells as wide as the widest box, so two boxes that overlap are always in neighboring cells.
		double size = 2 * half;
		for (int i = 0; i < n; i++) {
			boxes[i] = box(groups.get(i), xs, ys, half, gap, badge);
			cx[i] = (boxes[i][0] + boxes[i][2]) / 2;
			cy[i] = (boxes[i][1] + boxes[i][3]) / 2;
			size = Math.max(size, Math.max(boxes[i][2] - boxes[i][0], boxes[i][3] - boxes[i][1]));
		}
		Map<Long, List<Integer>> cells = new HashMap<>();
		for (int i = 0; i < n; i++) cells.computeIfAbsent(key(cell(cx[i], size), cell(cy[i], size)), k -> new ArrayList<>()).add(i);
		// Bigger groups pick first, so a stray icon joins the group beside it rather than starting its own.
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
			int gx = cell(cx[i], size), gy = cell(cy[i], size);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int j : cells.getOrDefault(key(gx + dx, gy + dy), List.of())) {
						if (!taken[j] && overlap(boxes[i], boxes[j])) {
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

	private static int cell(double v, double size) {
		return (int) Math.floor(v / size);
	}

	private static long key(int cx, int cy) {
		return ((long) cx << 32) | (cy & 0xFFFFFFFFL);
	}
}
