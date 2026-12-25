package io.github.mylesgit.parchmentatlas.render;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.BackgroundWork;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Keeps the map as pre-rendered region textures (16x16 tiles each) so a frame draws one quad per region instead of
 * four per tile.
 * <ul>
 * <li>Regions are painted on background threads from a snapshot of their tiles ({@link TileGrid}); the main thread
 *     only takes the snapshot and uploads the finished image, within a small time budget per frame.</li>
 * <li>When chunks change, only the regions touching them are repainted. {@link RegionImages} keeps track of which.</li>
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
	private static int nextTextureId;

	/** Everything that changes how every region looks: the tile art and biome files loaded, and the map style. */
	private record Look(int tiles, RegionArt.Style style) {
		static Look current() {
			return new Look(BiomeTileProviders.generation(), RegionArt.Style.current());
		}
	}

	/** A painted region on the graphics card, with its pixels (ARGB, {@link RegionPainter#REGION_PX} square) if they're kept. */
	private record Painted(Identifier texture, int @Nullable [] pixels) {
	}

	/** A finished paint: the region's pixels and the image made from them, or null for both if there's nothing to show. */
	private record Result(RegionImages.Paint paint, @Nullable NativeImage image, int @Nullable [] pixels) {
		/** Frees the image of a result nobody wants. Images live outside Java's memory, so nothing else would. */
		void discard() {
			if (image != null) image.close();
		}
	}

	/**
	 * How many regions keep a copy of their pixels in memory for {@link #pixels} (256 KiB each). The round minimap
	 * shows at most four regions at once and asks for the ring around them, so this covers it with room to spare.
	 */
	private static final int MAX_KEPT_PIXELS = 24;

	private final DimensionAtlas atlas;
	private final DimensionAtlas.Changes changes;
	private final RegionImages<Painted> regions = new RegionImages<>(MAX_ENTRIES, MAX_PENDING, MapTileCache::release);
	private final ConcurrentLinkedQueue<Result> results = new ConcurrentLinkedQueue<>();
	/** The regions that keep their pixels, least recently asked for first. */
	private final LinkedHashMap<RegionImages.Key, Boolean> keptPixels = new LinkedHashMap<>(32, 0.75F, true);
	private Look look = Look.current();
	private volatile boolean closed;
	private int submitsThisFrame;
	private long submitDeadline;

	public MapTileCache(DimensionAtlas atlas) {
		this.atlas = atlas;
		this.changes = atlas.followChanges();
	}

	public DimensionAtlas atlas() {
		return atlas;
	}

	/** Call once per frame before {@link #get}: applies changes and uploads finished regions. */
	public void beginFrame() {
		look = Look.current();
		regions.update(look, atlas.surfaceColors().generation(), look.style().colors(), changes);
		uploadFinished();
		submitsThisFrame = 0;
		submitDeadline = System.nanoTime() + SUBMIT_BUDGET_NANOS;
	}

	/**
	 * The texture for a region, or null if it's unexplored or not painted yet. Queues a repaint if the region is
	 * missing or out of date; an out-of-date region keeps showing its old image until the new one is ready.
	 */
	public @Nullable Identifier get(int step, int regionX, int regionZ) {
		Painted image = image(new RegionImages.Key(step, regionX, regionZ));
		return image == null ? null : image.texture();
	}

	/** Whether any region is being painted now. */
	public boolean painting() {
		return regions.painting();
	}

	/**
	 * Has a region that was never painted painted before anyone looks at it, and keeps one that's ready from being
	 * dropped. True if it needed painting.
	 */
	public boolean prepare(int step, int regionX, int regionZ) {
		RegionImages.Key key = new RegionImages.Key(step, regionX, regionZ);
		if (regions.get(key) != null) return false;
		RegionImages.Paint paint = regions.start(key);
		if (paint == null) return false; // nothing to show there
		submit(paint);
		return true;
	}

	private @Nullable Painted image(RegionImages.Key key) {
		regions.get(key);
		if (submitsThisFrame < MAX_SUBMITS_PER_FRAME && (submitsThisFrame == 0 || System.nanoTime() < submitDeadline)) {
			RegionImages.Paint paint = regions.start(key);
			if (paint != null) submit(paint);
		}
		return regions.peekImage(key);
	}

	/**
	 * The painted pixels of a region (ARGB, {@link RegionPainter#REGION_PX} square), or null if it's unexplored or
	 * not painted yet. Like {@link #get} it queues a paint when needed. The array must not be changed. A region that
	 * was painted before anyone asked for its pixels is painted again once, in the background, to get them.
	 */
	public int @Nullable [] pixels(int step, int regionX, int regionZ) {
		RegionImages.Key key = new RegionImages.Key(step, regionX, regionZ);
		if (keptPixels.put(key, Boolean.TRUE) == null) {
			Painted painted = regions.peekImage(key);
			if (painted != null && painted.pixels() == null) regions.repaint(key);
			Iterator<RegionImages.Key> it = keptPixels.keySet().iterator();
			while (keptPixels.size() > MAX_KEPT_PIXELS && it.hasNext()) {
				RegionImages.Key oldest = it.next();
				it.remove();
				Painted image = regions.peekImage(oldest);
				if (image != null) regions.put(oldest, new Painted(image.texture(), null));
			}
		}
		Painted image = image(key);
		return image == null ? null : image.pixels();
	}

	private void submit(RegionImages.Paint paint) {
		submitsThisFrame++;
		RegionImages.Key key = paint.key();
		RegionArt.Job job = RegionArt.capture(atlas, key.regionX(), key.regionZ(), key.step(), look.style());
		if (job == null) {
			if (regions.accept(paint)) regions.put(key, null);
			return;
		}
		BackgroundWork.PAINTERS.execute(() -> {
			if (closed) return;
			NativeImage image = null;
			int[] pixels = null;
			try {
				pixels = job.paint();
				if (pixels != null) image = Pixels.image(pixels, RegionPainter.REGION_PX, RegionPainter.REGION_PX);
			} catch (Throwable t) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't paint map region {}", key, t);
			}
			results.add(new Result(paint, image, image == null ? null : pixels));
			if (closed) discardResults(); // closed while this was painting: nobody will come for it
		});
	}

	private void discardResults() {
		for (Result result = results.poll(); result != null; result = results.poll()) result.discard();
	}

	private void uploadFinished() {
		long deadline = System.nanoTime() + UPLOAD_BUDGET_NANOS;
		boolean first = true;
		Result result;
		while ((first || System.nanoTime() < deadline) && (result = results.poll()) != null) {
			if (!regions.accept(result.paint())) {
				result.discard();
				continue;
			}
			first = false;
			RegionImages.Key key = result.paint().key();
			if (result.image() == null) {
				regions.put(key, null);
				continue;
			}
			try {
				Painted previous = regions.peekImage(key);
				Identifier id = previous != null ? previous.texture() : ParchmentAtlas.id("map_region/" + nextTextureId++);
				// Registering under an existing id replaces (and frees) the previous texture.
				GuiTexture.register(id, result.image());
				regions.put(key, new Painted(id, keptPixels.containsKey(key) ? result.pixels() : null));
			} catch (Exception e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't upload map region {}", key, e);
				regions.put(key, null);
			}
		}
	}

	private static void release(Painted image) {
		Identifier texture = image.texture();
		Minecraft minecraft = Minecraft.getInstance();
		// Textures can only be freed on the render thread; from anywhere else, hand the job over to it.
		if (minecraft.isSameThread()) GuiTexture.release(texture);
		else minecraft.execute(() -> GuiTexture.release(texture));
	}

	@Override
	public void close() {
		closed = true;
		discardResults();
		changes.close();
		regions.clear();
		keptPixels.clear();
	}
}
