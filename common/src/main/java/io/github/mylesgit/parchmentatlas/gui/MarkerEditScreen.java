package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;

/**
 * Name a marker, pick its icon and write it up. Opened by clicking the map in "add marker" mode, or by clicking an
 * existing marker to edit it.
 *
 * <p>The atlas opens to a ledger page for the marker. The left page is the entry: the name lettered as its heading,
 * the note on ruled lines with the To-do box beside its label, a small map of the spot with X, Y and Z, and links to
 * the previous and next markers. The right page is the Legend: every icon with its name, searchable, under a
 * Default / Colored switch on the title's flourish. The chosen icon shows once, lit in the Legend. Enter saves, Esc
 * cancels. A new marker starts on the icon and style used last.
 */
public class MarkerEditScreen extends Screen {
	/** Room kept clear of the page's outer edge and of the fold between the pages. */
	private static final int OUTER = 6, INNER = 14;
	private static final int LINE = 9;
	/** Ruled note lines: this many on any book, and up to {@link #MAX_NOTE_LINES} where the page has room. */
	private static final int NOTE_LINES = 3, MAX_NOTE_LINES = 6;
	/** The Legend's rows: one icon and its name each, two to a row. */
	private static final int ROW = 13;
	/** How far, in pixels, the Legend's rows fade out where the list goes on below and, once scrolled, above. */
	private static final int FADE = 20, FADE_TOP = 10;
	private static final int ICON = 16;
	/** The square left of a name in the Legend that an icon's drawing has to fit in, clear of the name and the row's edges. */
	private static final int LEGEND_ICON = 11;
	private static final int BUTTON_H = 16;
	/** The small map of the spot. */
	private static final int INSET_W = 76, INSET_H = 54;
	private static final int COORD_W = 40;

	private final AtlasScreen parent;
	private final Identifier dimension;
	/** Where the marker was when the editor opened. */
	private final int x, z;
	private final @Nullable Marker existing;

