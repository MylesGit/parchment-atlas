package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;

/**
 * Pick an icon, a label and an accent color for a marker. Opened by clicking the map in "add marker" mode,
 * or by clicking an existing marker to edit it.
 *
 * <p>The editor is a card next to the marker's spot, with the atlas still showing around it. Its top row holds the
 * current icon and the icon + color combinations used most recently, so most markers take one click; "All icons"
 * opens the full grid, split into Symbols and Structures tabs. Clicking an icon that takes a color opens a picker
 * showing that icon in every color.
 */
public class MarkerEditScreen extends Screen {
	private static final int MIN_COLUMNS = 10;
	private static final int CELL = 20;
	/** Gap between the current icon and the recent ones in the top row. */
	private static final int QUICK_GAP = 7;
	private static final int PICKER_COLUMNS = 5;
	private static final int PICKER_PAD = 3;
	/** The Symbols / Structures tab row. */
	private static final int TAB_H = 12;
	/** The line saying which keys pick the icon and color. */
	private static final int HINT_H = 12;
	/** How far the card's pointer sticks out toward the marker's spot. */
	private static final int POINTER = 7;
	/** Names for {@link Marker#COLORS}, in the same order, for tooltips. */
	private static final String[] COLOR_NAMES = {
		"red", "orange", "yellow", "green", "light_blue", "blue", "purple", "white", "gray", "brown"
	};
	/** Whether the full icon grid was open last time, so the editor opens the way it was left. */
	private static boolean lastExpanded;

	private final AtlasScreen parent;
	private final Identifier dimension;
	private final int x, z;
	private final @Nullable Marker existing;

	private Identifier icon;
	private int color;
	private String label;
	private Marker.Task task;
	/** Recently used icon + color combinations whose icon still exists, newest first. */
	private final List<RecentMarkers.Entry> recent = new ArrayList<>();
	/** Whether the full icon grid is showing. */
	private boolean expanded;
	/** Which tab is showing: true = Structures, false = Symbols. */
	private boolean structures;
	/** The icon whose color picker is open, or null when it's closed, and the cell it opened from. */
	private @Nullable Identifier pickerFor;
	private int pickerCellX, pickerCellY;
	private @Nullable EditBox labelBox;
	private @Nullable Layout layout;

	public MarkerEditScreen(AtlasScreen parent, Identifier dimension, int x, int z, @Nullable Marker existing) {
		super(Component.translatable(existing == null ? "gui.parchment_atlas.marker.title" : "gui.parchment_atlas.marker.edit_title"));
		this.parent = parent;
		this.dimension = dimension;
		this.x = x;
		this.z = z;
		this.existing = existing;
		this.icon = existing != null ? existing.icon() : MarkerTextures.DEFAULT;
		this.color = existing != null ? existing.color() : Marker.COLORS[0];
		this.label = existing != null ? existing.label() : "";
		this.task = existing != null ? existing.task() : Marker.Task.NONE;
		this.structures = MarkerTextures.get(icon).isStructure();
		for (RecentMarkers.Entry e : RecentMarkers.decodeAll(AtlasConfig.get().recentMarkers)) {
			if (MarkerTextures.has(e.icon())) recent.add(e);
		}
		// A new marker starts on the most recent combination, so placing several of the same is quick.
		if (existing == null && !recent.isEmpty()) {
			this.icon = recent.getFirst().icon();
			this.color = recent.getFirst().color();
			this.structures = MarkerTextures.get(icon).isStructure();
		}
		this.expanded = recent.isEmpty() || lastExpanded;
	}

	private static Component taskLabel(Marker.Task task) {
		return Component.translatable("gui.parchment_atlas.marker.task", Component.translatable("gui.parchment_atlas.marker.task." + task.id()));
	}

	private static @Nullable Component colorName(int rgb) {
		for (int i = 0; i < Marker.COLORS.length; i++) {
			if (Marker.COLORS[i] == rgb) return Component.translatable("gui.parchment_atlas.marker.color." + COLOR_NAMES[i]);
		}
		return null;
	}

