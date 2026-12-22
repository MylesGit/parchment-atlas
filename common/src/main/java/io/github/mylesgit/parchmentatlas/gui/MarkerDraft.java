package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.function.Predicate;

/**
 * A marker as it's being written in the marker editor, before it's saved: the text in every box as typed, the icon
 * and whether it's a to-do. It decides which coordinates can be read, splits pasted ones over X, Y and Z, says
 * whether anything was really changed, and makes the finished marker. The editor only shows it and passes typing on.
 *
 * <p>The height follows one rule. A height that was typed or pasted is kept. Otherwise a marker that stays put has
 * the height the editor opened with, and one that moved, or whose height was cleared, takes the ground's height at
 * its spot: none where the ground isn't known (the Nether, another dimension, chunks the game hasn't loaded), rather
 * than one from somewhere else.
 */
final class MarkerDraft {
	/** The boxes a marker's spot is typed in. */
	enum Axis {
		X, Y, Z
	}

	/** The height of the ground at a spot in the marker's dimension, or empty where it isn't known. */
	@FunctionalInterface
	interface Ground {
		OptionalInt at(int x, int z);
	}

	/** Everything the player can change, to tell a changed draft from one that was only looked at. */
	private record Contents(String name, String note, Identifier icon, boolean colored, Marker.Task task, Map<Axis, String> spot) {
	}

	private final @Nullable Marker existing;
	/** Where the marker was when the draft was opened, and the height it was shown with. */
	private final int startX, startZ;
	private final OptionalInt startY;
	private final Ground ground;
	private final Predicate<Identifier> hasColored;
	private final Contents opened;

	private String name, note;
	private Identifier icon;
	private boolean colored;
	private Marker.Task task;
	private final Map<Axis, String> spot = new EnumMap<>(Axis.class);
	/** The height was typed or pasted (or cleared), so it no longer follows the ground when the marker moves. */
	private boolean heightTyped;

	private MarkerDraft(@Nullable Marker existing, int x, int z, OptionalInt y, Identifier icon, boolean colored, Ground ground, Predicate<Identifier> hasColored) {
		this.existing = existing;
		this.startX = x;
		this.startZ = z;
		this.startY = y.isPresent() ? y : ground.at(x, z);
		this.ground = ground;
		this.hasColored = hasColored;
		this.name = existing == null ? "" : existing.label();
		this.note = existing == null ? "" : existing.note();
		this.icon = icon;
		this.colored = colored;
		this.task = existing == null ? Marker.Task.NONE : existing.task();
		spot.put(Axis.X, Integer.toString(x));
		spot.put(Axis.Y, startY.isPresent() ? Integer.toString(startY.getAsInt()) : "");
		spot.put(Axis.Z, Integer.toString(z));
		this.opened = contents();
	}

	/** @param hasColored whether an icon comes in the colored style: a marker isn't saved as colored if its icon doesn't */
	static MarkerDraft of(Marker marker, Ground ground, Predicate<Identifier> hasColored) {
		return new MarkerDraft(marker, marker.x(), marker.z(), marker.y(), marker.icon(), marker.colored(), ground, hasColored);
	}

	/**
	 * A new marker at a spot.
	 *
	 * @param y    the height to give it (where the player stands), or empty for the ground's
	 * @param look the icon and style it starts on
	 */
	static MarkerDraft at(int x, OptionalInt y, int z, RecentMarkers.Entry look, Ground ground, Predicate<Identifier> hasColored) {
		return new MarkerDraft(null, x, z, y, look.icon(), look.colored(), ground, hasColored);
	}

	// ---- what's written ----------------------------------------------------------------------------------------

	/** The marker being edited, or null for a new one. */
	@Nullable Marker existing() {
		return existing;
	}

	String name() {
		return name;
	}

	void name(String text) {
		name = text;
	}

	String note() {
		return note;
	}

	void note(String text) {
		note = text;
	}

	Identifier icon() {
		return icon;
	}

	void icon(Identifier id) {
		icon = id;
	}

	/** Whether the Colored style is picked, also while the icon only has one style. */
	boolean colored() {
		return colored;
	}

	void colored(boolean picked) {
		colored = picked;
	}

