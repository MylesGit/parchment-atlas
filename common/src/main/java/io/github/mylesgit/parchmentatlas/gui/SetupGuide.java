package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.Settings;
import io.github.mylesgit.parchmentatlas.version.PageButton;
import io.github.mylesgit.parchmentatlas.version.PageScreen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * The first-open setup, written across the open book's two pages like the marker editor. Three spreads: how the map
 * looks, what it shows, and last how to use it, so that's fresh when you start. Every row is the same setting as on the
 * settings screen, starts at what it's set to and takes effect at once, and the pictures ({@link SetupPreviews}) show
 * what it does. Nothing has to be answered: Skip leaves the rest as it is.
 *
 * <p>Tab and the arrow keys move between the rows, Enter or Space changes one, Left and Right step it back and on.
 * With nothing picked Enter turns the page; Backspace turns it back and Esc leaves.
 */
final class SetupGuide extends PageScreen {
	private enum Spread { LOOKS, SHOWS, USE }

	private static final String K = "gui.parchment_atlas.setup.";

	private final AtlasScreen parent;
	private final Spread spread;
	/** Keeps a held Enter from turning more than one page. */
	private final OpeningKey openingKey = new OpeningKey();
	private @Nullable SetupLayout layout;
	private @Nullable SetupPreviews previews;
	private final List<Heading> headings = new ArrayList<>();
	private final List<SettingRow> rows = new ArrayList<>();
	/** The right page's picture, by its top and height; no height where there's no room for it. */
	private int artY, artH;
	/** Where the rows under the minimap's pictures end, for the line that says why they're gray. */
	private int minimapRowsEnd;

	/** Wheel turns not yet a full notch, as touchpads send them. */
	private double wheel;

	/** A small heading over some rows, on a rule. */
	private record Heading(String key, int x, int y) {
	}

	private SetupGuide(AtlasScreen parent, Spread spread) {
		super(Component.translatable(K + "title", spread.ordinal() + 1, Spread.values().length));
		this.parent = parent;
		this.spread = spread;
	}

	/** The guide at its first spread. */
	static SetupGuide first(AtlasScreen parent) {
		return new SetupGuide(parent, Spread.LOOKS);
	}

	// ---- set up ------------------------------------------------------------------------------------------------------

	@Override
	protected void init() {
		super.init();
		SetupLayout l = layout = SetupLayout.of(parent.pageArea(width, height));
		if (previews == null) previews = new SetupPreviews(font);
		headings.clear();
		rows.clear();
		artH = 0;
		switch (spread) {
			case LOOKS -> {
				addAtlasPage(l);
				addPagePage(l);
			}
			case SHOWS -> {
				Page markers = markersPage(l);
				addMinimapPage(l, markers.share());
				addPicturePage(l, l.right(), markers);
			}
			case USE -> {
			}
		}
		addFooter(l);
		refresh();
	}

	/** Nothing is picked until a key picks it, so Enter turns the page. */
	@Override
	protected void setInitialFocus() {
	}

