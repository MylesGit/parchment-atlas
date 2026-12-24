package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The setup guide's last spread, how to use the atlas: each bookmark's name and key beside the bookmark itself, with
 * what it's for in a wide book, and under them what the mouse and the main keys do.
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
		int last = Math.max(drawBookmarks(g, font, atlas, l, area, false), drawBookmarks(g, font, atlas, l, area, true));
		int top = last + 18, room = l.footerTop() - 2 - top;
		List<Line> keys = keys((room - PITCH) / PITCH);
		// The heading and the longer list, with the same spacing on both pages.
		SetupLayout.Text text = SetupLayout.text(room, 1 + keys.size(), PITCH);
		int y = top + text.gap();
		drawLines(g, font, "mouse", l.left(), y, l.width(), text.pitch(), List.of(
			Line.of(Component.translatable(K + "right_click"), "menu"), Line.of(Component.translatable(K + "double_click"), "mark"),
			Line.of(Component.translatable(K + "drag"), "move"), Line.of(Component.translatable(K + "scroll"), "zoom")));
		drawLines(g, font, "keys", l.right(), y, l.width(), text.pitch(), keys);
	}

	/** The main keys, in as many lines as there's room for: undo and redo share one where it's tight. */
	private static List<Line> keys(int room) {
		List<Line> keys = new ArrayList<>();
		keys.add(Line.of(HelpOverlay.boundKeyName(ParchmentAtlas.openKey), "open"));
		boolean minimap = room >= 5 && HelpOverlay.isBound(ParchmentAtlas.minimapKey);
		if (minimap) {
			keys.add(Line.of(HelpOverlay.boundKeyName(ParchmentAtlas.minimapKey), "minimap"));
		}
		keys.add(Line.of(Component.translatable(KEY + "n"), "mark_here"));
		if (room >= (minimap ? 6 : 5)) {
			keys.add(Line.of(Component.translatable(K + "undo_key"), "undo"));
			keys.add(Line.of(Component.translatable(K + "redo_key"), "redo"));
		} else {
			keys.add(Line.of(Component.translatable(K + "undo_redo_key"), "undo_redo"));
		}
		keys.add(Line.of(Component.translatable(KEY + "question"), "shortcuts"));
		return keys;
	}

	/**
	 * A bookmark's line on the page, at its ribbon's height.
	 *
	 * @param key  its key, or empty
	 * @param does what it's for, shown on a wide page
	 */
	private record Label(int mid, String name, String key, String does) {
		static Label of(Bookmark b, int mid) {
			String name = K + "bookmark." + b.name().toLowerCase(Locale.ROOT);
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
			return new Label(mid, Component.translatable(name).getString(), key.isEmpty() ? "" : Component.translatable(KEY + key).getString(),
				Component.translatable(name + ".does").getString());
		}

		/** The width of its name and key, with the gap between them. */
		int width(Font font) {
			return font.width(name) + (key.isEmpty() ? 0 : KEY_GAP + font.width(key));
		}
	}

	/** Between a bookmark's name and its key, and from the page's edge to the name. */
	private static final int KEY_GAP = 6, NAME_X = 8;
	/** The least room for the dots between a bookmark's name and what it's for. */
	private static final int DOTS = 20;

	/**
	 * The names of one page's bookmarks beside them, and in a wide book what each is for, at the column's inner edge.
	 *
	 * @return the middle of the lowest one
	 */
	private static int drawBookmarks(GuiGraphicsExtractor g, Font font, AtlasScreen atlas, SetupLayout l, int[] area, boolean right) {
		List<Label> labels = new ArrayList<>();
		for (Bookmark b : Bookmark.values()) {
			int mid = b.right == right ? atlas.bookmarkY(b) : -1;
			if (mid >= 0) labels.add(Label.of(b, mid));
		}
		int edge = right ? area[2] : area[0], inner = right ? l.right() : l.left() + l.width(), room = Math.abs(inner - edge) - NAME_X;
		boolean does = l.wide();
		for (Label label : labels) does &= label.width(font) + DOTS + font.width(label.does()) <= room;
		int last = l.top();
		for (Label label : labels) {
			last = Math.max(last, label.mid());
			drawBookmark(g, font, label, edge, right, room);
			if (does) drawDoes(g, font, label, edge, inner, right);
		}
		return last;
	}

	private static void drawBookmark(GuiGraphicsExtractor g, Font font, Label label, int edge, boolean right, int room) {
		int y = label.mid() - 4, nameW = font.width(label.name());
		g.fill(edge - 5, label.mid() - 1, edge + 5, label.mid(), Theme.ink());
		g.text(font, label.name(), right ? edge - NAME_X - nameW : edge + NAME_X, y, Theme.ink(), false);
		// The key goes where the page is too narrow for both.
		if (label.key().isEmpty() || label.width(font) > room) return;
		int keyX = right ? edge - NAME_X - label.width(font) : edge + NAME_X + nameW + KEY_GAP;
		g.text(font, label.key(), keyX, y, Theme.inkSoft(), false);
	}

	private static void drawDoes(GuiGraphicsExtractor g, Font font, Label label, int edge, int inner, boolean right) {
		int y = label.mid() - 4, doesW = font.width(label.does()), taken = NAME_X + label.width(font);
		g.text(font, label.does(), right ? inner : inner - doesW, y, Theme.inkSoft(), false);
		if (right) dots(g, inner + doesW, edge - taken, y);
		else dots(g, edge + taken, inner - doesW, y);
	}

	/** A dotted line between two pieces of text, from the end of one to the start of the other. */
	private static void dots(GuiGraphicsExtractor g, int from, int to, int y) {
		for (int x = from + 4; x < to - 4; x += 3) g.fill(x, y + 6, x + 1, y + 7, Ink.faint(0x60));
	}

	/** A heading and its lines: what to press, a dotted line, what it does. */
	private static void drawLines(GuiGraphicsExtractor g, Font font, String heading, int x, int y, int w, int pitch, List<Line> lines) {
		SetupGuide.drawHeading(g, font, Component.translatable(K + heading), x, y, w);
		boolean full = true;
		for (Line line : lines) full &= font.width(line.input()) + 12 + font.width(line.full()) <= w;
		for (Line line : lines) {
			y += pitch;
			Component action = full ? line.full() : line.brief();
			int actionX = x + w - font.width(action);
			String input = Ink.fit(font, line.input().getString(), actionX - x - 6);
			g.text(font, input, x, y, Theme.ink(), false);
			g.text(font, action, actionX, y, Theme.inkSoft(), false);
			dots(g, x + font.width(input), actionX, y);
		}
	}
}
