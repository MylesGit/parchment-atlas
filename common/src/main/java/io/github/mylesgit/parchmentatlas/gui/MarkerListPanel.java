package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.BiomeFinder;
import io.github.mylesgit.parchmentatlas.data.ChunkScanner;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The marker list over the left side of the map: the Markers, To-do and Biomes tabs, the rows that match the search,
 * the row picked with the keyboard, and the scrollbar. It draws itself and says what is under a point;
 * {@link AtlasScreen} owns the search box and decides what a click does. Positions are in book pixels.
 */
final class MarkerListPanel {
	enum Tab { MARKERS, TODO, BIOMES }

	static final int ROW_H = 20, TABS_H = 13, HEADER_H = TABS_H + 24;
	/** Notes in the list are drawn at three quarters of the font's size. */
	private static final float NOTE_SCALE = 0.75F;
	private static final int NOTE_MARK_W = 5;
	/** A tiny page with a folded corner, 5x6: marks a list row's second line as the marker's note. */
	private static final String[] NOTE_MARK = {"###. ", "#.##.", "#..##", "#.#.#", "#...#", "#####"};
	private static final int ARROW = 7;

	/** Whether the list is open, and its tab: both kept from one opening of the atlas to the next. */
	private static boolean open = false;
	private static Tab shown = Tab.MARKERS;

	private final AtlasScreen screen;
	private final Font font = Minecraft.getInstance().font;
	private int scroll;
	/** The scrollbar thumb is being dragged. */
	private boolean scrollDragging;
	private List<Row> markerRows = List.of();
	/** The row picked with Up/Down while searching (-1: none), and the search text it was picked under. */
	private int selected = -1;
	private String selectedQuery = "";

	// Biome finder: built in the background from the shown map, rebuilt as you explore (at most every few seconds).
	private static final Set<Identifier> NOT_BIOMES = Set.of(ChunkScanner.END_VOID, ChunkScanner.EMPTY);
	private static final long BIOME_FINDER_REFRESH_MILLIS = 3000;
	private @Nullable BiomeFinder biomeFinder;
	private @Nullable DimensionAtlas biomeFinderAtlas;
	private @Nullable CompletableFuture<BiomeFinder> biomeFinderBuild;
	private long biomeFinderStarted;
	private List<BiomeFinder.Result> biomeEntries = List.of();
	private @Nullable BiomeFinder biomeEntriesFinder;
	private String biomeEntriesQuery = "";
	private double biomeEntriesX = Double.NaN, biomeEntriesZ = Double.NaN;
	/** The biome row last clicked, and which of its areas (nearest first, as of the first click) it jumped to. */
	private @Nullable Identifier biomeCycle;
	private List<int[]> biomeCycleTargets = List.of();
	private int biomeCycleIndex;

	MarkerListPanel(AtlasScreen screen) {
		this.screen = screen;
	}

	boolean isOpen() {
		return open;
	}

	void setOpen(boolean open) {
		MarkerListPanel.open = open;
	}

	/** The marker picked with the keyboard, if it's in {@code dimension}: the map rings it. */
	@Nullable Marker selectedIn(Identifier dimension) {
		if (!open || shown == Tab.BIOMES || selected < 0 || selected >= markerRows.size()) return null;
		Row row = markerRows.get(selected);
		return dimension.equals(row.dimension()) ? row.marker() : null;
	}

	/** The search box's placeholder for the open tab. */
	Component searchPlaceholder() {
		return Component.translatable(switch (shown) {
			case MARKERS -> "gui.parchment_atlas.list.search";
			case TODO -> "gui.parchment_atlas.list.search_todo";
			case BIOMES -> "gui.parchment_atlas.list.search_biomes";
		});
	}

	/** Whether a height is on the search field's strip, all of which focuses it. */
	boolean inSearchStrip(double by) {
		return by >= y() + TABS_H + 4 && by < y() + TABS_H + 18;
	}

	/** The biomes found on the shown map so far, or null while they're first being listed. */
	@Nullable BiomeFinder biomeFinder() {
		return biomeFinder;
	}

	void scrollToTop() {
		scroll = 0;
	}

	/** Scrolls by a number of rows (negative: up). */
	void scrollBy(int rows) {
		scroll = Mth.clamp(scroll + rows, 0, Math.max(0, size() - visibleRows()));
	}

	/** Another dimension is shown: back to the top, and the next biome click starts at its nearest area. */
	void dimensionChanged() {
		scroll = 0;
		biomeCycle = null;
	}

