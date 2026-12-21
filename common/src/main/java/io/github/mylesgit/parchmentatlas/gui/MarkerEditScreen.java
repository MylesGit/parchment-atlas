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
import java.util.OptionalInt;

/**
 * Pick an icon, a name and a style for a marker. Opened by clicking the map in "add marker" mode, or by clicking an
 * existing marker to edit it.
 *
 * <p>A small card next to the marker's spot, with the atlas still showing around it. Top to bottom: the chosen icon,
 * the name and the style switch ("Default" or "Colored"; the icon beside the name shows the result); the note; the
 * coordinates; the icons used most recently; the Symbols / Structures tabs; the icon grid with the name of the icon
 * under the mouse (or the chosen one) below it; then To-do, Delete (when editing) and Done. Esc cancels. A new marker
 * starts on the icon and style used last.
 */
public class MarkerEditScreen extends Screen {
	/** Width of the style switch's two stacked words. */
	private static final int STYLE_W = 46;
	/** Nine columns leave room for the name field beside the style switch. */
	private static final int MIN_COLUMNS = 9;
	private static final int CELL = 18;
	private static final int FIELD_H = 20;
	/** The note line under the name: shorter, it's the lesser field. */
	private static final int NOTE_H = 14;
	/** The tabs row. */
	private static final int TAB_H = 12;
	/** The coordinates line, like the note's. */
	private static final int COORD_H = 14;
	/** The line under the grid naming the icon under the mouse, or the chosen one. */
	private static final int CAPTION_H = 11;
	private static final int BUTTON_H = 16;
	/** How far the card's pointer sticks out toward the marker's spot. */
	private static final int POINTER = 7;

	private final AtlasScreen parent;
	private final Identifier dimension;
	/** Where the marker goes: where it was opened, or what's typed in the coordinates line. */
	private int x, z;
	private final @Nullable Marker existing;

	private Identifier icon;
	private boolean colored;
	private String label;
	private String note;
	private Marker.Task task;
	/** Which tab is showing: true = Structures, false = Symbols. */
	private boolean structures;
	private @Nullable EditBox labelBox, noteBox, coordBox;
	private @Nullable InkButton groundButton;
	/** The icons used most recently, newest first, offered as one-click picks above the tabs. */
	private List<RecentMarkers.Entry> recent = List.of();
	private @Nullable StyleButton defaultStyle, coloredStyle;
	private @Nullable InkButton todoBox;
	private @Nullable Layout layout;
	/** The player's height for "mark where I'm standing" (empty otherwise): the marker keeps it. */
	private OptionalInt standingY = OptionalInt.empty();

