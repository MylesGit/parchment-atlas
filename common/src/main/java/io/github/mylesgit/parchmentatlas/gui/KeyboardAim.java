package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.IntSupplier;

/**
 * The crosshair in the middle of the visible map, for moving around with keys (or a controller mapped to them): where
 * it is, the marker it's on, stepping from marker to marker, and when it has come to rest. What's under it is asked of
 * the same {@link MarkerLayout} the mouse uses. Free of game classes, so it can be tested.
 */
final class KeyboardAim {
	/** How long the crosshair rests before the narrator reads what's under it, in milliseconds. */
	static final long REST_MILLIS = 500;
	/** How far off a marker's spot, in book pixels, still counts as on it. */
	private static final double ON_REACH = 1.5;

	private final MapCamera camera;
	private final IntSupplier visibleLeft;
	private boolean active;
	/** The marker the crosshair was last centered on; see {@link #isOn}. */
	private @Nullable UUID on;
	/** The marker last stepped to. Unlike {@link #on} it's kept when the mouse moves, so stepping still goes on from it. */
	private @Nullable UUID steppedTo;
	/** Whether {@link #on} was stepped to by name, rather than being the nearest of what's there. */
	private boolean stepped;
	/** When it last moved, or 0 once that's been read out (so it isn't read at every step). */
	private long movedAt;

	/** @param visibleLeft the left edge of the part of the map you can see, in book pixels (the open list covers some) */
	KeyboardAim(MapCamera camera, IntSupplier visibleLeft) {
		this.camera = camera;
		this.visibleLeft = visibleLeft;
	}

	/** Whether keys are what's moving around the map; the mouse takes over when it moves. */
	boolean active() {
		return active;
	}

	void start() {
		active = true;
	}

	void stop() {
		active = false;
		on = null;
	}

	/** The crosshair's spot, in book pixels. */
	double x() {
		return camera.visibleMiddleX(visibleLeft.getAsInt());
	}

	double y() {
		return camera.middleY();
	}

	/**
	 * Whether the crosshair is on this marker. The layout keeps that marker out of any group, so it shows on its own
	 * under the crosshair, and what's read out and what Enter opens are that marker.
	 */
	boolean isOn(Marker marker) {
		return marker.id().equals(on) && isUnder(marker);
	}

	/** Whether this marker's spot is under the crosshair, within a pixel or so. */
	private boolean isUnder(Marker marker) {
		return Math.hypot(marker.x() + 0.5 - camera.worldX(x()), marker.z() + 0.5 - camera.worldZ(y())) * camera.pixelsPerBlock() <= ON_REACH;
	}

	/** What's under the crosshair in a layout made for where the map is now, or null for the bare map. */
	MarkerLayout.@Nullable Under under(MarkerLayout layout) {
		for (MarkerLayout.Placed p : layout.singles()) {
			// Stepped to by name: it's that one, whatever else is on the spot.
			if (isOn(p.marker())) return new MarkerLayout.Under.One(p.marker(), stepped ? List.of(p.marker()) : layout.stackOn(p));
		}
		return layout.at(x(), y());
	}

	/**
	 * The map moved under the crosshair. It settles on a marker it has come close to, so a controller or the arrow
	 * keys can land on one without fine steps. The marker it just left doesn't pull it back.
	 *
	 * @param markers the markers it may settle on, laid out for where the map is now; null for none
	 */
	void moved(@Nullable MarkerLayout markers, long now) {
		active = true;
		movedAt = now;
		stepped = false;
		MarkerLayout.Placed near = markers == null ? null : markers.nearest(x(), y(), on);
		on = near == null ? null : near.marker().id();
		if (near != null) center(near.marker());
	}

	/**
	 * Moves on to the next ({@code direction} 1) or previous (-1) of these markers: from the one the crosshair is on,
	 * or if it's on none, from its spot.
	 *
	 * @param readingOrder the markers in {@link MarkerFlip#readingOrder}; not empty
	 */
	Marker step(List<Marker> readingOrder, int direction) {
		UUID last = on != null ? on : steppedTo;
		int at = last == null ? -1 : MarkerFlip.indexOf(readingOrder, last);
		Marker to = at >= 0 && isUnder(readingOrder.get(at)) ? MarkerFlip.step(readingOrder, at, direction)
			: MarkerFlip.stepFrom(readingOrder, camera.worldX(x()), camera.worldZ(y()), direction);
		center(to);
		active = true;
		on = steppedTo = to.id();
		stepped = true;
		movedAt = 0; // its name is read right away
		return to;
	}

	/** True once after each move, when the crosshair has rested a moment: time to read out what's under it. */
	boolean rested(long now) {
		if (!active || movedAt == 0 || now - movedAt < REST_MILLIS) return false;
		movedAt = 0;
		return true;
	}

	private void center(Marker marker) {
		camera.centerOn(marker.x() + 0.5, marker.z() + 0.5, visibleLeft.getAsInt());
	}
}