	/**
	 * Positions of everything in the card. Rows, top to bottom: title + coordinates, label box, the quick row (current
	 * icon, recent ones, "All icons"), then when expanded the tabs and icon grid, then the key hint and buttons. The
	 * grid is as tall as the bigger tab needs, so switching tabs never resizes the card. The card sits beside the
	 * marker's spot ({@code pointer} says which side: 1 = card to the right, -1 = to the left, 0 = centered on screen).
	 */
	public record Layout(int panelX, int panelY, int panelW, int panelH, int columns, int rows, boolean expanded,
	                     int titleY, int labelY, int quickY, int tabY, int gridY, int hintY, int buttonY,
	                     int spotX, int spotY, int pointer) {
		public static Layout compute(int screenW, int screenH, int biggestTab, boolean expanded, int spotX, int spotY, boolean spotShown) {
			int inset = BookRenderer.PAGE_INSET_X;
			int columns = MIN_COLUMNS;
			while (height(rows(biggestTab, columns), expanded) > screenH - 8 && (columns + 1) * CELL + 2 * inset <= screenW - 8) columns++;
			int rows = rows(biggestTab, columns);
			int panelW = columns * CELL + 2 * inset;
			int panelH = height(rows, expanded);

			int pointer = 0;
			int panelX = (screenW - panelW) / 2;
			int panelY = Math.max(2, (screenH - panelH) / 2);
			if (spotShown) {
				int right = spotX + 4 + POINTER, left = spotX - 4 - POINTER - panelW;
				if (right + panelW <= screenW - 2) {
					panelX = right;
					pointer = 1;
				} else if (left >= 2) {
					panelX = left;
					pointer = -1;
				}
				if (pointer != 0) panelY = Math.max(2, Math.min(spotY - panelH / 2, screenH - panelH - 2));
			}

			int titleY = panelY + BookRenderer.PAGE_INSET_TOP;
			int labelY = titleY + 13;
			int quickY = labelY + 18 + 6;
			int tabY = quickY + CELL + 6;
			int gridY = tabY + TAB_H + 2;
			int hintY = expanded ? gridY + rows * CELL + 6 : tabY;
			int buttonY = hintY + HINT_H;
			return new Layout(panelX, panelY, panelW, panelH, columns, rows, expanded, titleY, labelY, quickY, tabY, gridY,
				hintY, buttonY, spotX, spotY, pointer);
		}

		private static int rows(int iconCount, int columns) {
			return Math.max(1, (iconCount + columns - 1) / columns);
		}

		private static int height(int rows, boolean expanded) {
			int grid = expanded ? TAB_H + 2 + rows * CELL + 6 : 0;
			return BookRenderer.PAGE_INSET_TOP + 13 + 18 + 6 + CELL + 6 + grid + HINT_H + 20 + BookRenderer.PAGE_INSET_BOTTOM;
		}

		public int contentX() {
			return panelX + BookRenderer.PAGE_INSET_X;
		}

		public int contentW() {
			return columns * CELL;
		}

		public int cellX(int index) {
			return contentX() + (index % columns) * CELL;
		}

		public int cellY(int index) {
			return gridY + (index / columns) * CELL;
		}

		/** Left edge of the i-th recent icon in the quick row (the current icon comes first, then a gap). */
		public int recentX(int i) {
			return contentX() + CELL + QUICK_GAP + i * CELL;
		}
	}

	/** Where the color picker sits: under the cell it opened from, or above it when there's no room below. */
	private record Picker(int x, int y, int w, int h) {
		static Picker at(int cellX, int cellY, int screenW, int screenH) {
			int w = PICKER_COLUMNS * CELL + 2 * PICKER_PAD;
			int pickerRows = (Marker.COLORS.length + PICKER_COLUMNS - 1) / PICKER_COLUMNS;
			int h = pickerRows * CELL + 2 * PICKER_PAD;
			int px = Math.max(2, Math.min(cellX + CELL / 2 - w / 2, screenW - w - 2));
			int py = cellY + CELL + 1;
			if (py + h > screenH - 2) py = cellY - h - 1;
			return new Picker(px, py, w, h);
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}

		int cellX(int i) {
			return x + PICKER_PAD + (i % PICKER_COLUMNS) * CELL;
		}

		int cellY(int i) {
			return y + PICKER_PAD + (i / PICKER_COLUMNS) * CELL;
		}

