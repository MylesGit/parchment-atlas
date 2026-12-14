package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sharing markers with other players: a one-line text ("Home (120, -45)") to paste in chat, which pasted into the
 * atlas search box takes you there or adds the marker; and marker files, in the same layout as a world's
 * markers.json, to drop onto someone else's atlas.
 */
public final class MarkerShare {
	private static final String NUMBER = "(-?\\d+(?:\\.\\d+)?)";
	/** "Name (x, z)" or "Name (x, y, z)": the name, then coordinates in brackets at the very end. */
	private static final Pattern SHARED = Pattern.compile(
		"^\\s*(.+?)\\s*\\(\\s*" + NUMBER + "\\s*,\\s*" + NUMBER + "\\s*(?:,\\s*" + NUMBER + "\\s*)?\\)\\s*$");
	private static final double LIMIT = 30_000_000;

	/** A marker read from shared text. */
	public record Shared(String name, int x, int z) {
	}

	private MarkerShare() {
	}

	/** The text that "Copy to share" puts on the clipboard. */
	public static String shareText(String name, int x, int z) {
		return name + " (" + x + ", " + z + ")";
	}

	/** Reads text made by {@link #shareText} (or written the same way by hand), or returns null. */
	public static @Nullable Shared parseShared(String text) {
		Matcher m = SHARED.matcher(text);
		if (!m.matches()) return null;
		double x = Double.parseDouble(m.group(2));
		double z = Double.parseDouble(m.group(m.group(4) != null ? 4 : 3));
		if (Math.abs(x) > LIMIT || Math.abs(z) > LIMIT) return null;
		return new Shared(m.group(1), (int) Math.floor(x), (int) Math.floor(z));
	}

	/** Every marker you placed (death markers stay private), as a marker file. */
	public static JsonObject toJson(Map<Identifier, List<Marker>> markers) {
		Map<Identifier, List<Marker>> shared = new LinkedHashMap<>();
		markers.forEach((dimension, list) -> shared.put(dimension, list.stream().filter(m -> !m.death()).toList()));
		return MarkerJson.file(shared);
	}

	/**
	 * Reads a marker file (or a world's markers.json, versioned or not). Entries it can't read are skipped, death
	 * markers too; markers without an id get a new one.
	 */
	public static Map<Identifier, List<Marker>> fromJson(JsonObject json) {
		JsonObject root = json.has("markers") && json.get("markers").isJsonObject() ? json.getAsJsonObject("markers") : json;
		Map<Identifier, List<Marker>> out = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> dim : root.entrySet()) {
			Identifier dimension = Identifier.tryParse(dim.getKey());
			if (dimension == null || !dim.getValue().isJsonArray()) continue;
			List<Marker> list = new ArrayList<>();
			for (JsonElement e : dim.getValue().getAsJsonArray()) {
				try {
					JsonObject o = e.getAsJsonObject();
					if (MarkerJson.isDeath(o)) continue;
					Marker marker = MarkerJson.read(o);
					if (marker != null) list.add(marker);
				} catch (RuntimeException ignored) {
					// not a marker: skip it
				}
			}
			if (!list.isEmpty()) out.put(dimension, list);
		}
		return out;
	}

	/**
	 * The incoming markers that aren't on the map yet: not the same marker (same id), and not a copy of one (same
	 * spot, icon and name), so importing the same file twice, or two copies at once, adds nothing the second time.
	 */
	public static List<Marker> newOnes(List<Marker> existing, List<Marker> incoming) {
		List<Marker> result = new ArrayList<>();
		for (Marker m : incoming) {
			if (!known(existing, m) && !known(result, m)) result.add(m);
		}
		return result;
	}

	/** Whether {@code markers} has {@code m} or a copy of it. */
	private static boolean known(List<Marker> markers, Marker m) {
		for (Marker e : markers) {
			if (e.id().equals(m.id()) || e.x() == m.x() && e.z() == m.z() && e.icon().equals(m.icon()) && e.label().equals(m.label())) return true;
		}
		return false;
	}
}
