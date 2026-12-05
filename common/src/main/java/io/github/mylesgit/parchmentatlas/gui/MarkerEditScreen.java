package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
 * <p>The editor is a card next to the marker's spot, with the atlas still showing around it. Rows, top to bottom:
 * the name; the current icon, the icon + color combinations used most recently (so most markers take one click) and
 * an "All icons" button; the colors, as a row of swatches, when the icon takes one; the full icon grid, split into
 * Symbols and Structures tabs, when "All icons" is open; then To-do, Delete, Save and Cancel.
 */
public class MarkerEditScreen extends Screen {
	private static final int MIN_COLUMNS = 10;
	private static final int CELL = 20;
	private static final int SWATCH = 12;
	private static final int SWATCH_STEP = SWATCH + 4;
	/** Gap between the current icon and the recent ones in the top row. */
	private static final int QUICK_GAP = 7;
	/** The Symbols / Structures tab row. */
	private static final int TAB_H = 12;
	private static final int FIELD_H = 18;
	/** How far the card's pointer sticks out toward the marker's spot. */
	private static final int POINTER = 7;
	/** Width of the To-do checkbox at the left of the button row. */
	private static final int TODO_W = 54;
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
		for (RecentMarkers.Entry e : RecentMarkers.decodeAll(AtlasConfig.get().recentMarkers)) {
			if (MarkerTextures.has(e.icon())) recent.add(e);
		}
		// A new marker starts on the most recent combination, so placing several of the same is quick.
		if (existing == null && !recent.isEmpty()) {
			this.icon = recent.getFirst().icon();
			this.color = recent.getFirst().color();
		}
		this.structures = MarkerTextures.get(icon).isStructure();
		this.expanded = recent.isEmpty() || lastExpanded;
	}

	private static @Nullable Component colorName(int rgb) {
		for (int i = 0; i < Marker.COLORS.length; i++) {
			if (Marker.COLORS[i] == rgb) return Component.translatable("gui.parchment_atlas.marker.color." + COLOR_NAMES[i]);
		}
		return null;
	}

	/**
	 * Positions of everything in the card (see the class comment for the rows). The grid is as tall as the bigger tab
	 * needs, so switching tabs never resizes the card. The card sits beside the marker's spot ({@code pointer} says
	 * which side: 1 = card to the right, -1 = to the left, 0 = centered on the screen).
	 */
	public record Layout(int panelX, int panelY, int panelW, int panelH, int columns, int rows, boolean expanded,
	                     int titleY, int labelY, int quickY, int colorY, int tabY, int gridY, int buttonY,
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
			int quickY = labelY + FIELD_H + 6;
			int colorY = quickY + CELL + 5;
			int tabY = colorY + SWATCH + 7;
			int gridY = tabY + TAB_H + 2;
			int buttonY = expanded ? gridY + rows * CELL + 6 : tabY;
			return new Layout(panelX, panelY, panelW, panelH, columns, rows, expanded, titleY, labelY, quickY, colorY,
				tabY, gridY, buttonY, spotX, spotY, pointer);
		}

		private static int rows(int iconCount, int columns) {
			return Math.max(1, (iconCount + columns - 1) / columns);
		}

		private static int height(int rows, boolean expanded) {
			int grid = expanded ? TAB_H + 2 + rows * CELL + 6 : 0;
			return BookRenderer.PAGE_INSET_TOP + 13 + FIELD_H + 6 + CELL + 5 + SWATCH + 7 + grid + 20 + BookRenderer.PAGE_INSET_BOTTOM;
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

		/** Left edge of the i-th color swatch. */
		public int swatchX(int i) {
			return contentX() + 1 + i * SWATCH_STEP;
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

	private Component tabLabel(boolean structureTab) {
		return Component.translatable(structureTab ? "gui.parchment_atlas.marker.structures" : "gui.parchment_atlas.marker.symbols");
	}

	/** Left edge of a tab label; the two sit side by side with a gap. */
	private int tabX(Layout l, boolean structureTab) {
		return structureTab ? l.contentX() + font.width(tabLabel(false)) + 12 : l.contentX();
	}

	private int expandButtonW() {
		return Math.max(font.width(Component.translatable("gui.parchment_atlas.marker.all_icons")),
			font.width(Component.translatable("gui.parchment_atlas.marker.fewer_icons"))) + 10;
	}

	/** How many recent icons fit in the quick row before the "All icons" button. */
	private int recentShown(Layout l) {
		int room = l.contentX() + l.contentW() - expandButtonW() - 4 - l.recentX(0);
		return Math.max(0, Math.min(recent.size(), room / CELL));
	}

	@Override
	protected void init() {
		super.init();
		int[] spot = parent.screenPosOf(x, z);
		Layout l = layout = Layout.compute(width, height, Math.max(tabIcons(false).size(), tabIcons(true).size()), expanded,
			spot[0], spot[1], parent.screenPosInMap(spot[0], spot[1]));

		// The name field: no stone border, ink text on a lighter strip with an underline (drawn in extractRenderState).
		labelBox = new EditBox(font, l.contentX() + 4, l.labelY() + 5, l.contentW() - 8, 10, Component.translatable("gui.parchment_atlas.marker.label"));
		labelBox.setBordered(false);
		labelBox.setTextColor(Theme.ink());
		labelBox.setMaxLength(48);
		labelBox.setValue(label);
		labelBox.setResponder(text -> label = text);
		labelBox.setTooltip(Tooltip.create(Component.translatable("gui.parchment_atlas.marker.keys_hint")));
		addRenderableWidget(labelBox);
		setInitialFocus(labelBox);

		int expandW = expandButtonW();
		addRenderableWidget(new InkButton(l.contentX() + l.contentW() - expandW, l.quickY() + 2, expandW, CELL - 4,
			Component.translatable(expanded ? "gui.parchment_atlas.marker.fewer_icons" : "gui.parchment_atlas.marker.all_icons"),
			b -> {
				expanded = lastExpanded = !expanded;
				rebuildWidgets();
			}, false));

		// To-do is a checkbox: on makes the marker an open to-do (or keeps it done if it already was), off clears it.
		InkButton todo = new InkButton(l.contentX(), l.buttonY(), TODO_W, 20, Component.translatable("gui.parchment_atlas.marker.todo"), b -> {
			InkButton box = (InkButton) b;
			box.setChecked(!box.checked());
			task = !box.checked() ? Marker.Task.NONE : task == Marker.Task.DONE ? Marker.Task.DONE : Marker.Task.OPEN;
		}, true);
		todo.setChecked(task != Marker.Task.NONE);
		todo.setTooltip(Tooltip.create(Component.translatable("gui.parchment_atlas.marker.task.tooltip")));
		addRenderableWidget(todo);

		int buttons = existing != null ? 3 : 2;
		int groupX = l.contentX() + TODO_W + 4, groupW = l.contentX() + l.contentW() - groupX;
		int buttonW = (groupW - 4 * (buttons - 1)) / buttons;
		int bx = l.contentX() + l.contentW() - buttons * buttonW - 4 * (buttons - 1);
		if (existing != null) {
			addRenderableWidget(new InkButton(bx, l.buttonY(), buttonW, 20, Component.translatable("gui.parchment_atlas.marker.delete"), b -> delete(), false));
			bx += buttonW + 4;
		}
		addRenderableWidget(new InkButton(bx, l.buttonY(), buttonW, 20, Component.translatable("gui.parchment_atlas.save"), b -> save(), false));
		bx += buttonW + 4;
		addRenderableWidget(new InkButton(bx, l.buttonY(), buttonW, 20, CommonComponents.GUI_CANCEL, b -> onClose(), false));
	}

	private void save() {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null) {
			Marker saved;
			if (existing != null) {
				saved = existing.edited(x, z, icon, label.strip(), color, task);
				storage.history().edit(storage, dimension, existing, saved);
			} else {
				saved = new Marker(x, z, icon, label.strip(), color).withTask(task);
				storage.history().add(storage, dimension, saved);
			}
			parent.markerNotice(existing != null ? "gui.parchment_atlas.marker.saved_notice" : "gui.parchment_atlas.marker.added_notice", saved);
		}
		AtlasConfig config = AtlasConfig.get();
		config.recentMarkers = RecentMarkers.push(config.recentMarkers, new RecentMarkers.Entry(icon, color));
		AtlasConfig.save();
		minecraft.gui.setScreen(parent);
	}

	private void delete() {
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null && existing != null) {
			storage.history().delete(storage, dimension, existing);
			parent.markerNotice("gui.parchment_atlas.undo.notice", existing);
		}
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

	private static boolean inside(double mx, double my, int x0, int y0, int w, int h) {
		return mx >= x0 && mx < x0 + w && my >= y0 && my < y0 + h;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Layout l = layout;
		if (l == null) return;
		if (l.pointer() != 0) drawSpot(g, l.spotX(), l.spotY());
		drawPointer(g, l);
		BookRenderer.drawPage(BookRenderer.of(g), l.panelX(), l.panelY(), l.panelW(), l.panelH());
		Component tooltip = null;

		int ink = Theme.ink();
		g.text(font, title, l.contentX(), l.titleY(), ink, false);
		Component at = Component.translatable("gui.parchment_atlas.marker.at", x, z);
		g.text(font, at, l.contentX() + l.contentW() - font.width(at), l.titleY(), Theme.inkSoft(), false);

		// Name field: a lighter strip with an ink underline (darker while typing).
		boolean typing = labelBox != null && labelBox.isFocused();
		g.fill(l.contentX(), l.labelY(), l.contentX() + l.contentW(), l.labelY() + FIELD_H, Theme.hover());
		g.fill(l.contentX(), l.labelY() + FIELD_H - 1, l.contentX() + l.contentW(), l.labelY() + FIELD_H, typing ? ink : Theme.panelBorder());

		// Quick row: the current icon, then the recent combinations ("All icons" is a button at the right end).
		MarkerTexture current = MarkerTextures.get(icon);
		int qy = l.quickY();
		drawSelectedCell(g, l.contentX(), qy);
		drawInCell(g, current, l.contentX(), qy, color);
		if (inside(mouseX, mouseY, l.contentX(), qy, CELL, CELL)) tooltip = current.displayName();
		int dividerX = l.contentX() + CELL + QUICK_GAP / 2;
		g.fill(dividerX, qy + 3, dividerX + 1, qy + CELL - 3, Theme.panelBorder());
		if (recent.isEmpty()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.recent_empty"), l.recentX(0) + 2, qy + 6, Theme.inkSoft(), false);
		}
		for (int i = 0; i < recentShown(l); i++) {
			RecentMarkers.Entry e = recent.get(i);
			MarkerTexture t = MarkerTextures.get(e.icon());
			int cx = l.recentX(i);
			if (inside(mouseX, mouseY, cx, qy, CELL, CELL)) {
				g.fill(cx, qy, cx + CELL, qy + CELL, Theme.hover());
				Component name = t.accent() != null ? colorName(e.color()) : null;
				tooltip = name == null ? t.displayName() : Component.translatable("gui.parchment_atlas.marker.recent_entry", t.displayName(), name);
			}
			drawInCell(g, t, cx, qy, e.color());
		}

		// Colors: a swatch per color when the icon takes one, else a note that its colors are fixed.
		if (current.accent() != null) {
			for (int i = 0; i < Marker.COLORS.length; i++) {
				int sx = l.swatchX(i), sy = l.colorY();
				boolean selected = Marker.COLORS[i] == color;
				boolean hover = inside(mouseX, mouseY, sx - 2, sy - 2, SWATCH + 4, SWATCH + 4);
				if (hover) tooltip = Component.translatable("gui.parchment_atlas.marker.color." + COLOR_NAMES[i]);
				if (selected) outline(g, sx - 2, sy - 2, sx + SWATCH + 2, sy + SWATCH + 2, ink);
				g.fill(sx - 1, sy - 1, sx + SWATCH + 1, sy + SWATCH + 1, selected || hover ? ink : Theme.panelBorder());
				g.fill(sx, sy, sx + SWATCH, sy + SWATCH, ARGB.opaque(Marker.COLORS[i]));
				// The "selected" dot is black on light swatches and white on dark ones, so it shows on every color.
				if (selected) g.fill(sx + 4, sy + 4, sx + SWATCH - 4, sy + SWATCH - 4, luminance(Marker.COLORS[i]) > 0.35 ? 0xFF000000 : 0xFFFFFFFF);
			}
		} else {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.fixed_colors"), l.contentX(), l.colorY() + 2, Theme.inkSoft(), false);
		}

		if (l.expanded()) {
			// Tabs: the current one in ink and underlined, the other one soft.
			for (boolean tab : new boolean[]{false, true}) {
				Component text = tabLabel(tab);
				int tx = tabX(l, tab), tw = font.width(text);
				boolean isCurrent = tab == structures;
				boolean hover = inside(mouseX, mouseY, tx - 2, l.tabY(), tw + 4, TAB_H);
				g.text(font, text, tx, l.tabY() + 1, isCurrent || hover ? ink : Theme.inkSoft(), false);
				if (isCurrent) g.fill(tx, l.tabY() + 10, tx + tw, l.tabY() + 11, ink);
				else if (hover) g.fill(tx, l.tabY() + 10, tx + tw, l.tabY() + 11, Theme.hover());
			}

			List<MarkerTexture> icons = tabIcons();
			for (int i = 0; i < icons.size(); i++) {
				MarkerTexture t = icons.get(i);
				int cx = l.cellX(i), cy = l.cellY(i);
				boolean hover = inside(mouseX, mouseY, cx, cy, CELL, CELL);
				if (hover) tooltip = t.displayName();
				if (t.id().equals(icon)) drawSelectedCell(g, cx, cy);
				else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
				drawInCell(g, t, cx, cy, color);
			}
		}

		super.extractRenderState(g, mouseX, mouseY, delta);

		// An empty name box shows the icon's name in gray: that's what an unnamed marker is called.
		if (labelBox != null && labelBox.getValue().isEmpty()) {
			g.text(font, current.displayName(), labelBox.getX(), labelBox.getY(), Theme.inkSoft() & 0x99FFFFFF, false);
		}

		if (tooltip != null) g.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
	}

	/** Relative luminance (WCAG) of an RGB color, 0 = black, 1 = white. */
	static double luminance(int rgb) {
		double r = channel((rgb >> 16) & 0xFF), g = channel((rgb >> 8) & 0xFF), b = channel(rgb & 0xFF);
		return 0.2126 * r + 0.7152 * g + 0.0722 * b;
	}

	private static double channel(int c) {
		double v = c / 255.0;
		return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			// Enter on a focused button presses it; anywhere else it saves.
			if (labelBox == null || labelBox.isFocused() || getFocused() == null) {
				save();
				return true;
			}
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

		int qy = l.quickY();
		for (int i = 0; i < recentShown(l); i++) {
			if (inside(mx, my, l.recentX(i), qy, CELL, CELL)) {
				RecentMarkers.Entry e = recent.get(i);
				icon = e.icon();
				color = e.color();
				structures = MarkerTextures.get(icon).isStructure();
				if (doubleClick) save();
				return true;
			}
		}

		if (MarkerTextures.get(icon).accent() != null) {
			for (int i = 0; i < Marker.COLORS.length; i++) {
				if (inside(mx, my, l.swatchX(i) - 2, l.colorY() - 2, SWATCH + 4, SWATCH + 4)) {
					color = Marker.COLORS[i];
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
				icon = icons.get(index).id();
				if (doubleClick) save();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
