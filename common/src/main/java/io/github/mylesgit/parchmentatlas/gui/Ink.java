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

	/** A page's title in large lettering, or in the game's font where it can't be lettered, centered on {@code mid}. */
	static void title(GuiGraphicsExtractor g, Font font, String title, int mid, int top) {
		if (MapLabels.letters(title)) writeLarge(g, title, mid - MapLettering.width(title), top, Theme.ink());
		else g.text(font, title, mid - font.width(title) / 2, top + 4, Theme.ink(), false);
	}

	/** The small diamond in the middle of a title's flourish, centered on (x, y). */
	static void diamond(GuiGraphicsExtractor g, int x, int y, int ink) {
		for (int k = 0; k < 3; k++) {
			g.fill(x - 2 + k, y - k, x + 3 - k, y - k + 1, ink);
			g.fill(x - 2 + k, y + k, x + 3 - k, y + k + 1, ink);
		}
	}

	/** A box to tick, 9 by 8 pixels, drawn by hand: its corners are left open. */
	static void box(GuiGraphicsExtractor g, int x, int y, int ink) {
		g.fill(x + 1, y, x + 8, y + 1, ink);
		g.fill(x + 1, y + 7, x + 8, y + 8, ink);
		g.fill(x, y + 1, x + 1, y + 7, ink);
		g.fill(x + 8, y + 1, x + 9, y + 7, ink);
	}

	/** The X that ticks a {@link #box}, just past the box's corners, like the X on a treasure map. */
	static void cross(GuiGraphicsExtractor g, int x, int y, int ink) {
		for (int k = 0; k < 10; k++) {
			g.fill(x - 1 + k, y - 1 + k, x + k, y + k, ink);
			g.fill(x + 9 - k, y - 1 + k, x + 10 - k, y + k, ink);
		}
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
