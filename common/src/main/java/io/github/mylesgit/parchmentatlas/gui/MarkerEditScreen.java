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
 */
public class MarkerEditScreen extends Screen {
	private static final int MIN_COLUMNS = 10;
	private static final int CELL = 20;
	private static final int SWATCH = 12;
	/** The line saying which keys pick the icon and color. */
	private static final int HINT_H = 12;

	private final AtlasScreen parent;
	private final Identifier dimension;
	private final int x, z;
	private final @Nullable Marker existing;

	private Identifier icon;
	private int color;
	private String label;
	private Marker.Task task;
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
	}

	private static Component taskLabel(Marker.Task task) {
		return Component.translatable("gui.parchment_atlas.marker.task", Component.translatable("gui.parchment_atlas.marker.task." + task.id()));
	}

	/**
	 * Positions of everything in the panel. Rows, top to bottom: title + coordinates, label box, icon grid,
	 * color swatches, buttons. On short screens the icon grid gets more columns (fewer rows) so it all fits.
	 */
	public record Layout(int panelX, int panelY, int panelW, int panelH, int columns, int rows,
	                     int titleY, int labelY, int gridY, int swatchY, int swatchX, int swatchStep, int hintY, int buttonY) {
		public static Layout compute(int screenW, int screenH, int iconCount, int colorLabelWidth) {
			int inset = BookRenderer.PAGE_INSET_X;
			int columns = MIN_COLUMNS;
			while (height(rows(iconCount, columns)) > screenH - 8 && (columns + 1) * CELL + 2 * inset <= screenW - 8) columns++;
			int rows = rows(iconCount, columns);
			int panelW = columns * CELL + 2 * inset;
			int panelH = height(rows);
			int panelX = (screenW - panelW) / 2;
			int panelY = Math.max(2, (screenH - panelH) / 2);
			int titleY = panelY + BookRenderer.PAGE_INSET_TOP;
			int labelY = titleY + 13;
			int gridY = labelY + 18 + 6;
			int swatchY = gridY + rows * CELL + 6;
			int contentW = columns * CELL;
			int swatchX = panelX + inset + colorLabelWidth + 6;
			int swatchStep = Math.max(SWATCH + 1, Math.min(SWATCH + 4, (panelX + inset + contentW - swatchX) / Marker.COLORS.length));
			int hintY = swatchY + SWATCH + 6;
			int buttonY = hintY + HINT_H;
			return new Layout(panelX, panelY, panelW, panelH, columns, rows, titleY, labelY, gridY, swatchY, swatchX, swatchStep, hintY, buttonY);
		}

		private static int rows(int iconCount, int columns) {
			return Math.max(1, (iconCount + columns - 1) / columns);
		}

		private static int height(int rows) {
			return BookRenderer.PAGE_INSET_TOP + 13 + 18 + 6 + rows * CELL + 6 + SWATCH + 6 + HINT_H + 20 + BookRenderer.PAGE_INSET_BOTTOM;
		}

		public int contentX() {
			return panelX + BookRenderer.PAGE_INSET_X;
		}

		public int contentW() {
			return columns * CELL;
		}
	}

	@Override
	protected void init() {
		super.init();
		Layout l = layout = Layout.compute(width, height, MarkerTextures.all().size(),
			font.width(Component.translatable("gui.parchment_atlas.marker.color")));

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

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Layout l = layout;
		if (l == null) return;
		BookRenderer.drawPage(BookRenderer.of(g), l.panelX(), l.panelY(), l.panelW(), l.panelH());

		int ink = Theme.ink();
		g.text(font, title, l.contentX(), l.titleY(), ink, false);
		Component at = Component.translatable("gui.parchment_atlas.marker.at", x, z);
		g.text(font, at, l.contentX() + l.contentW() - font.width(at), l.titleY(), Theme.inkSoft(), false);

		List<MarkerTexture> icons = MarkerTextures.all();
		MarkerTexture hovered = null;
		for (int i = 0; i < icons.size(); i++) {
			MarkerTexture t = icons.get(i);
			int cx = l.contentX() + (i % l.columns()) * CELL;
			int cy = l.gridY() + (i / l.columns()) * CELL;
			boolean selected = t.id().equals(icon);
			boolean hover = mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;
			if (hover) hovered = t;
			if (selected) {
				g.fill(cx, cy, cx + CELL, cy + CELL, Theme.selected());
				// An ink outline, so the selection is clear (3:1+) and not just a faint tint.
				g.fill(cx, cy, cx + CELL, cy + 1, Theme.ink());
				g.fill(cx, cy + CELL - 1, cx + CELL, cy + CELL, Theme.ink());
				g.fill(cx, cy, cx + 1, cy + CELL, Theme.ink());
				g.fill(cx + CELL - 1, cy, cx + CELL, cy + CELL, Theme.ink());
			}
			else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
			float scale = 16.0F / Math.max(t.width(), t.height());
			// Center the icon in its cell regardless of the texture's own offset.
			float ox = cx + CELL / 2.0F - (t.offsetX() + t.width() / 2.0F) * scale;
			float oy = cy + CELL / 2.0F - (t.offsetY() + t.height() / 2.0F) * scale;
			t.draw(g, ox, oy, scale, color, 1.0F);
		}

		g.text(font, Component.translatable("gui.parchment_atlas.marker.color"), l.contentX(), l.swatchY() + 2, ink, false);
		for (int i = 0; i < Marker.COLORS.length; i++) {
			int sx = l.swatchX() + i * l.swatchStep();
			int sy = l.swatchY();
			boolean selected = Marker.COLORS[i] == color;
			g.fill(sx - 1, sy - 1, sx + SWATCH + 1, sy + SWATCH + 1, selected ? Theme.ink() : Theme.panelBorder());
			g.fill(sx, sy, sx + SWATCH, sy + SWATCH, ARGB.opaque(Marker.COLORS[i]));
			// The "selected" dot is black on light swatches and white on dark ones, so it shows on every color.
			if (selected) g.fill(sx + 4, sy + 4, sx + SWATCH - 4, sy + SWATCH - 4, luminance(Marker.COLORS[i]) > 0.35 ? 0xFF000000 : 0xFFFFFFFF);
		}

		// Which keys pick the icon and color, centered under the swatches.
		Component hint = Component.translatable("gui.parchment_atlas.marker.keys_hint");
		if (font.width(hint) <= l.contentW()) {
			g.text(font, hint, l.contentX() + (l.contentW() - font.width(hint)) / 2, l.hintY(), Theme.inkSoft(), false);
		}

		super.extractRenderState(g, mouseX, mouseY, delta);

		// An empty name box shows the icon's name in gray: that's what an unnamed marker is called.
		if (labelBox != null && labelBox.getValue().isEmpty()) {
			g.text(font, MarkerTextures.get(icon).displayName(), labelBox.getX() + 4, labelBox.getY() + 5, 0xFF8A8A8A, false);
		}

		if (hovered != null) g.setTooltipForNextFrame(font, hovered.displayName(), mouseX, mouseY);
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
			save();
			return true;
		}
		// While typing the name, Up/Down pick the icon and Shift+Up/Down the color (Tab still moves to the buttons,
		// where the arrow keys move between them as usual).
		boolean up = event.key() == InputConstants.KEY_UP, down = event.key() == InputConstants.KEY_DOWN;
		if ((up || down) && labelBox != null && labelBox.isFocused()) {
			int step = up ? -1 : 1;
			if (event.hasShiftDown()) {
				int i = 0;
				for (int k = 0; k < Marker.COLORS.length; k++) if (Marker.COLORS[k] == color) i = k;
				color = Marker.COLORS[Math.floorMod(i + step, Marker.COLORS.length)];
			} else {
				List<MarkerTexture> icons = MarkerTextures.all();
				int i = 0;
				for (int k = 0; k < icons.size(); k++) if (icons.get(k).id().equals(icon)) i = k;
				icon = icons.get(Math.floorMod(i + step, icons.size())).id();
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
		List<MarkerTexture> icons = MarkerTextures.all();
		if (mx >= l.contentX() && mx < l.contentX() + l.contentW() && my >= l.gridY() && my < l.gridY() + l.rows() * CELL) {
			int index = (int) ((my - l.gridY()) / CELL) * l.columns() + (int) ((mx - l.contentX()) / CELL);
			if (index >= 0 && index < icons.size()) {
				icon = icons.get(index).id();
				if (doubleClick) save();
				return true;
			}
		}
		if (my >= l.swatchY() - 1 && my < l.swatchY() + SWATCH + 1) {
			for (int i = 0; i < Marker.COLORS.length; i++) {
				int sx = l.swatchX() + i * l.swatchStep();
				if (mx >= sx - 1 && mx < sx + SWATCH + 1) {
					color = Marker.COLORS[i];
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
