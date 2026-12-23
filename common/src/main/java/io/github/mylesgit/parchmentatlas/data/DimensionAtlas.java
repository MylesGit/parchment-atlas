package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TerrainTileProvider;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import org.jspecify.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The explored chunks of one dimension, stored as chunk -> palette index -> {@link TileKey}.
 */
public final class DimensionAtlas {
	private static final int FORMAT = 1;
	/** Changes are tracked per 4x4 chunks: fine enough that one changed chunk rarely touches more than one map region. */
	public static final int CHANGE_CELL_SHIFT = 2;

	private final List<TileKey> palette = new ArrayList<>();
	private final Object2IntOpenHashMap<TileKey> paletteIndex = new Object2IntOpenHashMap<>();
	private final Long2IntOpenHashMap chunks = new Long2IntOpenHashMap();
	private boolean dirty;
	/** Counts changes, so things derived from the whole map (like the biome finder) know when to rebuild. */
	private int version;
	/** Set from the save thread if writing a snapshot failed, so the next save retries. */
	private final AtomicBoolean saveFailed = new AtomicBoolean();
	/** Everyone following the changes, each with the cells it hasn't taken yet. */
	private final List<Changes> followers = new ArrayList<>();
	/** Bounding box of explored chunks (inclusive); min > max while empty. */
	private int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

	// Render cache: provider per palette entry, rebuilt when tile resources reload.
	private TerrainTileProvider @Nullable [] providerCache;
	private int providerCacheGeneration = -1;

	public DimensionAtlas() {
		paletteIndex.defaultReturnValue(-1);
		chunks.defaultReturnValue(-1);
	}

	public static long pack(int chunkX, int chunkZ) {
		return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
	}

	public void put(int chunkX, int chunkZ, TileKey key) {
		int index = paletteIndex.getInt(key);
		if (index < 0) {
			index = palette.size();
			palette.add(key);
			paletteIndex.put(key, index);
		}
		int previous = chunks.put(pack(chunkX, chunkZ), index);
		grow(chunkX, chunkZ);
		if (previous != index) {
			dirty = true;
			version++;
			areaChanged(chunkX, chunkZ);
		}
	}

	private void grow(int chunkX, int chunkZ) {
		minX = Math.min(minX, chunkX);
		minZ = Math.min(minZ, chunkZ);
		maxX = Math.max(maxX, chunkX);
		maxZ = Math.max(maxZ, chunkZ);
	}

	/** {minChunkX, minChunkZ, maxChunkX, maxChunkZ} of everything explored, or null if nothing is. */
	public int @Nullable [] bounds() {
		return minX > maxX ? null : new int[]{minX, minZ, maxX, maxZ};
	}

	public @Nullable TileKey get(int chunkX, int chunkZ) {
		int index = chunks.get(pack(chunkX, chunkZ));
		return index < 0 ? null : palette.get(index);
	}

	public boolean isExplored(int chunkX, int chunkZ) {
		return chunks.containsKey(pack(chunkX, chunkZ));
	}

	public int size() {
		return chunks.size();
	}

	public int version() {
		return version;
	}

	@FunctionalInterface
	public interface ChunkVisitor {
		void visit(int chunkX, int chunkZ, TileKey key);
	}

	/** Every explored chunk, in no particular order. */
	public void forEachChunk(ChunkVisitor visitor) {
		for (Long2IntMap.Entry e : chunks.long2IntEntrySet()) {
			long k = e.getLongKey();
			visitor.visit((int) (k >> 32), (int) k, palette.get(e.getIntValue()));
		}
	}

	/**
	 * An explored chunk as the map shows it.
	 *
	 * @param art its tile art, or null if there is none for it
	 * @param key what it was mapped as
	 */
	public record Tile(@Nullable TileTexture art, TileKey key) {
	}

	/** What a map tile covering {@code step x step} chunks starting at (chunkX, chunkZ) shows, or null if none is explored. */
	public @Nullable Tile tile(int chunkX, int chunkZ, int step) {
		long shown = shownChunk(chunkX, chunkZ, step);
		int index = chunks.get(shown);
		if (index < 0) return null;
		TileKey key = palette.get(index);
		TerrainTileProvider provider = provider(index, key);
		return new Tile(provider == null ? null : provider.getTexture((int) (shown >> 32), (int) shown, key.elevation()), key);
	}

	/**
	 * The chunk ({@link #pack packed}) a map tile covering {@code step x step} chunks shows: the first explored one
	 * among a few spread-out samples, so thin explored strips don't vanish when zoomed out. The last sample if none is.
	 */
	long shownChunk(int chunkX, int chunkZ, int step) {
		int half = step / 2, last = step - 1;
		long shown = pack(chunkX + half, chunkZ + half);
		if (step <= 1 || chunks.containsKey(shown)) return shown;
		if (chunks.containsKey(shown = pack(chunkX, chunkZ))) return shown;
		if (chunks.containsKey(shown = pack(chunkX + last, chunkZ))) return shown;
		if (chunks.containsKey(shown = pack(chunkX, chunkZ + last))) return shown;
		return pack(chunkX + last, chunkZ + last);
	}

	/** The tiles a palette entry is drawn with, or null if there are none. */
	private @Nullable TerrainTileProvider provider(int index, TileKey key) {
		int generation = BiomeTileProviders.generation();
		if (providerCache == null || providerCacheGeneration != generation || providerCache.length < palette.size()) {
			providerCache = new TerrainTileProvider[palette.size() + 16];
			providerCacheGeneration = generation;
		}
		TerrainTileProvider provider = providerCache[index];
		if (provider == null) {
			// Lava is drawn as lava, not as the trees or basalt of the ledges above it, so lava seas and lakes read
			// as one body with a rim. Without lava art (a resource pack that leaves it out), the biome's own.
			if (key.lava()) provider = BiomeTileProviders.lava();
			if (provider == null) provider = BiomeTileProviders.get(key.biome());
			if (provider == null) return null;
			providerCache[index] = provider;
		}
		return provider;
	}