	/** Starts dragging the scrollbar's thumb, from a point on its track. */
	void startScrollDrag(double by) {
		scrollDragging = true;
		scrollTo(by);
	}

	/** Follows a drag of the scrollbar's thumb; false if it isn't being dragged. */
	boolean dragScroll(double by) {
		if (!scrollDragging) return false;
		scrollTo(by);
		return true;
	}

	void stopScrollDrag() {
		scrollDragging = false;
	}

	/** Enter in the search box: the picked row, or the first one. */
	void activateSelected(boolean shift) {
		activate(Math.max(0, selected), shift);
	}

	int x() {
		return AtlasScreen.MAP_X + 6;
	}

	int y() {
		return AtlasScreen.MAP_Y + 6;
	}

	int w() {
		// Two-fifths of the map, but on small windows no more than half, so the map stays usable.
		return Mth.clamp(screen.mapWidth() * 2 / 5, Math.min(140, screen.mapWidth() / 2), 210);
	}

	private int h() {
		return screen.mapHeight() - 12;
	}

	boolean contains(double bx, double by) {
		return open && bx >= x() && bx < x() + w() && by >= y() && by < y() + h();
	}

	private int visibleRows() {
		return Math.max(1, (h() - HEADER_H - 4) / ROW_H);
	}

	int size() {
		return shown == Tab.BIOMES ? biomeEntries.size() : markerRows.size();
	}

	/** Brings the rows up to date with the markers, the map and the search ({@code query}, lowercase). */
	void refresh(List<Marker> markers, DimensionAtlas atlas, String query) {
		double[] origin = screen.distanceOrigin();
		if (shown == Tab.BIOMES) {
			updateBiomeFinder(atlas);
			// Sorting walks every chunk of every biome, so only redo it when something it depends on changed.
			boolean moved = Double.isNaN(biomeEntriesX) || Math.hypot(origin[0] - biomeEntriesX, origin[1] - biomeEntriesZ) > 16;
			if (biomeFinder != biomeEntriesFinder || moved || !query.equals(biomeEntriesQuery)) {
				List<BiomeFinder.Result> entries = new ArrayList<>();
				if (biomeFinder != null) {
					for (BiomeFinder.Result r : biomeFinder.nearest(origin[0], origin[1])) {
						if (query.isEmpty() || AtlasScreen.biomeName(r.biome()).getString().toLowerCase(Locale.ROOT).contains(query)) entries.add(r);
					}
				}
				biomeEntries = entries;
				biomeEntriesFinder = biomeFinder;
				biomeEntriesQuery = query;
				biomeEntriesX = origin[0];
				biomeEntriesZ = origin[1];
			}
		} else {
			List<Marker> here = new ArrayList<>();
			for (Marker m : markers) {
				if (shown == Tab.TODO && !m.isTodo()) continue;
				if (matches(m, query)) here.add(m);
			}
			Comparator<Marker> byDistance = Comparator.comparingDouble(m -> Math.hypot(m.x() - origin[0], m.z() - origin[1]));
			Comparator<Marker> openFirst = Comparator.comparingInt(m -> m.task() == Marker.Task.DONE ? 1 : 0);
			// To-dos: open ones first, nearest first; done ones after.
			here.sort(shown == Tab.TODO ? openFirst.thenComparing(byDistance) : byDistance);
			List<Row> rows = new ArrayList<>();
			for (Marker m : here) rows.add(new Row(m, screen.viewedDimension()));
			// A search, and the To-do tab, also list other dimensions' markers, after this one's.
			AtlasStorage storage = ParchmentAtlas.storage();
			if (storage != null && (shown == Tab.TODO || !query.isEmpty())) {
				for (Identifier other : storage.mappedDimensions()) {
					if (other.equals(screen.viewedDimension())) continue;
					List<Marker> found = new ArrayList<>();
					for (Marker m : storage.getMarkers(other)) {
						if (shown == Tab.TODO && !m.isTodo()) continue;
						if (matches(m, query)) found.add(m);
					}
					found.sort(shown == Tab.TODO ? openFirst.thenComparing(MarkerSortName.INSTANCE) : MarkerSortName.INSTANCE);
					for (Marker m : found) rows.add(new Row(m, other));
				}
			}
			markerRows = rows;
		}
		scroll = Mth.clamp(scroll, 0, Math.max(0, size() - visibleRows()));
		if (!query.equals(selectedQuery)) {
			selected = -1;
			selectedQuery = query;
		}
		if (selected >= size()) selected = size() - 1;
	}

