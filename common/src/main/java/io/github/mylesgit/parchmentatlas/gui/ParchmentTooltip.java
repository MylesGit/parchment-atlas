package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Tooltips drawn as a slip of parchment with an ink outline, instead of Minecraft's dark purple box, so hovering the
 * atlas never shows vanilla UI on the page. Placed like vanilla tooltips: to the lower right of the cursor, flipped
 * to the left near the right edge and kept on screen. Draw it last, after everything it should cover.
 * <p>
 * Lines are drawn in {@link Theme#ink()}; give secondary lines {@link Theme#tooltipSoft()} with
 * {@code withColor}. The first line is the title: when there are more, a faint rule and a little space follow it.
 */
public final class ParchmentTooltip {
	private static final int PAD = 4, LINE_H = 10, TITLE_GAP = 2;
	/** How far above the cursor a tooltip starts. */
	private static final int RISE = 12;

	private ParchmentTooltip() {
	}

	public static void draw(GuiGraphicsExtractor g, Font font, Component text, int mouseX, int mouseY, int screenW, int screenH) {
		draw(g, font, List.of(text.getVisualOrderText()), mouseX, mouseY, screenW, screenH);
	}

	/** Draws the tooltip beside the cursor but wholly above {@code bottom}, so it doesn't cover what's there. */
	static void drawAbove(GuiGraphicsExtractor g, Font font, List<FormattedCharSequence> lines, int mouseX, int bottom, int screenW, int screenH) {
		draw(g, font, lines, mouseX, bottom - height(lines.size()) + RISE, screenW, screenH);
	}

	private static int height(int lines) {
		return 8 + (lines - 1) * LINE_H + (lines > 1 ? TITLE_GAP : 0) + 2 * PAD;
	}

	public static void draw(GuiGraphicsExtractor g, Font font, List<FormattedCharSequence> lines, int mouseX, int mouseY, int screenW, int screenH) {
		if (lines.isEmpty()) return;
		int textW = 0;
		for (FormattedCharSequence line : lines) textW = Math.max(textW, font.width(line));
		if (textW == 0) return;
		int w = textW + 2 * PAD, h = height(lines.size());

		int x = mouseX + 12, y = mouseY - RISE;
		if (x + w > screenW - 2) x = Math.max(2, mouseX - 12 - w);
		y = Math.max(2, Math.min(y, screenH - h - 2));

		// Soft shadow, ink outline, paper, then a lighter top edge and darker bottom edge.
		g.fill(x + 1, y + 2, x + w + 1, y + h + 1, 0x40000000);
		g.fill(x, y, x + w, y + h, Theme.tooltipBorder());
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Theme.tooltipPaper());
		g.fill(x + 1, y + 1, x + w - 1, y + 2, Theme.tooltipEdgeLight());
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, Theme.tooltipEdgeDark());

		int tx = x + PAD, ty = y + PAD;
		for (int i = 0; i < lines.size(); i++) {
			g.text(font, lines.get(i), tx, ty, Theme.ink(), false);
			if (i == 0 && lines.size() > 1) {
				g.fill(tx, ty + 9 + TITLE_GAP / 2, tx + textW, ty + 10 + TITLE_GAP / 2, Theme.hover());
				ty += TITLE_GAP;
			}
			ty += LINE_H;
		}
	}
}
