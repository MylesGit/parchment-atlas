package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Platform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The atlas's shortcut list (the ? key): every shortcut, in sections, on a panel over the map. */
final class HelpOverlay {
	private HelpOverlay() {
	}

	/**
	 * Every shortcut, as {keys, action} translation keys, in sections: {section key, shortcuts...}. The sections are
	 * in the order that splits them most evenly over two columns, so the list stays as large as it can.
	 */
	static final String[][][] SHORTCUTS = {
		{{"map"}, {"pan", "pan"}, {"zoom", "zoom"}, {"space", "center"}, {"brackets", "dimensions"}, {"p", "portals"},
			{"h", "hide"}, {"k", "lock"}, {"r", "ruler"}, {"shift_r", "measure_here"}, {"c", "copy"}, {"e", "export"}, {"shift_e", "export_view"}, {"enter_aim", "aim_menu"}, {"x", "close_notice"}, {"esc", "cancel"},
			{"question", "help"}},
		{{"list"}, {"l", "list"}, {"ctrl_f", "search"}, {"type_coords", "go_to"}, {"paste_shared", "add_shared"}, {"list_keys", "list_keys"},
			{"list_details", "list_details"}, {"shift_enter", "row_menu"}, {"tab", "list_tabs"}},
		{{"markers"}, {"right_click_map", "spot_menu"}, {"double_click", "add_here"}, {"n", "mark_here"}, {"tab_map", "next_marker"},
			{"click_marker", "edit_move"}, {"shift_click", "check"}, {"right_click_row", "row_menu"}, {"middle_click", "copy"},
			{"undo", "undo"}, {"redo", "redo"}},
		{{"editor"}, {"editor_icon", "editor_icon"}, {"editor_colored", "editor_colored"}, {"editor_page", "previous_marker"},
			{"enter", "editor_save"}, {"esc", "editor_cancel"}},
		// Keys set in Options > Controls: "@" means the key is read from the player's own binding.
		{{"game"}, {"@open", "open_atlas"}, {"@minimap", "minimap"}, {"@minimap_zoom", "minimap_zoom"}, {"@minimap_enlarge", "minimap_enlarge"}},
	};

	/** A shortcut's keys: from the lang file, or for "@" entries the player's current binding in Controls. */
	private static Component helpKey(String id) {
		if (!id.startsWith("@")) return Component.translatable("gui.parchment_atlas.help.key." + id);
		return switch (id) {
			case "@open" -> boundKeyName(ParchmentAtlas.openKey);
			case "@minimap" -> boundKeyName(ParchmentAtlas.minimapKey);
			case "@minimap_enlarge" -> isBound(ParchmentAtlas.minimapEnlargeKey) ? boundKeyName(ParchmentAtlas.minimapEnlargeKey)
				: Component.translatable("gui.parchment_atlas.help.key.unbound");
			default -> {
				boolean in = isBound(ParchmentAtlas.minimapZoomInKey), out = isBound(ParchmentAtlas.minimapZoomOutKey);
				if (!in && !out) yield Component.translatable("gui.parchment_atlas.help.key.unbound");
				yield Component.translatable("gui.parchment_atlas.help.key.pair", boundKeyName(ParchmentAtlas.minimapZoomInKey),
					boundKeyName(ParchmentAtlas.minimapZoomOutKey));
			}
		};
	}

	static boolean isBound(KeyMapping mapping) {
		return !Platform.get().boundKey(mapping).equals(InputConstants.UNKNOWN);
	}

	/** The key a key mapping is bound to, as Controls names it, or "Not set (Options > Controls)". */
	static Component boundKeyName(KeyMapping mapping) {
		if (!isBound(mapping)) return Component.translatable("gui.parchment_atlas.help.key.unbound");
		return Platform.get().boundKey(mapping).getDisplayName();
	}

	private static final int LINE = 10, PAD = 8, TITLE = 14, KEY_GAP = 8, COLUMN_GAP = 14;

