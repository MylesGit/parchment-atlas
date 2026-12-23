package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Markers;
import org.jspecify.annotations.Nullable;

/**
 * Which notice the atlas's notice strip shows: the newest, but a plain one never wipes out one that can still be
 * clicked (an Undo). That one waits behind it, keeping the time it had left, and comes back when the new one is done.
 *
 * <p>Methods take the time and the step undo would take back now, so the board needs no clock and no atlas.
 */
final class NoticeBoard {
	private @Nullable Notice newest;
	/** A clickable notice that {@link #newest}, or a plain one before it, came in front of. */
	private @Nullable Notice waiting;

	void show(Notice next, long now, Markers.@Nullable Step nextUndo) {
		Notice before = current(now, nextUndo);
		if (next.clickable()) waiting = null;
		else if (before != null && before.clickable()) waiting = before.until(before.until() + (next.until() - now));
		newest = next;
	}

	/** The notice to show now, or null when there's none. */
	@Nullable Notice current(long now, Markers.@Nullable Step nextUndo) {
		if (newest != null && newest.live(now, nextUndo)) return newest;
		return waiting != null && waiting.live(now, nextUndo) ? waiting : null;
	}

	/** Keeps a notice up until at least this time, while the mouse is on it. Does nothing for one that isn't on the board. */
	void keep(Notice notice, long until) {
		if (notice.until() >= until) return;
		if (notice == newest) newest = notice.until(until);
		else if (notice == waiting) waiting = notice.until(until);
	}

	/** Takes a notice off the board, once it has been clicked or closed. */
	void remove(Notice notice) {
		if (notice == newest) newest = null;
		else if (notice == waiting) waiting = null;
	}
}