	private void updateBiomeFinder(DimensionAtlas atlas) {
		if (biomeFinderBuild != null) {
			if (!biomeFinderBuild.isDone()) return;
			try {
				BiomeFinder built = biomeFinderBuild.getNow(null);
				if (built != null && atlas == biomeFinderAtlas) biomeFinder = built;
			} catch (Exception e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't list the explored biomes", e);
			}
			biomeFinderBuild = null;
		}
		if (atlas != biomeFinderAtlas) biomeFinder = null;
		if (biomeFinder != null && biomeFinder.version() == atlas.version()) return;
		long now = System.currentTimeMillis();
		if (biomeFinder != null && now - biomeFinderStarted < BIOME_FINDER_REFRESH_MILLIS) return;
		biomeFinderAtlas = atlas;
		biomeFinderStarted = now;
		BiomeFinder.Collected chunks = BiomeFinder.collect(atlas, NOT_BIOMES);
		biomeFinderBuild = CompletableFuture.supplyAsync(chunks::split);
	}

	void setTab(Tab tab) {
		if (tab == shown) return;
		shown = tab;
		scroll = 0;
		selected = -1;
		biomeCycle = null;
	}

	/** Moves the keyboard-picked row, scrolling it into view. */
	void moveSelection(int delta) {
		if (size() == 0) return;
		selected = selected < 0 ? (delta > 0 ? 0 : size() - 1) : Mth.clamp(selected + delta, 0, size() - 1);
		int rows = visibleRows();
		if (selected < scroll) scroll = selected;
		else if (selected >= scroll + rows) scroll = selected - rows + 1;
	}

	/** Enter on a list row: go there; with Shift, open its actions menu (markers) next to the row. */
	void activate(int index, boolean shift) {
		if (index < 0 || index >= size()) return;
		if (shown == Tab.BIOMES) {
			jumpTo(biomeEntries.get(index));
			return;
		}
		Marker m = markerRows.get(index).marker();
		Identifier dim = markerRows.get(index).dimension();
		if (dim == null) return;
		if (shift) {
			int rowY = y() + HEADER_H + (index - scroll) * ROW_H + ROW_H / 2;
			screen.openRowMenu(m, dim, x() + w() - 24, rowY).selectFirst();
		} else {
			screen.goToMarker(m, dim);
		}
	}

	void cycleTab(int direction) {
		Tab[] tabs = Tab.values();
		setTab(tabs[Math.floorMod(shown.ordinal() + direction, tabs.length)]);
	}

	/** Index of the list row under a point, or -1. */
	private int rowIndex(double bx, double by) {
		if (!contains(bx, by) || by < y() + HEADER_H) return -1;
		int row = (int) Math.floor((by - y() - HEADER_H) / ROW_H);
		if (row < 0 || row >= visibleRows()) return -1;
		int index = scroll + row;
		return index < size() ? index : -1;
	}

	/**
	 * A row of the marker list and the dimension its marker is in: searches and the To-do tab also show other
	 * dimensions' markers, after the shown one's. Null only while no dimension is shown.
	 */
	record Row(Marker marker, @Nullable Identifier dimension) {
	}

	/** Markers from other dimensions sort by name (distance means nothing across dimensions). */
	private enum MarkerSortName implements Comparator<Marker> {
		INSTANCE;

		@Override
		public int compare(Marker a, Marker b) {
			return AtlasScreen.displayName(a).compareToIgnoreCase(AtlasScreen.displayName(b));
		}
	}

	/** The dimension of the list row under a point (the shown one if none). */
	@Nullable Identifier rowDimension(double bx, double by) {
		int index = shown == Tab.BIOMES ? -1 : rowIndex(bx, by);
		return index < 0 ? screen.viewedDimension() : markerRows.get(index).dimension();
	}

	@Nullable Marker rowAt(double bx, double by) {
		if (shown == Tab.BIOMES) return null;
		int index = rowIndex(bx, by);
		return index < 0 ? null : markerRows.get(index).marker();
	}

	BiomeFinder.@Nullable Result biomeAt(double bx, double by) {
		if (shown != Tab.BIOMES) return null;
		int index = rowIndex(bx, by);
		return index < 0 ? null : biomeEntries.get(index);
	}

	@Nullable Tab tabAt(double bx, double by) {
		if (!contains(bx, by) || by >= y() + TABS_H) return null;
		int i = Mth.clamp((int) ((bx - x()) * 3 / w()), 0, 2);
		return Tab.values()[i];
	}

