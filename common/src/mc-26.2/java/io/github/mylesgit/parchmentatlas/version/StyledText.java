package io.github.mylesgit.parchmentatlas.version;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.Optional;
import java.util.function.BiConsumer;

/** Reads a piece of text part by part. */
public final class StyledText {
	private StyledText() {
	}

	/**
	 * Passes each part of the text, with its style, to {@code part}. Returns false if the text has so many parts that
	 * the game cut it short (from 26.4 on), so what was read isn't all of it.
	 */
	public static boolean forEach(Component text, BiConsumer<Style, String> part) {
		text.visit((style, piece) -> {
			part.accept(style, piece);
			return Optional.empty();
		}, Style.EMPTY);
		return true;
	}
}
