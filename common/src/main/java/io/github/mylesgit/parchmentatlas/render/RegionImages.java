package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import org.jspecify.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The painted regions of one map and which of them need painting: never painted, their chunks changed (also while
 * they were being painted), or the whole map looks different now. It knows nothing of how a region is painted or kept
 * on the graphics card, so the rules run in tests; {@link MapTileCache} does that part.
 *
 * <p>A region that's out of date keeps its image until the new one is there. Main thread only.
 *
 * @param <T> what's kept of a painted region
 */
final class RegionImages<T> {
	/** A region's place on the map, at a number of chunks per tile. */
	record Key(int step, int regionX, int regionZ) {
	}

	/** One paint of a region, handed out by {@link #start} and back in with {@link #accept}. */
	record Paint(int epoch, Key key) {
	}

	private static final class Entry<T> {
		@Nullable T image;
		/** Never painted yet, or out of date. */
		boolean stale = true;
		boolean pending;
		/** Changed while a paint was in flight: that paint may have missed it, so another follows. */
		boolean changedWhilePending;

		void changed() {
			if (pending) changedWhilePending = true;
			else stale = true;
		}
	}

	private final int maxRegions, maxPending;
	private final Consumer<T> release;
	private final LinkedHashMap<Key, Entry<T>> entries = new LinkedHashMap<>(64, 0.75F, true);
	private @Nullable Object look;
	private int colors;
	/** Bumped when everything is dropped, so paints started before that are ignored. */
	private int epoch;
	private int pending;

	/**
	 * @param maxRegions how many regions to keep; the least recently used go first
	 * @param maxPending how many may be painting at once
	 * @param release    frees the image of a region that's dropped
	 */
	RegionImages(int maxRegions, int maxPending, Consumer<T> release) {
		this.maxRegions = maxRegions;
		this.maxPending = maxPending;
		this.release = release;
	}

	/**
	 * Brings the regions up to date with how the map looks and what changed on it. Call before asking for regions.
	 *
	 * @param look    everything that changes every region at once; when it differs from last time, all images go
	 * @param colors  counts the biome colors measured so far; when it changes, regions are painted again but keep
	 *                their images meanwhile
	 * @param colored whether the map shows those colors
	 */
	void update(Object look, int colors, boolean colored, DimensionAtlas.Changes changes) {
		if (!look.equals(this.look)) {
			clear();
			this.look = look;
		}
		changes.take(this::areaChanged);
		if (colors != this.colors) {
			this.colors = colors;
			if (colored) for (Entry<T> entry : entries.values()) entry.changed();
		}
	}

	/** The region's image, or null if it has none (yet). Counts as using it, so it's kept over ones not asked for. */
	@Nullable T get(Key key) {
		Entry<T> entry = entries.get(key);
		if (entry == null) {
			entry = new Entry<>();
			entries.put(key, entry);
			trim();
		}
		return entry.image;
	}

	/** Starts painting a region that was asked for, or null if it doesn't need it or enough is being painted already. */
	@Nullable Paint start(Key key) {
		Entry<T> entry = peek(key);
		if (entry == null || !entry.stale || entry.pending || pending >= maxPending) return null;
		entry.stale = false;
		entry.pending = true;
		pending++;
		return new Paint(epoch, key);
	}

	/** Whether any region is being painted: a paint was handed out and isn't back yet. */
	boolean painting() {
		return pending > 0;
	}

	/**
	 * A paint is done (or there was nothing to paint). True if its result is still wanted: then {@link #put} it.
	 * False if the region or the whole map was dropped meanwhile.
	 */
	boolean accept(Paint paint) {
		if (paint.epoch() != epoch) return false; // from before a clear(), which reset the count
		pending--;
		Entry<T> entry = peek(paint.key());
		if (entry == null) return false;
		entry.pending = false;
		if (entry.changedWhilePending) {
			entry.changedWhilePending = false;
			entry.stale = true;
		}
		return true;
	}

	/** Sets a region's image; null for a region with nothing to show, which releases the one it had. */
	void put(Key key, @Nullable T image) {
		Entry<T> entry = peek(key);
		if (entry == null) return;
		if (image == null && entry.image != null) release.accept(entry.image);
		entry.image = image;
	}

	/** Has one region painted again. */
	void repaint(Key key) {
		Entry<T> entry = peek(key);
		if (entry != null) entry.changed();
	}

	/** The region's image without counting as a use, or null. */
	@Nullable T peekImage(Key key) {
		Entry<T> entry = peek(key);
		return entry == null ? null : entry.image;
	}

	/** Drops and releases everything. */
	void clear() {
		for (Entry<T> entry : entries.values()) if (entry.image != null) release.accept(entry.image);
		entries.clear();
		epoch++;
		pending = 0;
	}

	/** Chunks in this cell changed: every region (at any zoom) that it, or the border it's painted from ({@link TileGrid#BORDER}), touches is out of date. */
	private void areaChanged(int cellX, int cellZ) {
		int shift = DimensionAtlas.CHANGE_CELL_SHIFT, last = (1 << shift) - 1;
		int minX = cellX << shift, minZ = cellZ << shift;
		entries.forEach((key, entry) -> {
			int margin = TileGrid.BORDER * key.step(), span = RegionPainter.REGION_TILES * key.step();
			if (touches(minX - margin, minX + last + margin, key.regionX(), span) && touches(minZ - margin, minZ + last + margin, key.regionZ(), span)) {
				entry.changed();
			}
		});
	}

	private static boolean touches(int min, int max, int region, int span) {
		return Math.floorDiv(min, span) <= region && region <= Math.floorDiv(max, span);
	}

	private @Nullable Entry<T> peek(Key key) {
		// LinkedHashMap.get() in access order would count this as a use; containsKey doesn't, and get only if present.
		return entries.containsKey(key) ? entries.get(key) : null;
	}

	private void trim() {
		Iterator<Entry<T>> it = entries.values().iterator();
		while (entries.size() > maxRegions && it.hasNext()) {
			Entry<T> oldest = it.next();
			it.remove();
			if (oldest.image != null) release.accept(oldest.image);
		}
	}
}
