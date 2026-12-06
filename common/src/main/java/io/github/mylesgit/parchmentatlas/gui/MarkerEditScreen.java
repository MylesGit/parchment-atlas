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
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.List;

/**
 * Pick an icon, a name and a style for a marker. Opened by clicking the map in "add marker" mode, or by clicking an
 * existing marker to edit it.
 *
 * <p>A small card next to the marker's spot, with the atlas still showing around it. Top to bottom: the chosen icon
 * and the name; the Symbols / Structures tabs and the Colored checkbox; the icon grid; then To-do, Delete (when
 * editing) and Done. Esc cancels. A new marker starts on the icon and style used last.
 */
public class MarkerEditScreen extends Screen {
	/** Nine columns leave room for both tabs and the Colored checkbox on one row. */
	private static final int MIN_COLUMNS = 9;
	private static final int CELL = 18;
	private static final int FIELD_H = 20;
	/** The tabs and Colored checkbox row. */
	private static final int TAB_H = 12;
	private static final int BUTTON_H = 16;
	/** How far the card's pointer sticks out toward the marker's spot. */
	private static final int POINTER = 7;

	private final AtlasScreen parent;
	private final Identifier dimension;
	private final int x, z;
	private final @Nullable Marker existing;

	private Identifier icon;
	private boolean colored;
	private String label;
	private Marker.Task task;
	/** Which tab is showing: true = Structures, false = Symbols. */
	private boolean structures;
	private @Nullable EditBox labelBox;
	private @Nullable InkButton coloredBox;
	private @Nullable Layout layout;

	public MarkerEditScreen(AtlasScreen parent, Identifier dimension, int x, int z, @Nullable Marker existing) {
		super(Component.translatable(existing == null ? "gui.parchment_atlas.marker.title" : "gui.parchment_atlas.marker.edit_title"));
		this.parent = parent;
		this.dimension = dimension;
		this.x = x;
		this.z = z;
		this.existing = existing;
		this.icon = existing != null ? existing.icon() : MarkerTextures.DEFAULT;
		this.colored = existing != null && existing.colored();
		this.label = existing != null ? existing.label() : "";
		this.task = existing != null ? existing.task() : Marker.Task.NONE;
		// A new marker starts on the icon and style used last, so placing several of the same is quick.
		if (existing == null) {
			for (RecentMarkers.Entry e : RecentMarkers.decodeAll(AtlasConfig.get().recentMarkers)) {
				if (!MarkerTextures.has(e.icon())) continue;
				this.icon = e.icon();
				this.colored = e.colored();
				break;
			}
		}
		this.structures = MarkerTextures.get(icon).isStructure();
	}

