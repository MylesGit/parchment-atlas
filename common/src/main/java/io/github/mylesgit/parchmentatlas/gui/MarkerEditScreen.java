package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import io.github.mylesgit.parchmentatlas.version.PageButton;
import io.github.mylesgit.parchmentatlas.version.PageScreen;
import io.github.mylesgit.parchmentatlas.version.Widgets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Name a marker, pick its icon and write it up. Opened by clicking the map in "add marker" mode, or by clicking an
 * existing marker to edit it.
 *
 * <p>The atlas opens to a ledger page for the marker. The left page is the entry: the name lettered as its heading,
 * the note on ruled lines with the To-do box beside its label, a small map of the spot with X, Y and Z, and links to
 * the previous and next markers. The right page is the Legend: every icon with its name, searchable, under a
 * Default / Colored switch on the title's flourish. The chosen icon shows once, lit in the Legend. Done or Enter
 * saves; Cancel or Esc leaves without saving, after asking if anything was changed. A new marker starts on the icon and style used last.
 */
public class MarkerEditScreen extends PageScreen {
	/** Room kept clear of the page's outer edge and of the fold between the pages. */
	private static final int OUTER = 6, INNER = 14;
	private static final int LINE = 9;
	/** Ruled note lines: this many on any book, and up to {@link #MAX_NOTE_LINES} where the page has room. */
	private static final int NOTE_LINES = 3, MAX_NOTE_LINES = 6;
	private static final int BUTTON_H = BoxButton.HEIGHT + 1;
	/** Room between two buttons, the least there can be, and the height of a line of its own for Delete. */
	private static final int BUTTON_GAP = 6, MIN_BUTTON_GAP = 3, DELETE_LINE = 17;
	/** The small map of the spot, and the marker's icon on it. */
	private static final int INSET_W = 76, INSET_H = 54, ICON = 16;
	private static final int COORD_W = 40;

	private final AtlasScreen parent;
	private final Identifier dimension;
	/** The marker as it's being written: everything typed and picked here goes into it, and it decides what's saved. */
	private final MarkerDraft draft;
	private final Legend legend;

	private @Nullable EditBox nameBox;
	private final Map<MarkerDraft.Axis, EditBox> spotBoxes = new EnumMap<>(MarkerDraft.Axis.class);
	private @Nullable MultiLineEditBox noteBox;
	/** The box that kept the marker from being saved, until it's typed in: its tooltip says why. */
	private MarkerDraft.@Nullable Axis refused;
	/** The markers to turn through with the previous and next links, and where this one is among them. */
	private List<Marker> flip = List.of();
	private int flipIndex = -1;
	private @Nullable Pages pages;
	private @Nullable LegendPanel legendPanel;
	private @Nullable TodoToggle todo;
	private @Nullable BoxButton cancel;
	/** Wheel movement over the note that hasn't added up to a line yet (touchpads send small steps). */
	private double noteWheel;
	/** Keeps the N or space that opened the editor out of the name, and the space that pressed Done out of a refused box. */
	private OpeningKey openingKey = new OpeningKey();

	private MarkerEditScreen(AtlasScreen parent, Identifier dimension, MarkerDraft draft) {
		super(Component.translatable(draft.existing() == null ? "gui.parchment_atlas.marker.title" : "gui.parchment_atlas.marker.edit_title"));
		this.parent = parent;
		this.dimension = dimension;
		this.draft = draft;
		this.legend = new Legend(draft, MarkerTextures::all, recentIcons());
	}

	/** Edits a marker. */
	static MarkerEditScreen edit(AtlasScreen parent, Identifier dimension, Marker marker) {
		return new MarkerEditScreen(parent, dimension, MarkerDraft.of(marker, ground(dimension), MarkerEditScreen::hasColored));
	}

	/**
	 * Writes a new marker. It starts on the icon and style used last, so placing several of the same is quick.
	 *
	 * @param y the height you're at, for "mark where I'm standing" (so not the ground above a cave); empty for the ground's
	 */
	static MarkerEditScreen create(AtlasScreen parent, Identifier dimension, int x, OptionalInt y, int z) {
		RecentMarkers.Entry look = recentIcons().stream().findFirst().orElse(new RecentMarkers.Entry(MarkerTextures.DEFAULT, false));
		return new MarkerEditScreen(parent, dimension, MarkerDraft.at(x, y, z, look, ground(dimension), MarkerEditScreen::hasColored));
	}

