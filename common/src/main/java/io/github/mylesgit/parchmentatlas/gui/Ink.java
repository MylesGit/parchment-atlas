package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Writing and small drawings in ink on the atlas's pages. */
final class Ink {
	private Ink() {
	}

	/** Text shortened with "…" to fit a width in the game's font. */
	static String fit(Font font, String text, int maxW) {
		if (font.width(text) <= maxW) return text;
		return font.plainSubstrByWidth(text, maxW - font.width("…")).stripTrailing() + "…";
	}

	/** A word as a page writes it: all small capitals where it's lettered, as it's written in the game's font. */
	static String word(Component text) {
		String written = text.getString(), small = written.toLowerCase(Locale.ROOT);
		return MapLabels.letters(small) ? small : written;
	}

	/** Width of text in the atlas's lettering, or in the game's font where it can't be lettered. */
	static int width(Font font, String text) {
		return MapLabels.letters(text) ? MapLettering.width(text) : font.width(text);
	}

	/** Text in the atlas's lettering, or in the game's font (on the same baseline) where it can't be lettered. Returns its width. */
	static int write(GuiGraphicsExtractor g, Font font, String text, int x, int y, int ink) {
		if (MapLabels.drawAt(g, text, x, y, ink)) return MapLettering.width(text);
		g.text(font, text, x, y, ink, false);
		return font.width(text);
	}

	/** Lettering at twice the size, for text {@link MapLabels#letters} says can be lettered. */
	static void writeLarge(GuiGraphicsExtractor g, String text, int x, int y, int ink) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(2.0F, 2.0F);
		MapLabels.drawAt(g, text, 0, 0, ink);
		g.pose().popMatrix();
	}

	/** Faint ink, for ruled lines and things that are off. */
	static int faint(int alpha) {
		return (Theme.inkSoft() & 0xFFFFFF) | (alpha << 24);
	}

	/** A small drawing, given as rows of pixels: inked where there's a {@code #}. */
	static void shape(GuiGraphicsExtractor g, String[] rows, int x, int y, int ink) {
		for (int r = 0; r < rows.length; r++) {
			for (int c = 0; c < rows[r].length(); c++) {
				if (rows[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, ink);
			}
		}
	}
}