	/**
	 * Positions of everything in the card. The grid is as tall as the bigger tab needs, so switching tabs never
	 * resizes the card. The card sits beside the marker's spot ({@code pointer}: 1 = card to the right, -1 = to the
	 * left, 0 = centered on the screen).
	 */
	public record Layout(int panelX, int panelY, int panelW, int panelH, int columns, int rows,
	                     int fieldY, int tabY, int gridY, int buttonY, int spotX, int spotY, int pointer) {
		public static Layout compute(int screenW, int screenH, int biggestTab, int spotX, int spotY, boolean spotShown) {
			int inset = BookRenderer.PAGE_INSET_X;
			int columns = MIN_COLUMNS;
			while (height(rows(biggestTab, columns)) > screenH - 8 && (columns + 1) * CELL + 2 * inset <= screenW - 8) columns++;
			int rows = rows(biggestTab, columns);
			int panelW = columns * CELL + 2 * inset;
			int panelH = height(rows);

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

			int fieldY = panelY + BookRenderer.PAGE_INSET_TOP;
			int tabY = fieldY + FIELD_H + 5;
			int gridY = tabY + TAB_H + 3;
			int buttonY = gridY + rows * CELL + 6;
			return new Layout(panelX, panelY, panelW, panelH, columns, rows, fieldY, tabY, gridY, buttonY, spotX, spotY, pointer);
		}

		private static int rows(int iconCount, int columns) {
			return Math.max(1, (iconCount + columns - 1) / columns);
		}

		private static int height(int rows) {
			return BookRenderer.PAGE_INSET_TOP + FIELD_H + 5 + TAB_H + 3 + rows * CELL + 6 + BUTTON_H + BookRenderer.PAGE_INSET_BOTTOM;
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

		/** Left edge of the name strip, right of the chosen icon. */
		public int fieldX() {
			return contentX() + FIELD_H + 4;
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
		return structureTab ? l.contentX() + font.width(tabLabel(false)) + 8 : l.contentX();
	}

	@Override
	protected void init() {
		super.init();
		int[] spot = parent.screenPosOf(x, z);
		Layout l = layout = Layout.compute(width, height, Math.max(tabIcons(false).size(), tabIcons(true).size()),
			spot[0], spot[1], parent.screenPosInMap(spot[0], spot[1]));
		int right = l.contentX() + l.contentW();

		// The name field: no stone border, ink text on a lighter strip with an underline (drawn in extractRenderState).
		labelBox = new EditBox(font, l.fieldX() + 4, l.fieldY() + 6, right - l.fieldX() - 8, 10, Component.translatable("gui.parchment_atlas.marker.label"));
		labelBox.setBordered(false);
		labelBox.setTextColor(Theme.ink());
		labelBox.setMaxLength(48);
		labelBox.setValue(label);
		labelBox.setResponder(text -> label = text);
		labelBox.setTooltip(Tooltip.create(Component.translatable("gui.parchment_atlas.marker.keys_hint")));
		addRenderableWidget(labelBox);
		setInitialFocus(labelBox);

		// Colored: a checkbox at the right of the tab row, grayed out when the icon has only one style.
		Component coloredText = Component.translatable("gui.parchment_atlas.marker.style.colored");
		int coloredW = font.width(coloredText) + 17;
		coloredBox = new InkButton(right - coloredW, l.tabY(), coloredW, TAB_H, coloredText, b -> {
			colored = !colored;
			syncColoredBox();
		}, true);
		addRenderableWidget(coloredBox);
		syncColoredBox();

		// To-do is a checkbox: on makes the marker an open to-do (or keeps it done if it already was), off clears it.
		Component todoText = Component.translatable("gui.parchment_atlas.marker.todo");
		InkButton todo = new InkButton(l.contentX(), l.buttonY(), font.width(todoText) + 17, BUTTON_H, todoText, b -> {
			InkButton box = (InkButton) b;
			box.setChecked(!box.checked());
			task = !box.checked() ? Marker.Task.NONE : task == Marker.Task.DONE ? Marker.Task.DONE : Marker.Task.OPEN;
		}, true);
		todo.setChecked(task != Marker.Task.NONE);
		todo.setTooltip(Tooltip.create(Component.translatable("gui.parchment_atlas.marker.task.tooltip")));
		addRenderableWidget(todo);

		int doneW = Math.max(44, font.width(CommonComponents.GUI_DONE) + 16);
		addRenderableWidget(new InkButton(right - doneW, l.buttonY(), doneW, BUTTON_H, CommonComponents.GUI_DONE, b -> save(), false));
		if (existing != null) {
			Component deleteText = Component.translatable("gui.parchment_atlas.marker.delete");
			int deleteW = font.width(deleteText) + 12;
			addRenderableWidget(new InkButton(right - doneW - 4 - deleteW, l.buttonY(), deleteW, BUTTON_H, deleteText, b -> delete(), false));
		}
	}

	/** Matches the Colored checkbox to the current icon and choice. */
	private void syncColoredBox() {
		if (coloredBox == null) return;
		boolean available = MarkerTextures.get(icon).hasColored();
		coloredBox.active = available;
		coloredBox.setChecked(available && colored);
		coloredBox.setTooltip(available ? null : Tooltip.create(Component.translatable("gui.parchment_atlas.marker.one_style")));
	}

	private void pickIcon(Identifier id) {
		icon = id;
		syncColoredBox();
	}

	private void save() {
		// Only icons that have a colored version keep the choice.
		boolean style = colored && MarkerTextures.get(icon).hasColored();
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null) {
			Marker saved;
			if (existing != null) {
				saved = existing.edited(x, z, icon, label.strip(), style, task);
				storage.history().edit(storage, dimension, existing, saved);
			} else {
				saved = new Marker(x, z, icon, label.strip(), style).withTask(task);
				storage.history().add(storage, dimension, saved);
			}
			parent.markerNotice(existing != null ? "gui.parchment_atlas.marker.saved_notice" : "gui.parchment_atlas.marker.added_notice", saved);
		}
		AtlasConfig config = AtlasConfig.get();
		config.recentMarkers = RecentMarkers.push(config.recentMarkers, new RecentMarkers.Entry(icon, style));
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

	/** An icon centered in a square cell of the given size. */
	private static void drawInCell(GuiGraphicsExtractor g, MarkerTexture t, int cx, int cy, int size, boolean colored) {
		float scale = 16.0F / Math.max(t.width(), t.height());
		// Center the icon in its cell regardless of the texture's own offset.
		float ox = cx + size / 2.0F - (t.offsetX() + t.width() / 2.0F) * scale;
		float oy = cy + size / 2.0F - (t.offsetY() + t.height() / 2.0F) * scale;
		t.draw(g, ox, oy, scale, colored, 1.0F);
	}

	private static void drawSelectedCell(GuiGraphicsExtractor g, int cx, int cy, int size) {
		g.fill(cx, cy, cx + size, cy + size, Theme.selected());
		// An ink outline, so the selection is clear (3:1+) and not just a faint tint.
		outline(g, cx, cy, cx + size, cy + size, Theme.ink());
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
		int right = l.contentX() + l.contentW();
		MarkerTexture current = MarkerTextures.get(icon);
		boolean showColored = colored && current.hasColored();

		// The chosen icon, then the name: a lighter strip with an ink underline (darker while typing).
		drawSelectedCell(g, l.contentX(), l.fieldY(), FIELD_H);
		drawInCell(g, current, l.contentX(), l.fieldY(), FIELD_H, showColored);
		if (inside(mouseX, mouseY, l.contentX(), l.fieldY(), FIELD_H, FIELD_H)) tooltip = current.displayName();
		boolean typing = labelBox != null && labelBox.isFocused();
		g.fill(l.fieldX(), l.fieldY(), right, l.fieldY() + FIELD_H, Theme.hover());
		g.fill(l.fieldX(), l.fieldY() + FIELD_H - 1, right, l.fieldY() + FIELD_H, typing ? ink : Theme.panelBorder());

		// Tabs: the current one in ink and underlined, the other one soft.
		for (boolean tab : new boolean[]{false, true}) {
			Component text = tabLabel(tab);
			int tx = tabX(l, tab), tw = font.width(text);
			boolean isCurrent = tab == structures;
			boolean hover = inside(mouseX, mouseY, tx - 2, l.tabY(), tw + 4, TAB_H);
			g.text(font, text, tx, l.tabY() + 2, isCurrent || hover ? ink : Theme.inkSoft(), false);
			if (isCurrent) g.fill(tx, l.tabY() + 11, tx + tw, l.tabY() + 12, ink);
			else if (hover) g.fill(tx, l.tabY() + 11, tx + tw, l.tabY() + 12, Theme.hover());
		}

		// The grid, drawn in the chosen style so it shows what you'll get.
		List<MarkerTexture> icons = tabIcons();
		for (int i = 0; i < icons.size(); i++) {
			MarkerTexture t = icons.get(i);
			int cx = l.cellX(i), cy = l.cellY(i);
			boolean hover = inside(mouseX, mouseY, cx, cy, CELL, CELL);
			if (hover) tooltip = t.displayName();
			if (t.id().equals(icon)) drawSelectedCell(g, cx, cy, CELL);
			else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
			drawInCell(g, t, cx, cy, CELL, colored);
		}

		super.extractRenderState(g, mouseX, mouseY, delta);

		// An empty name box shows the icon's name in gray: that's what an unnamed marker is called.
		if (labelBox != null && labelBox.getValue().isEmpty()) {
			g.text(font, current.displayName(), labelBox.getX(), labelBox.getY(), Theme.inkSoft() & 0x99FFFFFF, false);
		}

		if (tooltip != null) g.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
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
		// While typing the name, Up/Down pick the icon on the current tab and Shift+Up/Down switch Colored (Tab still
		// moves to the buttons, where the arrow keys move between them as usual).
		boolean up = event.key() == InputConstants.KEY_UP, down = event.key() == InputConstants.KEY_DOWN;
		if ((up || down) && labelBox != null && labelBox.isFocused()) {
			if (event.hasShiftDown()) {
				if (MarkerTextures.get(icon).hasColored()) {
					colored = !colored;
					syncColoredBox();
				}
			} else {
				List<MarkerTexture> icons = tabIcons();
				if (!icons.isEmpty()) {
					int i = Math.max(0, indexOf(icons, icon));
					pickIcon(icons.get(Math.floorMod(i + (up ? -1 : 1), icons.size())).id());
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

		if (my >= l.tabY() && my < l.tabY() + TAB_H) {
			for (boolean tab : new boolean[]{false, true}) {
				int tx = tabX(l, tab);
				if (mx >= tx - 2 && mx < tx + font.width(tabLabel(tab)) + 2) {
					structures = tab;
					return true;
				}
			}
		}

		List<MarkerTexture> icons = tabIcons();
		if (mx >= l.contentX() && mx < l.contentX() + l.contentW() && my >= l.gridY() && my < l.gridY() + l.rows() * CELL) {
			int index = (int) ((my - l.gridY()) / CELL) * l.columns() + (int) ((mx - l.contentX()) / CELL);
			if (index >= 0 && index < icons.size()) {
				pickIcon(icons.get(index).id());
				if (doubleClick) save();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