	/** The icons used most recently, newest first, without those that are no longer there. */
	private static List<RecentMarkers.Entry> recentIcons() {
		return RecentMarkers.decodeAll(AtlasConfig.get().recentMarkers).stream().filter(e -> MarkerTextures.has(e.icon())).toList();
	}

	private static MarkerDraft.Ground ground(Identifier dimension) {
		return (x, z) -> MarkerHeight.ground(dimension, x, z);
	}

	private static boolean hasColored(Identifier icon) {
		return MarkerTextures.get(icon).hasColored();
	}

	/**
	 * Where everything goes on the two pages, in screen pixels.
	 *
	 * @param left       the left page's text column, left edge
	 * @param leftRight  the left page's text column, right edge
	 * @param legend     the right page's column
	 * @param deleteY    Delete's line: Cancel and Done's, or one above it on a page too narrow for all three
	 */
	record Pages(int left, int leftRight, LegendPanel.Area legend, int nameY, int noteY, int noteLines, int whereY,
	             int insetW, int insetH, int footerY, int deleteY, int buttonY) {
		/**
		 * @param deleteW how wide Delete is, 0 without it
		 * @param leaveW  how wide Cancel and Done are together
		 */
		static Pages compute(int[] area, int deleteW, int leaveW) {
			int left = area[0] + OUTER, leftRight = area[4] - INNER;
			int nameY = area[1] + 2;              // "Name", then the lettered name on its line
			int noteY = nameY + 30;               // "Note" and To-do, then the ruled lines
			int buttonY = area[3] - BUTTON_H - 3; // off the page's bottom edge
			int deleteY = deleteW > 0 && deleteW + BUTTON_GAP + leaveW > leftRight - left ? buttonY - DELETE_LINE : buttonY;
			int footerY = deleteY - 18;
			// On a tall book the page's spare room goes half to more note lines and the rest to a bigger map.
			int spare = footerY - 6 - (noteY + 10 + NOTE_LINES * LINE + 8 + 10) - INSET_H;
			int noteLines = NOTE_LINES + Math.max(0, Math.min(MAX_NOTE_LINES - NOTE_LINES, spare / 2 / LINE));
			int whereY = noteY + 10 + noteLines * LINE + 8;
			// The small map shrinks on a small book, and goes when there's no room for it at all; on a big book it
			// grows to fill the page, up to twice as wide as it's tall.
			int insetH = footerY - 6 - (whereY + 10);
			int insetW = Math.min(Math.max(INSET_W, insetH * 2), leftRight - left - COORD_W - 20);
			if (insetW <= INSET_W) insetH = Math.min(INSET_H, insetH);
			if (insetH < 24 || insetW < 32) insetH = insetW = 0;
			LegendPanel.Area legend = new LegendPanel.Area(area[4] + INNER, area[2] - OUTER, nameY, buttonY - 4);
			return new Pages(left, leftRight, legend, nameY, noteY, noteLines, whereY, insetW, insetH, footerY, deleteY, buttonY);
		}

		int leftWidth() {
			return leftRight - left;
		}

		int insetY() {
			return whereY + 10;
		}

		/** Left edge of X, Y and Z: beside the small map, or under "Where" without one. */
		int coordX() {
			return insetW > 0 ? left + insetW + 10 : left;
		}
	}

	// ---- set up ------------------------------------------------------------------------------------------------

