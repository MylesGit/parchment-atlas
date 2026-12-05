package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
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

import java.util.List;

/**
 * Pick an icon, a label and an accent color for a marker. Opened by clicking the map in "add marker" mode,
 * or by clicking an existing marker to edit it.
 *
 * <p>The icons are split into two tabs, Symbols and Structures, so the panel stays small. Clicking an icon that
 * has a tintable accent layer opens a small color picker under it; picking a color there closes it.
 */
public class MarkerEditScreen extends Screen {
	private static final int MIN_COLUMNS = 10;
	private static final int CELL = 20;
	private static final int SWATCH = 12;
	/** Distance from one swatch to the next in the color picker. */
	private static final int SWATCH_STEP = SWATCH + 3;
	private static final int PICKER_COLUMNS = 5;
	private static final int PICKER_PAD = 4;
	/** The Symbols / Structures tab row. */
	private static final int TAB_H = 12;
	/** The line saying which keys pick the icon and color. */
	private static final int HINT_H = 12;
	/** Names for {@link Marker#COLORS}, in the same order, for the swatch tooltips. */
	private static final String[] COLOR_NAMES = {
		"red", "orange", "yellow", "green", "light_blue", "blue", "purple", "white", "gray", "brown"
	};

	private final AtlasScreen parent;
	private final Identifier dimension;
	private final int x, z;
	private final @Nullable Marker existing;