	/** Jumps to the nearest area of a biome; clicking the same biome again goes to the next nearest, and so on. */
	void jumpTo(BiomeFinder.Result result) {
		if (result.biome().equals(biomeCycle) && !biomeCycleTargets.isEmpty()) {
			biomeCycleIndex = (biomeCycleIndex + 1) % biomeCycleTargets.size();
		} else {
			biomeCycle = result.biome();
			biomeCycleTargets = result.targets();
			biomeCycleIndex = 0;
		}
		int[] target = biomeCycleTargets.get(biomeCycleIndex);
		screen.centerOn(target[0], target[1]);
	}

	List<FormattedCharSequence> biomeTooltip(BiomeFinder.Result r) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(AtlasScreen.biomeName(r.biome()).getVisualOrderText());
		lines.add(Component.translatable(r.areas().size() == 1 ? "gui.parchment_atlas.list.biome_chunks_one_area" : "gui.parchment_atlas.list.biome_chunks",
			AtlasScreen.formatBlocks(r.chunkCount()), r.areas().size()).withColor(Theme.tooltipSoft()).getVisualOrderText());
		if (r.biome().equals(biomeCycle) && biomeCycleTargets.size() > 1) {
			lines.add(Component.translatable("gui.parchment_atlas.list.biome_area", biomeCycleIndex + 1, biomeCycleTargets.size()).withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		lines.add(Component.translatable(r.areas().size() == 1 ? "gui.parchment_atlas.list.biome_click_one" : "gui.parchment_atlas.list.biome_click")
			.withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}

	/**
	 * Draws the list. {@code typing} and {@code searching}: the search box has the cursor, and holds text;
	 * {@code typedHint}: what Enter would do with typed coordinates, shown in place of an empty list's message.
	 */
	void draw(GuiGraphicsExtractor g, @Nullable Marker hoveredRow, BiomeFinder.@Nullable Result hoveredBiome, @Nullable Tab hoveredTab,
			List<Marker> allMarkers, boolean typing, boolean searching, @Nullable Component typedHint) {
		int x = x(), y = y(), w = w(), h = h();
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.panelBorder());
		g.fill(x, y, x + w, y + h, Theme.panel());

		// Tabs: Markers | To-do (open count) | Biomes
		int openTodos = 0;
		for (Marker m : allMarkers) if (m.task() == Marker.Task.OPEN) openTodos++;
		for (Tab tab : Tab.values()) {
			int x0 = x + w * tab.ordinal() / 3, x1 = x + w * (tab.ordinal() + 1) / 3;
			if (tab == shown || tab == hoveredTab) g.fill(x0, y, x1, y + TABS_H, Theme.hover());
			Component name = tab == Tab.TODO && openTodos > 0
				? Component.translatable("gui.parchment_atlas.list.tab.todo_count", openTodos)
				: Component.translatable("gui.parchment_atlas.list.tab." + tab.name().toLowerCase(Locale.ROOT));
			// Full ink on the open or hovered tab: the softer color is too faint on the hover tint.
			g.text(font, name, (x0 + x1 - font.width(name)) / 2, y + 3, tab == shown || tab == hoveredTab ? Theme.ink() : Theme.inkSoft(), false);
		}
		g.fill(x, y + TABS_H, x + w, y + TABS_H + 1, Theme.panelBorder());
		// The search field's strip; its underline darkens while you type.
		int fy = y + TABS_H + 4;
		g.fill(x + 4, fy, x + w - 4, fy + 14, Theme.hover());
		g.fill(x + 4, fy + 13, x + w - 4, fy + 14, typing ? Theme.ink() : Theme.panelBorder());

		int rows = visibleRows();
		if (size() == 0) {
			String key = searching ? switch (shown) {
				case MARKERS -> "gui.parchment_atlas.list.no_match";
				case TODO -> "gui.parchment_atlas.list.no_match_todo";
				case BIOMES -> "gui.parchment_atlas.list.no_match_biomes";
			} : switch (shown) {
				case MARKERS -> "gui.parchment_atlas.list.empty";
				case TODO -> "gui.parchment_atlas.list.todo_empty";
				case BIOMES -> biomeFinder == null ? "gui.parchment_atlas.list.biomes_loading" : "gui.parchment_atlas.list.biomes_empty";
			};
			int ty = y + HEADER_H + 4;
			Component emptyText = typedHint != null ? typedHint : Component.translatable(key);
			for (FormattedCharSequence line : font.split(emptyText, w - 12)) {
				g.text(font, line, x + 6, ty, Theme.inkSoft(), false);
				ty += 10;
			}
		}
		double[] origin = screen.distanceOrigin();
		for (int r = 0; r < rows && scroll + r < size(); r++) {
			int ry = y + HEADER_H + r * ROW_H;
			if (shown == Tab.BIOMES) {
				BiomeFinder.Result b = biomeEntries.get(scroll + r);
				boolean hovered = b == hoveredBiome;
				if (scroll + r == selected) drawRowSelection(g, x, ry, w);
				else if (hovered) g.fill(x + 1, ry, x + w - 1, ry + ROW_H, Theme.hover());
				int color = BiomeTileProviders.colorFor(b.biome());
				g.fill(x + 6, ry + 5, x + 18, ry + 15, Theme.inkSoft());
				g.fill(x + 7, ry + 6, x + 17, ry + 14, color == 0 ? BookRenderer.plainPaper() : ARGB.opaque(color));
				String distance = blocksText(Math.round(b.distance()));
				drawRowText(g, AtlasScreen.biomeName(b.biome()).getString(), distance, -1, x, ry, w, hovered || scroll + r == selected, false);
				continue;
			}
			Row row = markerRows.get(scroll + r);
			Marker m = row.marker();
			if (scroll + r == selected) drawRowSelection(g, x, ry, w);
			else if (m == hoveredRow) g.fill(x + 1, ry, x + w - 1, ry + ROW_H, Theme.hover());
			MarkerTexture t = MarkerTextures.get(m.icon());
			// Icons are drawn small within their 32px canvas, so show the canvas at 24px to keep the drawing legible.
			float s = 24.0F / Math.max(t.width(), t.height());
			t.draw(g, x + 12 - (t.offsetX() + t.width() / 2.0F) * s + 0.0F, ry + ROW_H / 2.0F - (t.offsetY() + t.height() / 2.0F) * s, s,
				m.colored(), m.task() == Marker.Task.DONE ? 0.55F : 1.0F);
			if (m.isTodo()) AtlasScreen.drawTaskBadge(g, x + 15, ry + 2, m.task());
			Identifier rowDim = row.dimension();
			boolean here = rowDim == null || rowDim.equals(screen.viewedDimension());
			// An arrow after the distance when the marker is well above or below you.
			String distance = here
				? blocksText(Math.round(Math.hypot(m.x() - origin[0], m.z() - origin[1]))) + MarkerHeight.arrow(m, screen.viewedDimension())
				: AtlasScreen.dimensionName(rowDim).getString();
			// An arrow shows which way it lies on the map (north is up), from you or from the map's middle.
			int direction = here ? MapText.direction(m.x() - origin[0], m.z() - origin[1]) : -1;
			drawRowText(g, AtlasScreen.displayName(m), m.note(), distance, direction, x, ry, w, m == hoveredRow || scroll + r == selected, m.task() == Marker.Task.DONE);
		}
		// Scrollbar: drag the thumb, or click the track to jump there.
		if (size() > rows) {
			int trackY = y + HEADER_H, trackH = rows * ROW_H;
			int thumbH = scrollThumbH();
			int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, size() - rows);
			g.fill(x + w - 4, thumbY, x + w - 1, thumbY + thumbH, scrollDragging ? Theme.ink() : Theme.panelBorder());
		}
	}

