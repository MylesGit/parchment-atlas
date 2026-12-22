package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The marker editor's list of icons to pick from: which rows it has, how far it's scrolled and which icon is before or
 * after the chosen one. What's picked goes into the marker's {@link MarkerDraft}. {@link LegendPanel} draws it.
 */
final class Legend {
	/** The height of a row, in pixels: a heading, or one icon and its name on each side. */
	static final int ROW = 13;
	/** How far, in pixels, the rows fade out where the list goes on below and, once scrolled, above. */
	static final int FADE = 20, FADE_TOP = 10;

	/** One row: a section's heading, or up to two icons. */
	record Row(@Nullable Component heading, List<Pick> picks) {
	}

	/** An icon in the list, in the style it's shown in (recent picks keep the style they were used in). */
	record Pick(MarkerTexture texture, boolean colored, boolean recent) {
	}

	private final MarkerDraft draft;
	private final Supplier<List<MarkerTexture>> icons;
	private final List<RecentMarkers.Entry> recent;
	/** What's typed in the search line. */
	private String search = "";
	/** How far the list is scrolled, in pixels. */
	private int scroll;

	/**
	 * @param icons  every icon there is; asked each time, as a resource pack can change them
	 * @param recent the icons used most recently, newest first, as the first section
	 */
	Legend(MarkerDraft draft, Supplier<List<MarkerTexture>> icons, List<RecentMarkers.Entry> recent) {
		this.draft = draft;
		this.icons = icons;
		this.recent = List.copyOf(recent);
	}

	String search() {
		return search;
	}

	/** Shows only the icons with this in their name; blank shows them all. */
	void search(String text) {
		search = text;
		scroll = 0;
	}

	/** Recent (without the icon in use), Symbols, then Structures, filtered by the search. */
	List<Row> rows() {
		List<MarkerTexture> all = icons.get();
		String query = search.strip().toLowerCase(Locale.ROOT);
		List<Row> rows = new ArrayList<>();
		if (query.isEmpty()) {
			List<Pick> picks = new ArrayList<>();
			for (RecentMarkers.Entry e : recent) {
				if (e.icon().equals(draft.icon())) continue;
				for (MarkerTexture t : all) if (t.id().equals(e.icon())) picks.add(new Pick(t, e.colored(), true));
			}
			section(rows, "gui.parchment_atlas.marker.recent", picks);
		}
		section(rows, "gui.parchment_atlas.marker.symbols", found(all, false, query));
		section(rows, "gui.parchment_atlas.marker.structures", found(all, true, query));
		return rows;
	}

	private List<Pick> found(List<MarkerTexture> all, boolean structures, String query) {
		List<Pick> picks = new ArrayList<>();
		for (MarkerTexture t : all) {
			if (t.isStructure() != structures) continue;
			if (!query.isEmpty() && !t.displayName().getString().toLowerCase(Locale.ROOT).contains(query)) continue;
			picks.add(new Pick(t, draft.colored(), false));
		}
		return picks;
	}

	private static void section(List<Row> rows, String heading, List<Pick> picks) {
		if (picks.isEmpty()) return;
		rows.add(new Row(Component.translatable(heading), List.of()));
		for (int i = 0; i < picks.size(); i += 2) rows.add(new Row(null, List.copyOf(picks.subList(i, Math.min(i + 2, picks.size())))));
	}

	/** Whether this is the chosen icon, where the list marks it: in its own section, not among the recent ones. */
	boolean isChosen(Pick pick) {
		return !pick.recent() && pick.texture().id().equals(draft.icon());
	}

	/** Chooses an icon; a recent one comes with the style it was used in. */
	void choose(Pick pick) {
		draft.icon(pick.texture().id());
		if (pick.recent()) draft.colored(pick.colored());
	}

	/**
	 * Chooses the icon before (-1) or after (1) the chosen one, going around at the ends, and returns it. From an icon
	 * the search leaves out it starts at that end of the list. Null, and nothing changes, when no icon was found.
	 */
	@Nullable MarkerTexture step(int by) {
		List<Pick> order = new ArrayList<>();
		int at = -1;
		for (Row row : rows()) {
			for (Pick pick : row.picks()) {
				if (pick.recent()) continue;
				if (isChosen(pick)) at = order.size();
				order.add(pick);
			}
		}
		if (order.isEmpty()) return null;
		Pick next = order.get(at < 0 ? (by < 0 ? order.size() - 1 : 0) : Math.floorMod(at + by, order.size()));
		choose(next);
		return next.texture();
	}

	/** How far the list is scrolled, in pixels, never past its end when {@code view} pixels of it show. */
	int scroll(int view) {
		scroll = Math.max(0, Math.min(scroll, maxScroll(view)));
		return scroll;
	}

	int maxScroll(int view) {
		return Math.max(0, rows().size() * ROW - view);
	}

	void scrollBy(int pixels, int view) {
		scroll = scroll(view) + pixels;
		scroll(view);
	}

	/** Scrolls so the chosen icon's row is in view, clear of the faded rows at either end. */
	void scrollToChosen(int view) {
		List<Row> rows = rows();
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).picks().stream().noneMatch(this::isChosen)) continue;
			int y = i * ROW;
			if (y - FADE_TOP < scroll) scroll = y - FADE_TOP;
			else if (y + ROW + FADE > scroll + view) scroll = y + ROW + FADE - view;
			break;
		}
		scroll(view);
	}

	/** The icon at a spot of the list, or null: {@code y} pixels down from the top of what shows, on the left or right side. */
	@Nullable Pick at(double y, boolean rightSide, int view) {
		if (y < 0 || y >= view) return null;
		int i = (int) ((y + scroll(view)) / ROW), side = rightSide ? 1 : 0;
		List<Row> rows = rows();
		return i < rows.size() && side < rows.get(i).picks().size() ? rows.get(i).picks().get(side) : null;
	}
}