	@Override
	protected void init() {
		super.init();
		Component deleteText = Component.translatable("gui.parchment_atlas.marker.delete");
		int deleteW = draft.existing() == null ? 0 : BoxButton.width(font, deleteText);
		int doneW = BoxButton.width(font, CommonComponents.GUI_DONE);
		int cancelW = BoxButton.width(font, CommonComponents.GUI_CANCEL);
		Pages p = pages = Pages.compute(parent.pageArea(width, height), deleteW, cancelW + BUTTON_GAP + doneW);
		if (draft.existing() != null) {
			flip = parent.flipOrder(dimension);
			flipIndex = MarkerFlip.indexOf(flip, draft.existing().id());
		}

		// The name: typed into a box that isn't drawn, then lettered as the page's heading (see drawName).
		nameBox = new EditBox(font, p.left(), p.nameY() + 9, p.leftWidth(), 16, Component.translatable("gui.parchment_atlas.marker.label"));
		nameBox.setBordered(false);
		nameBox.setTextColor(Theme.ink());
		nameBox.setTextShadow(false);
		nameBox.setMaxLength(48);
		nameBox.setValue(draft.name());
		nameBox.setResponder(draft::name);
		addWidget(nameBox);

		// The note, on ruled lines. Enter saves (see keyPressed), so it wraps instead of taking new lines.
		noteBox = MultiLineEditBox.builder()
			.setX(p.left() - 4).setY(p.noteY() + 10 - 4)
			.setPlaceholder(Component.empty())
			.setTextColor(Theme.ink()).setTextShadow(false).setCursorColor(Theme.ink())
			.setShowBackground(false).setShowDecorations(false)
			.build(font, p.leftWidth() + 8, p.noteLines() * LINE + 8, Component.translatable("gui.parchment_atlas.marker.note"));
		// A note longer than the ruled lines (written on a wider book, or shared) keeps all its lines and scrolls: the
		// box turns down text over its limit, which would leave the note empty and save it that way.
		noteBox.setLineLimit(Math.max(p.noteLines(), font.getSplitter().splitLines(draft.note(), p.leftWidth(), Style.EMPTY).size()));
		noteBox.setValue(draft.note(), true);
		noteBox.setValueListener(draft::note);
		noteBox.setScrollAmount(0);
		addWidget(noteBox); // drawn by drawNote, clipped to its lines

		// To-do, at the end of the Note line: a hand-drawn box that gets an ink X.
		Component todoText = Component.translatable("gui.parchment_atlas.marker.todo");
		int todoW = 12 + Ink.width(font, Ink.word(todoText));
		todo = addRenderableWidget(new TodoToggle(p.leftRight() - todoW, p.noteY() - 2, todoW, 11, todoText));

		// X, Y and Z, each on its own dotted line. Pasting "x y z", "x z" or a shared "Name (x, z)" fills all three.
		int cx = p.coordX() + 10, cy = p.insetY() + 2;
		for (MarkerDraft.Axis axis : MarkerDraft.Axis.values()) spotBoxes.put(axis, spotBox(axis, cx, cy + 14 * axis.ordinal()));

		// Previous and next marker, nearest first like the list; editing a new marker has none.
		if (flip.size() > 1 && flipIndex >= 0) {
			Marker prev = MarkerFlip.step(flip, flipIndex, -1), next = MarkerFlip.step(flip, flipIndex, 1);
			int half = p.leftWidth() / 2 - 24;
			addRenderableWidget(new FlipLink(p.left(), p.footerY() + 3, half, prev, -1));
			addRenderableWidget(new FlipLink(p.leftRight() - half, p.footerY() + 3, half, next, 1));
		}

		if (draft.existing() != null) {
			// Red, like Delete in the map's right-click menu.
			addRenderableWidget(new BoxButton(p.left(), p.deleteY(), deleteW, deleteText, InkButton::dangerInk, b -> delete()));
		}
		// Long words on the smallest page (German's, in Minecraft's lettering) come closer together, in tighter boxes.
		int over = Math.max(0, cancelW + MIN_BUTTON_GAP + doneW - p.leftWidth());
		doneW -= over / 2;
		cancelW -= over - over / 2;
		int doneX = p.leftRight() - doneW;
		int cancelX = Math.max(p.left(), doneX - BUTTON_GAP - cancelW);
		cancel = addRenderableWidget(new BoxButton(cancelX, p.buttonY(), cancelW, CommonComponents.GUI_CANCEL, Theme::ink, b -> onClose()));
		addRenderableWidget(new BoxButton(doneX, p.buttonY(), doneW, CommonComponents.GUI_DONE, Theme::ink, b -> save()) {
			/** A click gives a button the focus once it's done: not when it was refused, and the box to correct has it. */
			@Override
			public boolean shouldTakeFocusAfterInteraction() {
				return refused == null;
			}
		});

		boolean opening = legendPanel == null;
		legendPanel = new LegendPanel(parent, draft, legend, font, p.legend(), this::save);
		legendPanel.addWidgets(this::addRenderableWidget);
		if (opening) legend.scrollToChosen(p.legend().listHeight());
	}