	private int scrollThumbH() {
		int trackH = visibleRows() * ROW_H;
		return Math.max(8, trackH * visibleRows() / Math.max(1, size()));
	}

	/** Whether a point is on the list's scrollbar (a few pixels wider than drawn, so it's easy to grab). */
	boolean onScrollbar(double bx, double by) {
		int trackY = y() + HEADER_H;
		return size() > visibleRows() && bx >= x() + w() - 7 && bx < x() + w()
			&& by >= trackY && by < trackY + visibleRows() * ROW_H;
	}

	/** Scrolls so the thumb's middle sits at a point of the track. */
	private void scrollTo(double by) {
		int rows = visibleRows(), trackY = y() + HEADER_H, trackH = rows * ROW_H, thumbH = scrollThumbH();
		double t = (by - trackY - thumbH / 2.0) / Math.max(1, trackH - thumbH);
		scroll = Mth.clamp((int) Math.round(t * (size() - rows)), 0, Math.max(0, size() - rows));
	}

	/** The keyboard-picked row: tinted and outlined in ink, like the selected icon in the marker editor. */
	private static void drawRowSelection(GuiGraphicsExtractor g, int x, int ry, int w) {
		g.fill(x + 1, ry, x + w - 1, ry + ROW_H, Theme.selected());
		g.fill(x + 1, ry, x + w - 1, ry + 1, Theme.ink());
		g.fill(x + 1, ry + ROW_H - 1, x + w - 1, ry + ROW_H, Theme.ink());
		g.fill(x + 1, ry, x + 2, ry + ROW_H, Theme.ink());
		g.fill(x + w - 2, ry, x + w - 1, ry + ROW_H, Theme.ink());
	}