	/** Your Atlas: the paper and the map colors, each a pair of pictures to pick from, and Biome Blend. */
	private void addAtlasPage(SetupLayout l) {
		AtlasConfig c = AtlasConfig.get();
		SetupPreviews art = previews;
		SettingText theme = SettingText.of(Settings.DARK_MODE), colors = SettingText.of(Settings.BIOME_COLORS);
		int w = l.swatchWidth(), h = l.swatchHeight(14), x2 = l.left() + l.width() - w;
		int y = l.contentTop();
		headings.add(new Heading("paper", l.left(), y));
		y += SetupLayout.HEADING_H;
		addRenderableWidget(new Swatch(l.left(), y, w, h, theme, 0, "paper.day", () -> !c.darkMode, () -> Settings.DARK_MODE.set(c, 0),
			(g, x, top, border) -> art.drawCoast(g, x, top, w, h, false, c.biomeColors, border)));
		addRenderableWidget(new Swatch(x2, y, w, h, theme, 1, "paper.night", () -> c.darkMode, () -> Settings.DARK_MODE.set(c, 1),
			(g, x, top, border) -> art.drawCoast(g, x, top, w, h, true, c.biomeColors, border)));
		y += h + SetupLayout.NAME_H + SetupLayout.GAP / 2;
		headings.add(new Heading("colors", l.left(), y));
		y += SetupLayout.HEADING_H;
		addRenderableWidget(new Swatch(l.left(), y, w, h, colors, 0, "colors.ink", () -> !c.biomeColors, () -> Settings.BIOME_COLORS.set(c, 0),
			(g, x, top, border) -> art.drawCoast(g, x, top, w, h, c.darkMode, false, border)));
		addRenderableWidget(new Swatch(x2, y, w, h, colors, 1, "colors.biomes", () -> c.biomeColors, () -> Settings.BIOME_COLORS.set(c, 1),
			(g, x, top, border) -> art.drawCoast(g, x, top, w, h, c.darkMode, true, border)));
		y += h + SetupLayout.NAME_H + SetupLayout.GAP / 2;
		add(new SettingRow(l.left(), y, l.width(), 1, 12, SettingText.of(Settings.BIOME_BLEND), Wording.full(new Entry("blend", Settings.BIOME_BLEND))));
	}

	/** The Page: a picture with everything on it, and a row for each. */
	private void addPagePage(SetupLayout l) {
		addPicturePage(l, l.right(), picturePage(l, List.of(
			new Entry("lettering", Settings.MAP_LETTERING), new Entry("crease", Settings.BOOK_CREASE), new Entry("torn_edge", Settings.TORN_EDGE),
			new Entry("edge_coordinates", Settings.EDGE_COORDINATES), new Entry("scale_bar", Settings.SCALE_BAR), new Entry("arrow", Settings.SHOW_PLAYER))));
	}

	/**
	 * Minimap: off or one of its shapes, as pictures, and its rows, gray while it's off.
	 *
	 * @param beside how the page beside it shares its height
	 */
	private void addMinimapPage(SetupLayout l, SetupLayout.Share beside) {
		AtlasConfig c = AtlasConfig.get();
		SetupPreviews art = previews;
		List<Entry> entries = List.of(new Entry("border", Settings.MINIMAP_BORDER), new Entry("size", Settings.MINIMAP_SIZE), new Entry("zoom", Settings.MINIMAP_ZOOM),
			new Entry("corner", Settings.MINIMAP_CORNER), new Entry("rotation", Settings.MINIMAP_ROTATE), new Entry("coordinates", Settings.MINIMAP_COORDINATES));
		int w = l.shapeWidth();
		Page page = page(l, entries, lines -> l.minimapShare(lines, beside));
		int h = Math.max(24, page.share().art()), y = l.contentTop();
		SettingText on = SettingText.of(Settings.MINIMAP), shapes = SettingText.of(Settings.MINIMAP_SHAPE);
		addRenderableWidget(new Swatch(l.shapeX(0), y, w, h, on, 0, "minimap.off", () -> !c.minimap, () -> Settings.MINIMAP.set(c, 0),
			(g, x, top, border) -> art.drawMinimap(g, x, top, w, h, null, border)));
		AtlasConfig.MinimapShape[] all = AtlasConfig.MinimapShape.values();
		for (int i = 0; i < all.length; i++) {
			AtlasConfig.MinimapShape shape = all[i];
			addRenderableWidget(new Swatch(l.shapeX(i + 1), y, w, h, shapes, i,
				"minimap." + shape.name().toLowerCase(Locale.ROOT), () -> c.minimap && c.minimapShape == shape, () -> {
					Settings.MINIMAP.set(c, 1);
					Settings.MINIMAP_SHAPE.set(c, shape.ordinal());
				}, (g, x, top, border) -> art.drawMinimap(g, x, top, w, h, shape, border)));
		}
		minimapRowsEnd = addRows(page, l.left(), y + h + SetupLayout.NAME_H + page.share().gap(), l.width());
	}