	/**
	 * The editor always opens ready to type the name. The game calls this after {@link #init}; its own version moves
	 * the focus one Tab further when the last key was Tab or an arrow, which would leave the name for the note.
	 */
	@Override
	protected void setInitialFocus() {
		if (nameBox != null) setInitialFocus(nameBox);
	}

	private EditBox spotBox(MarkerDraft.Axis axis, int bx, int by) {
		EditBox box = new EditBox(font, bx, by, COORD_W, 10, Component.translatable(switch (axis) {
			case X -> "gui.parchment_atlas.marker.coord_x";
			case Y -> "gui.parchment_atlas.marker.coord_y";
			case Z -> "gui.parchment_atlas.marker.coord_z";
		}));
		box.setBordered(false);
		box.setTextColor(Theme.ink());
		box.setTextShadow(false);
		box.setMaxLength(48);
		box.setValue(draft.text(axis));
		box.setResponder(text -> {
			refused = null;
			if (draft.type(axis, text)) showPasted();
		});
		return addRenderableWidget(box);
	}

	/** Fills the boxes in from the draft, once it has split pasted coordinates over them. */
	private void showPasted() {
		spotBoxes.forEach((axis, box) -> box.setValue(draft.text(axis)));
		if (nameBox != null) nameBox.setValue(draft.name());
	}

	// ---- lettering ---------------------------------------------------------------------------------------------

	/** A page label: soft ink, small capitals after the first letter. */
	private void label(GuiGraphicsExtractor g, String key, int lx, int ly) {
		Ink.write(g, font, Component.translatable(key).getString(), lx, ly, Theme.inkSoft());
	}

	private static void dotted(GuiGraphicsExtractor g, int x0, int y0, int w, int argb) {
		for (int i = 0; i < w; i += 2) g.fill(x0 + i, y0, x0 + i + 1, y0 + 1, argb);
	}

	// ---- buttons drawn as ink on the page ----------------------------------------------------------------------

	/** To-do: a hand-drawn box and the word, lettered; an ink X runs over the box while the marker is a to-do. */
	private final class TodoToggle extends PageButton {
		TodoToggle(int bx, int by, int w, int h, Component message) {
			super(bx, by, w, h, message, b -> draft.toggleTodo());
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
			boolean on = draft.isTodo();
			boolean lit = isHovered() || isFocused();
			int ink = on || lit ? Theme.ink() : Theme.inkSoft();
			int bx = getX(), by = getY() + 2;
			// The box: drawn by hand, so its corners are left open.
			g.fill(bx + 1, by, bx + 8, by + 1, ink);
			g.fill(bx + 1, by + 7, bx + 8, by + 8, ink);
			g.fill(bx, by + 1, bx + 1, by + 7, ink);
			g.fill(bx + 8, by + 1, bx + 9, by + 7, ink);
			if (on) {
				// An X just past the box's corners, like the X on a treasure map.
				for (int k = 0; k < 10; k++) {
					g.fill(bx - 1 + k, by - 1 + k, bx + k, by + k, Theme.ink());
					g.fill(bx + 9 - k, by - 1 + k, bx + 10 - k, by + k, Theme.ink());
				}
			}
			Ink.write(g, font, Ink.word(getMessage()), bx + 12, by, ink);
		}
	}

	/** "‹ Name" or "Name ›" under the map: saves this marker and opens the previous or next one. */
	private final class FlipLink extends PageButton {
		private final Marker target;
		private final int step;

		FlipLink(int bx, int by, int w, Marker target, int step) {
			super(bx, by, w, 10, Component.translatable(step < 0 ? "gui.parchment_atlas.marker.previous" : "gui.parchment_atlas.marker.next",
				AtlasScreen.displayName(target)), b -> flipTo(((FlipLink) b).target));
			this.target = target;
			this.step = step;
		}

		/** As for Done: turning the page can be refused too. */
		@Override
		public boolean shouldTakeFocusAfterInteraction() {
			return refused == null;
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
			boolean lit = isHovered() || isFocused();
			String name = Ink.fit(font, AtlasScreen.displayName(target), getWidth() - font.width("‹ "));
			String shown = step < 0 ? "‹ " + name : name + " ›";
			int tx = step < 0 ? getX() : getX() + getWidth() - font.width(shown);
			g.text(font, shown, tx, getY() + 1, lit ? Theme.ink() : Theme.inkSoft(), false);
			if (lit) g.fill(tx, getY() + 9, tx + font.width(shown), getY() + 10, Theme.ink());
		}
	}

