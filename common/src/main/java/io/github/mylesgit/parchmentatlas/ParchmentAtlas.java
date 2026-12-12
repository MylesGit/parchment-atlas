package io.github.mylesgit.parchmentatlas;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.ChunkScanner;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.data.MapShare;
import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.data.WorldIdentity;
import io.github.mylesgit.parchmentatlas.data.WorldMatcher;
import com.google.gson.JsonObject;
import io.github.mylesgit.parchmentatlas.gui.AtlasScreen;
import io.github.mylesgit.parchmentatlas.gui.AtlasSounds;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.BlockColorSampler;
import io.github.mylesgit.parchmentatlas.render.SheetMasks;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * The mod's shared core. Everything in this mod runs on the client: chunks are mapped as the client receives them,
 * and the map and markers are saved in the game folder, never sent to a server.
 *
 * <p>Each loader's entry point (ParchmentAtlasFabric, ParchmentAtlasNeoForge) calls {@link #init()} once, registers
 * {@link #openKey} and {@link #reloadListener()}, and forwards its events to the {@code on...} methods here.
 */
public class ParchmentAtlas {
	public static final String MOD_ID = "parchment_atlas";
	public static final Logger LOGGER = LoggerFactory.getLogger("Parchment Atlas");

	public static KeyMapping openKey;
	/** Shows or hides the minimap. Not bound until the player picks a key. */
	public static KeyMapping minimapKey;
	/** Zoom the minimap in and out without opening the settings; unbound by default. */
	public static KeyMapping minimapZoomInKey, minimapZoomOutKey;
	private static @Nullable AtlasStorage storage;
	/** The level object the current storage was chosen for; a different one means the world may have changed. */
	private static @Nullable ClientLevel storageLevel;
	/** Who the world the current storage was picked for is (address, seed, ...); null before joining. */
	private static WorldMatcher.@Nullable Identity identity;
	/**
	 * An atlas that looks like this world's (same seed, or same address) while this world's own atlas is new: the
	 * atlas asks "Use that atlas?" until the player answers. Null when there's nothing to ask.
	 */
	private static @Nullable String suggestion;
	/** The last "Use that atlas", so its notice can take it back. */
	private static @Nullable Adopted lastAdopted;

	/** {@code fromStorage} is kept in memory, so undoing right away doesn't read files a background save is writing. */
	private record Adopted(AtlasStorage fromStorage, String into, @Nullable JsonObject intoBefore) {
		String from() {
			return fromStorage.key();
		}
	}

	/** Pre-rendered map for the dimension last viewed; kept between openings of the atlas. */
	private static @Nullable MapTileCache mapCache;
	/** A second cache for the portal overlay (the other dimension's map), so the main map's cache isn't thrown away. */
	private static @Nullable MapTileCache overlayCache;
	private static int ticksSinceSave;
	/** The last death location the client knew about; a change means the player just died. */
	private static @Nullable GlobalPos lastDeath;
	/** Death location already known when joining (an old death): recorded without adding a marker. */
	private static boolean deathKnown;
	/** A death marked since the atlas was last opened, for the "you died here" notice. */
	private static @Nullable DeathNotice pendingDeath;

	/** Where a new death marker went, so the atlas can offer to take you there. */
	public record DeathNotice(Identifier dimension, Marker marker) {
	}

	/** The death marked since the atlas was last opened, if any; asking clears it, so it's shown once. */
	public static @Nullable DeathNotice takeDeathNotice() {
		DeathNotice notice = pendingDeath;
		pendingDeath = null;
		return notice;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	public static @Nullable AtlasStorage storage() {
		return storage;
	}

	public static Identifier dimensionId(ClientLevel level) {
		return level.dimension().identifier();
	}

	/** Loads the settings and creates the key mapping. Called once by the loader's entry point, before anything else. */
	public static void init() {
		AtlasConfig.load();
		// Keys are named through InputConstants (GLFW codes on 26.2, SDL on 26.3); the 3-argument constructor means
		// "a keyboard key" on both.
		openKey = new KeyMapping("key.parchment_atlas.open", InputConstants.KEY_M, KeyMapping.Category.MISC);
		minimapKey = new KeyMapping("key.parchment_atlas.minimap", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);
		minimapZoomInKey = new KeyMapping("key.parchment_atlas.minimap_zoom_in", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);
		minimapZoomOutKey = new KeyMapping("key.parchment_atlas.minimap_zoom_out", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);
	}

	private static void zoomMinimap(int direction) {
		AtlasConfig config = AtlasConfig.get();
		int zoom = Math.max(0, Math.min(AtlasConfig.MINIMAP_ZOOMS.length - 1, config.minimapZoom + direction));
		if (zoom == config.minimapZoom || !config.minimap) return;
		config.minimapZoom = zoom;
		AtlasConfig.save();
	}

	/** Reloads the atlas's textures and biome tiles when resource packs change. The loader registers it. */
	public static ResourceManagerReloadListener reloadListener() {
		return manager -> {
			try {
				TileTextures.reload(manager);
				BiomeTileProviders.reload(manager);
				MarkerTextures.reload(manager);
				BlockColorSampler.clear();
				SheetMasks.clear();
				Theme.clear();
			} catch (Exception e) {
				LOGGER.error("[Parchment Atlas] Failed to load atlas resources", e);
			}
		};
	}

	/** Joined a world or server. */
	public static void onJoin(Minecraft client) {
		saveAndClose();
		storageLevel = null;
		identity = null;
		suggestion = null;
		lastAdopted = null;
		BiomeTileProviders.clearFallbacks();
		ensureStorage(client, client.level);
	}

	/**
	 * Left a world or server. This can fire on the network thread (e.g. leaving a singleplayer world), but map
	 * textures may only be freed on the render thread, and chunks are mapped there too; so the cleanup runs there.
	 */
	public static void onDisconnect(Minecraft client) {
		client.execute(ParchmentAtlas::saveAndClose);
	}

	/** The game is closing. Saves are written in the background; make sure they finish before it exits. */
	public static void onStopping() {
		saveAndClose();
		BackgroundWork.finishSaves();
	}

	/** The client received a chunk. */
	public static void onChunkLoad(ClientLevel level, LevelChunk chunk) {
		// A server network can move you to another world without reconnecting: switch maps before mapping.
		ensureStorage(Minecraft.getInstance(), level);
		if (storage == null) return;
		ChunkPos pos = chunk.getPos();
		try {
			DimensionAtlas atlas = storage.getDimension(dimensionId(level));
			TileKey key = ChunkScanner.scan(level, pos.x(), pos.z(), atlas.surfaceColors());
			if (key != null) atlas.put(pos.x(), pos.z(), key);
		} catch (Exception e) {
			LOGGER.warn("[Parchment Atlas] Couldn't map chunk {}", pos, e);
		}
	}

	/** The end of every client tick. */
	public static void onEndTick(Minecraft client) {
		if (client.level != null && client.level != storageLevel && storage != null) ensureStorage(client, client.level);
		while (openKey.consumeClick()) {
			if (client.level != null && client.player != null && client.gui.screen() == null) {
				client.gui.setScreen(new AtlasScreen());
				AtlasSounds.open();
			}
		}
		if (AtlasScreen.takeOpenRequest() && client.level != null && client.player != null) client.gui.setScreen(new AtlasScreen());
		while (minimapKey.consumeClick()) {
			AtlasConfig.get().minimap = !AtlasConfig.get().minimap;
			AtlasConfig.save();
		}
		// MINIMAP_ZOOMS runs from closest (index 0) to farthest.
		while (minimapZoomInKey.consumeClick()) zoomMinimap(-1);
		while (minimapZoomOutKey.consumeClick()) zoomMinimap(1);
		if (storage != null && ++ticksSinceSave >= AtlasConfig.get().autosaveMinutes * 60 * 20) {
			ticksSinceSave = 0;
			storage.save();
		}
		checkForDeath(client);
		if (storage != null && client.level != null && client.player != null && AtlasConfig.get().trails > 0) {
			storage.trails().record(dimensionId(client.level), client.player.getX(), client.player.getZ());
		}
	}

	/** The map cache for this dimension's atlas, replacing (and freeing) the cache of another dimension. */
	public static MapTileCache mapCache(DimensionAtlas atlas) {
		if (mapCache == null || mapCache.atlas() != atlas) {
			if (mapCache != null) mapCache.close();
			mapCache = new MapTileCache(atlas);
		}
		return mapCache;
	}

	public static MapTileCache overlayCache(DimensionAtlas atlas) {
		if (overlayCache == null || overlayCache.atlas() != atlas) {
			if (overlayCache != null) overlayCache.close();
			overlayCache = new MapTileCache(atlas);
		}
		return overlayCache;
	}

	public static @Nullable DimensionAtlas currentDimension() {
		ClientLevel level = Minecraft.getInstance().level;
		if (storage == null || level == null) return null;
		return storage.getDimension(dimensionId(level));
	}

	/** Adds a skull marker where the player died, using the death location the game already sends to the client. */
	private static void checkForDeath(Minecraft client) {
		if (storage == null || client.player == null) return;
		GlobalPos death = client.player.getLastDeathLocation().orElse(null);
		if (!deathKnown) {
			// The first value after joining is a death from an earlier session; don't re-add a marker the
			// player may have deleted.
			lastDeath = death;
			deathKnown = true;
			return;
		}
		if (death == null || death.equals(lastDeath)) return;
		lastDeath = death;
		AtlasConfig.DeathMarkers setting = AtlasConfig.get().deathMarkers;
		if (setting == AtlasConfig.DeathMarkers.OFF) return;
		if (setting == AtlasConfig.DeathMarkers.LATEST) storage.removeDeathMarkers();
		// Blank label: it's shown as "Died here" in whatever language the game is in when you look at it.
		Marker marker = new Marker(death.pos().getX(), death.pos().getZ(), id("custom/skull"), "", false, true).withY(death.pos().getY());
		storage.addMarker(death.dimension().identifier(), marker);
		pendingDeath = new DeathNotice(death.dimension().identifier(), marker);
	}

	/**
	 * Makes sure the open atlas belongs to the world {@code level} is in. Cheap when nothing changed: the world is
	 * only re-identified when the client's level object changes (joining, changing dimension, or a server network
	 * sending you to another world), and the atlas folders are only looked through when the world is a different one.
	 */
	private static void ensureStorage(Minecraft client, @Nullable ClientLevel level) {
		if (level == null || (level == storageLevel && storage != null)) return;
		storageLevel = level;
		WorldMatcher.Identity id = WorldIdentity.identify(client, level);
		if (storage != null && id.equals(identity)) return; // same world, e.g. a new dimension
		identity = id;
		Path root = AtlasStorage.root();
		String folder = id.folder();
		String suggested = null;
		try {
			WorldMatcher.Resolution resolution = WorldMatcher.resolve(id, WorldAtlases.scan(root));
			folder = resolution.folder();
			suggested = resolution.suggestion();
			WorldAtlases.recordUse(root, id, folder, suggested != null);
		} catch (Exception e) {
			LOGGER.warn("[Parchment Atlas] Couldn't look through the saved atlases; using this world's own folder", e);
		}
		suggestion = suggested;
		lastAdopted = null;
		if (storage != null && storage.key().equals(folder)) return;
		saveAndClose();
		storage = AtlasStorage.open(folder);
		deathKnown = false;
		pendingDeath = null;
		LOGGER.info("[Parchment Atlas] Using atlas folder {}", storage.folder());
	}

	/** The atlas offered for this world ("This looks like a world you've mapped before"), or null. */
	public static WorldAtlases.@Nullable Entry suggestion() {
		if (suggestion == null || storage == null) return null;
		WorldAtlases.Entry entry = WorldAtlases.entry(AtlasStorage.root(), suggestion);
		if (entry == null) suggestion = null;
		return entry;
	}

	/** "Start fresh": keep this world's own atlas, and don't offer that one again. */
	public static void declineSuggestion() {
		if (storage != null && suggestion != null) WorldAtlases.decline(AtlasStorage.root(), storage.key(), suggestion);
		suggestion = null;
	}

	/**
	 * "Use that atlas" (or World Atlases' "Use for this world"): from now on this world opens the atlas in folder
	 * {@code into}. What was explored and marked in the atlas you had open is added to it first, so nothing is lost,
	 * and that atlas stays on disk. Returns false if there's no world open or it's the atlas already in use.
	 */
	public static boolean useAtlas(String into) {
		AtlasStorage from = storage;
		WorldMatcher.Identity id = identity;
		if (from == null || id == null || into.equals(from.key())) return false;
		Path root = AtlasStorage.root();
		from.save();
		AtlasStorage target = AtlasStorage.open(into);
		target.mergeFrom(from);
		JsonObject before = WorldAtlases.adopt(root, id, from.key(), into);
		lastAdopted = new Adopted(from, into, before);
		suggestion = null;
		replaceStorage(target);
		LOGGER.info("[Parchment Atlas] This world now uses atlas folder {}", target.folder());
		return true;
	}

	/** Takes back the last {@link #useAtlas}: this world opens its own atlas again. Returns false if there's none. */
	public static boolean undoUseAtlas() {
		Adopted adopted = lastAdopted;
		if (adopted == null || storage == null || !storage.key().equals(adopted.into())) return false;
		WorldAtlases.undoAdopt(AtlasStorage.root(), adopted.from(), adopted.into(), adopted.intoBefore());
		lastAdopted = null;
		replaceStorage(adopted.fromStorage());
		return true;
	}

	/**
	 * World Atlases' "Merge into this world": adds the chunks and markers of the atlas in {@code folder} that this
	 * world's atlas doesn't have. That atlas is left as it was. Returns what was added, or null with no world open.
	 */
	public static MapShare.@Nullable Added mergeIntoCurrent(String folder) {
		if (storage == null || folder.equals(storage.key())) return null;
		MapShare.Added added = storage.mergeFrom(AtlasStorage.open(folder));
		storage.save();
		return added;
	}

	/** Swaps the open atlas for another (saving the old one), keeping the world and the player's state. */
	private static void replaceStorage(AtlasStorage next) {
		ClientLevel level = storageLevel;
		saveAndClose();
		storage = next;
		storageLevel = level;
		next.save();
	}

	private static void saveAndClose() {
		if (overlayCache != null) {
			overlayCache.close();
			overlayCache = null;
		}
		if (mapCache != null) {
			mapCache.close();
			mapCache = null;
		}
		if (storage != null) {
			storage.save();
			storage = null;
		}
		ticksSinceSave = 0;
	}
}