	/** Markers, and the trails under them, with a picture of both. */
	private Page markersPage(SetupLayout l) {
		return picturePage(l, List.of(
			new Entry("marker_size", Settings.MARKER_SIZE), new Entry("marker_labels", Settings.MARKER_LABELS), new Entry("death_markers", Settings.DEATH_MARKERS),
			new Entry("trails", null),
			new Entry("show_trails", Settings.TRAILS), new Entry("trail_length", Settings.TRAIL_LENGTH), new Entry("trail_color", Settings.TRAIL_COLOR)));
	}

	/** A line of a page: a setting and its name's key, or a heading without a setting. */
	private record Entry(String key, Settings.@Nullable Setting setting) {
	}

	/**
	 * How a row reads: its name, its values and the least room between the two. Only what's written on the page: the
	 * narrator always reads the setting's own label.
	 */
	private record Wording(Component name, IntFunction<Component> values, int between) {
		static Wording full(Entry e) {
			return new Wording(SetupGuide.name(e.key()), e.setting() == null ? v -> Component.empty() : SettingText.of(e.setting()).valueText(), 12);
		}

		/** Closer together, and in fewer letters where the lang file has a {@code .short} name or value. */
		static Wording brief(Entry e) {
			Wording full = full(e);
			String key = K + e.key() + ".short";
			return new Wording(shorter(key, full.name()), v -> shorter(key + "." + v, full.values().apply(v)), 6);
		}

		private static Component shorter(String key, Component full) {
			return Component.translatableWithFallback(key, full.getString());
		}
	}

	/** A page's lines in the wording that fits it, and how they share its height with the picture. */
	private record Page(List<Entry> entries, Function<Entry, Wording> wording, SetupLayout.Share share) {
	}

	/** Words a page's lines: briefly where the page is narrow, or where the full words would leave no room for the picture. */
	private Page page(SetupLayout l, List<Entry> entries, IntFunction<SetupLayout.Share> share) {
		Page full = page(l, entries, share, Wording::full);
		return l.narrow() || full.share().art() == 0 ? page(l, entries, share, Wording::brief) : full;
	}

	/** @param share how a number of lines shares the page's height with the picture */
	private Page page(SetupLayout l, List<Entry> entries, IntFunction<SetupLayout.Share> share, Function<Entry, Wording> wording) {
		int lines = 0;
		for (Entry e : entries) lines += lines(e, wording.apply(e), l.width());
		return new Page(entries, wording, share.apply(lines));
	}

	/** A page with a picture at its top and rows under it. */
	private Page picturePage(SetupLayout l, List<Entry> entries) {
		return page(l, entries, lines -> l.share(l.room(), lines, l.width() / 2));
	}

	private void addPicturePage(SetupLayout l, int x, Page page) {
		artY = l.contentTop();
		artH = page.share().art();
		addRows(page, x, artY + page.share().rowsTop(), l.width());
	}

	private int lines(Entry e, Wording words, int w) {
		return e.setting() == null || SettingRow.fits(font, words, SettingText.of(e.setting()), w) ? 1 : 2;
	}

	/** Lays out rows from {@code y} down, and says where they end. */
	private int addRows(Page page, int x, int y, int w) {
		int pitch = page.share().pitch();
		for (Entry e : page.entries()) {
			if (e.setting() == null) {
				headings.add(new Heading(e.key(), x, y + 1));
				y += pitch;
				continue;
			}
			Wording words = page.wording().apply(e);
			int lines = lines(e, words, w);
			add(new SettingRow(x, y, w, lines, pitch, SettingText.of(e.setting()), words));
			y += lines * pitch;
		}
		return y;
	}

	private void add(SettingRow row) {
		rows.add(row);
		addRenderableWidget(row);
	}

