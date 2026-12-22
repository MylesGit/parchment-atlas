package io.github.mylesgit.parchmentatlas.gui;

import java.util.function.BooleanSupplier;

/**
 * Keeps the letter of the key that opened a text box out of the box. The game sends a key press and then the letter it
 * types, and more of both while the key is held. When the press opens a text box, those letters would land in it: N on
 * the map would start every new marker's name with an "n".
 *
 * <p>A screen handles keys that may open a text box inside {@link #handle}, and makes an {@code OpeningKey} with the
 * box. Until that key is let go its letters are left out; any other key types as usual, so nothing typed quickly
 * afterwards is lost.
 */
final class OpeningKey {
	/** No key: not a code any key has. */
	private static final int NONE = Integer.MIN_VALUE;

	/** The key being handled right now, if any. */
	private static int handling = NONE;

	/** The key that opened the box, until it's let go. */
	private int held = handling;
	/** The key pressed last: the one the next letter comes from. */
	private int last = held;

	/** Runs what a key press does, so that a text box it opens knows the key. */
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

	/** Whether a letter arriving now comes from the key that opened the box. */
	boolean typesLetter() {
		return held != NONE && last == held;
	}
}
