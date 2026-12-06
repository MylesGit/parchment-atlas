package io.github.mylesgit.parchmentatlas.marker;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecentMarkersTest {
	private static RecentMarkers.Entry entry(String path, boolean colored) {
		return new RecentMarkers.Entry(Identifier.fromNamespaceAndPath("parchment_atlas", path), colored);
	}

	@Test
	void encodesAndDecodes() {
		RecentMarkers.Entry plain = entry("custom/flag", false);
		RecentMarkers.Entry colored = entry("custom/flag", true);
		assertEquals("parchment_atlas:custom/flag", plain.encode());
		assertEquals("parchment_atlas:custom/flag#colored", colored.encode());
		assertEquals(plain, RecentMarkers.Entry.decode(plain.encode()));
		assertEquals(colored, RecentMarkers.Entry.decode(colored.encode()));
	}

	@Test
	void oldColorEntriesReadAsTheDefaultStyle() {
		assertEquals(entry("custom/flag", false), RecentMarkers.Entry.decode("parchment_atlas:custom/flag#B02E26"));
	}

	@Test
	void rejectsMalformedEntries() {
		assertNull(RecentMarkers.Entry.decode(null));
		assertNull(RecentMarkers.Entry.decode("Bad Id"));
		assertNull(RecentMarkers.Entry.decode("Bad Id#colored"));
	}

	@Test
	void pushMovesToFrontWithoutDuplicates() {
		List<String> stored = List.of(entry("custom/skull", false).encode(), entry("custom/flag", true).encode());
		List<String> pushed = RecentMarkers.push(stored, entry("custom/flag", true));
		assertEquals(List.of(entry("custom/flag", true).encode(), entry("custom/skull", false).encode()), pushed);
	}

	@Test
	void sameIconInTheOtherStyleIsItsOwnEntry() {
		List<String> pushed = RecentMarkers.push(List.of(entry("custom/flag", false).encode()), entry("custom/flag", true));
		assertEquals(2, pushed.size());
	}

	@Test
	void keepsAtMostMax() {
		List<String> stored = new ArrayList<>();
		for (int i = 0; i < 10; i++) stored = RecentMarkers.push(stored, entry("custom/icon_" + i, false));
		assertEquals(RecentMarkers.MAX, stored.size());
		assertEquals(entry("custom/icon_9", false).encode(), stored.getFirst());
	}

	@Test
	void decodeAllSkipsBadAndDuplicateEntries() {
		List<String> stored = new ArrayList<>(List.of("Bad Id", entry("custom/key", true).encode(), entry("custom/key", true).encode()));
		stored.add(null);
		assertEquals(List.of(entry("custom/key", true)), RecentMarkers.decodeAll(stored));
	}
}