	/** "1,234 blocks", as the list writes distances (the same unit as tooltips and the scale bar). */
	private static String blocksText(long blocks) {
		return Component.translatable("gui.parchment_atlas.blocks", AtlasScreen.formatBlocks(blocks)).getString();
	}

	/**
	 * A row's name (shortened with "…" to fit, struck through when done) and its distance on the right, followed by
	 * an arrow toward it when direction is one of {@link MapText#direction}'s eight (-1 for none).
	 */
	private void drawRowText(GuiGraphicsExtractor g, String name, String distance, int direction, int x, int ry, int w, boolean hovered, boolean done) {
		drawRowText(g, name, "", distance, direction, x, ry, w, hovered, done);
	}

	/**
	 * A list row's name, then distance and direction. A marker with a note gets it on a second, smaller line under the
	 * name, after a little page mark, so it reads as a note and not as part of the name.
	 */
	private void drawRowText(GuiGraphicsExtractor g, String name, String note, String distance, int direction, int x, int ry, int w,
			boolean hovered, boolean done) {
		int arrowW = direction >= 0 ? ARROW + 3 : 0;
		int distanceW = font.width(distance) + arrowW;
		int maxNameW = w - 26 - distanceW - 8;
		boolean withNote = !note.isBlank();
		int nameY = withNote ? ry + 2 : ry + 6;
		name = fitText(name, maxNameW);
		int nameColor = done && !hovered ? Theme.inkSoft() : Theme.ink();
		int nameW = font.width(Component.literal(name));
		g.text(font, Component.literal(name), x + 24, nameY, nameColor, false);
		if (done) g.fill(x + 24, nameY + 4, x + 24 + nameW, nameY + 5, nameColor);
		// Full-strength ink on the hovered row: the hover tint would make the softer color too faint.
		int soft = hovered ? Theme.ink() : Theme.inkSoft();
		if (withNote) {
			int noteX = x + 24 + NOTE_MARK_W + 2, noteY = ry + 12;
			drawNoteMark(g, x + 24, noteY, soft);
			int room = (int) ((maxNameW - NOTE_MARK_W - 2) / NOTE_SCALE);
			g.pose().pushMatrix();
			g.pose().translate(noteX, noteY);
			g.pose().scale(NOTE_SCALE, NOTE_SCALE);
			g.text(font, Component.literal(fitText(note, room)).withStyle(ChatFormatting.ITALIC), 0, 0, soft, false);
			g.pose().popMatrix();
		}
		g.text(font, Component.literal(distance), x + w - 6 - distanceW, ry + 6, soft, false);
		if (direction >= 0) drawArrow(g, x + w - 6 - ARROW, ry + 6, direction, soft);
	}

	private static void drawNoteMark(GuiGraphicsExtractor g, int x, int y, int color) {
		for (int r = 0; r < NOTE_MARK.length; r++) {
			for (int c = 0; c < NOTE_MARK[r].length(); c++) {
				if (NOTE_MARK[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
			}
		}
	}

	/** Text shortened with "…" to fit a width in the game's font. */
	private String fitText(String text, int maxW) {
		if (font.width(Component.literal(text)) <= maxW) return text;
		while (text.length() > 1 && font.width(Component.literal(text + "…")) > maxW) text = text.substring(0, text.length() - 1);
		return text + "…";
	}

	/** Whether a marker matches the list's search: its name or its note contains it. */
	private boolean matches(Marker m, String query) {
		return query.isEmpty() || AtlasScreen.displayName(m).toLowerCase(Locale.ROOT).contains(query) || m.note().toLowerCase(Locale.ROOT).contains(query);
	}

	/** A small ink arrow (see {@link MapText#arrow}) with its top-left at (x, y). */
	private static void drawArrow(GuiGraphicsExtractor g, int x, int y, int direction, int color) {
		boolean[][] arrow = MapText.arrow(direction);
		for (int r = 0; r < ARROW; r++) {
			for (int c = 0; c < ARROW; c++) if (arrow[r][c]) g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
		}
	}
}
