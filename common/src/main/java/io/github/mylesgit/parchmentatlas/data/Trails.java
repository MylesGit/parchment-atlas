package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Where you've walked: one trip per play session (each time you join the world), each a list of unbroken lines.
 * A line ends where you jump further than walking could take you (a portal, a teleport, a respawn) or change
 * dimension. Only the last {@link #MAX_TRIPS} trips are kept.
 */
public final class Trails {
	/** Version of trails.json. */
	static final int FORMAT = 1;
	public static final int MAX_TRIPS = 3;
	/** The trail line colors to pick from (see the Trail Color setting), besides the theme's ink. */
	public static final int[] COLORS = {
		0xB02E26, 0xF9801D, 0xFED83D, 0x5E7C16, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xF9FFFE, 0x474F52, 0x835432
	};
	/** A new point once you're this many blocks from the last one: fine enough for paths, small enough to keep. */
	static final int STEP = 6;
	/** Moving further than this between two checks breaks the line instead of drawing across the gap. */
	static final int BREAK = 48;
	/** Points kept per trip (about 120 km of walking); older ones are dropped first. */
	static final int MAX_POINTS = 20_000;
	/** How far back a trail reaches for each Trail Length setting, in blocks walked: Short, Medium, Long, Unlimited. */
	static final double[] LENGTHS = {500, 2_000, 8_000, Double.POSITIVE_INFINITY};
	/** The newest part of a trail is drawn in full; the older end fades out over this share of its length. */
	static final double FADE_SHARE = 0.5;

	/** How far back a trail reaches, in blocks walked, for a Trail Length setting. */
	public static double reach(int lengthSetting) {
		return LENGTHS[Math.max(0, Math.min(LENGTHS.length - 1, lengthSetting))];
	}

	/**
	 * How strongly to draw a trail at this many blocks walked before your latest step, from 1 (full) to 0 (gone):
	 * full along the newer part, fading to nothing at the trail's reach.
	 */
	public static float fade(double behind, double reach) {
		if (Double.isInfinite(reach)) return 1;
		if (behind >= reach) return 0;
		double fadeStart = reach * (1 - FADE_SHARE);
		if (behind <= fadeStart) return 1;
		return (float) ((reach - behind) / (reach - fadeStart));
	}

	/** An unbroken line in one dimension, as x, z block pairs. */
	public record Line(Identifier dimension, IntArrayList points) {
		public int size() {
			return points.size() / 2;
		}

		public int x(int i) {
			return points.getInt(2 * i);
		}

		public int z(int i) {
			return points.getInt(2 * i + 1);
		}

		/** The line's length in blocks. */
		public double length() {
			double total = 0;
			for (int i = 1; i < size(); i++) total += Math.hypot(x(i) - x(i - 1), z(i) - z(i - 1));
			return total;
		}
	}

	/** One session's lines, oldest first. */
	public record Trip(List<Line> lines) {
		int pointCount() {
			int n = 0;
			for (Line l : lines) n += l.size();
			return n;
		}
	}

	private final List<Trip> trips = new ArrayList<>();
	private boolean newTripPending = true;
	private boolean dirty;

	/** Trips, oldest first; the last one is the current session's (once you've moved). */
	public List<Trip> trips() {
		return trips;
	}

	public boolean isDirty() {
		return dirty;
	}

	void markSaved() {
		dirty = false;
	}

	void markDirty() {
		dirty = true;
	}

	/** A copy, e.g. to put back after Clear Trails. */
	public Trails copy() {
		return fromJson(toJson());
	}

	public void clear() {
		trips.clear();
		newTripPending = true;
		dirty = true;
	}

	/** Called every tick with the player's position. */
	public void record(Identifier dimension, double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (newTripPending) {
			newTripPending = false;
			trips.add(new Trip(new ArrayList<>()));
			while (trips.size() > MAX_TRIPS) trips.removeFirst();
		}
		Trip trip = trips.getLast();
		Line line = trip.lines().isEmpty() ? null : trip.lines().getLast();
		if (line != null && line.dimension().equals(dimension) && line.size() > 0) {
			int lx = line.x(line.size() - 1), lz = line.z(line.size() - 1);
			double d = Math.hypot(bx - lx, bz - lz);
			if (d < STEP) return;
			if (d > BREAK) line = null;
		} else {
			line = null;
		}
		if (line == null) {
			line = new Line(dimension, new IntArrayList());
			trip.lines().add(line);
		}
		line.points().add(bx);
		line.points().add(bz);
		dirty = true;
		trim(trip);
	}

	/** Drops the oldest points of an over-long trip. */
	private static void trim(Trip trip) {
		int extra = trip.pointCount() - MAX_POINTS;
		while (extra > 0 && !trip.lines().isEmpty()) {
			Line first = trip.lines().getFirst();
			if (first.size() <= extra) {
				extra -= first.size();
				trip.lines().removeFirst();
			} else {
				first.points().removeElements(0, 2 * extra);
				extra = 0;
			}
		}
	}

	public JsonObject toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("version", FORMAT);
		JsonArray tripsJson = new JsonArray();
		for (Trip trip : trips) {
			JsonArray lines = new JsonArray();
			for (Line line : trip.lines()) {
				if (line.size() == 0) continue;
				JsonObject o = new JsonObject();
				o.addProperty("dimension", line.dimension().toString());
				JsonArray pts = new JsonArray();
				for (int i = 0; i < line.points().size(); i++) pts.add(line.points().getInt(i));
				o.add("points", pts);
				lines.add(o);
			}
			tripsJson.add(lines);
		}
		root.add("trips", tripsJson);
		return root;
	}

	/** Reads trails.json; anything malformed is skipped (trails are a convenience, not worth failing over). */
	public static Trails fromJson(@Nullable JsonObject root) {
		Trails trails = new Trails();
		if (root == null || !root.has("trips")) return trails;
		for (JsonElement tripJson : root.getAsJsonArray("trips")) {
			Trip trip = new Trip(new ArrayList<>());
			for (JsonElement lineJson : tripJson.getAsJsonArray()) {
				JsonObject o = lineJson.getAsJsonObject();
				Identifier dimension = Identifier.tryParse(o.get("dimension").getAsString());
				JsonArray pts = o.getAsJsonArray("points");
				if (dimension == null || pts.size() % 2 != 0) continue;
				IntArrayList points = new IntArrayList(pts.size());
				for (JsonElement p : pts) points.add(p.getAsInt());
				trip.lines().add(new Line(dimension, points));
			}
			if (!trip.lines().isEmpty()) trails.trips.add(trip);
		}
		while (trails.trips.size() > MAX_TRIPS) trails.trips.removeFirst();
		return trails;
	}
}