	private void areaChanged(int chunkX, int chunkZ) {
		long cell = pack(chunkX >> CHANGE_CELL_SHIFT, chunkZ >> CHANGE_CELL_SHIFT);
		for (Changes follower : followers) follower.cells.add(cell);
	}

	/**
	 * Follows the changes to this map from now on. Each follower hears every change, whoever else is following: the
	 * atlas and the portal overlay can show the same dimension from caches of their own. Close it when done.
	 */
	public Changes followChanges() {
		Changes changes = new Changes();
		followers.add(changes);
		return changes;
	}

	/** One follower's changes: the 4x4-chunk cells changed since it last took them. Main thread only. */
	public final class Changes implements AutoCloseable {
		private final LongOpenHashSet cells = new LongOpenHashSet();

		private Changes() {
		}

		/** Hands over every cell changed since the last call: chunk positions shifted down by {@link #CHANGE_CELL_SHIFT}. */
		public void take(CellVisitor visitor) {
			if (cells.isEmpty()) return;
			LongIterator it = cells.iterator();
			while (it.hasNext()) {
				long cell = it.nextLong();
				visitor.visit((int) (cell >> 32), (int) cell);
			}
			cells.clear();
		}

		/** Stops following. */
		@Override
		public void close() {
			followers.remove(this);
			cells.clear();
		}
	}

	@FunctionalInterface
	public interface CellVisitor {
		void visit(int cellX, int cellZ);
	}

	private final SurfaceColors surfaceColors = new SurfaceColors();

	/** Measured colors of this dimension's biomes. */
	public SurfaceColors surfaceColors() {
		return surfaceColors;
	}

	public boolean isDirty() {
		return dirty || saveFailed.get();
	}

	/** An immutable copy of the data for writing on another thread. Clears the dirty flag. */
	public record Snapshot(String[] palette, Long2IntOpenHashMap chunks) {
	}

	/** Cheap: copies the palette names and the chunk table's arrays; iterating it is left to the save thread. */
	public Snapshot snapshotForSave() {
		Snapshot snapshot = snapshot();
		dirty = false;
		saveFailed.set(false);
		return snapshot;
	}

	/** A copy of the data, e.g. for a shared map file; unlike {@link #snapshotForSave} it leaves the dirty flag alone. */
	public Snapshot snapshot() {
		String[] names = new String[palette.size()];
		for (int i = 0; i < names.length; i++) names[i] = palette.get(i).serialize();
		return new Snapshot(names, chunks.clone());
	}

	/**
	 * Copies in every chunk of {@code other} that isn't explored here yet; chunks you have keep your own tile.
	 * Returns the packed positions (see {@link #pack}) of the chunks added, for {@link #remove}.
	 */
	public long[] addMissing(DimensionAtlas other) {
		it.unimi.dsi.fastutil.longs.LongArrayList added = new it.unimi.dsi.fastutil.longs.LongArrayList();
		other.forEachChunk((x, z, key) -> {
			if (isExplored(x, z)) return;
			put(x, z, key);
			added.add(pack(x, z));
		});
		return added.toLongArray();
	}

	/** Forgets the chunks at these packed positions (see {@link #addMissing}). */
	public void remove(long[] positions) {
		boolean removed = false;
		for (long pos : positions) {
			if (chunks.remove(pos) < 0) continue;
			removed = true;
			areaChanged((int) (pos >> 32), (int) pos);
		}
		if (!removed) return;
		dirty = true;
		version++;
		minX = minZ = Integer.MAX_VALUE;
		maxX = maxZ = Integer.MIN_VALUE;
		for (long pos : chunks.keySet()) grow((int) (pos >> 32), (int) pos);
	}

	/** Call (from any thread) when writing a snapshot failed, so the data is saved again later. */
	public void markSaveFailed() {
		saveFailed.set(true);
	}

	public static void write(Snapshot snapshot, DataOutputStream out) throws IOException {
		out.writeInt(FORMAT);
		out.writeInt(snapshot.palette().length);
		for (String key : snapshot.palette()) out.writeUTF(key);
		out.writeInt(snapshot.chunks().size());
		for (Long2IntMap.Entry e : snapshot.chunks().long2IntEntrySet()) {
			out.writeLong(e.getLongKey());
			out.writeInt(e.getIntValue());
		}
	}

	public static DimensionAtlas read(DataInputStream in) throws IOException {
		DimensionAtlas atlas = new DimensionAtlas();
		int format = in.readInt();
		if (format != FORMAT) throw new IOException("Unknown atlas format " + format);
		int paletteSize = in.readInt();
		int[] remap = new int[paletteSize];
		Arrays.fill(remap, -1);
		for (int i = 0; i < paletteSize; i++) {
			TileKey key = TileKey.deserialize(in.readUTF());
			if (key == null) continue;
			remap[i] = atlas.palette.size();
			atlas.paletteIndex.put(key, atlas.palette.size());
			atlas.palette.add(key);
		}
		int count = in.readInt();
		for (int i = 0; i < count; i++) {
			long pos = in.readLong();
			int index = in.readInt();
			if (index >= 0 && index < paletteSize && remap[index] >= 0) {
				atlas.chunks.put(pos, remap[index]);
				atlas.grow((int) (pos >> 32), (int) pos);
			}
		}
		atlas.dirty = false;
		return atlas;
	}
}
