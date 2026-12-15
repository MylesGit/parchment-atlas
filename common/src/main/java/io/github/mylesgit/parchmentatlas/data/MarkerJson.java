package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Markers as JSON, the one layout both a world's markers.json and shared marker files use:
 * {@code {"version": 1, "markers": {dimension: [marker, ...]}}}.
 */
public final class MarkerJson {
	/**
	 * Version of the file layout. Bump it when the layout changes, and teach {@link #read} the older layout: markers.json
	 * and shared marker files both go through it. {@link AtlasStorage} only checks the version of markers.json.
	 */
	public static final int FORMAT = 1;

	private MarkerJson() {
	}

	/** A file holding these markers. Dimensions without any are left out. */
	public static JsonObject file(Map<Identifier, List<Marker>> markers) {
		JsonObject file = new JsonObject();
		file.addProperty("version", FORMAT);
		JsonObject root = new JsonObject();
		file.add("markers", root);
		markers.forEach((dimension, list) -> {
			if (list.isEmpty()) return;
			JsonArray array = new JsonArray();
			for (Marker m : list) array.add(write(m));
			root.add(dimension.toString(), array);
		});
		return file;
	}

	/** One marker. Fields that hold their default (no height, not colored, no note...) are left out. */
	public static JsonObject write(Marker m) {
		JsonObject o = new JsonObject();
		o.addProperty("x", m.x());
		o.addProperty("z", m.z());
		m.y().ifPresent(y -> o.addProperty("y", y));
		o.addProperty("icon", m.icon().toString());
		o.addProperty("label", m.label());
		if (m.colored()) o.addProperty("colored", true);
		if (m.death()) o.addProperty("death", true);
		if (m.isTodo()) o.addProperty("task", m.task().id());
		if (m.hasNote()) o.addProperty("note", m.note());
		o.addProperty("id", m.id().toString());
		return o;
	}

	/**
	 * Reads one marker, or returns null when its icon isn't a valid id. One without a readable id gets a new one (see
	 * {@link #hasId}). Throws if it isn't a marker at all (no x, z or icon).
	 */
	public static @Nullable Marker read(JsonObject o) {
		Identifier icon = Identifier.tryParse(o.get("icon").getAsString());
		if (icon == null) return null;
		UUID id = id(o);
		return new Marker(o.get("x").getAsInt(), o.get("z").getAsInt(), icon,
			o.has("label") ? o.get("label").getAsString() : "",
			o.has("colored") && o.get("colored").getAsBoolean(),
			isDeath(o),
			o.has("task") ? Marker.Task.byId(o.get("task").getAsString()) : Marker.Task.NONE,
			id != null ? id : UUID.randomUUID(),
			o.has("note") ? o.get("note").getAsString() : "",
			o.has("y") ? OptionalInt.of(o.get("y").getAsInt()) : OptionalInt.empty());
	}

	/** Whether the marker has an id {@link #read} can use; one that hasn't gets a new id, worth saving back. */
	public static boolean hasId(JsonObject o) {
		return id(o) != null;
	}

	/** Whether it's a death marker. */
	public static boolean isDeath(JsonObject o) {
		return o.has("death") && o.get("death").getAsBoolean();
	}

	private static @Nullable UUID id(JsonObject o) {
		if (!o.has("id")) return null;
		try {
			return UUID.fromString(o.get("id").getAsString());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
