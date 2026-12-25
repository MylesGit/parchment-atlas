package io.github.mylesgit.parchmentatlas.data;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * One atlas's markers, by dimension, and every way they change. Changes you make (adding, editing, deleting,
 * checking to-dos off, importing a marker file, merging a shared map) go on the undo history; automatic ones (death
 * markers, loading the file) don't, so undo never touches something you didn't do. Readers get read-only lists.
 *
 * <p>Each history step stores markers before and after, matched by id, so undo works even if other markers changed in
 * between. Other changes to the atlas that can be taken back (adding a shared map, using an earlier atlas) go on the
 * same history as an {@link Other} step, so undo always takes back the latest thing you did. Undoing an edit only
 * changes a marker that's still there: a marker removed some other way (an old death marker cleared by "latest death
 * only") stays gone. The history is kept for the play session only.
 */
public final class Markers {
	/** How many changes can be undone. */
	static final int LIMIT = 100;

	/**
	 * What a change did, which is also how the undo and redo notices word it. {@code MAKE_TODO} turns a plain marker
	 * into a to-do and {@code MAKE_PLAIN} a to-do back into a plain marker; {@code CHECK} and {@code REOPEN} mark a
	 * to-do done and open again.
	 */
	public enum Kind { ADD, DELETE, EDIT, MAKE_TODO, MAKE_PLAIN, CHECK, REOPEN, IMPORT }

	/** One step of the history. */
	public sealed interface Step permits Change, Other {
	}

	/**
	 * Something other than a marker change. It can be undone but not redone.
	 *
	 * @param takeBack  undoes it; false if there was nothing left to take back
	 * @param undoneKey the message that says it was undone
	 */
	public record Other(BooleanSupplier takeBack, String undoneKey) implements Step {
	}

	/**
	 * A change to markers. For one marker, {@code before} is null for an add and {@code after} is null for a
	 * delete. An {@link Kind#IMPORT} adds every marker in {@code batch} at once; {@code after} is its first marker.
	 */
	public record Change(Kind kind, Identifier dimension, @Nullable Marker before, @Nullable Marker after,
	                     Map<Identifier, List<Marker>> batch) implements Step {
		/** The marker this change is about, for messages and for bringing it into view. */
		public Marker subject() {
			return after != null ? after : before;
		}

		/** How many markers the change is about. */
		public int count() {
			if (batch.isEmpty()) return 1;
			int n = 0;
			for (List<Marker> list : batch.values()) n += list.size();
			return n;
		}
	}

	private final Map<Identifier, List<Marker>> markers = new HashMap<>();
	private final ArrayDeque<Step> undo = new ArrayDeque<>();
	private final ArrayDeque<Change> redo = new ArrayDeque<>();
	private boolean dirty;
	private int version;

	// ---- reading ------------------------------------------------------------------------------------------------------

	/** A dimension's markers, read-only (empty if it has none). */
	public List<Marker> in(Identifier dimension) {
		List<Marker> list = markers.get(dimension);
		return list == null ? List.of() : Collections.unmodifiableList(list);
	}

	/** The dimensions that have at least one marker. */
	public Set<Identifier> dimensions() {
		Set<Identifier> with = new LinkedHashSet<>();
		markers.forEach((dimension, list) -> { if (!list.isEmpty()) with.add(dimension); });
		return with;
	}

	/** Goes up whenever a marker anywhere is added, changed or removed, so readers can tell what they made from the lists still holds. */
	public int version() {
		return version;
	}

	/** A copy of every dimension's markers, e.g. for a marker file. */
	public Map<Identifier, List<Marker>> snapshot() {
		Map<Identifier, List<Marker>> copy = new HashMap<>();
		markers.forEach((dimension, list) -> copy.put(dimension, List.copyOf(list)));
		return copy;
	}

	// ---- changes you make (undoable) ------------------------------------------------------------------------------------

	public void add(Identifier dimension, Marker marker) {
		list(dimension).add(marker);
		changed();
		record(new Change(Kind.ADD, dimension, null, marker, Map.of()));
	}

	public void delete(Identifier dimension, Marker marker) {
		remove(dimension, marker);
		record(new Change(Kind.DELETE, dimension, marker, null, Map.of()));
	}

	/** Replaces a marker (same id) with an edited version; nothing is recorded if nothing changed or it's gone. */
	public void edit(Identifier dimension, Marker before, Marker after) {
		if (before.equals(after) || !replace(dimension, after)) return;
		record(new Change(editKind(before, after), dimension, before, after, Map.of()));
	}

	/** What an edit did: one of the to-do changes if the to-do state is all that changed, otherwise a plain edit. */
	private static Kind editKind(Marker before, Marker after) {
		if (before.task() == after.task() || !before.withTask(after.task()).equals(after)) return Kind.EDIT;
		return switch (after.task()) {
			case NONE -> Kind.MAKE_PLAIN;
			case OPEN -> before.isTodo() ? Kind.REOPEN : Kind.MAKE_TODO;
			case DONE -> Kind.CHECK;
		};
	}

