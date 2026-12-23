package io.github.mylesgit.parchmentatlas.gui;

import java.util.function.BooleanSupplier;

/**
 * Keeps the key that opened a screen or a text box from acting there too. The game sends a key press and then the letter
 * it types, and more of both while the key is held. When the press opens something, those would land in it: N on the map
 * would start every new marker's name with an "n", and Enter held on the editor's Done would add another marker to the map.
 *
 * <p>A screen handles keys that may lead somewhere else inside {@link #handle}, and the place they lead to makes an
 * {@code OpeningKey} when it opens. Until that key is let go, its presses and letters are left out; any other key works
 * as usual, so nothing typed quickly afterwards is lost.
 */
final class OpeningKey {
	/** No key: not a code any key has. */
	private static final int NONE = Integer.MIN_VALUE;

	/** The key being handled right now, if any. */
	private static int handling = NONE;

	/** The key that opened the screen or box, until it's let go. */
	private int held = handling;
	/** The key pressed last: the one the next letter comes from. */
	private int last = held;

	/** Runs what a key press does, so that a screen or text box it opens knows the key. */
	static boolean handle(int key, BooleanSupplier action) {
		handling = key;
		try {
			return action.getAsBoolean();
		} finally {
			handling = NONE;
		}
	}

	/** A key was pressed, or repeats because it's held. */
	void pressed(int key) {
		last = key;
	}

	void released(int key) {
		if (key == held) held = NONE;
	}

	/** Whether the latest press, or a letter arriving now, comes from the key that opened the screen or box, still held. */
	boolean repeats() {
		return held != NONE && last == held;
	}
}
