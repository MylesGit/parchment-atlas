package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.gui.Legend.Pick;
import io.github.mylesgit.parchmentatlas.gui.Legend.Row;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The marker editor's icon list. Without the game's language files an icon's name is its key, which ends in its path. */
class LegendTest {
	private static final MarkerTexture CASTLE = icon("structure/castle"), VILLAGE = icon("structure/village"),
		ANCHOR = icon("custom/anchor"), BED = icon("custom/bed"), FLAG = icon("custom/flag");
	private static final List<MarkerTexture> ICONS = List.of(CASTLE, VILLAGE, ANCHOR, BED, FLAG);

	private final MarkerDraft draft = MarkerDraft.at(0, OptionalInt.empty(), 0, new RecentMarkers.Entry(BED.id(), false), (x, z) -> OptionalInt.empty(), id -> true);
	private final Legend legend = new Legend(draft, () -> ICONS, List.of(new RecentMarkers.Entry(BED.id(), false), new RecentMarkers.Entry(FLAG.id(), true)));

	private static MarkerTexture icon(String path) {
		Identifier id = Identifier.parse("parchment_atlas:" + path);
		return new MarkerTexture(id, id, null, 32, 32, 32, -16, -16);
	}

	/** The rows as text: a heading's last word, or the icons' paths. */
	private List<String> shown() {
		List<String> rows = new ArrayList<>();
		for (Row row : legend.rows()) {
			String heading = row.heading() == null ? "" : row.heading().getString();
			rows.add(heading.substring(heading.lastIndexOf('.') + 1)
				+ String.join(" ", row.picks().stream().map(p -> p.texture().id().getPath().replaceAll(".*/", "")).toList()));
		}
		return rows;
	}

	@Test
	void theIconInUseIsLeftOutOfTheRecentOnes() {
		assertEquals(List.of("recent", "flag", "symbols", "anchor bed", "flag", "structures", "castle village"), shown());
	}

	@Test
	void searchingLeavesOutTheRecentOnesAndEmptySections() {
		legend.search(" ANCH ");
		assertEquals(List.of("symbols", "anchor"), shown());
		legend.search("nothing like it");
		assertEquals(List.of(), shown());
	}

	@Test
	void aRecentIconBringsItsStyleAndAnotherKeepsTheOneInUse() {
		legend.choose(legend.rows().get(1).picks().getFirst());
		assertEquals(FLAG.id(), draft.icon());
		assertTrue(draft.colored());
		legend.choose(new Pick(CASTLE, false, false));
		assertTrue(draft.colored());
	}

	@Test
	void onlyTheIconsOwnPlaceIsMarkedAsChosen() {
		assertTrue(legend.isChosen(new Pick(BED, false, false)));
		assertFalse(legend.isChosen(new Pick(BED, false, true)));
	}

	@Test
	void steppingGoesThroughSymbolsThenStructuresAndAround() {
		assertEquals(FLAG, legend.step(1));
		assertEquals(CASTLE, legend.step(1));
		assertEquals(VILLAGE, legend.step(1));
		assertEquals(ANCHOR, legend.step(1));
		assertEquals(VILLAGE, legend.step(-1));
		assertEquals(VILLAGE.id(), draft.icon());
	}

	@Test
	void steppingInASearchStartsAtItsEnds() {
		legend.search("structure");
		assertEquals(CASTLE, legend.step(1));
		draft.icon(BED.id());
		assertEquals(VILLAGE, legend.step(-1));
		legend.search("nothing like it");
		assertNull(legend.step(1));
		assertEquals(VILLAGE.id(), draft.icon());
	}

	@Test
	void aSpotIsTheIconDrawnThere() {
		int view = 3 * Legend.ROW;
		assertNull(legend.at(0, false, view), "a heading");
		assertEquals(new Pick(FLAG, true, true), legend.at(Legend.ROW, false, view));
		assertNull(legend.at(Legend.ROW, true, view), "nothing beside it");
		assertNull(legend.at(view, false, view), "below what shows");
		legend.scrollBy(Legend.ROW, view);
		assertEquals(BED, legend.at(2 * Legend.ROW, true, view).texture());
	}

	@Test
	void scrollingStopsAtBothEnds() {
		int view = 3 * Legend.ROW;
		legend.scrollBy(-50, view);
		assertEquals(0, legend.scroll(view));
		legend.scrollBy(1000, view);
		assertEquals(4 * Legend.ROW, legend.scroll(view));
		assertEquals(0, legend.scroll(100 * Legend.ROW), "it all fits");
	}

	@Test
	void theChosenIconIsScrolledClearOfTheFadedRows() {
		int view = 4 * Legend.ROW;
		draft.icon(FLAG.id()); // recent: bed. Its own row is the fifth.
		legend.scrollToChosen(view);
		assertEquals(5 * Legend.ROW + Legend.FADE - view, legend.scroll(view));
		draft.icon(ANCHOR.id());
		legend.scrollBy(1000, view);
		legend.scrollToChosen(view);
		assertEquals(3 * Legend.ROW - Legend.FADE_TOP, legend.scroll(view));
	}
}
