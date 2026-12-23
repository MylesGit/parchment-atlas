package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The setup guide's last spread, how to use the atlas: each bookmark's name and key beside the bookmark itself, and
 * under them what the mouse and the main keys do.
 */
final class SetupUse {
	private static final String K = "gui.parchment_atlas.setup.use.", KEY = "gui.parchment_atlas.help.key.";
	private static final int PITCH = 12;

	private SetupUse() {
	}

	/** What a key or a mouse button does, at length and in a word or two for a narrow page. */
	private record Line(Component input, Component full, Component brief) {
		static Line of(Component input, String action) {
			return new Line(input, Component.translatable(K + action), Component.translatable(K + action + ".short"));
		}
	}

	/** @param area the writable part of the open book, see {@link AtlasScreen#pageArea} */
	static void draw(GuiGraphicsExtractor g, Font font, AtlasScreen atlas, SetupLayout l, int[] area) {
		int last = l.top();
		for (Bookmark b : Bookmark.values()) {
			int mid = atlas.bookmarkY(b);
			if (mid < 0) continue;
			last = Math.max(last, mid);
			drawBookmarkName(g, font, b, mid, b.right ? area[2] : area[0], area[4]);
		}
		int top = last + 18, room = (l.footerTop() - 2 - top - PITCH) / PITCH;
		Component minimap = HelpOverlay.boundKeyName(ParchmentAtlas.minimapKey);
		List<Line> keys = new ArrayList<>();
		keys.add(Line.of(HelpOverlay.boundKeyName(ParchmentAtlas.openKey), "open"));
		if (room >= 5 && HelpOverlay.isBound(ParchmentAtlas.minimapKey)) keys.add(Line.of(minimap, "minimap"));
		keys.add(Line.of(Component.translatable(KEY + "n"), "mark_here"));
		keys.add(Line.of(Component.translatable(K + "undo_key"), "undo"));
		keys.add(Line.of(Component.translatable(KEY + "question"), "shortcuts"));
		drawLines(g, font, "mouse", l.left(), top, l.width(), List.of(
			Line.of(Component.translatable(K + "right_click"), "menu"), Line.of(Component.translatable(K + "double_click"), "mark"),
			Line.of(Component.translatable(K + "drag"), "move"), Line.of(Component.translatable(K + "scroll"), "zoom")));
		drawLines(g, font, "keys", l.right(), top, l.width(), keys);
	}

	private static void drawBookmarkName(GuiGraphicsExtractor g, Font font, Bookmark b, int mid, int edge, int spine) {
		int ink = Theme.ink(), y = mid - 4;
		String name = Component.translatable(K + "bookmark." + b.name().toLowerCase(Locale.ROOT)).getString();
		String key = switch (b) {
			case PLAYER -> "space";
			case VISIBILITY -> "h";
			case PORTALS -> "p";
			case LOCK -> "k";
			case LIST -> "l";
			case RULER -> "r";
			case EXPORT -> "e";
			case SETTINGS -> "";
		};
		String shown = key.isEmpty() ? "" : Component.translatable(KEY + key).getString();
		int nameW = font.width(name), keyW = font.width(shown);
		// The key goes where the page is too narrow for both.
		boolean both = !shown.isEmpty() && 8 + nameW + 6 + keyW <= Math.abs(spine - edge) - 14;
		if (b.right) {
			g.fill(edge - 5, mid - 1, edge + 5, mid, ink);
			g.text(font, name, edge - 8 - nameW, y, ink, false);
			if (both) g.text(font, shown, edge - 8 - nameW - 6 - keyW, y, Theme.inkSoft(), false);
		} else {
			g.fill(edge - 5, mid - 1, edge + 5, mid, ink);
			g.text(font, name, edge + 8, y, ink, false);
			if (both) g.text(font, shown, edge + 8 + nameW + 6, y, Theme.inkSoft(), false);
		}
	}

	/** A heading and its lines: what to press, a dotted line, what it does. */
	private static void drawLines(GuiGraphicsExtractor g, Font font, String heading, int x, int y, int w, List<Line> lines) {
		SetupGuide.drawHeading(g, font, Component.translatable(K + heading), x, y, w);
		boolean full = true;
		for (Line line : lines) full &= font.width(line.input()) + 12 + font.width(line.full()) <= w;
		for (Line line : lines) {
			y += PITCH;
			Component action = full ? line.full() : line.brief();
			int actionX = x + w - font.width(action);
			String input = Ink.fit(font, line.input().getString(), actionX - x - 6);
			g.text(font, input, x, y, Theme.ink(), false);
			g.text(font, action, actionX, y, Theme.inkSoft(), false);
			for (int dx = x + font.width(input) + 4; dx < actionX - 4; dx += 3) g.fill(dx, y + 6, dx + 1, y + 7, Ink.faint(0x60));
		}
	}
}