	// ---- saving ------------------------------------------------------------------------------------------------

	/** Saves and goes back to the map, where a notice says so and can undo it. */
	private void save() {
		if (refuse()) return;
		write();
		rememberIcon(); // Done means this icon, also on a marker left as it was
		minecraft.gui.setScreen(parent);
	}

	/** Whether a coordinate can't be read, so the marker can't be saved: then its box is picked and says why. */
	private boolean refuse() {
		refused = draft.unreadable();
		if (refused == null) return false;
		EditBox box = spotBoxes.get(refused);
		openingKey = new OpeningKey();
		setFocused(box);
		box.moveCursorToEnd(false);
		if (minecraft.getNarrator().isActive()) minecraft.getNarrator().saySystemNow(Component.translatable("gui.parchment_atlas.marker.coords.invalid"));
		return true;
	}

	/** Writes the marker down, unless that would leave the one being edited exactly as it is. */
	private void write() {
		Marker existing = draft.existing(), saved = draft.finished();
		AtlasStorage storage = ParchmentAtlas.storage();
		if (storage == null || saved.equals(existing)) return;
		if (existing != null) storage.markers().edit(dimension, existing, saved);
		else storage.markers().add(dimension, saved);
		AtlasSounds.mark();
		parent.markerNotice(existing != null ? "gui.parchment_atlas.marker.saved_notice" : "gui.parchment_atlas.marker.added_notice", saved);
	}

	/** Puts the icon and its style first among the recent ones, where the next new marker starts. */
	private void rememberIcon() {
		AtlasConfig config = AtlasConfig.get();
		config.recentMarkers = RecentMarkers.push(config.recentMarkers, draft.look());
		AtlasConfig.save();
	}

	/** Turns the page: keeps what was changed here, then opens the other marker. Only looking at a marker saves nothing. */
	private void flipTo(Marker target) {
		if (draft.changed()) {
			if (refuse()) return;
			write();
			rememberIcon();
		}
		AtlasStorage storage = ParchmentAtlas.storage();
		Marker current = target;
		if (storage != null) {
			// The list may have changed with the save: open the marker as it is now.
			for (Marker m : storage.markers().in(dimension)) if (m.id().equals(target.id())) current = m;
		}
		AtlasSounds.turnBack();
		minecraft.gui.setScreen(edit(parent, dimension, current));
	}

	private void delete() {
		AtlasStorage storage = ParchmentAtlas.storage();
		Marker existing = draft.existing();
		if (storage != null && existing != null) {
			storage.markers().delete(dimension, existing);
			AtlasSounds.erase();
			parent.markerNotice("gui.parchment_atlas.undo.notice", existing);
		}
		minecraft.gui.setScreen(parent);
	}

	/** Cancel and Esc: goes back to the map without saving, but asks first if that would lose something. */
	@Override
	public void onClose() {
		if (draft.changed()) {
			refused = null; // its tooltip would stick out from behind the prompt
			minecraft.gui.setScreen(new DiscardPrompt(this, draft, () -> minecraft.gui.setScreen(parent)));
		} else {
			minecraft.gui.setScreen(parent);
		}
	}

	/** Goes on writing, back from the question whether to discard it. */
	void resume() {
		openingKey = new OpeningKey();
		minecraft.gui.setScreen(this);
	}

	/** Draws the page behind that question, laid out again first if the window was resized meanwhile. */
	void extractBehind(GuiGraphicsExtractor g, int screenW, int screenH) {
		if (width != screenW || height != screenH) {
			width = screenW;
			height = screenH;
			rebuildWidgets();
		}
		drawBackdrop(g);
		extractWithoutMouse(g);
	}

	// ---- drawing -----------------------------------------------------------------------------------------------

	@Override
	protected void drawBackdrop(GuiGraphicsExtractor g) {
		// The atlas with its pages blank: the bookmarks and tabs stay where they were.
		parent.extractBlankPages(g, width, height);
	}

	@Override
	protected void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Pages p = pages;
		if (p == null) return;
		Component tooltip = null;
		int ink = Theme.ink();
		MarkerTexture current = MarkerTextures.get(draft.icon());

