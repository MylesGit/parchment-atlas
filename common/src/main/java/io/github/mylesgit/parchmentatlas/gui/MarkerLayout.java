package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Where the map's markers go in one frame: each marker drawn on its own at its spot on the page, and the ones whose
 * icons would overlap drawn together as one count badge ({@link MarkerGroups}). It's worked out once a frame, before
 * drawing, and drawing, hovering, clicking and the keyboard crosshair all read the same layout.
 *
 * @param singles  markers drawn on their own, in drawing order
 * @param groups   markers drawn as one count badge
 * @param grouping whether overlapping markers are grouped; if not, they can lie in a stack
 * @param reach    how close to a marker's spot counts as on it
 */
record MarkerLayout(List<Placed> singles, List<Group> groups, boolean grouping, double reach) {
	static final MarkerLayout EMPTY = new MarkerLayout(List.of(), List.of(), false, 0);
	/** How close markers must be to count as one stack. */
	private static final double STACK_REACH = 4;

	/** A marker and the spot on the page it's drawn at. */
	record Placed(Marker marker, double x, double y) {
	}

	/** Markers drawn as one count badge, at the middle of their spots; {@code badge} is where it reaches from there. */
	record Group(List<Marker> members, double x, double y, double[] badge) {
	}

	/** What's at a point on the map, for the mouse and the keyboard crosshair alike. */
	sealed interface Under {
		/**
		 * A marker drawn on its own. {@code stack} is it and any others on (nearly) the same spot, it first: where
		 * markers aren't grouped, nothing else can tell them apart.
		 */
		record One(Marker marker, List<Marker> stack) implements Under {
		}

		record Many(Group group) implements Under {
		}
	}

	/**
	 * Lays out the markers in view.
	 *
	 * @param placed   the markers in view and where they'd be drawn
	 * @param grouping whether to group markers that overlap
	 * @param loose    markers that never join a group (the one being dragged, the one picked in the list, the one the
	 *                 crosshair is on)
	 * @param reach    how close to a marker's spot counts as on it
	 * @param half     how far an icon reaches from its spot, as for {@link MarkerGroups#group}
	 * @param gap      the clear space a group keeps round it, as for {@link MarkerGroups#group}
	 * @param badge    where a group's count badge reaches from its spot, as for {@link MarkerGroups#group}
	 */
	static MarkerLayout of(List<Placed> placed, boolean grouping, Predicate<Marker> loose, double reach, double half, double gap,
			IntFunction<double[]> badge) {
		if (!grouping) return new MarkerLayout(List.copyOf(placed), List.of(), false, reach);
		List<Placed> singles = new ArrayList<>(), groupable = new ArrayList<>();
		for (Placed p : placed) (loose.test(p.marker()) ? singles : groupable).add(p);
		double[] xs = new double[groupable.size()], ys = new double[groupable.size()];
		for (int i = 0; i < groupable.size(); i++) {
			xs[i] = groupable.get(i).x();
			ys[i] = groupable.get(i).y();
		}
		List<Group> groups = new ArrayList<>();
		for (int[] group : MarkerGroups.group(xs, ys, half, gap, badge)) {
			if (group.length == 1) {
				singles.add(groupable.get(group[0]));
				continue;
			}
			List<Marker> members = new ArrayList<>();
			for (int k : group) members.add(groupable.get(k).marker());
			// Drawn at the middle of its markers, which is where grouping measured it from.
			double[] at = MarkerGroups.center(group, xs, ys);
			groups.add(new Group(List.copyOf(members), at[0], at[1], badge.apply(members.size())));
		}
		return new MarkerLayout(List.copyOf(singles), List.copyOf(groups), true, reach);
	}

	/** What's under a point, or null for the bare map. */
	@Nullable Under at(double x, double y) {
		Placed marker = nearest(x, y, null);
		if (marker != null) return new Under.One(marker.marker(), stackOn(marker));
		Group group = groupAt(x, y);
		return group == null ? null : new Under.Many(group);
	}

	/** The marker drawn on its own nearest a point and within reach of it, or null; {@code skip} is passed over. */
	@Nullable Placed nearest(double x, double y, @Nullable UUID skip) {
		Placed best = null;
		double bestDistance = reach;
		for (Placed p : singles) {
			if (p.marker().id().equals(skip)) continue;
			double d = Math.hypot(p.x() - x, p.y() - y);
			if (d < bestDistance) {
				best = p;
				bestDistance = d;
			}
		}
		return best;
	}

	/** The markers drawn on top of each other at this one's spot, it first. Just it where markers are grouped. */
	List<Marker> stackOn(Placed top) {
		List<Marker> stack = new ArrayList<>();
		stack.add(top.marker());
		if (!grouping) {
			for (Placed p : singles) if (p != top && Math.hypot(p.x() - top.x(), p.y() - top.y()) <= STACK_REACH) stack.add(p.marker());
		}
		return List.copyOf(stack);
	}

	/** The group whose count badge (and a little round it) is under a point, or null. */
	private @Nullable Group groupAt(double x, double y) {
		for (Group group : groups) {
			double[] box = group.badge();
			if (x >= group.x() + box[0] - 2 && x < group.x() + box[2] + 2 && y >= group.y() + box[1] - 2 && y < group.y() + box[3] + 2) {
				return group;
			}
		}
		return null;
	}
}
