package io.github.mylesgit.parchmentatlas.render;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.BackgroundWork;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Keeps the map as pre-rendered region textures (16x16 tiles each) so a frame draws one quad per region instead of
 * four per tile.
 * <ul>
 * <li>Regions are painted on a background thread from a snapshot of their tiles ({@link TileGrid}); the main thread
 *     only takes the snapshot and uploads the finished image, within a small time budget per frame.</li>
 * <li>When chunks change, only the regions touching those 16x16-chunk areas are repainted.</li>
 * <li>The cache lives until you leave the world or change dimension, so reopening the atlas is instant.</li>
 * </ul>
 */
public final class MapTileCache implements AutoCloseable {
	/** GPU memory cap: 192 regions x 256 KiB = 48 MiB. Least recently drawn regions are dropped first. */
	private static final int MAX_ENTRIES = 192;
	/** Main-thread time per frame for uploading finished regions; at least one is always uploaded. */
	private static final long UPLOAD_BUDGET_NANOS = 2_000_000L;
	/** Limits how much work is queued at once (e.g. while zooming quickly through levels). */
	private static final int MAX_PENDING = 48;
	private static final int MAX_SUBMITS_PER_FRAME = 12;
	/** Main-thread time per frame for snapshotting regions to paint; at least one is always queued. */
	private static final long SUBMIT_BUDGET_NANOS = 2_000_000L;
	/** Chunks-per-tile values of the zoom levels; used to find which cached regions a changed area touches. */
	private static final int[] STEPS = {1, 2, 4, 8, 16};
	private static int nextTextureId;

	private record Key(int step, int regionX, int regionZ) {
	}

	private record Result(int epoch, Key key, byte @Nullable [] png, int @Nullable [] pixels) {
	}

	/**
	 * How many regions keep a copy of their pixels in memory for {@link #pixels} (256 KiB each). The round minimap
	 * shows at most four regions at once and asks for the ring around them, so this covers it with room to spare.
	 */
	private static final int MAX_KEPT_PIXELS = 24;

	private static final class Entry {
		@Nullable Identifier texture;
		/** Never painted yet, or out of date. */
		boolean stale = true;
		boolean pending;
		/** Data changed while a paint was in flight; repaint once it lands. */
		boolean changedWhilePending;
		/** Whether {@link #pixels} is kept for this region (someone asked for it through {@link MapTileCache#pixels}). */
		boolean keepPixels;
		/** The painted image (ARGB, {@link RegionPainter#REGION_PX} square), when {@link #keepPixels} is set. */
		int @Nullable [] pixels;
	}

	private final DimensionAtlas atlas;
	private final LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>(64, 0.75F, true);
	private final ConcurrentLinkedQueue<Result> results = new ConcurrentLinkedQueue<>();
	/** The regions that keep their pixels, least recently asked for first. */
	private final LinkedHashMap<Key, Boolean> keptPixels = new LinkedHashMap<>(32, 0.75F, true);
	private int providerGeneration = BiomeTileProviders.generation();
	private boolean darkMode = Theme.dark();
	private boolean biomeColors = AtlasConfig.get().biomeColors;
	private int biomeBlend = AtlasConfig.get().biomeBlend;
	private boolean tornEdge = AtlasConfig.get().tornEdge;
	private int colorGeneration;
	/** Bumped by {@link #clear()} so paints started before it are ignored. */
	private int epoch;
	private int pendingCount;
	private int submitsThisFrame;
	private long submitDeadline;

	public MapTileCache(DimensionAtlas atlas) {
		this.atlas = atlas;
		atlas.clearChangedAreas();
	}

	public DimensionAtlas atlas() {
		return atlas;
	}

