package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** The strip of parchment at the bottom of the atlas's page that shows a {@link Notice}, and where it was last drawn. */
final class NoticeStrip {
	private @Nullable Notice shown;
	/** Where the strip was drawn, {x, y, w, h}. Only means something while {@link #shown} isn't null. */
	private int[] box = new int[4];

	/**
	 * The room there is for the strip, in book space.
	 *
	 * @param left     the visible map's left edge; the strip is centered between it and {@code right}
	 * @param gapLeft  where the scale bar ends: on the bottom line the strip has to fit between it and {@code gapRight}
	 * @param gapRight where the zoom buttons begin
	 * @param bottom   the bottom line
	 * @param above    a line clear of the scale bar and the zoom buttons, for a strip that doesn't fit between them
	 */
	record Room(int left, int right, int gapLeft, int gapRight, int bottom, int above) {
	}

	void hide() {
		shown = null;
	}

	/** Draws a notice, highlighted when it can be clicked and the mouse is on it, and a mode's hint in a second strip above. */
	void draw(GuiGraphicsExtractor g, Font font, Notice notice, @Nullable Component hint, Room room, double mouseX, double mouseY) {
		int[] at = boxFor(font, notice.message(), room, room.bottom());
		if (at[0] < room.gapLeft() || at[0] + at[2] > room.gapRight()) at = boxFor(font, notice.message(), room, room.above());
		shown = notice;
		box = at;
		drawPaper(g, font, notice.message(), at, clickableAt(mouseX, mouseY) != null);
		if (hint != null) drawPaper(g, font, hint, boxFor(font, hint, room, at[1] - 4), false);
	}

	/** The notice at this spot of the book, if it does something when clicked. */
	@Nullable Notice clickableAt(double x, double y) {
		if (shown == null || !shown.clickable()) return null;
		return x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3] ? shown : null;
	}

	/** Where a strip with this message goes: centered in the room, its bottom at {@code bottom}. Long messages wrap. */
	private static int[] boxFor(Font font, Component message, Room room, int bottom) {
		List<FormattedCharSequence> lines = font.split(message, Math.max(40, room.right() - room.left() - 16));
		int textW = 0;
		for (FormattedCharSequence line : lines) textW = Math.max(textW, font.width(line));
		int w = textW + 12, h = lines.size() * 10 + 4;
		return new int[]{(room.left() + room.right() - w) / 2, bottom - h, w, h};
	}

	private static void drawPaper(GuiGraphicsExtractor g, Font font, Component message, int[] box, boolean hovered) {
		int x = box[0], y = box[1], w = box[2], h = box[3];
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.panelBorder());
		g.fill(x, y, x + w, y + h, Theme.panel());
		if (hovered) g.fill(x, y, x + w, y + h, Theme.hover());
		int ty = y + 3;
		for (FormattedCharSequence line : font.split(message, Math.max(40, w - 12))) {
			g.text(font, line, x + 6, ty, Theme.ink(), false);
			ty += 10;
		}
	}
}