	/** For "mark where I'm standing": the new marker gets the height you're at, not the ground above a cave. */
	public MarkerEditScreen standingAt(int y) {
		this.standingY = OptionalInt.of(y);
		return this;
	}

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
		this.note = existing != null ? existing.note() : "";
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
	                     int fieldY, int noteY, int coordY, int recentY, int tabY, int gridY, int captionY, int buttonY,
	                     int spotX, int spotY, int pointer) {
		/** With {@code recentRow}, room for the row of recent icons above the tabs. */
		public static Layout compute(int screenW, int screenH, int biggestTab, int spotX, int spotY, boolean spotShown, boolean recentRow) {
			int inset = BookRenderer.PAGE_INSET_X;
			int columns = MIN_COLUMNS;
			while (height(rows(biggestTab, columns), recentRow) > screenH - 8 && (columns + 1) * CELL + 2 * inset <= screenW - 8) columns++;
			int rows = rows(biggestTab, columns);
			int panelW = columns * CELL + 2 * inset;
			int panelH = height(rows, recentRow);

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
			int noteY = fieldY + FIELD_H + 3;
			int coordY = noteY + NOTE_H + 3;
			int recentY = coordY + COORD_H + 5;
			int tabY = recentY + (recentRow ? CELL + 4 : 0);
			int gridY = tabY + TAB_H + 3;
			int captionY = gridY + rows * CELL + 2;
			int buttonY = captionY + CAPTION_H + 4;
			return new Layout(panelX, panelY, panelW, panelH, columns, rows, fieldY, noteY, coordY, recentY, tabY, gridY, captionY, buttonY,
				spotX, spotY, pointer);
		}

		private static int rows(int iconCount, int columns) {
			return Math.max(1, (iconCount + columns - 1) / columns);
		}

		private static int height(int rows, boolean recentRow) {
			return BookRenderer.PAGE_INSET_TOP + FIELD_H + 3 + NOTE_H + 3 + COORD_H + 5 + (recentRow ? CELL + 4 : 0) + TAB_H + 3
				+ rows * CELL + 2 + CAPTION_H + 4 + BUTTON_H + BookRenderer.PAGE_INSET_BOTTOM;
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

		/** Left edge of the style switch (Default over Colored, in words) at the right end of the name row. */
		public int styleX() {
			return contentX() + contentW() - STYLE_W;
		}

		/** Right edge of the name strip, leaving a gap before the style switch. */
		public int fieldRight() {
			return styleX() - 4;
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
		recent = RecentMarkers.decodeAll(AtlasConfig.get().recentMarkers).stream().filter(e -> MarkerTextures.has(e.icon())).toList();
		Layout l = layout = Layout.compute(width, height, Math.max(tabIcons(false).size(), tabIcons(true).size()),
			spot[0], spot[1], parent.screenPosInMap(spot[0], spot[1]), !recent.isEmpty());
		int right = l.contentX() + l.contentW();

		// The name field: no stone border, ink text on a lighter strip with an underline (drawn in extractRenderState).
		labelBox = new EditBox(font, l.fieldX() + 4, l.fieldY() + 6, l.fieldRight() - l.fieldX() - 8, 10, Component.translatable("gui.parchment_atlas.marker.label"));
		labelBox.setBordered(false);
		labelBox.setTextColor(Theme.ink());
		labelBox.setMaxLength(48);
		labelBox.setValue(label);
		labelBox.setResponder(text -> label = text);
		addRenderableWidget(labelBox);
		setInitialFocus(labelBox);

		// The note: a line of its own under the name, the full width of the card.
		noteBox = new EditBox(font, l.contentX() + 4, l.noteY() + 3, l.contentW() - 8, 10, Component.translatable("gui.parchment_atlas.marker.note"));
		noteBox.setBordered(false);
		noteBox.setTextColor(Theme.ink());
		noteBox.setMaxLength(80);
		noteBox.setValue(note);
		noteBox.setResponder(text -> note = text);
		addRenderableWidget(noteBox);

		// The coordinates: "x y z", ready to change or to paste over ("x z", or a shared "Name (x, z)" works too). A
		// Ground button at the end puts in the height of the ground there.
		Component groundText = Component.translatable("gui.parchment_atlas.marker.ground");
		int groundW = font.width(groundText) + 8;
		int coordX = l.contentX() + font.width(Component.translatable("gui.parchment_atlas.marker.coords_label")) + 8;
		coordBox = new EditBox(font, coordX, l.coordY() + 3, right - groundW - 4 - coordX - 4, 10, Component.translatable("gui.parchment_atlas.marker.coords"));
		coordBox.setBordered(false);
		coordBox.setTextColor(Theme.ink());
		coordBox.setMaxLength(60);
		coordBox.setValue(coordText(x, startY(), z));
		addRenderableWidget(coordBox);
		groundButton = addRenderableWidget(new InkButton(right - groundW, l.coordY(), groundW, COORD_H, groundText, b -> {
			int[] typed = typedCoords();
			int gx = typed != null ? typed[0] : x, gz = typed != null ? typed[1] : z;
			if (coordBox != null) coordBox.setValue(coordText(gx, MarkerHeight.ground(dimension, gx, gz), gz));
		}, false));

		// The style switch: "Default" over "Colored", the one in use outlined in ink. The icon on the left of the name
		// shows the result; Colored grays out when the icon has one style.
		defaultStyle = addRenderableWidget(new StyleButton(l.styleX(), l.fieldY(), false));
		coloredStyle = addRenderableWidget(new StyleButton(l.styleX(), l.fieldY() + FIELD_H / 2, true));
		syncStyle();

		// To-do is a checkbox: on makes the marker an open to-do (or keeps it done if it already was), off clears it.
		Component todoText = Component.translatable("gui.parchment_atlas.marker.todo");
		InkButton todo = todoBox = new InkButton(l.contentX(), l.buttonY(), font.width(todoText) + 17, BUTTON_H, todoText, b -> {
			InkButton box = (InkButton) b;
			box.setChecked(!box.checked());
			task = !box.checked() ? Marker.Task.NONE : task == Marker.Task.DONE ? Marker.Task.DONE : Marker.Task.OPEN;
		}, true);
		todo.setChecked(task != Marker.Task.NONE);
		addRenderableWidget(todo);

		int doneW = Math.max(44, font.width(CommonComponents.GUI_DONE) + 16);
		addRenderableWidget(new InkButton(right - doneW, l.buttonY(), doneW, BUTTON_H, CommonComponents.GUI_DONE, b -> save(), false));
		if (existing != null) {
			// Delete is plain red ink, like Delete in the map's right-click menu, so it doesn't weigh as much as Done.
			Component deleteText = Component.translatable("gui.parchment_atlas.marker.delete");
			int deleteW = font.width(deleteText) + 8;
			addRenderableWidget(new InkButton(right - doneW - 6 - deleteW, l.buttonY(), deleteW, BUTTON_H, deleteText, b -> delete(), false).danger());
		}
	}

	/** The height shown when the editor opens: the marker's, where you stand, or the ground's (empty if unknown). */
	private OptionalInt startY() {
		if (existing != null && existing.y().isPresent()) return existing.y();
		if (standingY.isPresent()) return standingY;
		return MarkerHeight.ground(dimension, x, z);
	}

	private static String coordText(int x, OptionalInt y, int z) {
		return y.isPresent() ? x + " " + y.getAsInt() + " " + z : x + " " + z;
	}

	/**
	 * What's typed in the coordinates line: {x, z} or {x, z, y}, or null when it isn't coordinates. A pasted
	 * "Name (x, z)" counts, and gives an unnamed marker its name.
	 */
	private int @Nullable [] typedCoords() {
		if (coordBox == null) return null;
		String text = coordBox.getValue();
		io.github.mylesgit.parchmentatlas.data.MarkerShare.Shared shared = io.github.mylesgit.parchmentatlas.data.MarkerShare.parseShared(text);
		if (shared != null) return new int[]{shared.x(), shared.z()};
		return CoordinateQuery.parseWithHeight(text);
	}

	/** Matches the style switch to the current icon: Colored can't be picked when the icon has only one style. */
	private void syncStyle() {
		if (coloredStyle != null) coloredStyle.active = MarkerTextures.get(icon).hasColored();
	}

	/** Whether the colored style is in use: chosen, and the icon has one. */
	private boolean showsColored() {
		return colored && MarkerTextures.get(icon).hasColored();
	}

	private void pickIcon(Identifier id) {
		icon = id;
		syncStyle();
	}

	/**
	 * One half of the style switch: a style's name, outlined in ink when that style is in use.
	 * A real button, so Tab reaches it and Enter or Space picks it.
	 */
	private final class StyleButton extends Button {
		private final boolean isColored;

		StyleButton(int x, int y, boolean coloredStyle) {
			super(x, y, STYLE_W, FIELD_H / 2, Component.translatable(coloredStyle ? "gui.parchment_atlas.marker.style.colored" : "gui.parchment_atlas.marker.style.default"),
				b -> colored = coloredStyle, DEFAULT_NARRATION);
			this.isColored = coloredStyle;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
			boolean inUse = showsColored() == isColored;
			boolean lit = active && (isHovered() || isFocused());
			// Like the tabs: the style in use in ink and underlined, the other soft (underlined faintly under the mouse).
			Component name = getMessage();
			int color = !active ? (Theme.inkSoft() & 0xFFFFFF) | 0x80000000 : inUse || lit ? Theme.ink() : Theme.inkSoft();
			// The two words are stacked 10 pixels apart: the underline goes in the row under the letters.
			int w = font.width(name), tx = x0 + (getWidth() - w) / 2, ty = y0;
			g.text(font, name, tx, ty, color, false);
			if (inUse) g.fill(tx, ty + 8, tx + w, ty + 9, Theme.ink());
			else if (lit) g.fill(tx, ty + 8, tx + w, ty + 9, Theme.hover());
		}
	}

	private void save() {
		// Only icons that have a colored version keep the choice.
		boolean style = colored && MarkerTextures.get(icon).hasColored();
		// Coordinates typed in: the marker goes there. A height typed with them is kept; moved without one, it takes
		// the ground's there. Text that isn't coordinates leaves the marker where it was.
		int[] typed = typedCoords();
		int openedX = x, openedZ = z;
		OptionalInt typedY = OptionalInt.empty();
		if (typed != null) {
			x = typed[0];
			z = typed[1];
			if (typed.length > 2) typedY = OptionalInt.of(typed[2]);
		}
		boolean moved = x != openedX || z != openedZ;
		if (label.isBlank() && coordBox != null) {
			io.github.mylesgit.parchmentatlas.data.MarkerShare.Shared shared = io.github.mylesgit.parchmentatlas.data.MarkerShare.parseShared(coordBox.getValue());
			if (shared != null) label = shared.name();
		}
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage != null) {
			Marker saved;
			if (existing != null) {
				saved = existing.edited(x, z, icon, label.strip(), style, task).withNote(note.strip());
				if (typedY.isPresent()) saved = saved.withY(typedY);
				else if (moved || saved.y().isEmpty()) saved = saved.withY(MarkerHeight.ground(dimension, x, z));
				storage.markers().edit(dimension, existing, saved);
			} else {
				saved = new Marker(x, z, icon, label.strip(), style).withTask(task).withNote(note.strip())
					.withY(typedY.isPresent() ? typedY : standingY.isPresent() && !moved ? standingY : MarkerHeight.ground(dimension, x, z));
				storage.markers().add(dimension, saved);
			}
			AtlasSounds.mark();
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
			storage.markers().delete(dimension, existing);
			AtlasSounds.erase();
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
		drawInCell(g, t, cx, cy, size, colored, 1.0F);
	}

	private static void drawInCell(GuiGraphicsExtractor g, MarkerTexture t, int cx, int cy, int size, boolean colored, float brightness) {
		float scale = 16.0F / Math.max(t.width(), t.height());
		// Center the icon in its cell regardless of the texture's own offset.
		float ox = cx + size / 2.0F - (t.offsetX() + t.width() / 2.0F) * scale;
		float oy = cy + size / 2.0F - (t.offsetY() + t.height() / 2.0F) * scale;
		t.draw(g, ox, oy, scale, colored, brightness);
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

	private static boolean over(@Nullable Button b, double mx, double my) {
		return b != null && inside(mx, my, b.getX(), b.getY(), b.getWidth(), b.getHeight());
	}

		private static boolean inside(double mx, double my, int x0, int y0, int w, int h) {
		return mx >= x0 && mx < x0 + w && my >= y0 && my < y0 + h;
	}

	/** Left edge of the {@code i}th recent icon: right after the "Recent" label. */
	private int recentX(Layout l, int i) {
		return l.contentX() + font.width(Component.translatable("gui.parchment_atlas.marker.recent")) + 6 + i * CELL;
	}

	/** The name of the icon under the mouse this frame, for the line under the grid (null: the chosen icon's). */
	private @Nullable Component hoveredName;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Layout l = layout;
		if (l == null) return;
		hoveredName = null;
		if (l.pointer() != 0) drawSpot(g, l.spotX(), l.spotY());
		drawPointer(g, l);
		BookRenderer.drawPage(BookRenderer.of(g), l.panelX(), l.panelY(), l.panelW(), l.panelH());
		Component tooltip = null;
		int ink = Theme.ink();
		int right = l.contentX() + l.contentW();
		MarkerTexture current = MarkerTextures.get(icon);
		boolean showColored = showsColored();

		// The chosen icon, then the name: a lighter strip with an ink underline (darker while typing).
		drawSelectedCell(g, l.contentX(), l.fieldY(), FIELD_H);
		drawInCell(g, current, l.contentX(), l.fieldY(), FIELD_H, showColored);
		if (inside(mouseX, mouseY, l.contentX(), l.fieldY(), FIELD_H, FIELD_H)) tooltip = current.displayName();
		boolean typing = labelBox != null && labelBox.isFocused();
		g.fill(l.fieldX(), l.fieldY(), l.fieldRight(), l.fieldY() + FIELD_H, Theme.hover());
		g.fill(l.fieldX(), l.fieldY() + FIELD_H - 1, l.fieldRight(), l.fieldY() + FIELD_H, typing ? ink : Theme.panelBorder());
		boolean typingNote = noteBox != null && noteBox.isFocused();
		g.fill(l.contentX(), l.noteY(), right, l.noteY() + NOTE_H, Theme.hover());
		g.fill(l.contentX(), l.noteY() + NOTE_H - 1, right, l.noteY() + NOTE_H, typingNote ? ink : Theme.panelBorder());

		// The coordinates line: its label, then the text on a strip like the note's. Text that isn't coordinates gets
		// a red underline, as it won't move the marker.
		if (coordBox != null) {
			Component coordLabel = Component.translatable("gui.parchment_atlas.marker.coords_label");
			g.text(font, coordLabel, l.contentX(), l.coordY() + 3, Theme.inkSoft(), false);
			int stripX = coordBox.getX() - 4, stripRight = coordBox.getX() + coordBox.getWidth() + 4;
			boolean typingCoords = coordBox.isFocused();
			boolean valid = typedCoords() != null;
			g.fill(stripX, l.coordY(), stripRight, l.coordY() + COORD_H, Theme.hover());
			g.fill(stripX, l.coordY() + COORD_H - 1, stripRight, l.coordY() + COORD_H,
				!valid ? InkButton.dangerInk() : typingCoords ? ink : Theme.panelBorder());
			if (inside(mouseX, mouseY, l.contentX(), l.coordY(), stripRight - l.contentX(), COORD_H)) {
				tooltip = Component.translatable(valid ? "gui.parchment_atlas.marker.coords.tooltip" : "gui.parchment_atlas.marker.coords.invalid");
			}
		}

		// Recent picks: the icons used last, in the style they were used in, one click away.
		if (!recent.isEmpty()) {
			Component recentLabel = Component.translatable("gui.parchment_atlas.marker.recent");
			g.text(font, recentLabel, l.contentX(), l.recentY() + (CELL - 8) / 2, Theme.inkSoft(), false);
			for (int i = 0; i < recent.size(); i++) {
				RecentMarkers.Entry e = recent.get(i);
				MarkerTexture t = MarkerTextures.get(e.icon());
				int cx = recentX(l, i), cy = l.recentY();
				boolean hover = inside(mouseX, mouseY, cx, cy, CELL, CELL);
				boolean chosen = e.icon().equals(icon) && e.colored() == showColored;
				if (chosen) drawSelectedCell(g, cx, cy, CELL);
				else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
				drawInCell(g, t, cx, cy, CELL, e.colored() && t.hasColored());
				if (hover) {
					hoveredName = t.displayName();
					tooltip = t.displayName();
				}
			}
		}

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
			if (hover) hoveredName = t.displayName();
			if (t.id().equals(icon)) drawSelectedCell(g, cx, cy, CELL);
			else if (hover) g.fill(cx, cy, cx + CELL, cy + CELL, Theme.hover());
			drawInCell(g, t, cx, cy, CELL, colored);
		}
		// The icon's name under the grid, always in view (not only in a tooltip): the one under the mouse, else the
		// chosen one. Icons alone are easy to mistake for each other.
		Component caption = hoveredName != null ? hoveredName : Component.translatable("gui.parchment_atlas.marker.chosen_icon", current.displayName());
		g.text(font, caption, l.contentX(), l.captionY() + 2, hoveredName != null ? ink : Theme.inkSoft(), false);

		super.extractRenderState(g, mouseX, mouseY, delta);

		// An empty name box shows the icon's name in gray: that's what an unnamed marker is called.
		if (labelBox != null && labelBox.getValue().isEmpty()) {
			g.text(font, current.displayName(), labelBox.getX(), labelBox.getY(), Theme.inkSoft() & 0x99FFFFFF, false);
		}
		if (noteBox != null && noteBox.getValue().isEmpty() && !noteBox.isFocused()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.note_hint"), noteBox.getX(), noteBox.getY(), Theme.inkSoft() & 0x99FFFFFF, false);
		}

		// The widgets' tooltips, on parchment like the rest of the atlas's.
		// (Bounds are checked by hand: a grayed-out widget doesn't count as under the mouse, but still explains itself.)
		if (tooltip == null) {
			if (over(defaultStyle, mouseX, mouseY)) tooltip = defaultStyle.getMessage();
			else if (over(coloredStyle, mouseX, mouseY)) {
				tooltip = current.hasColored() ? coloredStyle.getMessage() : Component.translatable("gui.parchment_atlas.marker.one_style");
			} else if (over(todoBox, mouseX, mouseY)) tooltip = Component.translatable("gui.parchment_atlas.marker.task.tooltip");
			else if (over(groundButton, mouseX, mouseY)) tooltip = Component.translatable("gui.parchment_atlas.marker.ground.tooltip");
			else if (labelBox != null && inside(mouseX, mouseY, l.fieldX(), l.fieldY(), l.fieldRight() - l.fieldX(), FIELD_H)) {
				tooltip = Component.translatable("gui.parchment_atlas.marker.keys_hint");
			}
		}
		if (tooltip != null) ParchmentTooltip.draw(g, font, font.split(tooltip, 200), mouseX, mouseY, width, height);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			// Enter on a focused button presses it; anywhere else it saves.
			if (labelBox == null || labelBox.isFocused() || noteBox != null && noteBox.isFocused()
				|| coordBox != null && coordBox.isFocused() || getFocused() == null) {
				save();
				return true;
			}
		}
		// While typing the name, Up/Down pick the icon on the current tab and Shift+Up/Down switch Colored (Tab still
		// moves to the buttons, where the arrow keys move between them as usual).
		boolean up = event.key() == InputConstants.KEY_UP, down = event.key() == InputConstants.KEY_DOWN;
		if ((up || down) && labelBox != null && labelBox.isFocused()) {
			if (event.hasShiftDown()) {
				if (MarkerTextures.get(icon).hasColored()) colored = !colored;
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

		if (my >= l.recentY() && my < l.recentY() + CELL) {
			for (int i = 0; i < recent.size(); i++) {
				if (mx < recentX(l, i) || mx >= recentX(l, i) + CELL) continue;
				RecentMarkers.Entry e = recent.get(i);
				pickIcon(e.icon());
				colored = e.colored();
				structures = MarkerTextures.get(e.icon()).isStructure();
				if (doubleClick) save();
				return true;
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