		// ---- left page: the entry ----
		label(g, "gui.parchment_atlas.marker.name", p.left(), p.nameY());
		drawName(g, p, current);

		label(g, "gui.parchment_atlas.marker.note", p.left(), p.noteY());
		for (int i = 1; i <= p.noteLines(); i++) {
			int ly = p.noteY() + 10 + i * LINE;
			boolean typing = noteBox != null && noteBox.isFocused();
			g.fill(p.left(), ly, p.leftRight(), ly + 1, typing && i == 1 ? Ink.faint(0x80) : Ink.faint(0x40));
		}
		if (noteBox != null && noteBox.getValue().isEmpty() && !noteBox.isFocused()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.note_hint"), p.left(), p.noteY() + 10, Ink.faint(0x99), false);
		}
		drawNote(g, p, mouseX, mouseY);

		label(g, "gui.parchment_atlas.marker.where", p.left(), p.whereY());
		if (p.insetW() > 0) drawInset(g, p, current, draft.x(), draft.z());
		for (MarkerDraft.Axis axis : MarkerDraft.Axis.values()) {
			EditBox box = spotBoxes.get(axis);
			Ink.write(g, font, axis.name(), p.coordX(), box.getY(), Theme.inkSoft());
			boolean valid = draft.readable(axis);
			int line = !valid ? InkButton.dangerInk() : box.isFocused() ? ink : Ink.faint(0x99);
			dotted(g, box.getX(), box.getY() + 9, COORD_W, line);
			if (inside(mouseX, mouseY, p.coordX(), box.getY() - 2, COORD_W + 12, 12)) {
				tooltip = Component.translatable(!valid ? "gui.parchment_atlas.marker.coords.invalid"
					: axis == MarkerDraft.Axis.Y ? "gui.parchment_atlas.marker.coord_y.tooltip" : "gui.parchment_atlas.marker.coords.tooltip");
			}
		}

		if (flip.size() > 1 && flipIndex >= 0) {
			g.fill(p.left(), p.footerY(), p.leftRight(), p.footerY() + 1, Ink.faint(0x40));
			String count = Component.translatable("gui.parchment_atlas.marker.flip_count", flipIndex + 1, flip.size()).getString().toLowerCase(Locale.ROOT);
			int cw = Ink.width(font, count);
			Ink.write(g, font, count, (p.left() + p.leftRight() - cw) / 2, p.footerY() + 4, Theme.inkSoft());
		}

		// ---- right page ----
		Component legendTooltip = legendPanel == null ? null : legendPanel.draw(g, mouseX, mouseY);
		if (legendTooltip != null) tooltip = legendTooltip;

		drawWidgets(g);