	private static Component name(String key) {
		return Component.translatable(K + key);
	}

	/** Back at the left; Skip, which spread this is and Next at the right. */
	private void addFooter(SetupLayout l) {
		int y = l.footerTop();
		if (spread != Spread.LOOKS) addRenderableWidget(new Word(l.left(), y, name("back"), this::back));
		Component next = name(spread == Spread.USE ? "done" : "next");
		int nextW = BoxButton.width(font, next);
		addRenderableWidget(new BoxButton(l.right() + l.width() - nextW, y, nextW, next, Theme::ink, b -> next()));
		if (spread == Spread.USE) return;
		int room = l.width() - nextW - 2 * 10 - Ink.width(font, count());
		Component skip = name("skip");
		addRenderableWidget(new Word(l.right(), y, Ink.width(font, Ink.word(skip)) <= room ? skip : name("skip.short"), this::onClose));
	}

	/** "1 of 3". */
	private String count() {
		return Ink.word(Component.translatable(K + "count", spread.ordinal() + 1, Spread.values().length));
	}

	// ---- turning the pages -------------------------------------------------------------------------------------------

	private void next() {
		if (spread == Spread.USE) {
			onClose();
			return;
		}
		AtlasSounds.turnPage();
		minecraft.gui.setScreen(new SetupGuide(parent, Spread.values()[spread.ordinal() + 1]));
	}

	private void back() {
		if (spread == Spread.LOOKS) return;
		AtlasSounds.turnBack();
		minecraft.gui.setScreen(new SetupGuide(parent, Spread.values()[spread.ordinal() - 1]));
	}

	/** Done or skipped: it isn't shown again unless you ask for it in the settings. */
	@Override
	public void onClose() {
		AtlasConfig.get().seenGuide = true;
		AtlasConfig.save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		if (previews != null) previews.close();
		previews = null;
		super.removed();
	}

	/** After a change: saves it and grays out the rows that don't apply now. */
	private void changed(Settings.Setting setting) {
		AtlasConfig.save();
		if (setting != Settings.MAP_LETTERING) {
			refresh();
			return;
		}
		// The guide is written in the map's lettering, so its rows may take more or less room now.
		boolean focused = getFocused() instanceof SettingRow;
		rebuildWidgets();
		if (focused) for (SettingRow row : rows) if (row.text.value() == setting) setFocused(row);
	}

	private void refresh() {
		for (SettingRow row : rows) row.active = row.text.applicable();
	}

	// ---- widgets -----------------------------------------------------------------------------------------------------

	/** Draws a swatch's picture with its frame in the color {@code border}. */
	@FunctionalInterface
	private interface Picture {
		void draw(GuiGraphicsExtractor g, int x, int y, int border);
	}

	/** One of a few pictures to pick from, with its name under it; the one in use is framed in ink and underlined. */
	private final class Swatch extends PageButton {
		private final int artHeight;
		private final Component narration;
		private final BooleanSupplier chosen;
		private final Picture picture;

		Swatch(int x, int y, int w, int artHeight, SettingText text, int value, String key, BooleanSupplier chosen, Runnable pick, Picture picture) {
			super(x, y, w, artHeight + SetupLayout.NAME_H, name(key), b -> {
				pick.run();
				changed(text.value());
			});
			this.artHeight = artHeight;
			this.narration = Component.translatable(text.labelKey(), text.valueText().apply(value));
			this.chosen = chosen;
			this.picture = picture;
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
			boolean on = chosen.getAsBoolean(), lit = isHovered() || isFocused();
			int x = getX(), y = getY(), w = getWidth(), nameY = y + artHeight + 1;
			picture.draw(g, x, y, on || lit ? Theme.ink() : Theme.panelBorder());
			String name = Ink.fit(font, getMessage().getString(), SetupLayout.nameRoom(w));
			int nameW = font.width(name), nameX = x + Math.floorDiv(w - nameW + 1, 2);
			int x0 = Math.min(x, nameX), x1 = Math.max(x + w, nameX + nameW - 1);
			if (on || lit) g.fill(x0, nameY, x1, nameY + 10, on ? Theme.selected() : Theme.hover());
			if (on) g.fill(x0, nameY + 10, x1, nameY + 11, Theme.ink());
			g.text(font, name, nameX, nameY + 1, on || lit ? Theme.ink() : Theme.inkSoft(), false);
		}

