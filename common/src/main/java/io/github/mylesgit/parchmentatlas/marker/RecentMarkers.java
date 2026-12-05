package io.github.mylesgit.parchmentatlas.marker;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The icon and color combinations used most recently, newest first, so the marker editor can offer them as
 * one-click choices. Stored in the config as strings like {@code parchment_atlas:custom/flag#B02E26}.
 */
public final class RecentMarkers {
	/** How many the editor shows. */
	public static final int MAX = 6;

	public record Entry(Identifier icon, int color) {
		public String encode() {
			return icon + "#" + String.format("%06X", color & 0xFFFFFF);
		}

		/** The entry a config string describes, or null if it's malformed. */
		public static @Nullable Entry decode(@Nullable String text) {
			if (text == null) return null;
			int hash = text.lastIndexOf('#');
			if (hash <= 0 || hash == text.length() - 1) return null;
			Identifier icon = Identifier.tryParse(text.substring(0, hash));
			if (icon == null) return null;
			try {
				return new Entry(icon, Integer.parseInt(text.substring(hash + 1), 16) & 0xFFFFFF);
			} catch (NumberFormatException e) {
				return null;
			}
		}
	}

	private RecentMarkers() {
	}

	/** The stored list with {@code used} moved (or added) to the front, without duplicates, at most {@link #MAX}. */
	public static List<String> push(List<String> stored, Entry used) {
		List<String> result = new ArrayList<>();
		result.add(used.encode());
		for (Entry e : decodeAll(stored)) {
			if (result.size() >= MAX) break;
			if (!e.equals(used)) result.add(e.encode());
		}
		return result;
	}

	/** The entries in a stored list, skipping malformed ones. */
	public static List<Entry> decodeAll(@Nullable List<String> stored) {
		List<Entry> entries = new ArrayList<>();
		if (stored == null) return entries;
		for (String s : stored) {
			Entry e = Entry.decode(s);
			if (e != null && !entries.contains(e)) entries.add(e);
		}
		return entries;
	}
}
