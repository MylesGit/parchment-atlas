package io.github.mylesgit.parchmentatlas;

import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.DeathWatcher;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * The atlas open for the world you're in: its storage, the map textures drawn from it, where you left each
 * dimension's map, and the death watcher that adds its skulls. A session starts when an atlas is opened for a world (joining, or "Use that atlas") and is closed,
 * saving it, when another takes its place or you leave, so nothing in it can outlive its world.
 */
public final class AtlasSession {
	private final AtlasStorage storage;
	/** Pre-rendered map for the dimension last viewed; kept between openings of the atlas. */
	private @Nullable MapTileCache mapCache;
	/** A second cache for the portal overlay (the other dimension's map), so the main map's cache isn't thrown away. */
	private @Nullable MapTileCache overlayCache;
	private int ticksSinceSave;
	/** Where each dimension's map was left, so switching tabs keeps your place and the atlas reopens where you looked. */
	private final Map<Identifier, double[]> mapCenters = new HashMap<>();
	/** Starts over with each atlas, so the death you had before it opened gets no new marker. */
	private final DeathWatcher deaths = new DeathWatcher(ParchmentAtlas.id("custom/skull"));

	AtlasSession(AtlasStorage storage) {
		this.storage = storage;
	}

	/** Death markers for this atlas, from the death location the game reports. */
	public DeathWatcher deaths() {
		return deaths;
	}

	public AtlasStorage storage() {
		return storage;
	}

	/** The map cache for this dimension's atlas, replacing (and freeing) the cache of another dimension. */
	public MapTileCache mapCache(DimensionAtlas atlas) {
		if (mapCache == null || mapCache.atlas() != atlas) {
			if (mapCache != null) mapCache.close();
			mapCache = new MapTileCache(atlas);
		}
		return mapCache;
	}

	/** The portal overlay's map cache, the same way. */
	public MapTileCache overlayCache(DimensionAtlas atlas) {
		if (overlayCache == null || overlayCache.atlas() != atlas) {
			if (overlayCache != null) overlayCache.close();
			overlayCache = new MapTileCache(atlas);
		}
		return overlayCache;
	}

	/** Where the map of {@code dimension} was left, {x, z}, or null if it hasn't been looked at. */
	public double @Nullable [] mapCenter(Identifier dimension) {
		return mapCenters.get(dimension);
	}

	public void rememberMapCenter(Identifier dimension, double x, double z) {
		mapCenters.put(dimension, new double[]{x, z});
	}

	/** Called every tick: saves every few minutes, per the Autosave setting. */
	void tick() {
		if (++ticksSinceSave >= AtlasConfig.get().autosaveMinutes * 60 * 20) {
			ticksSinceSave = 0;
			storage.save();
		}
	}

	/** Saves the atlas and frees its textures. Map textures may only be freed on the render thread. */
	void close() {
		if (overlayCache != null) overlayCache.close();
		if (mapCache != null) mapCache.close();
		overlayCache = null;
		mapCache = null;
		storage.save();
	}
}
