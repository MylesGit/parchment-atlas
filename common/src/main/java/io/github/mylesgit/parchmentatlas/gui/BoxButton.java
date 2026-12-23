package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.version.PageButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.function.IntSupplier;

/**
 * A word lettered in a hand-drawn ink box with open corners, like the marker editor's To-do box: its Delete, Cancel and
 * Done, and the answers of {@link DiscardPrompt}. Hovered or focused, the box is inked over a second time and gets
 * thicker: a fill would show the lettering's paper halo as a pale patch.
 */
class BoxButton extends PageButton {
	static final int HEIGHT = 15;
	private static final int PAD = 6;

	private final IntSupplier ink;

	/** @param ink the color to draw it in now: it follows the theme */
	BoxButton(int x, int y, int width, Component word, IntSupplier ink, OnPress onPress) {
		super(x, y, width, HEIGHT, word, onPress);
		this.ink = ink;
	}

	/** How wide a button with this word is. A narrower one has less room around its word. */
	static int width(Font font, Component word) {
		return Ink.width(font, Ink.word(word)) + 2 * PAD;
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
		int color = ink.getAsInt();
		int thick = isHovered() || isFocused() ? 2 : 1;
		g.fill(x0 + 1, y0, x1 - 1, y0 + thick, color);
		g.fill(x0 + 1, y1 - thick, x1 - 1, y1, color);
		g.fill(x0, y0 + 1, x0 + thick, y1 - 1, color);
		g.fill(x1 - thick, y0 + 1, x1, y1 - 1, color);
		String word = Ink.word(getMessage());
		// Small capitals stand on the bottom five of a line's seven pixels, so they go a pixel up to look centered.
		Font font = Minecraft.getInstance().font;
		Ink.write(g, font, word, x0 + (getWidth() - Ink.width(font, word)) / 2, y0 + (HEIGHT - 7) / 2 - (MapLabels.letters(word) ? 1 : 0), color);
	}
}