	private Identifier icon;
	private boolean colored;
	private Marker.Task task;
	private @Nullable EditBox nameBox, xBox, yBox, zBox, searchBox;
	private @Nullable MultiLineEditBox noteBox;
	/** The Y shown when the editor opened, to tell a typed height from one left as it was. */
	private String startYText = "";
	/**
	 * The marker as the editor would have saved it when it opened. It can differ from {@link #existing} with nothing
	 * typed: a marker with no height shows the ground's.
	 */
	private @Nullable Marker opened;
	/** The icons used most recently, newest first, as the Legend's first section. */
	private List<RecentMarkers.Entry> recent = List.of();
	/** The markers to turn through with the previous and next links, and where this one is among them. */
	private List<Marker> flip = List.of();
	private int flipIndex = -1;
	private @Nullable Pages pages;
	/** How far the Legend is scrolled, in pixels. */
	private int legendScroll;
	private boolean scrolledToChoice;
	/** Where the last click in the Legend picked an icon: picking can move the rows before a double-click's second click. */
	private double pickedX = -1, pickedY = -1;
	/** Set while a pasted "x y z" is being split over the three boxes, so their responders don't run again. */
	private boolean splitting;
	/** Wheel movement over the note that hasn't added up to a line yet (touchpads send small steps). */
	private double noteWheel;
	/** Keeps the N or space that opened the editor out of the name. */
	private final OpeningKey openingKey = new OpeningKey();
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
	}

	/**
	 * Where everything goes on the two pages, in screen pixels.
	 *
	 * @param left       the left page's text column, left edge
	 * @param leftRight  the left page's text column, right edge
	 * @param right      the Legend's column, left edge
	 * @param rightRight the Legend's column, right edge
	 * @param top        the top of both columns
	 * @param bottom     the bottom of both columns
	 */
	record Pages(int left, int leftRight, int right, int rightRight, int top, int bottom,
	             int nameY, int noteY, int noteLines, int whereY, int insetW, int insetH, int footerY, int buttonY,
	             int flourishY, int searchY, int legendTop) {
		static Pages compute(int[] area) {
			int left = area[0] + OUTER, leftRight = area[4] - INNER, right = area[4] + INNER, rightRight = area[2] - OUTER;
			int top = area[1] + 2, bottom = area[3];
			int nameY = top;                      // "Name", then the lettered name on its line
			int noteY = nameY + 30;               // "Note" and To-do, then the ruled lines
			int buttonY = bottom - BUTTON_H - 3;  // off the page's bottom edge
			int footerY = buttonY - 18;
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
			int flourishY = top + 20;
			int searchY = flourishY + 8;
			int legendTop = searchY + 14;
			return new Pages(left, leftRight, right, rightRight, top, bottom, nameY, noteY, noteLines, whereY, insetW, insetH,
				footerY, buttonY, flourishY, searchY, legendTop);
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

		int columnW() {
			return (rightRight - right) / 2;
		}
	}

	// ---- the Legend's rows ------------------------------------------------------------------------------------

	/** One row of the Legend: a section's heading, or up to two icons. */
	private record Row(@Nullable Component heading, @Nullable Pick first, @Nullable Pick second) {
	}

	/** An icon in the Legend, in the style it's shown in (recent picks keep the style they were used in). */
	private record Pick(MarkerTexture texture, boolean colored, boolean recent) {
	}

	/** The Legend: Recent (without the icon in use), Symbols, then Structures, filtered by the search. */
	private List<Row> rows() {
		String query = searchBox == null ? "" : searchBox.getValue().strip().toLowerCase(Locale.ROOT);
		List<Row> rows = new ArrayList<>();
		if (query.isEmpty()) {
			List<Pick> picks = new ArrayList<>();
			for (RecentMarkers.Entry e : recent) {
				if (e.icon().equals(icon)) continue;
				picks.add(new Pick(MarkerTextures.get(e.icon()), e.colored(), true));
			}
			section(rows, "gui.parchment_atlas.marker.recent", picks);
		}
		for (boolean structures : new boolean[]{false, true}) {
			List<Pick> picks = new ArrayList<>();
			for (MarkerTexture t : MarkerTextures.all()) {
				if (t.isStructure() != structures) continue;
				if (!query.isEmpty() && !t.displayName().getString().toLowerCase(Locale.ROOT).contains(query)) continue;
				picks.add(new Pick(t, colored, false));
			}
			section(rows, structures ? "gui.parchment_atlas.marker.structures" : "gui.parchment_atlas.marker.symbols", picks);
		}
		return rows;
	}

	private static void section(List<Row> rows, String heading, List<Pick> picks) {
		if (picks.isEmpty()) return;
		rows.add(new Row(Component.translatable(heading), null, null));
		for (int i = 0; i < picks.size(); i += 2) rows.add(new Row(null, picks.get(i), i + 1 < picks.size() ? picks.get(i + 1) : null));
	}

	/** Every icon in the Legend's order (not the recent ones), for the arrow keys. */
	private List<MarkerTexture> legendOrder() {
		List<MarkerTexture> order = new ArrayList<>();
		for (Row r : rows()) {
			for (Pick p : new Pick[]{r.first(), r.second()}) if (p != null && !p.recent()) order.add(p.texture());
		}
		return order;
	}

	private int legendBottom(Pages p) {
		return p.buttonY() - 4;
	}

	private int legendHeight(List<Row> rows) {
		return rows.size() * ROW;
	}

	private int maxScroll(Pages p, List<Row> rows) {
		return Math.max(0, legendHeight(rows) - (legendBottom(p) - p.legendTop()));
	}

	/** Scrolls the Legend so the chosen icon's row is in view, clear of the faded rows at either end. */
	private void scrollToChoice(Pages p) {
		List<Row> rows = rows();
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			if (isChoice(r.first()) || isChoice(r.second())) {
				int y = i * ROW, view = legendBottom(p) - p.legendTop();
				if (y - FADE_TOP < legendScroll) legendScroll = y - FADE_TOP;
				else if (y + ROW + FADE > legendScroll + view) legendScroll = y + ROW + FADE - view;
				break;
			}
		}
		legendScroll = Math.max(0, Math.min(legendScroll, maxScroll(p, rows)));
	}

	private boolean isChoice(@Nullable Pick pick) {
		return pick != null && !pick.recent() && pick.texture().id().equals(icon);
	}

	// ---- set up ------------------------------------------------------------------------------------------------

	@Override
	protected void init() {
		super.init();
		recent = RecentMarkers.decodeAll(AtlasConfig.get().recentMarkers).stream().filter(e -> MarkerTextures.has(e.icon())).toList();
		Pages p = pages = Pages.compute(parent.pageArea(width, height));
		if (existing != null) {
			flip = parent.flipOrder(dimension);
			flipIndex = MarkerFlip.indexOf(flip, existing.id());
		}

		// The name: typed into a box that isn't drawn, then lettered as the page's heading (see drawName).
		String oldName = nameBox != null ? nameBox.getValue() : existing != null ? existing.label() : "";
		nameBox = new EditBox(font, p.left(), p.nameY() + 9, p.leftWidth(), 16, Component.translatable("gui.parchment_atlas.marker.label"));
		nameBox.setBordered(false);
		nameBox.setTextColor(Theme.ink());
		nameBox.setTextShadow(false);
		nameBox.setMaxLength(48);
		nameBox.setValue(oldName);
		addWidget(nameBox);

		// The note, on ruled lines. Enter saves (see keyPressed), so it wraps instead of taking new lines.
		String oldNote = noteBox != null ? noteBox.getValue() : existing != null ? existing.note() : "";
		noteBox = MultiLineEditBox.builder()
			.setX(p.left() - 4).setY(p.noteY() + 10 - 4)
			.setPlaceholder(Component.empty())
			.setTextColor(Theme.ink()).setTextShadow(false).setCursorColor(Theme.ink())
			.setShowBackground(false).setShowDecorations(false)
			.build(font, p.leftWidth() + 8, p.noteLines() * LINE + 8, Component.translatable("gui.parchment_atlas.marker.note"));
		// A note longer than the ruled lines (written on a wider book, or shared) keeps all its lines and scrolls: the
		// box turns down text over its limit, which would leave the note empty and save it that way.
		noteBox.setLineLimit(Math.max(p.noteLines(), font.getSplitter().splitLines(oldNote, p.leftWidth(), Style.EMPTY).size()));
		noteBox.setValue(oldNote, true);
		noteBox.setScrollAmount(0);
		addWidget(noteBox); // drawn by drawNote, clipped to its lines

		// To-do, at the end of the Note line: a hand-drawn box that gets an ink X.
		Component todoText = Component.translatable("gui.parchment_atlas.marker.todo");
		int todoW = 12 + letteredWidth(word(todoText));
		addRenderableWidget(new TodoToggle(p.leftRight() - todoW, p.noteY() - 2, todoW, 11, todoText));

		// X, Y and Z, each on its own dotted line. Pasting "x y z", "x z" or a shared "Name (x, z)" fills all three.
		boolean firstTime = xBox == null;
		String xText = xBox != null ? xBox.getValue() : Integer.toString(x);
		String zText = zBox != null ? zBox.getValue() : Integer.toString(z);
		String yText = yBox != null ? yBox.getValue() : startY().isPresent() ? Integer.toString(startY().getAsInt()) : "";
		int cx = p.coordX() + 10, cy = p.insetY() + 2;
		xBox = coordBox(cx, cy, xText, "gui.parchment_atlas.marker.coord_x");
		yBox = coordBox(cx, cy + 14, yText, "gui.parchment_atlas.marker.coord_y");
		zBox = coordBox(cx, cy + 28, zText, "gui.parchment_atlas.marker.coord_z");
		if (firstTime) {
			startYText = yText;
			opened = edited();
		}

		// Previous and next marker, nearest first like the list; editing a new marker has none.
		if (flip.size() > 1 && flipIndex >= 0) {
			Marker prev = MarkerFlip.step(flip, flipIndex, -1), next = MarkerFlip.step(flip, flipIndex, 1);
			int half = p.leftWidth() / 2 - 24;
			addRenderableWidget(new FlipLink(p.left(), p.footerY() + 3, half, prev, -1));
			addRenderableWidget(new FlipLink(p.leftRight() - half, p.footerY() + 3, half, next, 1));
		}

		if (existing != null) {
			// Delete is plain red ink, like Delete in the map's right-click menu, so it doesn't weigh as much as Done.
			Component deleteText = Component.translatable("gui.parchment_atlas.marker.delete");
			addRenderableWidget(new InkButton(p.left(), p.buttonY(), font.width(deleteText) + 8, BUTTON_H, deleteText, b -> delete(), false).danger());
		}
		int doneW = letteredWidth(word(CommonComponents.GUI_DONE)) + 12;
		addRenderableWidget(new DoneBox(p.leftRight() - doneW, p.buttonY(), doneW, BUTTON_H - 1));

		// The Legend: the search line, then the Default / Colored switch drawn on the title's flourish.
		String oldSearch = searchBox != null ? searchBox.getValue() : "";
		searchBox = new EditBox(font, p.right() + 12, p.searchY() + 1, p.rightRight() - p.right() - 12, 10, Component.translatable("gui.parchment_atlas.marker.search"));
		searchBox.setBordered(false);
		searchBox.setTextColor(Theme.ink());
		searchBox.setTextShadow(false);
		searchBox.setMaxLength(32);
		searchBox.setValue(oldSearch);
		searchBox.setResponder(text -> legendScroll = 0);
		addRenderableWidget(searchBox);
		int mid = (p.right() + p.rightRight()) / 2;
		String defaultWord = word(Component.translatable("gui.parchment_atlas.marker.style.default"));
		String coloredWord = word(Component.translatable("gui.parchment_atlas.marker.style.colored"));
		int dw = letteredWidth(defaultWord), cw = letteredWidth(coloredWord);
		addRenderableWidget(new LookWord(mid - 8 - dw, p.flourishY() - 4, dw, false));
		addRenderableWidget(new LookWord(mid + 8, p.flourishY() - 4, cw, true));

		if (!scrolledToChoice) {
			scrollToChoice(p);
			scrolledToChoice = true;
		}
	}

	/**
	 * The editor always opens ready to type the name. The game calls this after {@link #init}; its own version moves
	 * the focus one Tab further when the last key was Tab or an arrow, which would leave the name for the note.
	 */
	@Override
	protected void setInitialFocus() {
		if (nameBox != null) setInitialFocus(nameBox);
	}

	private EditBox coordBox(int bx, int by, String value, String narration) {
		EditBox box = new EditBox(font, bx, by, COORD_W, 10, Component.translatable(narration));
		box.setBordered(false);
		box.setTextColor(Theme.ink());
		box.setTextShadow(false);
		box.setMaxLength(48);
		box.setValue(value);
		box.setResponder(this::splitPasted);
		return addRenderableWidget(box);
	}

	/** Coordinates pasted or typed into one box together ("x y z", "x z", "Name (x, z)") go into all three. */
	private void splitPasted(String text) {
		if (splitting || xBox == null || yBox == null || zBox == null || !text.strip().matches(".*[\\s,(].*")) return;
		int[] typed = parsePasted(text);
		if (typed == null) return;
		splitting = true;
		try {
			xBox.setValue(Integer.toString(typed[0]));
			zBox.setValue(Integer.toString(typed[1]));
			yBox.setValue(typed.length > 2 ? Integer.toString(typed[2]) : "");
		} finally {
			splitting = false;
		}
		MarkerShare.Shared shared = MarkerShare.parseShared(text);
		if (shared != null && nameBox != null && nameBox.getValue().isBlank()) nameBox.setValue(shared.name());
	}

	private static int @Nullable [] parsePasted(String text) {
		MarkerShare.Shared shared = MarkerShare.parseShared(text);
		if (shared != null) return new int[]{shared.x(), shared.z()};
		return CoordinateQuery.parseWithHeight(text);
	}

	/** A whole number typed in a coordinate box, or empty. */
	static OptionalInt parseCoord(@Nullable String text) {
		if (text == null) return OptionalInt.empty();
		String t = text.strip().replace("~", "");
		if (t.isEmpty()) return OptionalInt.empty();
		try {
			return OptionalInt.of(Integer.parseInt(t));
		} catch (NumberFormatException e) {
			return OptionalInt.empty();
		}
	}

	/** X and Z as typed, or null when either isn't a whole number (then the marker stays where it was). */
	private int @Nullable [] typedXZ() {
		OptionalInt tx = parseCoord(xBox == null ? null : xBox.getValue()), tz = parseCoord(zBox == null ? null : zBox.getValue());
		return tx.isPresent() && tz.isPresent() ? new int[]{tx.getAsInt(), tz.getAsInt()} : null;
	}

	private boolean yValid() {
		return yBox == null || yBox.getValue().isBlank() || parseCoord(yBox.getValue()).isPresent();
	}

	/** The height shown when the editor opens: the marker's, where you stand, or the ground's (empty if unknown). */
	private OptionalInt startY() {
		if (existing != null && existing.y().isPresent()) return existing.y();
		if (standingY.isPresent()) return standingY;
		return MarkerHeight.ground(dimension, x, z);
	}

	private void pickIcon(Identifier id) {
		icon = id;
	}

	/** Picks an icon from the keyboard and, with the narrator on, reads its name (it can't be seen to change). */
	private void pickIconByKey(Identifier id) {
		pickIcon(id);
		if (minecraft.getNarrator().isActive()) minecraft.getNarrator().saySystemNow(MarkerTextures.get(id).displayName());
	}

	// ---- lettering ---------------------------------------------------------------------------------------------

	/** A word as the page writes it: all small capitals where it's lettered, as it's written in the game's font. */
	private static String word(Component text) {
		String written = text.getString(), small = written.toLowerCase(Locale.ROOT);
		return MapLabels.letters(small) ? small : written;
	}

	/** Width of text in the atlas's lettering, or in the game's font where it can't be lettered. */
	private int letteredWidth(String text) {
		return MapLabels.letters(text) ? MapLettering.width(text) : font.width(text);
	}

	/** Text in the atlas's lettering, or in the game's font (on the same baseline) where it can't be lettered. Returns its width. */
	private int letter(GuiGraphicsExtractor g, String text, int lx, int ly, int ink) {
		if (MapLabels.drawAt(g, text, lx, ly, ink)) return MapLettering.width(text);
		g.text(font, text, lx, ly, ink, false);
		return font.width(text);
	}

	/** Text shortened with "…" to fit a width in the game's font. */
	private String fitText(String text, int maxW) {
		if (font.width(text) <= maxW) return text;
		return font.plainSubstrByWidth(text, maxW - font.width("…")).stripTrailing() + "…";
	}

	/** A page label: soft ink, small capitals after the first letter. */
	private void label(GuiGraphicsExtractor g, String key, int lx, int ly) {
		letter(g, Component.translatable(key).getString(), lx, ly, Theme.inkSoft());
	}

	/** Faint ink for ruled lines and things that are off. */
	private static int faint(int alpha) {
		return (Theme.inkSoft() & 0xFFFFFF) | (alpha << 24);
	}

	private static void dotted(GuiGraphicsExtractor g, int x0, int y0, int w, int argb) {
		for (int i = 0; i < w; i += 2) g.fill(x0 + i, y0, x0 + i + 1, y0 + 1, argb);
	}

	// ---- buttons drawn as ink on the page ----------------------------------------------------------------------

	/** To-do: a hand-drawn box and the word, lettered; an ink X runs over the box while the marker is a to-do. */
	private final class TodoToggle extends Button {
		TodoToggle(int bx, int by, int w, int h, Component message) {
			super(bx, by, w, h, message, b -> task = task == Marker.Task.NONE ? Marker.Task.OPEN : Marker.Task.NONE, DEFAULT_NARRATION);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean on = task != Marker.Task.NONE;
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
			letter(g, word(getMessage()), bx + 12, by, ink);
		}
	}

	/**
	 * Done: the word lettered in a hand-drawn ink box with open corners, like the To-do box. Hovered or focused, the
	 * box is inked over a second time and gets thicker: a fill would show the lettering's paper halo as a pale patch.
	 */
	private final class DoneBox extends Button {
		DoneBox(int bx, int by, int w, int h) {
			super(bx, by, w, h, CommonComponents.GUI_DONE, b -> save(), DEFAULT_NARRATION);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
			int ink = Theme.ink();
			int thick = isHovered() || isFocused() ? 2 : 1;
			g.fill(x0 + 1, y0, x1 - 1, y0 + thick, ink);
			g.fill(x0 + 1, y1 - thick, x1 - 1, y1, ink);
			g.fill(x0, y0 + 1, x0 + thick, y1 - 1, ink);
			g.fill(x1 - thick, y0 + 1, x1, y1 - 1, ink);
			String done = word(getMessage());
			// Small capitals stand on the bottom five of a line's seven pixels, so they go a pixel up to look centered.
			letter(g, done, x0 + 6, y0 + (getHeight() - 7) / 2 - (MapLabels.letters(done) ? 1 : 0), ink);
		}
	}

	/** One word of the Default / Colored switch on the Legend's flourish: in ink and underlined while in use. */
	private final class LookWord extends Button {
		private final boolean isColored;

		LookWord(int bx, int by, int w, boolean coloredWord) {
			super(bx, by, w, 11, Component.translatable(coloredWord ? "gui.parchment_atlas.marker.style.colored" : "gui.parchment_atlas.marker.style.default"),
				b -> colored = coloredWord, DEFAULT_NARRATION);
			this.isColored = coloredWord;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean inUse = colored == isColored;
			boolean lit = isHovered() || isFocused();
			int ink = inUse || lit ? Theme.ink() : faint(0x99);
			int w = letter(g, word(getMessage()), getX(), getY() + 2, ink);
			if (inUse) g.fill(getX(), getY() + 10, getX() + w, getY() + 11, Theme.ink());
			else if (lit) g.fill(getX(), getY() + 10, getX() + w, getY() + 11, Theme.hover());
		}
	}

	/** "‹ Name" or "Name ›" under the map: saves this marker and opens the previous or next one. */
	private final class FlipLink extends Button {
		private final Marker target;
		private final int step;

		FlipLink(int bx, int by, int w, Marker target, int step) {
			super(bx, by, w, 10, Component.translatable(step < 0 ? "gui.parchment_atlas.marker.previous" : "gui.parchment_atlas.marker.next",
				AtlasScreen.displayName(target)), b -> flipTo(((FlipLink) b).target), DEFAULT_NARRATION);
			this.target = target;
			this.step = step;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean lit = isHovered() || isFocused();
			String name = fitText(AtlasScreen.displayName(target), getWidth() - font.width("‹ "));
			String shown = step < 0 ? "‹ " + name : name + " ›";
			int tx = step < 0 ? getX() : getX() + getWidth() - font.width(shown);
			g.text(font, shown, tx, getY() + 1, lit ? Theme.ink() : Theme.inkSoft(), false);
			if (lit) g.fill(tx, getY() + 9, tx + font.width(shown), getY() + 10, Theme.ink());
		}
	}

	// ---- saving ------------------------------------------------------------------------------------------------

	/** The marker as it stands in the editor, or null when nothing would be saved (no world). */
	private @Nullable Marker edited() {
		boolean style = colored && MarkerTextures.get(icon).hasColored();
		String label = nameBox == null ? "" : nameBox.getValue().strip();
		String note = noteBox == null ? "" : noteBox.getValue().replace('\n', ' ').strip();
		// X and Z that aren't whole numbers leave the marker where it was. A height typed in is kept; moved with the
		// height left as it was, it takes the ground's height at the new spot; no height takes the ground's.
		int[] typed = typedXZ();
		int nx = typed != null ? typed[0] : x, nz = typed != null ? typed[1] : z;
		boolean moved = nx != x || nz != z;
		String yText = yBox == null ? "" : yBox.getValue().strip();
		OptionalInt typedY = parseCoord(yText);
		OptionalInt y;
		if (typedY.isPresent() && !(moved && yText.equals(startYText))) y = typedY;
		else if (standingY.isPresent() && !moved) y = standingY;
		else y = MarkerHeight.ground(dimension, nx, nz);
		if (existing != null) {
			return existing.edited(nx, nz, icon, label, style, task).withNote(note).withY(y.isPresent() ? y : existing.y());
		}
		return new Marker(nx, nz, icon, label, style).withTask(task).withNote(note).withY(y);
	}

	/** Saves and goes back to the map, where a notice says so and can undo it. */
	private void save() {
		commit();
		rememberIcon(); // Done means this icon, also on a marker left as it was
		minecraft.gui.setScreen(parent);
	}

	/** Writes the marker down. An existing marker left exactly as it was isn't saved again: then this returns false. */
	private boolean commit() {
		Marker saved = edited();
		AtlasStorage storage = ParchmentAtlas.storage();
		if (saved == null || storage == null || saved.equals(existing)) return false;
		if (existing != null) storage.markers().edit(dimension, existing, saved);
		else storage.markers().add(dimension, saved);
		AtlasSounds.mark();
		parent.markerNotice(existing != null ? "gui.parchment_atlas.marker.saved_notice" : "gui.parchment_atlas.marker.added_notice", saved);
		return true;
	}

	/** Puts the icon and its style first among the recent ones, where the next new marker starts. */
	private void rememberIcon() {
		AtlasConfig config = AtlasConfig.get();
		config.recentMarkers = RecentMarkers.push(config.recentMarkers, new RecentMarkers.Entry(icon, colored && MarkerTextures.get(icon).hasColored()));
		AtlasConfig.save();
	}

	/** Turns the page: keeps what was changed here, then opens the other marker. Only looking at a marker saves nothing. */
	private void flipTo(Marker target) {
		Marker now = edited();
		if (now != null && !now.equals(opened) && commit()) rememberIcon();
		AtlasStorage storage = ParchmentAtlas.storage();
		Marker current = target;
		if (storage != null) {
			// The list may have changed with the save: open the marker as it is now.
			for (Marker m : storage.markers().in(dimension)) if (m.id().equals(target.id())) current = m;
		}
		AtlasSounds.turnBack();
		minecraft.gui.setScreen(new MarkerEditScreen(parent, dimension, current.x(), current.z(), current));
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

	// ---- drawing -----------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// The atlas with its pages blank: the bookmarks and tabs stay where they were.
		parent.extractBlankPages(g, width, height, delta);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Pages p = pages;
		if (p == null) return;
		Component tooltip = null;
		int ink = Theme.ink();
		MarkerTexture current = MarkerTextures.get(icon);

		// ---- left page: the entry ----
		label(g, "gui.parchment_atlas.marker.name", p.left(), p.nameY());
		drawName(g, p, current);

		label(g, "gui.parchment_atlas.marker.note", p.left(), p.noteY());
		for (int i = 1; i <= p.noteLines(); i++) {
			int ly = p.noteY() + 10 + i * LINE;
			boolean typing = noteBox != null && noteBox.isFocused();
			g.fill(p.left(), ly, p.leftRight(), ly + 1, typing && i == 1 ? faint(0x80) : faint(0x40));
		}
		if (noteBox != null && noteBox.getValue().isEmpty() && !noteBox.isFocused()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.note_hint"), p.left(), p.noteY() + 10, faint(0x99), false);
		}
		drawNote(g, p, mouseX, mouseY, delta);

		label(g, "gui.parchment_atlas.marker.where", p.left(), p.whereY());
		int[] typed = typedXZ();
		int wx = typed != null ? typed[0] : x, wz = typed != null ? typed[1] : z;
		if (p.insetW() > 0) drawInset(g, p, current, wx, wz);
		boolean xzValid = typed != null;
		EditBox[] boxes = {xBox, yBox, zBox};
		String[] letters = {"X", "Y", "Z"};
		for (int i = 0; i < 3; i++) {
			EditBox box = boxes[i];
			if (box == null) continue;
			letter(g, letters[i], p.coordX(), box.getY(), Theme.inkSoft());
			boolean valid = i == 1 ? yValid() : xzValid || parseCoord(box.getValue()).isPresent();
			int line = !valid ? InkButton.dangerInk() : box.isFocused() ? ink : faint(0x99);
			dotted(g, box.getX(), box.getY() + 9, COORD_W, line);
			if (inside(mouseX, mouseY, p.coordX(), box.getY() - 2, COORD_W + 12, 12)) {
				tooltip = Component.translatable(!valid ? "gui.parchment_atlas.marker.coords.invalid"
					: i == 1 ? "gui.parchment_atlas.marker.coord_y.tooltip" : "gui.parchment_atlas.marker.coords.tooltip");
			}
		}

		if (flip.size() > 1 && flipIndex >= 0) {
			g.fill(p.left(), p.footerY(), p.leftRight(), p.footerY() + 1, faint(0x40));
			String count = Component.translatable("gui.parchment_atlas.marker.flip_count", flipIndex + 1, flip.size()).getString().toLowerCase(Locale.ROOT);
			int cw = letteredWidth(count);
			letter(g, count, (p.left() + p.leftRight() - cw) / 2, p.footerY() + 4, Theme.inkSoft());
		}

		// ---- right page: the Legend ----
		drawLegendTitle(g, p);
		drawSearch(g, p);
		tooltip = drawLegend(g, p, mouseX, mouseY, tooltip);

		super.extractRenderState(g, mouseX, mouseY, delta);

		if (searchBox != null && searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.search_hint"), searchBox.getX(), searchBox.getY(), faint(0x99), false);
		}
		if (tooltip == null && inside(mouseX, mouseY, p.left(), p.nameY(), p.leftWidth(), 26)) {
			tooltip = Component.translatable("gui.parchment_atlas.marker.keys_hint");
		} else if (tooltip == null && hovered(TodoToggle.class, mouseX, mouseY)) {
			tooltip = Component.translatable("gui.parchment_atlas.marker.task.tooltip");
		} else if (tooltip == null && !current.hasColored() && hoveredLook(true, mouseX, mouseY)) {
			tooltip = Component.translatable("gui.parchment_atlas.marker.one_style");
		}
		if (tooltip != null) ParchmentTooltip.draw(g, font, font.split(tooltip, 200), mouseX, mouseY, width, height);
	}

	private boolean hovered(Class<?> type, int mouseX, int mouseY) {
		for (var child : children()) {
			if (type.isInstance(child) && child instanceof Button b && over(b, mouseX, mouseY)) return true;
		}
		return false;
	}

	private boolean hoveredLook(boolean coloredWord, int mouseX, int mouseY) {
		for (var child : children()) {
			if (child instanceof LookWord w && w.isColored == coloredWord && over(w, mouseX, mouseY)) return true;
		}
		return false;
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
		int ink = empty ? faint(0x80) : Theme.ink();
		int lineY = p.nameY() + 26;
		int avail = p.leftWidth() - 8;
		boolean typing = box.isFocused();
		boolean blink = typing && (System.currentTimeMillis() / 500) % 2 == 0;
		int cursor = Math.min(box.getCursorPosition(), value.length());
		boolean lettered = MapLabels.letters(shown);
		int top = p.nameY() + 10;
		if (lettered && 2 * MapLettering.width(shown) <= avail) {
			g.pose().pushMatrix();
			g.pose().translate(p.left(), top);
			g.pose().scale(2.0F, 2.0F);
			MapLabels.drawAt(g, shown, 0, 0, ink);
			g.pose().popMatrix();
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
			box.extractRenderState(g, -1, -1, 0);
		}
		g.fill(p.left(), lineY, p.leftRight(), lineY + 1, typing ? Theme.ink() : faint(0xCC));
		g.fill(p.left(), lineY + 2, p.leftRight(), lineY + 3, faint(0x40));
	}

	/**
	 * The note, clipped to its ruled lines. The game's box also draws part of the lines above and below, and a
	 * gray scrollbar beside it; both fall outside the clip. Small ink carets beside the first and last line show that
	 * the note goes on above or below.
	 */
	private void drawNote(GuiGraphicsExtractor g, Pages p, int mouseX, int mouseY, float delta) {
		MultiLineEditBox box = noteBox;
		if (box == null) return;
		int top = p.noteY() + 10, bottom = top + p.noteLines() * LINE;
		boolean above = box.scrollAmount() > 0, below = box.scrollAmount() < box.maxScrollAmount();
		// Accents on capitals reach over the first line, so there's room for them while nothing is scrolled up there.
		g.enableScissor(p.left() - 1, above ? top : top - 3, p.leftRight() + 2, bottom);
		box.extractRenderState(g, overNoteScrollbar(mouseX, mouseY) ? -1 : mouseX, mouseY, delta);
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
		boolean showColored = colored && current.hasColored();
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

	/** "Legend", lettered large, over a flourish that carries the Default / Colored switch. */
	private void drawLegendTitle(GuiGraphicsExtractor g, Pages p) {
		String title = Component.translatable("gui.parchment_atlas.marker.legend").getString();
		int mid = (p.right() + p.rightRight()) / 2;
		if (MapLabels.letters(title)) {
			int w = 2 * MapLettering.width(title);
			g.pose().pushMatrix();
			g.pose().translate(mid - w / 2, p.top());
			g.pose().scale(2.0F, 2.0F);
			MapLabels.drawAt(g, title, 0, 0, Theme.ink());
			g.pose().popMatrix();
		} else {
			g.text(font, title, mid - font.width(title) / 2, p.top() + 4, Theme.ink(), false);
		}
		// The flourish: a rule each side of the switch's words, with a diamond between them.
		int y = p.flourishY() + 2, reach = Math.min(66, (p.rightRight() - p.right()) / 2 - 4);
		int inner = 0;
		for (var child : children()) {
			if (child instanceof LookWord w) inner = Math.max(inner, Math.abs((w.isColored ? w.getX() + w.getWidth() : w.getX()) - mid));
		}
		inner += 5;
		if (reach > inner + 4) {
			g.fill(mid - reach, y, mid - inner, y + 1, Theme.ink());
			g.fill(mid + inner, y, mid + reach, y + 1, Theme.ink());
			g.fill(mid - reach - 2, y, mid - reach - 1, y + 1, Theme.ink());
			g.fill(mid + reach + 1, y, mid + reach + 2, y + 1, Theme.ink());
		}
		for (int k = 0; k < 3; k++) {
			g.fill(mid - 2 + k, y - k, mid + 3 - k, y - k + 1, Theme.ink());
			g.fill(mid - 2 + k, y + k, mid + 3 - k, y + k + 1, Theme.ink());
		}
	}

	/** The search line: a small magnifying glass and an ink rule under the typing. */
	private void drawSearch(GuiGraphicsExtractor g, Pages p) {
		int sx = p.right(), sy = p.searchY();
		int ink = searchBox != null && searchBox.isFocused() ? Theme.ink() : Theme.inkSoft();
		g.fill(sx + 1, sy + 1, sx + 5, sy + 2, ink);
		g.fill(sx + 1, sy + 5, sx + 5, sy + 6, ink);
		g.fill(sx, sy + 2, sx + 1, sy + 5, ink);
		g.fill(sx + 5, sy + 2, sx + 6, sy + 5, ink);
		g.fill(sx + 5, sy + 6, sx + 6, sy + 7, ink);
		g.fill(sx + 6, sy + 7, sx + 8, sy + 9, ink);
		g.fill(sx, sy + 11, p.rightRight(), sy + 12, ink);
	}

	/** The Legend's rows, scrolled and clipped, with a thin ink scrollbar. Returns the tooltip to show, if any. */
	private @Nullable Component drawLegend(GuiGraphicsExtractor g, Pages p, int mouseX, int mouseY, @Nullable Component tooltip) {
		List<Row> rows = rows();
		legendScroll = Math.max(0, Math.min(legendScroll, maxScroll(p, rows)));
		int top = p.legendTop(), bottom = legendBottom(p);
		if (rows.isEmpty()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.no_icons"), p.right(), top + 2, Theme.inkSoft(), false);
			return tooltip;
		}
		g.enableScissor(p.right() - 2, top, p.rightRight() + 1, bottom);
		for (int i = 0; i < rows.size(); i++) {
			int ry = top + i * ROW - legendScroll;
			if (ry + ROW < top || ry > bottom) continue;
			Row r = rows.get(i);
			if (r.heading() != null) {
				int w = letter(g, r.heading().getString(), p.right(), ry + 3, Theme.inkSoft());
				g.fill(p.right() + w + 4, ry + 6, p.rightRight(), ry + 7, faint(0x40));
				continue;
			}
			Pick[] picks = {r.first(), r.second()};
			for (int c = 0; c < 2; c++) {
				Pick pick = picks[c];
				if (pick == null) continue;
				int cx = p.right() + c * p.columnW(), cw = p.columnW() - 2;
				boolean hover = inside(mouseX, mouseY, cx - 2, ry, cw, ROW) && mouseY >= top && mouseY < bottom;
				if (isChoice(pick)) {
					g.fill(cx - 2, ry, cx - 2 + cw, ry + ROW - 1, Theme.selected());
					g.fill(cx - 2, ry + ROW - 1, cx - 2 + cw, ry + ROW, Theme.ink());
				} else if (hover) {
					g.fill(cx - 2, ry, cx - 2 + cw, ry + ROW, Theme.hover());
				}
				MarkerTexture t = pick.texture();
				// Icons share one scale, except art that fills its texture (the End City): that shrinks to fit the row.
				IconOutline.Bounds art = Theme.artBounds(t);
				float scale = Math.min(ICON / (float) Math.max(t.width(), t.height()), LEGEND_ICON / (float) Math.max(art.width(), art.height()));
				float ox = cx + 5 - (t.offsetX() + art.centerX()) * scale;
				float oy = ry + ROW / 2.0F - (t.offsetY() + art.centerY()) * scale;
				t.draw(g, ox, oy, scale, pick.colored() && t.hasColored(), 1.0F);
				Component name = t.displayName();
				g.text(font, fitText(name.getString(), cw - 16), cx + 14, ry + 3, Theme.ink(), false);
				if (hover && font.width(name) > cw - 16) tooltip = name;
			}
		}
		int max = maxScroll(p, rows);
		// Rows ease into the paper where the list goes on past the page, instead of being cut off.
		if (legendScroll < max) parent.fadeIntoPage(g, p.right() - 2, bottom - FADE, p.rightRight() + 1, bottom, false);
		if (legendScroll > 0) parent.fadeIntoPage(g, p.right() - 2, top, p.rightRight() + 1, top + FADE_TOP, true);
		g.disableScissor();
		if (max > 0) {
			int track = bottom - top, knob = Math.max(12, track * track / (track + max));
			int ky = top + (track - knob) * legendScroll / max;
			int bx = p.rightRight() + 3;
			g.fill(bx + 1, top, bx + 2, bottom, faint(0x40));
			g.fill(bx, ky, bx + 3, ky + knob, Theme.ink());
		}
		return tooltip;
	}

	private static boolean over(@Nullable Button b, double mx, double my) {
		return b != null && inside(mx, my, b.getX(), b.getY(), b.getWidth(), b.getHeight());
	}

	private static boolean inside(double mx, double my, int x0, int y0, int w, int h) {
		return mx >= x0 && mx < x0 + w && my >= y0 && my < y0 + h;
	}

	// ---- input -------------------------------------------------------------------------------------------------

	@Override
	public boolean keyPressed(KeyEvent event) {
		openingKey.pressed(event.key());
		boolean typingText = getFocused() instanceof EditBox || getFocused() instanceof MultiLineEditBox;
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			// Enter on a focused button presses it; in a text box (the note too) or nowhere in particular it saves.
			if (typingText || getFocused() == null) {
				save();
				return true;
			}
		}
		// While typing the name or a search, Up/Down pick the icon before or after in the Legend and Shift+Up/Down
		// switch Colored (Tab still moves on to the buttons, where the arrow keys move between them as usual).
		boolean up = event.key() == InputConstants.KEY_UP, down = event.key() == InputConstants.KEY_DOWN;
		boolean inNameOrSearch = getFocused() == nameBox || getFocused() == searchBox;
		if ((up || down) && inNameOrSearch) {
			if (event.hasShiftDown()) {
				colored = !colored;
				if (minecraft.getNarrator().isActive()) {
					minecraft.getNarrator().saySystemNow(Component.translatable(colored ? "gui.parchment_atlas.marker.style.colored" : "gui.parchment_atlas.marker.style.default"));
				}
			} else {
				List<MarkerTexture> order = legendOrder();
				if (!order.isEmpty()) {
					int i = -1;
					for (int k = 0; k < order.size(); k++) if (order.get(k).id().equals(icon)) i = k;
					int next = i < 0 ? (up ? order.size() - 1 : 0) : Math.floorMod(i + (up ? -1 : 1), order.size());
					pickIconByKey(order.get(next).id());
					if (pages != null) scrollToChoice(pages);
				}
			}
			return true;
		}
		// Page Up / Page Down turn to the previous or next marker.
		if ((event.key() == InputConstants.KEY_PAGEUP || event.key() == InputConstants.KEY_PAGEDOWN) && flip.size() > 1 && flipIndex >= 0) {
			flipTo(MarkerFlip.step(flip, flipIndex, event.key() == InputConstants.KEY_PAGEUP ? -1 : 1));
			return true;
		}
		// Space on a previous or next link opens another editor.
		return OpeningKey.handle(event.key(), () -> super.keyPressed(event));
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		openingKey.released(event.key());
		return super.keyReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return openingKey.typesLetter() || super.charTyped(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		Pages p = pages;
		if (p != null && inside(mouseX, mouseY, p.right() - 2, p.legendTop(), p.rightRight() - p.right() + 8, legendBottom(p) - p.legendTop())) {
			legendScroll = Math.max(0, Math.min(legendScroll - (int) Math.round(scrollY * ROW * 2), maxScroll(p, rows())));
			return true;
		}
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

		int top = p.legendTop(), bottom = legendBottom(p);
		if (my >= top && my < bottom && mx >= p.right() - 2 && mx < p.rightRight()) {
			// The second click of a double-click saves what the first one picked, wherever its row went since.
			if (doubleClick && Math.abs(mx - pickedX) < 3 && Math.abs(my - pickedY) < 3) {
				save();
				return true;
			}
			int i = (int) ((my - top + legendScroll) / ROW);
			List<Row> rows = rows();
			if (i >= 0 && i < rows.size()) {
				Row r = rows.get(i);
				int c = mx < p.right() + p.columnW() - 2 ? 0 : 1;
				Pick pick = c == 0 ? r.first() : r.second();
				if (pick != null) {
					pickIcon(pick.texture().id());
					if (pick.recent()) colored = pick.colored();
					scrollToChoice(p);
					pickedX = mx;
					pickedY = my;
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
