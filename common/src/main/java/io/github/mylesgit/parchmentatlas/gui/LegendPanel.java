package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * The marker editor's right page: "Legend" over a flourish that carries the Default / Colored switch, the search line,
 * and every icon with its name, two to a row, from a {@link Legend}.
 */
final class LegendPanel {
	private static final int ICON = 16;
	/** The square left of a name that an icon's drawing has to fit in, clear of the name and the row's edges. */
	private static final int ICON_ROOM = 11;

	/** The page's column for the Legend, in screen pixels. */
	record Area(int left, int right, int top, int bottom) {
		/** Where the switch's words stand, under the title. */
		int flourishY() {
			return top + 20;
		}

		int searchY() {
			return top + 28;
		}

		int listTop() {
			return top + 42;
		}

		int listHeight() {
			return bottom - listTop();
		}

		int mid() {
			return (left + right) / 2;
		}

		int columnW() {
			return (right - left) / 2;
		}

		boolean inList(double x, double y) {
			return x >= left - 2 && x < right && y >= listTop() && y < bottom;
		}

		boolean onScrollbar(double x, double y) {
			return x >= right && x < right + 6 && y >= listTop() && y < bottom;
		}
	}

	private final AtlasScreen atlas;
	private final MarkerDraft draft;
	private final Legend legend;
	private final Runnable save;
	private final Font font;
	private final Area area;
	private final EditBox searchBox;
	private final LookWord defaultWord, coloredWord;
	/** Where the last click picked an icon: picking can move the rows before a double-click's second click. */
	private double pickedX = -1, pickedY = -1;

	/** @param save what a double-click on an icon does after picking it */
	LegendPanel(AtlasScreen atlas, MarkerDraft draft, Legend legend, Font font, Area area, Runnable save) {
		this.atlas = atlas;
		this.draft = draft;
		this.legend = legend;
		this.save = save;
		this.font = font;
		this.area = area;
		searchBox = new EditBox(font, area.left() + 12, area.searchY() + 1, area.right() - area.left() - 12, 10, Component.translatable("gui.parchment_atlas.marker.search"));
		searchBox.setBordered(false);
		searchBox.setTextColor(Theme.ink());
		searchBox.setTextShadow(false);
		searchBox.setMaxLength(32);
		searchBox.setValue(legend.search());
		searchBox.setResponder(legend::search);
		Component plain = Component.translatable("gui.parchment_atlas.marker.style.default"), colored = Component.translatable("gui.parchment_atlas.marker.style.colored");
		int plainW = Ink.width(font, Ink.word(plain)), coloredW = Ink.width(font, Ink.word(colored));
		defaultWord = new LookWord(area.mid() - 8 - plainW, plainW, plain, false);
		coloredWord = new LookWord(area.mid() + 8, coloredW, colored, true);
	}

	/** Gives the screen the search line and the switch, in the order Tab goes through them. */
	void addWidgets(Consumer<AbstractWidget> screen) {
		screen.accept(searchBox);
		screen.accept(defaultWord);
		screen.accept(coloredWord);
	}

	boolean isSearching() {
		return searchBox.isFocused();
	}

	/** One word of the Default / Colored switch on the flourish: in ink and underlined while in use. */
	private final class LookWord extends Button {
		private final boolean isColored;

		LookWord(int x, int w, Component word, boolean isColored) {
			super(x, area.flourishY() - 4, w, 11, word, b -> draft.colored(isColored), DEFAULT_NARRATION);
			this.isColored = isColored;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean inUse = draft.colored() == isColored;
			boolean lit = isHovered() || isFocused();
			int ink = inUse || lit ? Theme.ink() : Ink.faint(0x99);
			int w = Ink.write(g, font, Ink.word(getMessage()), getX(), getY() + 2, ink);
			if (inUse) g.fill(getX(), getY() + 10, getX() + w, getY() + 11, Theme.ink());
			else if (lit) g.fill(getX(), getY() + 10, getX() + w, getY() + 11, Theme.hover());
		}
	}

	// ---- drawing -----------------------------------------------------------------------------------------------

