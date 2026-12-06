package io.github.mylesgit.parchmentatlas.marker;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The icon and style combinations used most recently, newest first, so the marker editor can offer them as
 * one-click choices. Stored in the config as strings like {@code parchment_atlas:custom/flag} or
 * {@code parchment_atlas:custom/flag#colored}. Older entries carried a color ({@code #B02E26}); they read as the
 * default style.
 */
public final class RecentMarkers {
	/** How many the editor shows. */
	public static final int MAX = 6;
	private static final String COLORED = "#colored";

	public record Entry(Identifier icon, boolean colored) {
		public String encode() {
			return colored ? icon + COLORED : icon.toString();
		}

		/** The entry a config string describes, or null if it's malformed. */
		public static @Nullable Entry decode(@Nullable String text) {
			if (text == null) return null;
			int hash = text.lastIndexOf('#');
			boolean colored = hash >= 0 && text.substring(hash).equals(COLORED);
			Identifier icon = Identifier.tryParse(hash >= 0 ? text.substring(0, hash) : text);
			if (icon == null || icon.getPath().isEmpty()) return null;
			return new Entry(icon, colored);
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