		/** The color under the mouse, or -1. */
		int colorAt(double mx, double my) {
			for (int i = 0; i < Marker.COLORS.length; i++) {
				int cx = cellX(i), cy = cellY(i);
				if (mx >= cx && mx < cx + CELL && my >= cy && my < cy + CELL) return i;
			}
			return -1;
		}
	}

	/** The icons on the current tab. */
	private List<MarkerTexture> tabIcons() {
		return tabIcons(structures);
	}

	private static List<MarkerTexture> tabIcons(boolean structures) {
		return MarkerTextures.all().stream().filter(t -> t.isStructure() == structures).toList();
	}

	private static int indexOf(List<MarkerTexture> icons, Identifier id) {
		for (int i = 0; i < icons.size(); i++) if (icons.get(i).id().equals(id)) return i;
		return -1;
	}

	private @Nullable Picker picker() {
		return pickerFor == null ? null : Picker.at(pickerCellX, pickerCellY, width, height);
	}

	/** Opens the color picker for an icon under the given cell, or closes it if it was already open for that icon. */
	private void togglePicker(MarkerTexture t, int cellX, int cellY, @Nullable Identifier openBefore) {
		if (t.accent() == null || t.id().equals(openBefore)) {
			pickerFor = null;
			return;
		}
		pickerFor = t.id();
		pickerCellX = cellX;
		pickerCellY = cellY;
	}

	private Component tabLabel(boolean structureTab) {
		return Component.translatable(structureTab ? "gui.parchment_atlas.marker.structures" : "gui.parchment_atlas.marker.symbols");
	}

	/** Left edge of a tab label; the two sit side by side with a gap. */
	private int tabX(Layout l, boolean structureTab) {
		return structureTab ? l.contentX() + font.width(tabLabel(false)) + 12 : l.contentX();
	}

	private Component expandLabel() {
		return Component.translatable(expanded ? "gui.parchment_atlas.marker.fewer_icons" : "gui.parchment_atlas.marker.all_icons");
	}

	/** Left edge of the "All icons" / "Hide icons" link, at the right end of the quick row. */
	private int expandX(Layout l) {
		return l.contentX() + l.contentW() - font.width(expandLabel());
	}