	/** Draws the page, apart from its widgets. Returns the tooltip for what the mouse is on, if it has one. */
	@Nullable Component draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		drawTitle(g);
		drawSearch(g);
		Component name = drawList(g, mouseX, mouseY);
		if (name != null) return name;
		boolean oneStyle = coloredWord.isMouseOver(mouseX, mouseY) && !MarkerTextures.get(draft.icon()).hasColored();
		return oneStyle ? Component.translatable("gui.parchment_atlas.marker.one_style") : null;
	}

	private void drawTitle(GuiGraphicsExtractor g) {
		String title = Component.translatable("gui.parchment_atlas.marker.legend").getString();
		int mid = area.mid();
		if (MapLabels.letters(title)) Ink.writeLarge(g, title, mid - MapLettering.width(title), area.top(), Theme.ink());
		else g.text(font, title, mid - font.width(title) / 2, area.top() + 4, Theme.ink(), false);
		// The flourish: a rule each side of the switch's words, with a diamond between them.
		int y = area.flourishY() + 2, reach = Math.min(66, (area.right() - area.left()) / 2 - 4);
		int inner = 8 + Math.max(defaultWord.getWidth(), coloredWord.getWidth()) + 5;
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
	private void drawSearch(GuiGraphicsExtractor g) {
		int x = area.left(), y = area.searchY();
		int ink = searchBox.isFocused() ? Theme.ink() : Theme.inkSoft();
		g.fill(x + 1, y + 1, x + 5, y + 2, ink);
		g.fill(x + 1, y + 5, x + 5, y + 6, ink);
		g.fill(x, y + 2, x + 1, y + 5, ink);
		g.fill(x + 5, y + 2, x + 6, y + 5, ink);
		g.fill(x + 5, y + 6, x + 6, y + 7, ink);
		g.fill(x + 6, y + 7, x + 8, y + 9, ink);
		g.fill(x, y + 11, area.right(), y + 12, ink);
		if (searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.search_hint"), searchBox.getX(), searchBox.getY(), Ink.faint(0x99), false);
		}
	}

	/** The rows, scrolled and clipped, with a thin ink scrollbar. Returns the full name of the icon under the mouse if it's cut short. */
	private @Nullable Component drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		List<Legend.Row> rows = legend.rows();
		int top = area.listTop(), bottom = area.bottom(), view = area.listHeight();
		if (rows.isEmpty()) {
			g.text(font, Component.translatable("gui.parchment_atlas.marker.no_icons"), area.left(), top + 2, Theme.inkSoft(), false);
			return null;
		}
		int scroll = legend.scroll(view), max = legend.maxScroll(view);
		Legend.Pick hovered = pickAt(mouseX, mouseY);
		Component cutShort = null;
		g.enableScissor(area.left() - 2, top, area.right() + 1, bottom);
		for (int i = 0; i < rows.size(); i++) {
			int y = top + i * Legend.ROW - scroll;
			if (y + Legend.ROW < top || y > bottom) continue;
			Legend.Row row = rows.get(i);
			if (row.heading() != null) {
				int w = Ink.write(g, font, row.heading().getString(), area.left(), y + 3, Theme.inkSoft());
				g.fill(area.left() + w + 4, y + 6, area.right(), y + 7, Ink.faint(0x40));
			}
			for (int c = 0; c < row.picks().size(); c++) {
				Legend.Pick pick = row.picks().get(c);
				boolean hover = pick.equals(hovered);
				if (drawPick(g, pick, area.left() + c * area.columnW(), y, hover) && hover) cutShort = pick.texture().displayName();
			}
		}
		// Rows ease into the paper where the list goes on past the page, instead of being cut off.
		if (scroll < max) atlas.fadeIntoPage(g, area.left() - 2, bottom - Legend.FADE, area.right() + 1, bottom, false);
		if (scroll > 0) atlas.fadeIntoPage(g, area.left() - 2, top, area.right() + 1, top + Legend.FADE_TOP, true);
		g.disableScissor();
		if (max > 0) {
			int knob = Math.max(12, view * view / (view + max));
			int y = top + (view - knob) * scroll / max, x = area.right() + 3;
			g.fill(x + 1, top, x + 2, bottom, Ink.faint(0x40));
			g.fill(x, y, x + 3, y + knob, Theme.ink());
		}
		return cutShort;
	}

	/** One icon and its name. Returns whether the name had to be cut short. */
	private boolean drawPick(GuiGraphicsExtractor g, Legend.Pick pick, int x, int y, boolean hover) {
		int w = area.columnW() - 2, left = x - 2;
		if (legend.isChosen(pick)) {
			g.fill(left, y, left + w, y + Legend.ROW - 1, Theme.selected());
			g.fill(left, y + Legend.ROW - 1, left + w, y + Legend.ROW, Theme.ink());
		} else if (hover) {
			g.fill(left, y, left + w, y + Legend.ROW, Theme.hover());
		}
		MarkerTexture t = pick.texture();
		// Icons share one scale, except art that fills its texture (the End City): that shrinks to fit the row.
		IconOutline.Bounds art = Theme.artBounds(t);
		float scale = Math.min(ICON / (float) Math.max(t.width(), t.height()), ICON_ROOM / (float) Math.max(art.width(), art.height()));
		float ox = x + 5 - (t.offsetX() + art.centerX()) * scale;
		float oy = y + Legend.ROW / 2.0F - (t.offsetY() + art.centerY()) * scale;
		t.draw(g, ox, oy, scale, pick.colored() && t.hasColored(), 1.0F);
		String name = t.displayName().getString();
		g.text(font, Ink.fit(font, name, w - 16), x + 14, y + 3, Theme.ink(), false);
		return font.width(name) > w - 16;
	}

	// ---- input -------------------------------------------------------------------------------------------------

	private Legend.@Nullable Pick pickAt(double x, double y) {
		return area.inList(x, y) ? legend.at(y - area.listTop(), x >= area.left() + area.columnW() - 2, area.listHeight()) : null;
	}

	/** Picks the icon under a click. The second click of a double-click saves, wherever the picked icon's row went since. */
	boolean mouseClicked(double x, double y, boolean doubleClick) {
		if (!area.inList(x, y)) return false;
		if (doubleClick && Math.abs(x - pickedX) < 3 && Math.abs(y - pickedY) < 3) {
			save.run();
			return true;
		}
		Legend.Pick pick = pickAt(x, y);
		if (pick == null) return false;
		legend.choose(pick);
		legend.scrollToChosen(area.listHeight());
		pickedX = x;
		pickedY = y;
		return true;
	}

	/** Scrolls the list, with the mouse on it or its scrollbar. */
	boolean mouseScrolled(double x, double y, double scrollY) {
		if (!area.inList(x, y) && !area.onScrollbar(x, y)) return false;
		legend.scrollBy(-(int) Math.round(scrollY * Legend.ROW * 2), area.listHeight());
		return true;
	}

	/** Picks the icon before (-1) or after (1) the chosen one. Returns it, or null when the search finds none. */
	@Nullable MarkerTexture step(int by) {
		MarkerTexture next = legend.step(by);
		legend.scrollToChosen(area.listHeight());
		return next;
	}
}
