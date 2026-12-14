package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A message in the atlas's notice strip: what it says, what clicking it does (undo, open the export folder, go to
 * a death...; null when it can't be clicked) and until when it shows.
 */
record Notice(Component message, @Nullable Runnable onClick, long until) {
	/** A notice shown for {@code millis}, stretched or shortened by Options > Accessibility > Notification Time. */
	static Notice timed(Component message, @Nullable Runnable onClick, long millis) {
		return new Notice(message, onClick, System.currentTimeMillis() + Math.round(millis * VanillaOptions.notificationTime()));
	}

	/** A hint that shows for as long as its situation lasts, and can't be clicked. */
	static Notice hint(Component message) {
		return new Notice(message, null, Long.MAX_VALUE);
	}

	boolean live(long now) {
		return now < until;
	}

	boolean clickable() {
		return onClick != null;
	}
}