		@Override
		protected MutableComponent createNarrationMessage() {
			return wrapDefaultNarrationMessage(chosen.getAsBoolean() ? Component.translatable(K + "chosen", narration) : narration);
		}
	}

	/** Words that act as a button, lettered on the page and underlined while hovered or focused. */
	private final class Word extends PageButton {
		Word(int x, int y, Component word, Runnable action) {
			super(x, y, Ink.width(font, Ink.word(word)), BoxButton.HEIGHT, word, b -> action.run());
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
			boolean lit = isHovered() || isFocused();
			int w = Ink.write(g, font, Ink.word(getMessage()), getX(), getY() + 3, lit ? Theme.ink() : Theme.inkSoft());
			if (lit) g.fill(getX(), getY() + 12, getX() + w, getY() + 13, Theme.ink());
		}
	}

	/**
	 * A setting on its own row: its name, a dotted line, then a box with an X for a switch, or its value between
	 * arrows. Where there isn't room for both, the value goes on a second line. Settings with values in steps show
	 * them all when they fit.
	 */
	private final class SettingRow extends PageButton {
		/** An arrow beside a value, and the room between Biome Blend's steps. */
		private static final int ARROW = 8, STEP_GAP = 11;

		private final SettingText text;
		private final Wording words;
		private final int lines, pitch;

		SettingRow(int x, int y, int w, int lines, int pitch, SettingText text, Wording words) {
			super(x, y, w, lines * pitch, words.name(), b -> ((SettingRow) b).step(1));
			this.text = text;
			this.words = words;
			this.lines = lines;
			this.pitch = pitch;
		}

		static boolean fits(Font font, Wording words, SettingText text, int w) {
			int value = 9;
			if (!isTick(text)) {
				value = 0;
				for (int v : text.value().values()) value = Math.max(value, Ink.width(font, Ink.word(words.values().apply(v))));
				value += 2 * ARROW;
			}
			// A box may stand close to a long name; without the dots it's still clear whose it is.
			return font.width(words.name()) + (isTick(text) ? 2 : words.between()) + value <= w;
		}

		/** On or off, so a box to tick. Lettering and rotation are switches too, but with two names. */
		private static boolean isTick(SettingText text) {
			Settings.Setting s = text.value();
			return s == Settings.BOOK_CREASE || s == Settings.TORN_EDGE || s == Settings.EDGE_COORDINATES || s == Settings.SCALE_BAR
				|| s == Settings.SHOW_PLAYER || s == Settings.MINIMAP_COORDINATES;
		}

		void step(int direction) {
			text.value().step(AtlasConfig.get(), direction);
			changed(text.value());
		}

		private void set(int value) {
			text.value().set(AtlasConfig.get(), value);
			changed(text.value());
		}

		/** Where each step's word starts when Biome Blend shows them all, or null when they don't fit. */
		private int @Nullable [] stepsX() {
			if (text.value() != Settings.BIOME_BLEND) return null;
			int[] values = text.value().values(), at = new int[values.length];
			int x = getX() + Ink.width(font, Ink.word(getMessage())) + 10;
			for (int i = 0; i < values.length; i++) {
				at[i] = x;
				x += word(values[i]) + STEP_GAP;
			}
			return x - STEP_GAP <= getX() + getWidth() ? at : null;
		}

		private int word(int value) {
			return Ink.width(font, Ink.word(words.values().apply(value)));
		}