	/** Some sections one below the other: how wide their keys and the whole column are, and how many lines they take. */
	private record Column(List<String[][]> sections, int keyW, int width, int lines) {
		static Column of(Font font, List<String[][]> sections) {
			int keyW = 0, actionW = 0, headingW = 0, lines = -1; // no gap after the last section
			for (String[][] section : sections) {
				headingW = Math.max(headingW, font.width(heading(section)));
				for (int i = 1; i < section.length; i++) {
					keyW = Math.max(keyW, font.width(helpKey(section[i][0])));
					actionW = Math.max(actionW, font.width(helpAction(section[i][1])));
				}
				lines += section.length + 1; // its heading, its shortcuts and a gap
			}
			return new Column(sections, keyW, Math.max(headingW, keyW + KEY_GAP + actionW), lines);
		}

		void draw(GuiGraphicsExtractor g, Font font, int x, int y) {
			for (String[][] section : sections) {
				Component heading = heading(section);
				g.text(font, heading, x, y, Theme.ink(), false);
				g.fill(x, y + 9, x + font.width(heading), y + 10, Theme.ink());
				for (int i = 1; i < section.length; i++) {
					y += LINE;
					g.text(font, helpKey(section[i][0]), x, y, Theme.ink(), false);
					g.text(font, helpAction(section[i][1]), x + keyW + KEY_GAP, y, Theme.inkSoft(), false);
				}
				y += 2 * LINE;
			}
		}
	}

	/** The list in one or more columns, and the size of the panel they need. */
	private record Page(List<Column> columns, int width, int height) {
		static Page of(Column... columns) {
			int w = 2 * PAD + (columns.length - 1) * COLUMN_GAP, lines = 0;
			for (Column c : columns) {
				w += c.width();
				lines = Math.max(lines, c.lines());
			}
			return new Page(List.of(columns), w, lines * LINE + 2 * PAD + TITLE);
		}

		/** How much it has to shrink to fit the screen; 1 if it doesn't. */
		float scale(int screenW, int screenH) {
			return Math.min(1.0F, Math.min((screenW - 16) / (float) width, (screenH - 16) / (float) height));
		}
	}

	private static Component heading(String[][] section) {
		return Component.translatable("gui.parchment_atlas.help.section." + section[0][0]);
	}

	private static Component helpAction(String id) {
		return Component.translatable("gui.parchment_atlas.help.action." + id);
	}

	/** Two columns, split between the sections where the taller one comes out shortest. */
	private static Page twoColumns(Font font, List<String[][]> sections) {
		Page best = null;
		for (int split = 1; split < sections.size(); split++) {
			Page page = Page.of(Column.of(font, sections.subList(0, split)), Column.of(font, sections.subList(split, sections.size())));
			if (best == null || page.height() < best.height()) best = page;
		}
		return best;
	}

	/**
	 * The shortcut list, centered on the screen, in sections. One column or two, whichever needs less shrinking;
	 * scaled down only if the window is too small for it (GUI-scaled windows have the pixels to keep it readable).
	 */
	static void draw(GuiGraphicsExtractor g, Font font, int width, int height) {
		List<String[][]> sections = List.of(SHORTCUTS);
		Page page = Page.of(Column.of(font, sections)), two = twoColumns(font, sections);
		if (two.scale(width, height) > page.scale(width, height) + 0.001F) page = two;
		float scale = page.scale(width, height);
		int w = page.width(), h = page.height();
		Component title = Component.translatable("gui.parchment_atlas.help.title");
		g.pose().pushMatrix();
		g.pose().translate((width - w * scale) / 2.0F, (height - h * scale) / 2.0F);
		g.pose().scale(scale, scale);
		g.fill(-1, -1, w + 1, h + 1, Theme.panelBorder());
		g.fill(0, 0, w, h, Theme.panel());
		g.text(font, title, (w - font.width(title)) / 2, PAD - 2, Theme.ink(), false);
		int x = PAD;
		for (Column column : page.columns()) {
			column.draw(g, font, x, PAD + TITLE);
			x += column.width() + COLUMN_GAP;
		}
		g.pose().popMatrix();
	}
}
