package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Markers;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A message in the atlas's notice strip: what it says, what clicking it does (undo, open the export folder, go to
 * a death...; null when it can't be clicked) and until when it shows.
 *
 * @param undoes for a notice that offers to undo something, the step it means; null for any other notice
 */
record Notice(Component message, @Nullable Runnable onClick, long until, Markers.@Nullable Step undoes) {
	/** A notice shown for {@code millis}, stretched or shortened by Options > Accessibility > Notification Time. */
	static Notice timed(Component message, @Nullable Runnable onClick, long millis) {
		return new Notice(message, onClick, System.currentTimeMillis() + Math.round(millis * VanillaOptions.notificationTime()), null);
	}

	/** A hint that shows for as long as its situation lasts, and can't be clicked. */
	static Notice hint(Component message) {
		return new Notice(message, null, Long.MAX_VALUE, null);
	}

	/** The same notice, offering to undo {@code step}. */
	Notice undoing(Markers.@Nullable Step step) {
		return new Notice(message, onClick, until, step);
	}

	Notice until(long time) {
		return new Notice(message, onClick, time, undoes);
	}

	/**
	 * Whether it still shows: its time isn't up and, if it offers an undo, that step is still the latest one
	 * ({@code nextUndo}). Once it's been undone, or something else was done since, a click would undo the wrong thing.
	 */
	boolean live(long now, Markers.@Nullable Step nextUndo) {
		return now < until && (undoes == null || undoes == nextUndo);
	}

	boolean clickable() {
		return onClick != null;
	}
}