	/** Call once per frame before {@link #get}: applies changes and uploads finished regions. */
	public void beginFrame() {
		if (providerGeneration != BiomeTileProviders.generation() || darkMode != Theme.dark() || biomeColors != AtlasConfig.get().biomeColors
			|| (biomeColors && biomeBlend != AtlasConfig.get().biomeBlend) || tornEdge != AtlasConfig.get().tornEdge) {
			// Resource packs, the theme or the map style changed: every region looks different now.
			clear();
			providerGeneration = BiomeTileProviders.generation();
			darkMode = Theme.dark();
			biomeColors = AtlasConfig.get().biomeColors;
			biomeBlend = AtlasConfig.get().biomeBlend;
			tornEdge = AtlasConfig.get().tornEdge;
		}
		atlas.drainChangedAreas(this::onAreaChanged);
		int generation = atlas.surfaceColors().generation();
		if (generation != colorGeneration) {
			// A biome's measured color arrived or changed. Repaint in the background; old images stay up meanwhile.
			colorGeneration = generation;
			if (biomeColors) markAllStale();
		}
		uploadFinished();
		submitsThisFrame = 0;
		submitDeadline = System.nanoTime() + SUBMIT_BUDGET_NANOS;
	}

	/**
	 * The texture for a region, or null if it's unexplored or not painted yet. Queues a repaint if the region is
	 * missing or out of date; an out-of-date region keeps showing its old image until the new one is ready.
	 */
	public @Nullable Identifier get(int step, int regionX, int regionZ) {
		Key key = new Key(step, regionX, regionZ);
		Entry entry = entries.get(key);
		if (entry == null) {
			entry = new Entry();
			entries.put(key, entry);
			trim();
		}
		if (entry.stale && !entry.pending && pendingCount < MAX_PENDING && submitsThisFrame < MAX_SUBMITS_PER_FRAME
			&& (submitsThisFrame == 0 || System.nanoTime() < submitDeadline)) {
			submit(key, entry);
		}
		return entry.texture;
	}

	/**
	 * The painted pixels of a region (ARGB, {@link RegionPainter#REGION_PX} square), or null if it's unexplored or
	 * not painted yet. Like {@link #get} it queues a paint when needed. The array must not be changed. A region that
	 * was painted before anyone asked for its pixels is painted again once, in the background, to get them.
	 */
	public int @Nullable [] pixels(int step, int regionX, int regionZ) {
		get(step, regionX, regionZ);
		Key key = new Key(step, regionX, regionZ);
		Entry entry = entries.get(key);
		if (entry == null) return null;
		keptPixels.put(key, Boolean.TRUE);
		if (!entry.keepPixels) {
			entry.keepPixels = true;
			if (entry.texture != null && entry.pixels == null) {
				if (entry.pending) entry.changedWhilePending = true;
				else entry.stale = true;
			}
			Iterator<Key> it = keptPixels.keySet().iterator();
			while (keptPixels.size() > MAX_KEPT_PIXELS && it.hasNext()) {
				Entry oldest = peek(it.next());
				it.remove();
				if (oldest != null) {
					oldest.keepPixels = false;
					oldest.pixels = null;
				}
			}
		}
		return entry.pixels;
	}