		if (tooltip == null && inside(mouseX, mouseY, p.left(), p.nameY(), p.leftWidth(), 26)) {
			tooltip = Component.translatable("gui.parchment_atlas.marker.keys_hint");
		} else if (tooltip == null && todo != null && todo.isMouseOver(mouseX, mouseY)) {
			tooltip = Component.translatable("gui.parchment_atlas.marker.task.tooltip");
		} else if (tooltip == null && cancel != null && cancel.isMouseOver(mouseX, mouseY)) {
			// Above the buttons: beside the cursor it would cover Done.
			Component leaves = Component.translatable(draft.existing() == null ? "gui.parchment_atlas.marker.cancel_new.tooltip" : "gui.parchment_atlas.marker.cancel_edit.tooltip");
			ParchmentTooltip.drawAbove(g, font, font.split(leaves, 200), mouseX, cancel.getY() - 2, width, height);
			return;
		}
		if (tooltip != null) {
			ParchmentTooltip.draw(g, font, font.split(tooltip, 200), mouseX, mouseY, width, height);
		} else if (refused != null) {
			EditBox box = spotBoxes.get(refused);
			ParchmentTooltip.draw(g, font, font.split(Component.translatable("gui.parchment_atlas.marker.coords.invalid"), 200),
				box.getX() + box.getWidth(), box.getY(), width, height);
		}
	}

	/**
	 * The name as the page's heading, in the atlas's lettering at twice the size (or once where it's too long,
	 * or in the game's font for letters the lettering lacks), on an ink line. Unnamed, it shows the icon's name
	 * faintly: that's what an unnamed marker is called.
	 */
	private void drawName(GuiGraphicsExtractor g, Pages p, MarkerTexture current) {
		EditBox box = nameBox;
		if (box == null) return;
		String value = box.getValue();
		boolean empty = value.isEmpty();
		String shown = empty ? current.displayName().getString() : value;
		int ink = empty ? Ink.faint(0x80) : Theme.ink();
		int lineY = p.nameY() + 26;
		int avail = p.leftWidth() - 8;
		boolean typing = box.isFocused();
		boolean blink = typing && (System.currentTimeMillis() / 500) % 2 == 0;
		int cursor = Math.min(box.getCursorPosition(), value.length());
		boolean lettered = MapLabels.letters(shown);
		int top = p.nameY() + 10;
		if (lettered && 2 * MapLettering.width(shown) <= avail) {
			Ink.writeLarge(g, shown, p.left(), top, ink);
			if (blink) {
				int cx = p.left() + (empty ? 0 : 2 * (MapLettering.width(value.substring(0, cursor)) + (cursor > 0 ? 1 : 0)));
				g.fill(cx, top - 1, cx + 1, top + 15, Theme.ink());
			}
		} else if (lettered && MapLettering.width(shown) <= avail) {
			MapLabels.drawAt(g, shown, p.left(), top + 6, ink);
			if (blink) {
				int cx = p.left() + (empty ? 0 : MapLettering.width(value.substring(0, cursor)) + (cursor > 0 ? 1 : 0));
				g.fill(cx, top + 5, cx + 1, top + 14, Theme.ink());
			}
		} else {
			// Too long, or letters the lettering lacks: the game's font, typed in the usual box.
			box.setX(p.left());
			box.setY(top + 5);
			if (empty) g.text(font, shown, p.left(), top + 5, ink, false);
			Widgets.draw(g, box, false, 0, 0);
		}
		g.fill(p.left(), lineY, p.leftRight(), lineY + 1, typing ? Theme.ink() : Ink.faint(0xCC));
		g.fill(p.left(), lineY + 2, p.leftRight(), lineY + 3, Ink.faint(0x40));
	}

	/**
	 * The note, clipped to its ruled lines. The game's box also draws part of the lines above and below, and a
	 * gray scrollbar beside it; both fall outside the clip. Small ink carets beside the first and last line show that
	 * the note goes on above or below.
	 */
	private void drawNote(GuiGraphicsExtractor g, Pages p, int mouseX, int mouseY) {
		MultiLineEditBox box = noteBox;
		if (box == null) return;
		int top = p.noteY() + 10, bottom = top + p.noteLines() * LINE;
		boolean above = box.scrollAmount() > 0, below = box.scrollAmount() < box.maxScrollAmount();
		// Accents on capitals reach over the first line, so there's room for them while nothing is scrolled up there.
		g.enableScissor(p.left() - 1, above ? top : top - 3, p.leftRight() + 2, bottom);
		Widgets.draw(g, box, !overNoteScrollbar(mouseX, mouseY), mouseX, mouseY);
		g.disableScissor();
		int cx = p.leftRight() + 4;
		for (int k = 0; k < 3; k++) {
			if (above) g.fill(cx + 2 - k, top + 2 + k, cx + 3 + k, top + 3 + k, Theme.inkSoft());
			if (below) g.fill(cx + k, bottom - 6 + k, cx + 5 - k, bottom - 5 + k, Theme.inkSoft());
		}
	}

	/** Over the strip beside the note where the game's box has the scrollbar that isn't drawn here. */
	private boolean overNoteScrollbar(double mx, double my) {
		MultiLineEditBox box = noteBox;
		return box != null && inside(mx, my, box.getRight(), box.getY(), box.scrollbarWidth() + 1, box.getHeight());
	}

	/** The small map of the spot, framed in ink, with the marker's icon in the middle and ticks on two edges. */
	private void drawInset(GuiGraphicsExtractor g, Pages p, MarkerTexture current, int wx, int wz) {
		int ix = p.left() + 2, iy = p.insetY(), iw = p.insetW(), ih = p.insetH();
		g.fill(ix - 2, iy - 2, ix + iw + 2, iy + ih + 2, Theme.ink());
		g.fill(ix - 1, iy - 1, ix + iw + 1, iy + ih + 1, Theme.halo());
		parent.extractInset(g, dimension, ix, iy, iw, ih, wx, wz);
		int cx = ix + iw / 2, cy = iy + ih / 2;
		boolean showColored = draft.look().colored();
		float scale = ICON / (float) Math.max(current.width(), current.height());
		float ox = cx - (current.offsetX() + current.width() / 2.0F) * scale;
		float oy = cy - (current.offsetY() + current.height() / 2.0F) * scale;
		current.drawHalo(g, ox, oy, scale, showColored, Theme.halo());
		current.draw(g, ox, oy, scale, showColored, 1.0F);
		for (int i = 1; i <= 3; i++) {
			g.fill(ix + i * iw / 4, iy + ih + 2, ix + i * iw / 4 + 1, iy + ih + 4, Theme.ink());
			g.fill(ix - 4, iy + i * ih / 4, ix - 2, iy + i * ih / 4 + 1, Theme.ink());
		}
	}

	private static boolean inside(double mx, double my, int x0, int y0, int w, int h) {
		return mx >= x0 && mx < x0 + w && my >= y0 && my < y0 + h;
	}

	// ---- input -------------------------------------------------------------------------------------------------

	@Override
	public boolean keyPressed(KeyEvent event) {
		openingKey.pressed(event.key());
		// Still held from what opened the page: it would save it or leave it again.
		if (openingKey.repeats()) return true;
		boolean typingText = getFocused() instanceof EditBox || getFocused() instanceof MultiLineEditBox;
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			// Enter on a focused button presses it; in a text box (the note too) or nowhere in particular it saves.
			if (typingText || getFocused() == null) {
				return OpeningKey.handle(event.key(), () -> {
					save();
					return true;
				});
			}
		}
		// While typing the name or a search, Up/Down pick the icon before or after in the Legend and Shift+Up/Down
		// switch Colored (Tab still moves on to the buttons, where the arrow keys move between them as usual).
		boolean up = event.key() == InputConstants.KEY_UP, down = event.key() == InputConstants.KEY_DOWN;
		boolean inNameOrSearch = getFocused() == nameBox || legendPanel != null && legendPanel.isSearching();
		if ((up || down) && inNameOrSearch) {
			if (event.hasShiftDown()) {
				draft.colored(!draft.colored());
				if (minecraft.getNarrator().isActive()) {
					minecraft.getNarrator().saySystemNow(Component.translatable(draft.colored() ? "gui.parchment_atlas.marker.style.colored" : "gui.parchment_atlas.marker.style.default"));
				}
			} else {
				MarkerTexture picked = legendPanel == null ? null : legendPanel.step(up ? -1 : 1);
				// With the narrator on, its name is read: it can't be seen to change.
				if (picked != null && minecraft.getNarrator().isActive()) minecraft.getNarrator().saySystemNow(picked.displayName());
			}
			return true;
		}
		// Page Up / Page Down turn to the previous or next marker.
		if ((event.key() == InputConstants.KEY_PAGEUP || event.key() == InputConstants.KEY_PAGEDOWN) && flip.size() > 1 && flipIndex >= 0) {
			flipTo(MarkerFlip.step(flip, flipIndex, event.key() == InputConstants.KEY_PAGEUP ? -1 : 1));
			return true;
		}
		// Space on a previous or next link opens another editor; on the other buttons it leads back to the map.
		return OpeningKey.handle(event.key(), () -> super.keyPressed(event));
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		openingKey.released(event.key());
		return super.keyReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return openingKey.repeats() || super.charTyped(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (legendPanel != null && legendPanel.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		// The note scrolls by whole lines, so its text stays on the rules.
		if (noteBox != null && noteBox.isMouseOver(mouseX, mouseY)) {
			noteWheel += scrollY;
			int lines = (int) noteWheel;
			noteWheel -= lines;
			noteBox.setScrollAmount(noteBox.scrollAmount() - lines * LINE);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		Pages p = pages;
		if (p == null) return super.mouseClicked(event, doubleClick);
		if (overNoteScrollbar(mx, my)) return false;

		// The heading is the name box: a click there puts the cursor at the end of the name.
		if (nameBox != null && inside(mx, my, p.left(), p.nameY() + 8, p.leftWidth(), 20)) {
			setFocused(nameBox);
			nameBox.moveCursorToEnd(false);
			return true;
		}

		if (legendPanel != null && legendPanel.mouseClicked(mx, my, doubleClick)) return true;
		return super.mouseClicked(event, doubleClick);
	}
}