	/** The icon and style the marker is saved with. */
	RecentMarkers.Entry look() {
		return new RecentMarkers.Entry(icon, colored && hasColored.test(icon));
	}

	boolean isTodo() {
		return task != Marker.Task.NONE;
	}

	/** Makes it an open to-do, or no to-do. */
	void toggleTodo() {
		task = isTodo() ? Marker.Task.NONE : Marker.Task.OPEN;
	}

	// ---- the spot ----------------------------------------------------------------------------------------------

	String text(Axis axis) {
		return spot.get(axis);
	}

	/**
	 * Takes what was typed in a coordinate box. Coordinates pasted into one box together ("x y z", "x z" or a shared
	 * "Name (x, z)") go into all three, and the shared name into a name that's still blank: then this returns true,
	 * and the boxes have to be filled in again from the draft.
	 */
	boolean type(Axis axis, String text) {
		if (text.equals(spot.get(axis))) return false;
		if (text.strip().matches(".*[\\s,(].*")) {
			MarkerShare.Shared shared = MarkerShare.parseShared(text);
			int[] pasted = shared != null ? new int[]{shared.x(), shared.z()} : CoordinateQuery.parseWithHeight(text);
			if (pasted != null) {
				spot.put(Axis.X, Integer.toString(pasted[0]));
				spot.put(Axis.Y, pasted.length > 2 ? Integer.toString(pasted[2]) : "");
				spot.put(Axis.Z, Integer.toString(pasted[1]));
				heightTyped = true;
				if (shared != null && name.isBlank()) name = shared.name();
				return true;
			}
		}
		spot.put(axis, text);
		if (axis == Axis.Y) heightTyped = true;
		return false;
	}

	/** Whether a box holds a whole number, or for Y nothing at all (the ground's height). */
	boolean readable(Axis axis) {
		return axis == Axis.Y && spot.get(axis).isBlank() || number(axis).isPresent();
	}

	/** The first box that can't be read, or null when the marker can be saved. */
	@Nullable Axis unreadable() {
		for (Axis axis : Axis.values()) if (!readable(axis)) return axis;
		return null;
	}

	/** Where the marker is now: as typed, or where it started while X or Z can't be read. */
	int x() {
		return spotReadable() ? number(Axis.X).getAsInt() : startX;
	}

	int z() {
		return spotReadable() ? number(Axis.Z).getAsInt() : startZ;
	}

	private boolean spotReadable() {
		return readable(Axis.X) && readable(Axis.Z);
	}

	private OptionalInt number(Axis axis) {
		String text = spot.get(axis).strip().replace("~", "");
		try {
			return OptionalInt.of(Integer.parseInt(text));
		} catch (NumberFormatException e) {
			return OptionalInt.empty();
		}
	}

	// ---- the result --------------------------------------------------------------------------------------------

	/**
	 * Whether anything is different from when the draft was opened. The height shown for a marker that has none (the
	 * ground's) isn't a change by itself.
	 */
	boolean changed() {
		return !contents().equals(opened);
	}

	/** The marker as written: the one being edited with its new contents, or a new one. Only once every box is {@link #readable}. */
	Marker finished() {
		if (unreadable() != null) throw new IllegalStateException("Can't read " + unreadable() + ": " + spot);
		RecentMarkers.Entry look = look();
		Marker marker = existing != null
			? existing.edited(x(), z(), look.icon(), name.strip(), look.colored(), task)
			: new Marker(x(), z(), look.icon(), name.strip(), look.colored()).withTask(task);
		return marker.withNote(line(note)).withY(height());
	}

	private OptionalInt height() {
		if (heightTyped && number(Axis.Y).isPresent()) return number(Axis.Y);
		boolean moved = x() != startX || z() != startZ;
		return !moved && !heightTyped && startY.isPresent() ? startY : ground.at(x(), z());
	}

	private Contents contents() {
		Map<Axis, String> typed = new EnumMap<>(Axis.class);
		spot.forEach((axis, text) -> typed.put(axis, text.strip()));
		return new Contents(name.strip(), line(note), icon, colored && hasColored.test(icon), task, typed);
	}

	/** A note as it's saved: on one line. */
	private static String line(String text) {
		return text.replace('\n', ' ').strip();
	}
}
