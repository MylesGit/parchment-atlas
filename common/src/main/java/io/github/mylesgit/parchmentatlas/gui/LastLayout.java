package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Lays out the markers like {@link MarkerLayout#of}, which with many of them takes longer than drawing the whole map,
 * and hands out the same layout again for as long as everything it was made from is the same: while the map stands still.
 */
final class LastLayout {
	/** What a layout was made from; {@code loose} are the markers in view that never join a group. */
	private record From(List<MarkerLayout.Placed> placed, List<Marker> loose, boolean grouping, double reach, double half, double gap) {
	}

	private @Nullable From from;
	private MarkerLayout layout = MarkerLayout.EMPTY;

	/** The layout for these markers; the parameters are {@link MarkerLayout#of}'s. {@code placed} must not change later. */
	MarkerLayout of(List<MarkerLayout.Placed> placed, boolean grouping, Predicate<Marker> loose, double reach, double half, double gap,
			IntFunction<double[]> badge) {
		From now = new From(placed, placed.stream().map(MarkerLayout.Placed::marker).filter(loose).toList(), grouping, reach, half, gap);
		if (!now.equals(from)) {
			layout = MarkerLayout.of(placed, grouping, now.loose()::contains, reach, half, gap, badge);
			from = now;
		}
		return layout;
	}
}
