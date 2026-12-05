package io.github.mylesgit.parchmentatlas.marker;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecentMarkersTest {
	private static RecentMarkers.Entry entry(String path, int color) {
		return new RecentMarkers.Entry(Identifier.fromNamespaceAndPath("parchment_atlas", path), color);
	}

	@Test
	void encodesAndDecodes() {
		RecentMarkers.Entry e = entry("custom/flag", 0xB02E26);
		assertEquals("parchment_atlas:custom/flag#B02E26", e.encode());
		assertEquals(e, RecentMarkers.Entry.decode(e.encode()));
	}

	@Test
	void rejectsMalformedEntries() {
		assertNull(RecentMarkers.Entry.decode(null));
		assertNull(RecentMarkers.Entry.decode("no-color"));
		assertNull(RecentMarkers.Entry.decode("parchment_atlas:custom/flag#"));
		assertNull(RecentMarkers.Entry.decode("parchment_atlas:custom/flag#zz"));
		assertNull(RecentMarkers.Entry.decode("Bad Id#B02E26"));
	}

	@Test
	void pushMovesToFrontWithoutDuplicates() {
		List<String> stored = List.of(entry("custom/skull", 0x474F52).encode(), entry("custom/flag", 0xB02E26).encode());
		List<String> pushed = RecentMarkers.push(stored, entry("custom/flag", 0xB02E26));
		assertEquals(List.of(entry("custom/flag", 0xB02E26).encode(), entry("custom/skull", 0x474F52).encode()), pushed);
	}

	@Test
	void sameIconInAnotherColorIsItsOwnEntry() {
		List<String> pushed = RecentMarkers.push(List.of(entry("custom/flag", 0xB02E26).encode()), entry("custom/flag", 0x3C44AA));
		assertEquals(2, pushed.size());
	}

	@Test
	void keepsAtMostMax() {
		List<String> stored = new ArrayList<>();
		for (int i = 0; i < 10; i++) stored = RecentMarkers.push(stored, entry("custom/point", i));
		assertEquals(RecentMarkers.MAX, stored.size());
		assertEquals(entry("custom/point", 9).encode(), stored.getFirst());
	}

	@Test
	void decodeAllSkipsBadAndDuplicateEntries() {
		List<String> stored = new ArrayList<>(List.of("junk", entry("custom/key", 1).encode(), entry("custom/key", 1).encode()));
		stored.add(null);
		assertEquals(List.of(entry("custom/key", 1)), RecentMarkers.decodeAll(stored));
	}
}