	private Identifier icon;
	private int color;
	private String label;
	private Marker.Task task;
	/** Which tab is showing: true = Structures, false = Symbols. */
	private boolean structures;
	/** The icon whose color picker is open, or null when it's closed. */
	private @Nullable Identifier pickerFor;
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
	}

	private static Component taskLabel(Marker.Task task) {
		return Component.translatable("gui.parchment_atlas.marker.task", Component.translatable("gui.parchment_atlas.marker.task." + task.id()));
	}

	/**
	 * Positions of everything in the panel. Rows, top to bottom: title + coordinates, label box, tabs, icon grid,
	 * key hint, buttons. The grid is as tall as the bigger tab needs, so switching tabs never resizes the panel.
	 * On short screens the grid gets more columns (fewer rows) so it all fits.
	 */
	public record Layout(int panelX, int panelY, int panelW, int panelH, int columns, int rows,
	                     int titleY, int labelY, int tabY, int gridY, int hintY, int buttonY) {
		public static Layout compute(int screenW, int screenH, int biggestTab) {
			int inset = BookRenderer.PAGE_INSET_X;
			int columns = MIN_COLUMNS;
			while (height(rows(biggestTab, columns)) > screenH - 8 && (columns + 1) * CELL + 2 * inset <= screenW - 8) columns++;
			int rows = rows(biggestTab, columns);
			int panelW = columns * CELL + 2 * inset;
			int panelH = height(rows);
			int panelX = (screenW - panelW) / 2;
			int panelY = Math.max(2, (screenH - panelH) / 2);
			int titleY = panelY + BookRenderer.PAGE_INSET_TOP;
			int labelY = titleY + 13;
			int tabY = labelY + 18 + 6;
			int gridY = tabY + TAB_H + 2;
			int hintY = gridY + rows * CELL + 6;
			int buttonY = hintY + HINT_H;
			return new Layout(panelX, panelY, panelW, panelH, columns, rows, titleY, labelY, tabY, gridY, hintY, buttonY);
		}

		private static int rows(int iconCount, int columns) {
			return Math.max(1, (iconCount + columns - 1) / columns);
		}

		private static int height(int rows) {
			return BookRenderer.PAGE_INSET_TOP + 13 + 18 + 6 + TAB_H + 2 + rows * CELL + 6 + HINT_H + 20 + BookRenderer.PAGE_INSET_BOTTOM;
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
	}

	/** Where the color picker sits: under its icon, or above it when there's no room below. */
	private record Picker(int x, int y, int w, int h) {
		static Picker at(Layout l, int index) {
			int w = PICKER_COLUMNS * SWATCH_STEP - (SWATCH_STEP - SWATCH) + 2 * PICKER_PAD;
			int pickerRows = (Marker.COLORS.length + PICKER_COLUMNS - 1) / PICKER_COLUMNS;
			int h = pickerRows * SWATCH_STEP - (SWATCH_STEP - SWATCH) + 2 * PICKER_PAD;
			int cx = l.cellX(index), cy = l.cellY(index);
			int px = Math.max(l.panelX() + 2, Math.min(cx + CELL / 2 - w / 2, l.panelX() + l.panelW() - w - 2));
			int py = cy + CELL + 1;
			if (py + h > l.panelY() + l.panelH() - 2) py = cy - h - 1;
			return new Picker(px, py, w, h);
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}

		int swatchX(int i) {
			return x + PICKER_PAD + (i % PICKER_COLUMNS) * SWATCH_STEP;
		}

		int swatchY(int i) {
			return y + PICKER_PAD + (i / PICKER_COLUMNS) * SWATCH_STEP;
		}

		/** The swatch under the mouse, or -1. The gaps between swatches count too, so it's easy to hit. */
		int swatchAt(double mx, double my) {
			for (int i = 0; i < Marker.COLORS.length; i++) {
				int sx = swatchX(i), sy = swatchY(i);
				if (mx >= sx - 1 && mx < sx + SWATCH + 2 && my >= sy - 1 && my < sy + SWATCH + 2) return i;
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

	private static int indexOf(List<MarkerTexture> icons, @Nullable Identifier id) {
		if (id == null) return -1;
		for (int i = 0; i < icons.size(); i++) if (icons.get(i).id().equals(id)) return i;
		return -1;
	}

	private @Nullable Picker picker() {
		Layout l = layout;
		if (l == null || pickerFor == null) return null;
		int index = indexOf(tabIcons(), pickerFor);
		return index < 0 ? null : Picker.at(l, index);
	}

	private Component tabLabel(boolean structureTab) {
		return Component.translatable(structureTab ? "gui.parchment_atlas.marker.structures" : "gui.parchment_atlas.marker.symbols");
	}

	/** Left edge of a tab label; the two sit side by side with a gap. */
	private int tabX(Layout l, boolean structureTab) {
		return structureTab ? l.contentX() + font.width(tabLabel(false)) + 12 : l.contentX();
	}

	@Override
	protected void init() {
		super.init();
		Layout l = layout = Layout.compute(width, height, Math.max(tabIcons(false).size(), tabIcons(true).size()));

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
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, width, height, 0xA0000000);
	}

	private static void outline(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int argb) {
		g.fill(x0, y0, x1, y0 + 1, argb);
		g.fill(x0, y1 - 1, x1, y1, argb);
		g.fill(x0, y0, x0 + 1, y1, argb);
		g.fill(x1 - 1, y0, x1, y1, argb);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Layout l = layout;
		if (l == null) return;
		BookRenderer.drawPage(BookRenderer.of(g), l.panelX(), l.panelY(), l.panelW(), l.panelH());
		Picker picker = picker();
		boolean overPicker = picker != null && picker.contains(mouseX, mouseY);

		int ink = Theme.ink();
		g.text(font, title, l.contentX(), l.titleY(), ink, false);
		Component at = Component.translatable("gui.parchment_atlas.marker.at", x, z);
		g.text(font, at, l.contentX() + l.contentW() - font.width(at), l.titleY(), Theme.inkSoft(), false);

		// Tabs: the current one in ink and underlined, the other one soft.
		for (boolean tab : new boolean[]{false, true}) {
			Component text = tabLabel(tab);
			int tx = tabX(l, tab), tw = font.width(text);
			boolean current = tab == structures;
			boolean hover = !overPicker && mouseX >= tx - 2 && mouseX < tx + tw + 2 && mouseY >= l.tabY() && mouseY < l.tabY() + TAB_H;
			g.text(font, text, tx, l.tabY() + 1, current || hover ? ink : Theme.inkSoft(), false);
			if (current) g.fill(tx, l.tabY() + 10, tx + tw, l.tabY() + 11, ink);
			else if (hover) g.fill(tx, l.tabY() + 10, tx + tw, l.tabY() + 11, Theme.hover());
		}

		List<MarkerTexture> icons = tabIcons();
		MarkerTexture hovered = null;
		for (int i = 0; i < icons.size(); i++) {
			MarkerTexture t = icons.get(i);
			int cx = l.cellX(i), cy = l.cellY(i);
			boolean selected = t.id().equals(icon);
			boolean hover = !overPicker && mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;
			if (hover) hovered = t;
			if (selected) {
				g.fill(cx, cy, cx + CELL, cy + CELL, Theme.selected());
				// An ink outline, so the selection is clear (3:1+) and not just a faint tint.
				outline(g, cx, cy, cx + CELL, cy + CELL, ink);
			}
			else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
			float scale = 16.0F / Math.max(t.width(), t.height());
			// Center the icon in its cell regardless of the texture's own offset.
			float ox = cx + CELL / 2.0F - (t.offsetX() + t.width() / 2.0F) * scale;
			float oy = cy + CELL / 2.0F - (t.offsetY() + t.height() / 2.0F) * scale;
			t.draw(g, ox, oy, scale, color, 1.0F);
			// The chosen color as a small chip in the corner of the selected icon, when the icon takes a color.
			if (selected && t.accent() != null) {
				g.fill(cx + CELL - 6, cy + CELL - 6, cx + CELL - 1, cy + CELL - 1, ink);
				g.fill(cx + CELL - 5, cy + CELL - 5, cx + CELL - 2, cy + CELL - 2, ARGB.opaque(color));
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
			g.text(font, MarkerTextures.get(icon).displayName(), labelBox.getX() + 4, labelBox.getY() + 5, 0xFF8A8A8A, false);
		}

		// The color picker goes on top of everything else, buttons included.
		int hoveredSwatch = -1;
		if (picker != null) {
			g.fill(picker.x(), picker.y(), picker.x() + picker.w(), picker.y() + picker.h(), Theme.halo());
			outline(g, picker.x(), picker.y(), picker.x() + picker.w(), picker.y() + picker.h(), Theme.panelBorder());
			hoveredSwatch = picker.swatchAt(mouseX, mouseY);
			for (int i = 0; i < Marker.COLORS.length; i++) {
				int sx = picker.swatchX(i), sy = picker.swatchY(i);
				boolean selected = Marker.COLORS[i] == color;
				int border = selected || i == hoveredSwatch ? ink : Theme.panelBorder();
				g.fill(sx - 1, sy - 1, sx + SWATCH + 1, sy + SWATCH + 1, border);
				g.fill(sx, sy, sx + SWATCH, sy + SWATCH, ARGB.opaque(Marker.COLORS[i]));
				// The "selected" dot is black on light swatches and white on dark ones, so it shows on every color.
				if (selected) g.fill(sx + 4, sy + 4, sx + SWATCH - 4, sy + SWATCH - 4, luminance(Marker.COLORS[i]) > 0.35 ? 0xFF000000 : 0xFFFFFFFF);
			}
		}

		if (hoveredSwatch >= 0) g.setTooltipForNextFrame(font, Component.translatable("gui.parchment_atlas.marker.color." + COLOR_NAMES[hoveredSwatch]), mouseX, mouseY);
		else if (hovered != null) g.setTooltipForNextFrame(font, hovered.displayName(), mouseX, mouseY);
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
		if (picker != null) {
			int swatch = picker.swatchAt(mx, my);
			if (swatch >= 0) {
				color = Marker.COLORS[swatch];
				pickerFor = null;
				return true;
			}
			if (picker.contains(mx, my)) return true;
			pickerFor = null;
		}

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
				MarkerTexture t = icons.get(index);
				if (doubleClick) {
					icon = t.id();
					save();
					return true;
				}
				// Clicking the selected icon again closes its picker; any icon that takes a color opens one.
				boolean wasOpen = t.id().equals(openBefore);
				icon = t.id();
				pickerFor = t.accent() != null && !wasOpen ? t.id() : null;
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