		/** A click on the row: on one of the steps picks it, on the left arrow steps back, anywhere else steps on. */
		void click(double mouseX) {
			int[] steps = stepsX();
			if (steps != null) {
				int[] values = text.value().values();
				for (int i = 0; i < steps.length; i++) {
					if (mouseX >= steps[i] - STEP_GAP / 2.0 && mouseX < steps[i] + word(values[i]) + STEP_GAP / 2.0) set(values[i]);
				}
				return;
			}
			double fromValue = mouseX - (getX() + getWidth() - 2 * ARROW - word(text.value().get(AtlasConfig.get())));
			step(!isTick(text) && fromValue >= -3 && fromValue < ARROW ? -1 : 1);
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
			boolean lit = active && (isHovered() || isFocused());
			int ink = active ? Theme.ink() : Ink.faint(0x99), soft = active ? Theme.inkSoft() : ink;
			int x = getX(), y = getY() + 1, right = x + getWidth(), valueY = y + (lines - 1) * pitch;
			int[] steps = stepsX();
			if (steps != null) {
				drawSteps(g, steps, y, lit, ink, soft);
				return;
			}
			int nameW = font.width(getMessage()), valueX;
			g.text(font, getMessage().getString(), x, y, ink, false); // without the gray the game styles an inactive button's message with
			if (lit) g.fill(x, y + 9, x + nameW, y + 10, ink);
			if (isTick(text)) {
				valueX = right - 9;
				Ink.box(g, valueX, valueY, lit || text.value().on(AtlasConfig.get()) ? ink : soft);
				if (text.value().on(AtlasConfig.get())) Ink.cross(g, valueX, valueY, ink);
			} else {
				String value = Ink.word(words.values().apply(text.value().get(AtlasConfig.get())));
				int w = Ink.width(font, value);
				valueX = right - 2 * ARROW - w;
				g.text(font, "<", valueX, valueY, soft, false);
				Ink.write(g, font, value, valueX + ARROW, valueY, ink);
				g.text(font, ">", right - 5, valueY, soft, false);
			}
			for (int dx = lines == 1 ? x + nameW + 4 : x; dx < valueX - 4; dx += 3) g.fill(dx, valueY + 6, dx + 1, valueY + 7, Ink.faint(0x60));
		}

		private void drawSteps(GuiGraphicsExtractor g, int[] at, int y, boolean lit, int ink, int soft) {
			int nameW = Ink.write(g, font, Ink.word(getMessage()), getX(), y, soft);
			if (lit) g.fill(getX(), y + 9, getX() + nameW, y + 10, ink);
			int[] values = text.value().values();
			int now = text.value().get(AtlasConfig.get());
			for (int i = 0; i < at.length; i++) {
				boolean chosen = active && values[i] == now;
				int w = Ink.write(g, font, Ink.word(words.values().apply(values[i])), at[i], y, chosen ? ink : Ink.faint(active ? 0xC0 : 0x99));
				if (chosen) g.fill(at[i], y + 9, at[i] + w, y + 10, ink);
				if (i > 0) {
					int dx = at[i] - STEP_GAP / 2 - 1;
					g.fill(dx, y + 2, dx + 1, y + 5, soft);
					g.fill(dx - 1, y + 3, dx + 2, y + 4, soft);
				}
			}
		}

		@Override
		protected MutableComponent createNarrationMessage() {
			return wrapDefaultNarrationMessage(text.label());
		}
	}