	private void submit(Key key, Entry entry) {
		submitsThisFrame++;
		entry.stale = false;
		TileGrid grid = TileGrid.capture(atlas, key.regionX(), key.regionZ(), key.step(), biomeColors);
		if (grid.isEmpty()) {
			release(entry);
			return;
		}
		Map<TileTexture, int[]> sheets = new IdentityHashMap<>();
		for (TileTexture t : grid.textures()) {
			int[] pixels = TileTextures.pixels(t);
			if (pixels != null) sheets.put(t, pixels);
		}
		entry.pending = true;
		pendingCount++;
		int startedEpoch = epoch;
		boolean dark = darkMode;
		int blend = biomeBlend;
		boolean torn = tornEdge;
		BackgroundWork.PAINTER.execute(() -> {
			byte[] png = null;
			int[] kept = null;
			try {
				byte[] outline = grid.hasColors() ? new byte[RegionPainter.REGION_PX * RegionPainter.REGION_PX] : null;
				int[] pixels = RegionPainter.paint(grid, key.regionX(), key.regionZ(), key.step(), sheets::get, outline, torn);
				// Colored land may reach a few pixels into a neighboring region that has nothing explored (see TornEdge).
				if (pixels == null && torn && grid.hasColors()) pixels = new int[RegionPainter.REGION_PX * RegionPainter.REGION_PX];
				if (pixels != null) {
					if (grid.hasColors()) BiomeColors.apply(pixels, outline, grid, key.regionX(), key.regionZ(), key.step(), dark, blend, torn);
					else if (dark) for (int i = 0; i < pixels.length; i++) pixels[i] = Theme.ink(pixels[i]);
				}
				if (torn) pixels = TornEdge.apply(pixels, grid, key.regionX(), key.regionZ(), key.step(), dark);
				if (pixels != null) {
					png = PngEncoder.encode(pixels, RegionPainter.REGION_PX, RegionPainter.REGION_PX);
					kept = pixels;
				}
			} catch (Throwable t) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't paint map region {}", key, t);
			}
			results.add(new Result(startedEpoch, key, png, png == null ? null : kept));
		});
	}

	private void uploadFinished() {
		long deadline = System.nanoTime() + UPLOAD_BUDGET_NANOS;
		boolean first = true;
		Result result;
		while ((first || System.nanoTime() < deadline) && (result = results.poll()) != null) {
			if (result.epoch() != epoch) continue; // from before a clear(); pendingCount was already reset
			pendingCount--;
			Entry entry = entries.get(result.key());
			if (entry == null) continue; // evicted while painting
			first = false;
			entry.pending = false;
			if (entry.changedWhilePending) {
				entry.changedWhilePending = false;
				entry.stale = true;
			}
			if (result.png() == null) {
				release(entry);
				continue;
			}
			try (InputStream png = new ByteArrayInputStream(result.png())) {
				NativeImage image = NativeImage.read(png);
				if (entry.texture == null) entry.texture = ParchmentAtlas.id("map_region/" + nextTextureId++);
				Identifier id = entry.texture;
				// Registering under an existing id replaces (and frees) the previous texture.
				Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
				entry.pixels = entry.keepPixels ? result.pixels() : null;
			} catch (Exception e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't upload map region {}", result.key(), e);
				release(entry);
			}
		}
	}

	/** A 4x4-chunk cell changed: mark every cached region (at any zoom) that it, or its 2-tile border, touches. */
	private void markAllStale() {
		for (Entry entry : entries.values()) {
			if (entry.pending) entry.changedWhilePending = true;
			else entry.stale = true;
		}
	}

	private void onAreaChanged(long packedCell) {
		int shift = DimensionAtlas.CHANGE_CELL_SHIFT;
		int minChunkX = (int) (packedCell >> 32) << shift;
		int minChunkZ = (int) packedCell << shift;
		int maxChunkX = minChunkX + (1 << shift) - 1, maxChunkZ = minChunkZ + (1 << shift) - 1;
		for (int step : STEPS) {
			int span = RegionPainter.REGION_TILES * step;
			int margin = 2 * step;
			for (int rx = Math.floorDiv(minChunkX - margin, span); rx <= Math.floorDiv(maxChunkX + margin, span); rx++) {
				for (int rz = Math.floorDiv(minChunkZ - margin, span); rz <= Math.floorDiv(maxChunkZ + margin, span); rz++) {
					Entry entry = peek(new Key(step, rx, rz));
					if (entry == null) continue;
					if (entry.pending) entry.changedWhilePending = true;
					else entry.stale = true;
				}
			}
		}
	}

	private @Nullable Entry peek(Key key) {
		// LinkedHashMap.get() in access order would count this as a use; containsKey doesn't, and get only if present.
		return entries.containsKey(key) ? entries.get(key) : null;
	}

	private void trim() {
		Iterator<Map.Entry<Key, Entry>> it = entries.entrySet().iterator();
		while (entries.size() > MAX_ENTRIES && it.hasNext()) {
			Entry oldest = it.next().getValue();
			release(oldest);
			it.remove();
		}
	}

	private void release(Entry entry) {
		entry.pixels = null;
		if (entry.texture != null) {
			Identifier texture = entry.texture;
			entry.texture = null;
			Minecraft minecraft = Minecraft.getInstance();
			// Textures can only be freed on the render thread; from anywhere else, hand the job over to it.
			if (minecraft.isSameThread()) minecraft.getTextureManager().release(texture);
			else minecraft.execute(() -> minecraft.getTextureManager().release(texture));
		}
	}

	public void clear() {
		for (Entry e : entries.values()) release(e);
		entries.clear();
		keptPixels.clear();
		results.clear();
		epoch++;
		pendingCount = 0;
	}

	@Override
	public void close() {
		clear();
	}
}