	/**
	 * Adds the markers from a marker file or shared map that aren't here yet (see {@link MarkerShare#newOnes}), as one
	 * undo step. Returns what was added, by dimension (empty if nothing was new).
	 */
	public Map<Identifier, List<Marker>> importNew(Map<Identifier, List<Marker>> incoming) {
		Map<Identifier, List<Marker>> added = new LinkedHashMap<>();
		for (Map.Entry<Identifier, List<Marker>> e : incoming.entrySet()) {
			List<Marker> list = list(e.getKey());
			List<Marker> fresh = MarkerShare.newOnes(list, e.getValue());
			if (fresh.isEmpty()) continue;
			list.addAll(fresh);
			added.put(e.getKey(), List.copyOf(fresh));
			changed();
		}
		if (!added.isEmpty()) {
			Map.Entry<Identifier, List<Marker>> first = added.entrySet().iterator().next();
			record(new Change(Kind.IMPORT, first.getKey(), null, first.getValue().getFirst(), Map.copyOf(added)));
		}
		return added;
	}

	/** Puts something you just did that isn't a marker change on the history (see {@link Other}). */
	public void recordOther(BooleanSupplier takeBack, String undoneKey) {
		record(new Other(takeBack, undoneKey));
	}

	// ---- automatic changes (not undoable) --------------------------------------------------------------------------------

	/** Adds a death marker; with {@code latestOnly}, every other death marker goes first. */
	public void addDeath(Identifier dimension, Marker marker, boolean latestOnly) {
		if (latestOnly) for (List<Marker> list : markers.values()) if (list.removeIf(Marker::death)) changed();
		list(dimension).add(marker);
		changed();
	}

	/**
	 * Takes back markers added by {@link #importNew}, e.g. when a shared map is taken back out with its chunks. Its
	 * history step goes too, so a later undo doesn't take it back a second time.
	 */
	public void takeBack(Map<Identifier, List<Marker>> added) {
		removeAll(added);
		undo.removeIf(s -> s instanceof Change c && c.kind() == Kind.IMPORT && c.batch().equals(added));
		redo.removeIf(c -> c.kind() == Kind.IMPORT && c.batch().equals(added));
	}

	private void removeAll(Map<Identifier, List<Marker>> added) {
		added.forEach((dimension, list) -> list.forEach(m -> remove(dimension, m)));
	}

	/** Puts a marker read from the markers file in place. */
	void load(Identifier dimension, Marker marker) {
		list(dimension).add(marker);
		version++;
	}

	/** Drops everything loaded, e.g. when the file turned out to be unreadable halfway through. */
	void clear() {
		markers.clear();
		version++;
	}

	// ---- history -----------------------------------------------------------------------------------------------------

	public @Nullable Step nextUndo() {
		return undo.peekLast();
	}

	public @Nullable Change nextRedo() {
		return redo.peekLast();
	}

	/**
	 * Takes back the latest step; returns it, or null if there's nothing to undo. An {@link Other} step with nothing
	 * left to take back is passed over for the one before it.
	 */
	public @Nullable Step undo() {
		while (true) {
			switch (undo.pollLast()) {
				case null -> {
					return null;
				}
				case Other other -> {
					if (other.takeBack().getAsBoolean()) return other;
				}
				case Change change -> {
					if (change.kind() == Kind.IMPORT) removeAll(change.batch());
					else apply(change.dimension(), change.after(), change.before());
					redo.addLast(change);
					return change;
				}
			}
		}
	}

	/** Does the latest undone change again; returns it, or null if there's nothing to redo. */
	public @Nullable Change redo() {
		Change change = redo.pollLast();
		if (change == null) return null;
		if (change.kind() == Kind.IMPORT) change.batch().forEach((dimension, list) -> list.forEach(m -> put(dimension, m)));
		else apply(change.dimension(), change.before(), change.after());
		undo.addLast(change);
		return change;
	}

	private void record(Step step) {
		undo.addLast(step);
		while (undo.size() > LIMIT) undo.removeFirst();
		redo.clear();
	}

	/**
	 * Turns a marker from one state into another, matched by id: gone ({@code to} null), back ({@code from} null), or
	 * edited, which only touches a marker that's still there.
	 */
	private void apply(Identifier dimension, @Nullable Marker from, @Nullable Marker to) {
		if (to == null) {
			if (from != null) remove(dimension, from);
		} else if (from == null) {
			put(dimension, to);
		} else {
			replace(dimension, to);
		}
	}

	// ---- saving ------------------------------------------------------------------------------------------------------

	/** Whether anything changed since the last {@link #markSaved}. */
	public boolean isDirty() {
		return dirty;
	}

	public void markDirty() {
		dirty = true;
	}

	public void markSaved() {
		dirty = false;
	}

	// ---- the lists ---------------------------------------------------------------------------------------------------

	private List<Marker> list(Identifier dimension) {
		return markers.computeIfAbsent(dimension, d -> new ArrayList<>());
	}

	private void changed() {
		dirty = true;
		version++;
	}

	/** Adds a marker back unless one with its id is already there. */
	private void put(Identifier dimension, Marker marker) {
		List<Marker> list = list(dimension);
		for (Marker m : list) if (m.id().equals(marker.id())) return;
		list.add(marker);
		changed();
	}

	/** Replaces the marker with {@code replacement}'s id; returns false (and does nothing) if it's gone. */
	private boolean replace(Identifier dimension, Marker replacement) {
		List<Marker> list = markers.get(dimension);
		if (list == null) return false;
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).id().equals(replacement.id())) {
				list.set(i, replacement);
				changed();
				return true;
			}
		}
		return false;
	}

	private void remove(Identifier dimension, Marker marker) {
		List<Marker> list = markers.get(dimension);
		if (list != null && list.removeIf(m -> m.id().equals(marker.id()))) changed();
	}
}