	// ---- input -------------------------------------------------------------------------------------------------------

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		openingKey.pressed(key);
		if (openingKey.repeats()) return true;
		boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
		return OpeningKey.handle(key, () -> {
			if (enter && getFocused() == null) {
				next();
				return true;
			}
			if (key == InputConstants.KEY_BACKSPACE) {
				back();
				return true;
			}
			if ((key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) && getFocused() instanceof SettingRow row && row.active) {
				row.step(key == InputConstants.KEY_LEFT ? -1 : 1);
				return true;
			}
			return super.keyPressed(event);
		});
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		openingKey.released(event.key());
		return super.keyReleased(event);
	}

	/** Right-click, or Shift-click, on a row steps it back, as on the settings screen. */
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT, left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
		if (left || right) {
			for (SettingRow row : rows) {
				if (!row.active || !row.isMouseOver(event.x(), event.y())) continue;
				setFocused(null);
				if (right || event.hasShiftDown()) row.step(-1);
				else row.click(event.x());
				row.playDownSound(minecraft.getSoundManager());
				return true;
			}
		}
		boolean used = super.mouseClicked(event, doubleClick);
		if (minecraft.gui.screen() == this) setFocused(null); // so Enter turns the page after picking with the mouse
		return used;
	}

	/** The wheel steps the row under the mouse: up for the next value, down for the one before. */
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		wheel += scrollY;
		int notches = (int) wheel;
		wheel -= notches;
		for (SettingRow row : rows) {
			if (notches == 0 || !row.active || !row.isMouseOver(mouseX, mouseY)) continue;
			row.step(notches > 0 ? 1 : -1);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	// ---- drawing -----------------------------------------------------------------------------------------------------

	@Override
	protected void drawBackdrop(GuiGraphicsExtractor g) {
		parent.extractBlankPages(g, width, height);
	}

	@Override
	protected void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		SetupLayout l = layout;
		SetupPreviews art = previews;
		if (l == null || art == null) return;
		switch (spread) {
			case LOOKS -> {
				drawTitle(g, "atlas", l.leftMid(), l);
				drawTitle(g, "page", l.rightMid(), l);
				if (artH > 0) art.drawPage(g, l.right(), artY, l.width(), artH);
			}
			case SHOWS -> {
				drawTitle(g, "minimap", l.leftMid(), l);
				drawTitle(g, "markers", l.rightMid(), l);
				if (!AtlasConfig.get().minimap && minimapRowsEnd + 14 <= l.footerTop()) {
					Ink.write(g, font, Ink.fit(font, name("minimap.hint").getString(), l.width()), l.left(), minimapRowsEnd + 5, Theme.inkSoft());
				}
				if (artH > 0) art.drawMarkers(g, l.right(), artY, l.width(), artH);
			}
			case USE -> SetupUse.draw(g, font, parent, l, parent.pageArea(width, height));
		}
		for (Heading h : headings) drawHeading(g, font, name(h.key()), h.x(), h.y(), l.width());
		if (spread != Spread.USE) {
			String count = count();
			int x = l.right() + l.width() - BoxButton.width(font, name("next")) - 10 - Ink.width(font, count);
			Ink.write(g, font, count, x, l.footerTop() + 3, Theme.inkSoft());
		}
		drawWidgets(g);
		for (SettingRow row : rows) {
			String why = row.text.notApplicableKey();
			boolean over = mouseX >= row.getX() && mouseX < row.getX() + row.getWidth() && mouseY >= row.getY() && mouseY < row.getY() + row.getHeight();
			if (over && !row.active && why != null) ParchmentTooltip.draw(g, font, font.split(Component.translatable(why), 170), mouseX, mouseY, width, height);
		}
	}

	/** A page's title over a rule with a diamond in it. */
	private void drawTitle(GuiGraphicsExtractor g, String key, int mid, SetupLayout l) {
		Ink.title(g, font, name(key + ".title").getString(), mid, l.top());
		int y = l.top() + 20;
		g.fill(mid - 55, y, mid - 9, y + 1, Theme.ink());
		g.fill(mid + 10, y, mid + 56, y + 1, Theme.ink());
		Ink.diamond(g, mid, y, Theme.ink());
	}

	/** A lettered heading, with a rule after it to the column's edge. */
	static void drawHeading(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int w) {
		int end = x + Ink.write(g, font, text.getString(), x, y, Theme.inkSoft()) + 4;
		g.fill(end, y + 3, x + w, y + 4, Ink.faint(0x60));
	}
}
