package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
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

	/**
	 * A line the map shows: how strongly its session is drawn ({@code alpha}, 0-255: the latest strongest, older
	 * sessions fainter) and how far, in blocks walked, its newest point is behind your latest step. Along the line,
	 * {@link #fade} of the distance behind says how much of that strength is left.
	 */
	public record Shown(Line line, int alpha, double endBehind) {
		/** The strength of the line's newest point. */
		public int newestAlpha(double reach) {
			return Math.round(alpha * fade(endBehind, reach));
		}
	}

	/** Session strengths, newest first: the latest session, the one before, and older. */
	static final int[] SESSION_ALPHA = {0xE6, 0xA0, 0x70};

	/**
	 * The lines the map of {@code dimension} shows, newest first: the latest session's only, or every session's, back
	 * to {@code reach} blocks walked from your latest step. Walking in every dimension counts toward the reach.
	 */
	public List<Shown> shown(Identifier dimension, boolean latestOnly, double reach) {
		List<Shown> out = new ArrayList<>();
		int first = latestOnly ? Math.max(0, trips.size() - 1) : 0;
		double behind = 0;
		for (int t = trips.size() - 1; t >= first && behind < reach; t--) {
			int alpha = SESSION_ALPHA[Math.min(SESSION_ALPHA.length - 1, trips.size() - 1 - t)];
			List<Line> lines = trips.get(t).lines();
			for (int l = lines.size() - 1; l >= 0 && behind < reach; l--) {
				Line line = lines.get(l);
				if (line.dimension().equals(dimension)) out.add(new Shown(line, alpha, behind));
				behind += line.length();
			}
		}
		return out;
	}

	/**
	 * An unbroken line in one dimension: points in blocks, oldest first. Trails get long (a session keeps up to
	 * {@link #MAX_POINTS} points) and are drawn every frame, so a line also keeps how far you'd walked at each point
	 * and where each stretch of it lies. The map then only looks at the stretches in view.
	 */
	public static final class Line {
		/** How many points a stretch has. */
		private static final int STRETCH = 64;

		private final Identifier dimension;
		/** x, z pairs. */
		private final IntArrayList points = new IntArrayList();
		/** Per point: blocks walked to it from the first point the line ever had. */
		private final DoubleArrayList walked = new DoubleArrayList();
		private final List<Box> stretches = new ArrayList<>();
		/** Points dropped from the start since the first of {@link #stretches} began. */
		private int dropped;

		Line(Identifier dimension) {
			this.dimension = dimension;
		}

		public Identifier dimension() {
			return dimension;
		}

		public int size() {
			return walked.size();
		}

		public int x(int i) {
			return points.getInt(2 * i);
		}

		public int z(int i) {
			return points.getInt(2 * i + 1);
		}

		/** The line's length in blocks. */
		public double length() {
			return size() == 0 ? 0 : walked(size() - 1);
		}

		/** Blocks walked from the line's start to point {@code i}. */
		public double walked(int i) {
			return walked.getDouble(i) - walked.getDouble(0);
		}

		void add(int x, int z) {
			int i = size();
			walked.add(i == 0 ? 0 : walked.getDouble(i - 1) + Math.hypot(x - x(i - 1), z - z(i - 1)));
			points.add(x);
			points.add(z);
			if ((i + dropped) / STRETCH == stretches.size()) {
				stretches.add(new Box());
				// A stretch also covers the piece that leads to its first point.
				if (i > 0) stretches.getLast().add(x(i - 1), z(i - 1));
			}
			stretches.getLast().add(x, z);
		}

		/** Forgets the line's first {@code count} points. */
		void dropOldest(int count) {
			points.removeElements(0, 2 * count);
			walked.removeElements(0, count);
			dropped += count;
			while (dropped >= STRETCH && !stretches.isEmpty()) {
				stretches.removeFirst();
				dropped -= STRETCH;
			}
		}

		/**
		 * Goes over the parts of the line that may cross a rectangle of blocks, oldest first: every piece that does is
		 * in one of them, along with some near it. Piece {@code i} is the one from point {@code i - 1} to {@code i}.
		 */
		public void forEachPartIn(double minX, double minZ, double maxX, double maxZ, Part visitor) {
			for (int s = 0; s < stretches.size(); s++) {
				Box box = stretches.get(s);
				if (box.maxX < minX || box.minX > maxX || box.maxZ < minZ || box.minZ > maxZ) continue;
				int first = Math.max(1, s * STRETCH - dropped), end = Math.min(size(), (s + 1) * STRETCH - dropped);
				if (first < end) visitor.at(first, end);
			}
		}

		/** The pieces of a line from {@code first} up to, not including, {@code end}. */
		@FunctionalInterface
		public interface Part {
			void at(int first, int end);
		}

		private static final class Box {
			private int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

			void add(int x, int z) {
				minX = Math.min(minX, x);
				minZ = Math.min(minZ, z);
				maxX = Math.max(maxX, x);
				maxZ = Math.max(maxZ, z);
			}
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
			line = new Line(dimension);
			trip.lines().add(line);
		}
		line.add(bx, bz);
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
				first.dropOldest(extra);
				extra = 0;
			}
		}
	}

	public JsonObject toJson() {
		return snapshot().toJson();
	}

	/** A copy of every point as it is now, quick to make, for writing trails.json on another thread. */
	Snapshot snapshot() {
		List<List<Walked>> copy = new ArrayList<>();
		for (Trip trip : trips) {
			List<Walked> lines = new ArrayList<>();
			for (Line line : trip.lines()) if (line.size() > 0) lines.add(new Walked(line.dimension(), line.points.toIntArray()));
			copy.add(lines);
		}
		return new Snapshot(copy);
	}

	/** A line's dimension and its points, as x, z pairs. */
	private record Walked(Identifier dimension, int[] points) {
	}

	/** The sessions' lines at one moment. */
	static final class Snapshot {
		private final List<List<Walked>> trips;

		private Snapshot(List<List<Walked>> trips) {
			this.trips = trips;
		}

		JsonObject toJson() {
			JsonObject root = new JsonObject();
			root.addProperty("version", FORMAT);
			JsonArray tripsJson = new JsonArray();
			for (List<Walked> trip : trips) {
				JsonArray lines = new JsonArray();
				for (Walked line : trip) {
					JsonObject o = new JsonObject();
					o.addProperty("dimension", line.dimension().toString());
					JsonArray points = new JsonArray(line.points().length);
					for (int at : line.points()) points.add(at);
					o.add("points", points);
					lines.add(o);
				}
				tripsJson.add(lines);
			}
			root.add("trips", tripsJson);
			return root;
		}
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
				Line line = new Line(dimension);
				for (int i = 0; i < pts.size(); i += 2) line.add(pts.get(i).getAsInt(), pts.get(i + 1).getAsInt());
				trip.lines().add(line);
			}
			if (!trip.lines().isEmpty()) trails.trips.add(trip);
		}
		while (trails.trips.size() > MAX_TRIPS) trails.trips.removeFirst();
		return trails;
	}
}
