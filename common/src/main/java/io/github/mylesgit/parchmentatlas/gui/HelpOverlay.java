package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Platform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** The atlas's shortcut list (the ? key): every shortcut, in sections, on a panel over the map. */
final class HelpOverlay {
	private HelpOverlay() {
	}

	/** Every shortcut, as {keys, action} translation keys, in sections: {section key, shortcuts...}. */
	private static final String[][][] SHORTCUTS = {
		{{"map"}, {"pan", "pan"}, {"zoom", "zoom"}, {"space", "center"}, {"brackets", "dimensions"}, {"p", "portals"},
			{"h", "hide"}, {"k", "lock"}, {"r", "ruler"}, {"shift_r", "measure_here"}, {"c", "copy"}, {"e", "export"}, {"shift_e", "export_view"}, {"enter", "aim_menu"}, {"x", "close_notice"}, {"esc", "cancel"},
			{"question", "help"}},
		{{"markers"}, {"right_click_map", "spot_menu"}, {"double_click", "add_here"}, {"n", "mark_here"}, {"tab_map", "next_marker"},
			{"click_marker", "edit_move"}, {"shift_click", "check"}, {"right_click_row", "row_menu"}, {"middle_click", "copy"},
			{"undo", "undo"}},
		{{"list"}, {"l", "list"}, {"ctrl_f", "search"}, {"type_coords", "go_to"}, {"paste_shared", "add_shared"}, {"list_keys", "list_keys"},
			{"shift_enter", "row_menu"}, {"tab", "list_tabs"}},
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

	private static boolean isBound(KeyMapping mapping) {
		return !Platform.get().boundKey(mapping).equals(InputConstants.UNKNOWN);
	}

	/** The key a key mapping is bound to, as Controls names it, or "Not set (Options > Controls)". */
	static Component boundKeyName(KeyMapping mapping) {
		if (!isBound(mapping)) return Component.translatable("gui.parchment_atlas.help.key.unbound");
		return Platform.get().boundKey(mapping).getDisplayName();
	}

	/** Lines a section takes in the shortcut list: its heading, its shortcuts, and a gap before the next one. */
	private static int sectionLines(String[][] section) {
		return section.length + 1;
	}

	/**
	 * The shortcut list, centered on the screen, in sections (Map, Markers, Marker list). One column, or two split
	 * between sections where they come out most even, whichever needs less shrinking; scaled down only if the
	 * window is too small for it (GUI-scaled windows have the pixels to keep it readable).
	 */
	static void draw(GuiGraphicsExtractor g, Font font, int width, int height) {
		Component title = Component.translatable("gui.parchment_atlas.help.title");
		int keyW = 0, actionW = 0, total = 0;
		for (String[][] section : SHORTCUTS) {
			total += sectionLines(section);
			for (int i = 1; i < section.length; i++) {
				keyW = Math.max(keyW, font.width(helpKey(section[i][0])));
				actionW = Math.max(actionW, font.width(Component.translatable("gui.parchment_atlas.help.action." + section[i][1])));
			}
		}
		total--; // no gap after the last section
		// The two-column split: after the section that makes the taller column shortest.
		int split = 1, splitRows = Integer.MAX_VALUE;
		for (int k = 1; k < SHORTCUTS.length; k++) {
			int first = 0;
			for (int i = 0; i < k; i++) first += sectionLines(SHORTCUTS[i]);
			int rows = Math.max(first - 1, total - first);
			if (rows < splitRows) {
				split = k;
				splitRows = rows;
			}
		}
		int lineH = 10, pad = 8, colGap = 14, colW = keyW + 8 + actionW;
		int availW = width - 16, availH = height - 16;
		int bestColumns = 1, w = 0, h = 0;
		float bestScale = 0;
		for (int columns = 1; columns <= 2; columns++) {
			int rows = columns == 1 ? total : splitRows;
			int cw = columns * colW + (columns - 1) * colGap + 2 * pad, ch = rows * lineH + 2 * pad + 14;
			float scale = Math.min(1.0F, Math.min(availW / (float) cw, availH / (float) ch));
			if (scale > bestScale + 0.001F) {
				bestScale = scale;
				bestColumns = columns;
				w = cw;
				h = ch;
			}
		}
		g.pose().pushMatrix();
		g.pose().translate((width - w * bestScale) / 2.0F, (height - h * bestScale) / 2.0F);
		g.pose().scale(bestScale, bestScale);
		g.fill(-1, -1, w + 1, h + 1, Theme.panelBorder());
		g.fill(0, 0, w, h, Theme.panel());
		g.text(font, title, (w - font.width(title)) / 2, pad - 2, Theme.ink(), false);
		int row = 0, col = 0;
		for (int si = 0; si < SHORTCUTS.length; si++) {
			if (bestColumns == 2 && si == split) {
				col = 1;
				row = 0;
			} else if (si > 0) {
				row++; // the gap between sections
			}
			String[][] section = SHORTCUTS[si];
			int cx = pad + col * (colW + colGap);
			Component heading = Component.translatable("gui.parchment_atlas.help.section." + section[0][0]);
			int hy = pad + 14 + row * lineH;
			g.text(font, heading, cx, hy, Theme.ink(), false);
			g.fill(cx, hy + 9, cx + font.width(heading), hy + 10, Theme.ink());
			row++;
			for (int i = 1; i < section.length; i++, row++) {
				int cy = pad + 14 + row * lineH;
				g.text(font, helpKey(section[i][0]), cx, cy, Theme.ink(), false);
				g.text(font, Component.translatable("gui.parchment_atlas.help.action." + section[i][1]), cx + keyW + 8, cy, Theme.inkSoft(), false);
			}
		}
		g.pose().popMatrix();
	}
}
