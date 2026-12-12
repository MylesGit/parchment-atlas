package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
		JsonObject file = new JsonObject();
		file.addProperty("version", AtlasStorage.MARKERS_FORMAT);
		JsonObject root = new JsonObject();
		file.add("markers", root);
		markers.forEach((dimension, list) -> {
			JsonArray array = new JsonArray();
			for (Marker m : list) {
				if (m.death()) continue;
				JsonObject o = new JsonObject();
				o.addProperty("x", m.x());
				o.addProperty("z", m.z());
				if (m.hasY()) o.addProperty("y", m.y());
				o.addProperty("icon", m.icon().toString());
				o.addProperty("label", m.label());
				if (m.colored()) o.addProperty("colored", true);
				if (m.isTodo()) o.addProperty("task", m.task().id());
				if (m.hasNote()) o.addProperty("note", m.note());
				o.addProperty("id", m.id().toString());
				array.add(o);
			}
			if (!array.isEmpty()) root.add(dimension.toString(), array);
		});
		return file;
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
					if (o.has("death") && o.get("death").getAsBoolean()) continue;
					Identifier icon = Identifier.tryParse(o.get("icon").getAsString());
					if (icon == null) continue;
					String label = o.has("label") ? o.get("label").getAsString() : "";
					UUID id = null;
					if (o.has("id")) {
						try {
							id = UUID.fromString(o.get("id").getAsString());
						} catch (IllegalArgumentException ignored) {
							// a new one below
						}
					}
					Marker.Task task = o.has("task") ? Marker.Task.byId(o.get("task").getAsString()) : Marker.Task.NONE;
					list.add(new Marker(o.get("x").getAsInt(), o.get("z").getAsInt(), icon, label,
						o.has("colored") && o.get("colored").getAsBoolean(), false, task, id != null ? id : UUID.randomUUID(),
						o.has("note") ? o.get("note").getAsString() : "", o.has("y") ? o.get("y").getAsInt() : Marker.NO_Y));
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
	 * spot, icon and name), so importing the same file twice adds nothing the second time.
	 */
	public static List<Marker> newOnes(List<Marker> existing, List<Marker> incoming) {
		List<Marker> result = new ArrayList<>();
		for (Marker m : incoming) {
			boolean known = false;
			for (Marker e : existing) {
				if (e.id().equals(m.id()) || e.x() == m.x() && e.z() == m.z() && e.icon().equals(m.icon()) && e.label().equals(m.label())) {
					known = true;
					break;
				}
			}
			for (Marker r : result) {
				if (r.id().equals(m.id())) known = true;
			}
			if (!known) result.add(m);
		}
		return result;
	}
}