	@Override
	protected void init() {
		super.init();
		int[] spot = parent.screenPosOf(x, z);
		Layout l = layout = Layout.compute(width, height, Math.max(tabIcons(false).size(), tabIcons(true).size()), expanded,
			spot[0], spot[1], parent.screenPosInMap(spot[0], spot[1]));
		pickerFor = null;

		labelBox = new EditBox(font, l.contentX(), l.labelY(), l.contentW(), 18, Component.translatable("gui.parchment_atlas.marker.label"));
		labelBox.setMaxLength(48);
		labelBox.setValue(label);
		labelBox.setResponder(text -> label = text);
		addRenderableWidget(labelBox);
		setInitialFocus(labelBox);

		int buttonW = (l.contentW() - 8) / 3;
		addRenderableWidget(Button.builder(taskLabel(task), b -> {
				task = task.next();
				b.setMessage(taskLabel(task));
			})
			.tooltip(Tooltip.create(Component.translatable("gui.parchment_atlas.marker.task.tooltip")))
			.pos(l.contentX(), l.buttonY()).size(buttonW, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.parchment_atlas.save"), b -> save())
			.pos(l.contentX() + (l.contentW() - buttonW) / 2, l.buttonY()).size(buttonW, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
			.pos(l.contentX() + l.contentW() - buttonW, l.buttonY()).size(buttonW, 20).build());
	}

	private void save() {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null) {
			if (existing != null) storage.history().edit(storage, dimension, existing, existing.edited(x, z, icon, label.strip(), color, task));
			else storage.history().add(storage, dimension, new Marker(x, z, icon, label.strip(), color).withTask(task));
		}
		AtlasConfig config = AtlasConfig.get();
		config.recentMarkers = RecentMarkers.push(config.recentMarkers, new RecentMarkers.Entry(icon, color));
		AtlasConfig.save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// The atlas stays visible around the card, only slightly dimmed.
		parent.extractBehind(g, width, height, delta);
		g.fill(0, 0, width, height, 0x30000000);
	}

	private static void outline(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int argb) {
		g.fill(x0, y0, x1, y0 + 1, argb);
		g.fill(x0, y1 - 1, x1, y1, argb);
		g.fill(x0, y0, x0 + 1, y1, argb);
		g.fill(x1 - 1, y0, x1, y1, argb);
	}

	/** An icon centered in a CELL-sized cell. */
	private static void drawInCell(GuiGraphicsExtractor g, MarkerTexture t, int cx, int cy, int rgb) {
		float scale = 16.0F / Math.max(t.width(), t.height());
		// Center the icon in its cell regardless of the texture's own offset.
		float ox = cx + CELL / 2.0F - (t.offsetX() + t.width() / 2.0F) * scale;
		float oy = cy + CELL / 2.0F - (t.offsetY() + t.height() / 2.0F) * scale;
		t.draw(g, ox, oy, scale, rgb, 1.0F);
	}

	private static void drawSelectedCell(GuiGraphicsExtractor g, int cx, int cy) {
		g.fill(cx, cy, cx + CELL, cy + CELL, Theme.selected());
		// An ink outline, so the selection is clear (3:1+) and not just a faint tint.
		outline(g, cx, cy, cx + CELL, cy + CELL, Theme.ink());
	}

	/** The small triangle on the card's edge that points at the marker's spot. */
	private static void drawPointer(GuiGraphicsExtractor g, Layout l) {
		if (l.pointer() == 0) return;
		int edge = l.pointer() > 0 ? l.panelX() : l.panelX() + l.panelW();
		int py = Math.max(l.panelY() + POINTER + 4, Math.min(l.spotY(), l.panelY() + l.panelH() - POINTER - 4));
		for (int i = 0; i < POINTER; i++) {
			int col = l.pointer() > 0 ? edge - 1 - i : edge + i;
			int half = POINTER - i;
			g.fill(col, py - half, col + 1, py + half, Theme.panelBorder());
			if (half > 1) g.fill(col, py - half + 1, col + 1, py + half - 1, Theme.halo());
		}
	}

	/** A square ring around the marker's spot, accent between two halo lines so it shows on any map color. */
	private static void drawSpot(GuiGraphicsExtractor g, int sx, int sy) {
		int r = 7;
		for (int i = -1; i <= 1; i++) {
			int c = i == 0 ? Theme.accent() : Theme.halo();
			outline(g, sx - r - i, sy - r - i, sx + r + i + 1, sy + r + i + 1, c);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Layout l = layout;
		if (l == null) return;
		if (l.pointer() != 0) drawSpot(g, l.spotX(), l.spotY());
		drawPointer(g, l);
		BookRenderer.drawPage(BookRenderer.of(g), l.panelX(), l.panelY(), l.panelW(), l.panelH());
		Picker picker = picker();
		boolean overPicker = picker != null && picker.contains(mouseX, mouseY);
		Component tooltip = null;

		int ink = Theme.ink();
		g.text(font, title, l.contentX(), l.titleY(), ink, false);
		Component at = Component.translatable("gui.parchment_atlas.marker.at", x, z);
		g.text(font, at, l.contentX() + l.contentW() - font.width(at), l.titleY(), Theme.inkSoft(), false);

		// Quick row: the current icon (click it for colors), then the recent combinations, then "All icons".
		MarkerTexture current = MarkerTextures.get(icon);
		int qy = l.quickY();
		drawSelectedCell(g, l.contentX(), qy);
		drawInCell(g, current, l.contentX(), qy, color);
		if (current.accent() != null) {
			int cx = l.contentX();
			g.fill(cx + CELL - 6, qy + CELL - 6, cx + CELL - 1, qy + CELL - 1, ink);
			g.fill(cx + CELL - 5, qy + CELL - 5, cx + CELL - 2, qy + CELL - 2, ARGB.opaque(color));
		}
		if (!overPicker && mouseX >= l.contentX() && mouseX < l.contentX() + CELL && mouseY >= qy && mouseY < qy + CELL) {
			tooltip = current.accent() != null
				? Component.translatable("gui.parchment_atlas.marker.pick_color", current.displayName())
				: current.displayName();
		}
		int dividerX = l.contentX() + CELL + QUICK_GAP / 2;
		g.fill(dividerX, qy + 3, dividerX + 1, qy + CELL - 3, Theme.panelBorder());
		Component expand = expandLabel();
		int ex = expandX(l);
		int fitting = Math.max(0, Math.min(recent.size(), (ex - 4 - l.recentX(0)) / CELL));
		if (recent.isEmpty()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.recent_empty"), l.recentX(0) + 2, qy + 6, Theme.inkSoft(), false);
		}
		for (int i = 0; i < fitting; i++) {
			RecentMarkers.Entry e = recent.get(i);
			MarkerTexture t = MarkerTextures.get(e.icon());
			int cx = l.recentX(i);
			boolean hover = !overPicker && mouseX >= cx && mouseX < cx + CELL && mouseY >= qy && mouseY < qy + CELL;
			if (hover) {
				g.fill(cx, qy, cx + CELL, qy + CELL, Theme.hover());
				Component name = t.accent() != null ? colorName(e.color()) : null;
				tooltip = name == null ? t.displayName() : Component.translatable("gui.parchment_atlas.marker.recent_entry", t.displayName(), name);
			}
			drawInCell(g, t, cx, qy, e.color());
		}
		boolean expandHover = !overPicker && mouseX >= ex - 2 && mouseX < ex + font.width(expand) + 2 && mouseY >= qy && mouseY < qy + CELL;
		g.text(font, expand, ex, qy + 6, expandHover ? ink : Theme.inkSoft(), false);
		g.fill(ex, qy + 15, ex + font.width(expand), qy + 16, expandHover ? ink : Theme.hover());

		if (l.expanded()) {
			// Tabs: the current one in ink and underlined, the other one soft.
			for (boolean tab : new boolean[]{false, true}) {
				Component text = tabLabel(tab);
				int tx = tabX(l, tab), tw = font.width(text);
				boolean isCurrent = tab == structures;
				boolean hover = !overPicker && mouseX >= tx - 2 && mouseX < tx + tw + 2 && mouseY >= l.tabY() && mouseY < l.tabY() + TAB_H;
				g.text(font, text, tx, l.tabY() + 1, isCurrent || hover ? ink : Theme.inkSoft(), false);
				if (isCurrent) g.fill(tx, l.tabY() + 10, tx + tw, l.tabY() + 11, ink);
				else if (hover) g.fill(tx, l.tabY() + 10, tx + tw, l.tabY() + 11, Theme.hover());
			}

			List<MarkerTexture> icons = tabIcons();
			for (int i = 0; i < icons.size(); i++) {
				MarkerTexture t = icons.get(i);
				int cx = l.cellX(i), cy = l.cellY(i);
				boolean hover = !overPicker && mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;
				if (hover) tooltip = t.displayName();
				if (t.id().equals(icon)) drawSelectedCell(g, cx, cy);
				else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
				drawInCell(g, t, cx, cy, color);
			}
		}

		// Which keys pick the icon and color, centered above the buttons.
		Component hint = Component.translatable("gui.parchment_atlas.marker.keys_hint");
		if (font.width(hint) <= l.contentW()) {
			g.text(font, hint, l.contentX() + (l.contentW() - font.width(hint)) / 2, l.hintY(), Theme.inkSoft(), false);
		}

		super.extractRenderState(g, mouseX, mouseY, delta);

		// An empty name box shows the icon's name in gray: that's what an unnamed marker is called.
		if (labelBox != null && labelBox.getValue().isEmpty()) {
			g.text(font, current.displayName(), labelBox.getX() + 4, labelBox.getY() + 5, 0xFF8A8A8A, false);
		}

		// The color picker goes on top of everything else, buttons included: the icon itself in every color.
		if (picker != null && pickerFor != null) {
			MarkerTexture t = MarkerTextures.get(pickerFor);
			g.fill(picker.x(), picker.y(), picker.x() + picker.w(), picker.y() + picker.h(), Theme.halo());
			outline(g, picker.x(), picker.y(), picker.x() + picker.w(), picker.y() + picker.h(), Theme.panelBorder());
			int hovered = picker.colorAt(mouseX, mouseY);
			for (int i = 0; i < Marker.COLORS.length; i++) {
				int cx = picker.cellX(i), cy = picker.cellY(i);
				if (Marker.COLORS[i] == color && t.id().equals(icon)) drawSelectedCell(g, cx, cy);
				else if (i == hovered) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
				drawInCell(g, t, cx, cy, Marker.COLORS[i]);
			}
			if (hovered >= 0) tooltip = Component.translatable("gui.parchment_atlas.marker.color." + COLOR_NAMES[hovered]);
		}

		if (tooltip != null) g.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Esc closes the color picker first, then the screen.
		if (event.key() == InputConstants.KEY_ESCAPE && pickerFor != null) {
			pickerFor = null;
			return true;
		}
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			save();
			return true;
		}
		// While typing the name, Up/Down pick the icon on the current tab and Shift+Up/Down the color (Tab still
		// moves to the buttons, where the arrow keys move between them as usual).
		boolean up = event.key() == InputConstants.KEY_UP, down = event.key() == InputConstants.KEY_DOWN;
		if ((up || down) && labelBox != null && labelBox.isFocused()) {
			int step = up ? -1 : 1;
			if (event.hasShiftDown()) {
				int i = 0;
				for (int k = 0; k < Marker.COLORS.length; k++) if (Marker.COLORS[k] == color) i = k;
				color = Marker.COLORS[Math.floorMod(i + step, Marker.COLORS.length)];
			} else {
				List<MarkerTexture> icons = tabIcons();
				if (!icons.isEmpty()) {
					int i = Math.max(0, indexOf(icons, icon));
					icon = icons.get(Math.floorMod(i + step, icons.size())).id();
					pickerFor = null;
				}
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		Layout l = layout;
		if (l == null) return super.mouseClicked(event, doubleClick);

		// An open color picker takes the click first. Clicking anywhere else closes it, and that click still counts
		// (so clicking another icon selects it straight away).
		Identifier openBefore = pickerFor;
		Picker picker = picker();
		if (picker != null && pickerFor != null) {
			int pick = picker.colorAt(mx, my);
			if (pick >= 0) {
				icon = pickerFor;
				color = Marker.COLORS[pick];
				pickerFor = null;
				if (doubleClick) save();
				return true;
			}
			if (picker.contains(mx, my)) return true;
			pickerFor = null;
		}

		int qy = l.quickY();
		if (my >= qy && my < qy + CELL) {
			if (mx >= l.contentX() && mx < l.contentX() + CELL) {
				togglePicker(MarkerTextures.get(icon), l.contentX(), qy, openBefore);
				return true;
			}
			int ex = expandX(l);
			if (mx >= ex - 2 && mx < ex + font.width(expandLabel()) + 2) {
				expanded = lastExpanded = !expanded;
				rebuildWidgets();
				return true;
			}
			int fitting = Math.max(0, Math.min(recent.size(), (ex - 4 - l.recentX(0)) / CELL));
			for (int i = 0; i < fitting; i++) {
				int cx = l.recentX(i);
				if (mx >= cx && mx < cx + CELL) {
					RecentMarkers.Entry e = recent.get(i);
					icon = e.icon();
					color = e.color();
					structures = MarkerTextures.get(icon).isStructure();
					if (doubleClick) save();
					return true;
				}
			}
		}

		if (l.expanded() && my >= l.tabY() && my < l.tabY() + TAB_H) {
			for (boolean tab : new boolean[]{false, true}) {
				int tx = tabX(l, tab);
				if (mx >= tx - 2 && mx < tx + font.width(tabLabel(tab)) + 2) {
					structures = tab;
					return true;
				}
			}
		}

		List<MarkerTexture> icons = tabIcons();
		if (l.expanded() && mx >= l.contentX() && mx < l.contentX() + l.contentW() && my >= l.gridY() && my < l.gridY() + l.rows() * CELL) {
			int index = (int) ((my - l.gridY()) / CELL) * l.columns() + (int) ((mx - l.contentX()) / CELL);
			if (index >= 0 && index < icons.size()) {
				MarkerTexture t = icons.get(index);
				icon = t.id();
				if (doubleClick) {
					save();
					return true;
				}
				togglePicker(t, l.cellX(index), l.cellY(index), openBefore);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
