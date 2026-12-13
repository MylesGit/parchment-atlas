package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Where the map's markers go in one frame: each marker drawn on its own at its spot on the page, and the ones whose
 * icons would overlap drawn together as one count badge ({@link MarkerGroups}). It's worked out once a frame, before
 * drawing, and drawing, hovering and clicking all read the same layout.
 *
 * @param singles    markers drawn on their own, in drawing order
 * @param groups     markers drawn as one count badge
 * @param groupedIds the ids of every marker in a group: clicking a spot inside a group zooms in instead of picking one
 */
record MarkerLayout(List<Placed> singles, List<Group> groups, Set<UUID> groupedIds) {
	static final MarkerLayout EMPTY = new MarkerLayout(List.of(), List.of(), Set.of());

	/** A marker and the spot on the page it's drawn at. */
	record Placed(Marker marker, double x, double y) {
	}

	/** Markers drawn as one count badge, at the middle of their spots. */
	record Group(List<Marker> members, double x, double y) {
	}

	/**
	 * Lays out the markers in view.
	 *
	 * @param placed the markers in view and where they'd be drawn
	 * @param loose  markers that never join a group (the one being dragged, the one picked in the list); all of them
	 *               when markers aren't grouped
	 * @param half   how far an icon reaches from its spot, as for {@link MarkerGroups#group}
	 * @param gap    the clear space a group keeps round it, as for {@link MarkerGroups#group}
	 * @param badge  where a group's count badge reaches from its spot, as for {@link MarkerGroups#group}
	 */
	static MarkerLayout of(List<Placed> placed, Predicate<Marker> loose, double half, double gap, IntFunction<double[]> badge) {
		List<Placed> singles = new ArrayList<>(), groupable = new ArrayList<>();
		for (Placed p : placed) (loose.test(p.marker()) ? singles : groupable).add(p);
		double[] xs = new double[groupable.size()], ys = new double[groupable.size()];
		for (int i = 0; i < groupable.size(); i++) {
			xs[i] = groupable.get(i).x();
			ys[i] = groupable.get(i).y();
		}
		List<Group> groups = new ArrayList<>();
		Set<UUID> groupedIds = new HashSet<>();
		for (int[] group : MarkerGroups.group(xs, ys, half, gap, badge)) {
			if (group.length == 1) {
				singles.add(groupable.get(group[0]));
				continue;
			}
			List<Marker> members = new ArrayList<>();
			for (int k : group) {
				members.add(groupable.get(k).marker());
				groupedIds.add(groupable.get(k).marker().id());
			}
			// Drawn at the middle of its markers, which is where grouping measured it from.
			double[] at = MarkerGroups.center(group, xs, ys);
			groups.add(new Group(List.copyOf(members), at[0], at[1]));
		}
		return new MarkerLayout(List.copyOf(singles), List.copyOf(groups), Set.copyOf(groupedIds));
	}

	/** The group whose count badge (and a little round it) is under a point, or null. */
	@Nullable Group groupAt(double x, double y, IntFunction<double[]> badge) {
		for (Group group : groups) {
			double[] box = badge.apply(group.members().size());
			if (x >= group.x() + box[0] - 2 && x < group.x() + box[2] + 2 && y >= group.y() + box[1] - 2 && y < group.y() + box[3] + 2) {
				return group;
			}
		}
		return null;
	}
}
