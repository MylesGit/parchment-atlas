package io.github.mylesgit.parchmentatlas.data;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;

/**
 * Undo and redo for the marker changes you make in the atlas: adding, editing, deleting, and checking to-dos off.
 * Automatic changes (death markers) aren't recorded, so undo never touches something you didn't do.
 *
 * <p>Each change is stored as the marker before and after; undoing puts back "before", redoing puts back "after".
 * Markers are matched by id, so this works even if other markers changed in between. Kept for the play session only.
 */
public final class MarkerHistory {
	/** How many changes can be undone. */
	static final int LIMIT = 100;

	public enum Kind { ADD, DELETE, EDIT, CHECK, REOPEN }

	/** One change: {@code before} is null for an add, {@code after} is null for a delete. */
	public record Change(Kind kind, Identifier dimension, @Nullable Marker before, @Nullable Marker after) {
		/** The marker this change is about, for messages. */
		public Marker subject() {
			return after != null ? after : before;
		}
	}

	private final ArrayDeque<Change> undo = new ArrayDeque<>();
	private final ArrayDeque<Change> redo = new ArrayDeque<>();

	public void add(AtlasStorage storage, Identifier dimension, Marker marker) {
		storage.addMarker(dimension, marker);
		record(new Change(Kind.ADD, dimension, null, marker));
	}

	public void delete(AtlasStorage storage, Identifier dimension, Marker marker) {
		storage.removeMarker(dimension, marker);
		record(new Change(Kind.DELETE, dimension, marker, null));
	}

	/** Replaces a marker (same id) with an edited version; nothing is recorded if nothing changed. */
	public void edit(AtlasStorage storage, Identifier dimension, Marker before, Marker after) {
		if (before.equals(after)) return;
		storage.replaceMarker(dimension, after);
		Kind kind = before.task() != after.task() && before.withTask(after.task()).equals(after)
			? (after.task() == Marker.Task.DONE ? Kind.CHECK : Kind.REOPEN)
			: Kind.EDIT;
		record(new Change(kind, dimension, before, after));
	}

	private void record(Change change) {
		undo.addLast(change);
		while (undo.size() > LIMIT) undo.removeFirst();
		redo.clear();
	}

	public @Nullable Change nextUndo() {
		return undo.peekLast();
	}

	public @Nullable Change nextRedo() {
		return redo.peekLast();
	}

	/** Reverses the latest change; returns it, or null if there's nothing to undo. */
	public @Nullable Change undo(AtlasStorage storage) {
		Change change = undo.pollLast();
		if (change == null) return null;
		apply(storage, change.dimension(), change.after(), change.before());
		redo.addLast(change);
		return change;
	}

	/** Does the latest undone change again; returns it, or null if there's nothing to redo. */
	public @Nullable Change redo(AtlasStorage storage) {
		Change change = redo.pollLast();
		if (change == null) return null;
		apply(storage, change.dimension(), change.before(), change.after());
		undo.addLast(change);
		return change;
	}

	/** Turns a marker from one state into another: gone, back, or edited (matched by id). */
	private static void apply(AtlasStorage storage, Identifier dimension, @Nullable Marker from, @Nullable Marker to) {
		if (to != null) storage.replaceMarker(dimension, to); // also puts back a marker that's gone
		else if (from != null) storage.removeMarker(dimension, from);
	}
}
