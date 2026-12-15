package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;

/**
 * How a marker looks on a map, decided once for the atlas, the minimap and Export Map: how bright its icon is (a
 * checked-off to-do is dimmed, a hovered marker darkened a little), whether it carries a to-do checkbox, and whether
 * its name is lettered faintly. Each of them draws it in its own way from this. Free of game classes, so it can be
 * tested.
 *
 * @param brightness how much of the icon's color is kept, 0 to 1
 * @param badge      the to-do checkbox to draw by the icon, or null for none
 * @param faintName  the name goes in soft ink rather than full ink
 */
public record MarkerLook(float brightness, Marker.@org.jspecify.annotations.Nullable Task badge, boolean faintName) {
	/** A checked-off to-do's icon keeps this much of its color. */
	static final float DONE = 0.6F;
	/** A hovered marker's icon keeps this much. */
	static final float HOVERED = 0.85F;
	/** How opaque the paper outline round an icon is (0-255). */
	public static final int HALO_ALPHA = 0xD0;

	/** The to-do checkbox: 9 pixels square, a paper rim, an ink box and paper inside, with this tick when it's done. */
	public static final int BADGE_SIZE = 9;
	public static final int CHECK = 0xFF2E7D32;
	/** The tick's pixels, {x, y} inside the ink box. */
	public static final int[][] CHECK_PIXELS = {{1, 3}, {2, 4}, {2, 3}, {3, 3}, {3, 2}, {4, 2}, {4, 1}, {5, 1}};

	public static MarkerLook of(Marker marker, boolean hovered) {
		boolean done = marker.task() == Marker.Task.DONE;
		float brightness = (hovered ? HOVERED : 1.0F) * (done ? DONE : 1.0F);
		return new MarkerLook(brightness, marker.isTodo() ? marker.task() : null, done);
	}
}
