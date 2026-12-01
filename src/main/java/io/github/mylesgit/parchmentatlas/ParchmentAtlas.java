package io.github.mylesgit.parchmentatlas;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.ChunkScanner;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.data.WorldIdentity;
import io.github.mylesgit.parchmentatlas.gui.AtlasScreen;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.BlockColorSampler;
import io.github.mylesgit.parchmentatlas.render.SheetMasks;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint. Everything in this mod runs on the client: chunks are mapped as the client
 * receives them, and the map and markers are saved in the game folder, never sent to a server.
 */
public class ParchmentAtlas implements ClientModInitializer {
	public static final String MOD_ID = "parchment_atlas";
	public static final Logger LOGGER = LoggerFactory.getLogger("Parchment Atlas");

	public static KeyMapping openKey;
	private static @Nullable AtlasStorage storage;
	/** The level object the current storage was chosen for; a different one means the world may have changed. */
	private static @Nullable ClientLevel storageLevel;
	/** Pre-rendered map for the dimension last viewed; kept between openings of the atlas. */
	private static @Nullable MapTileCache mapCache;
	/** A second cache for the portal overlay (the other dimension's map), so the main map's cache isn't thrown away. */
	private static @Nullable MapTileCache overlayCache;
	private static int ticksSinceSave;
	/** The last death location the client knew about; a change means the player just died. */
	private static @Nullable GlobalPos lastDeath;
	/** Death location already known when joining (an old death): recorded without adding a marker. */
	private static boolean deathKnown;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	public static @Nullable AtlasStorage storage() {
		return storage;
	}

	public static Identifier dimensionId(ClientLevel level) {
		return level.dimension().identifier();
	}

	@Override
	public void onInitializeClient() {
		AtlasConfig.load();
		// Keys are named through InputConstants (GLFW codes on 26.2, SDL on 26.3); the 3-argument constructor means
		// "a keyboard key" on both.
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.parchment_atlas.open", InputConstants.KEY_M, KeyMapping.Category.MISC));

		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(id("atlas_textures"),
			(ResourceManagerReloadListener) manager -> {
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
			});

		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
			saveAndClose();
			storageLevel = null;
			BiomeTileProviders.clearFallbacks();
			ensureStorage(client, client.level);
		});
		// DISCONNECT can fire on the network thread (e.g. leaving a singleplayer world), but map textures may only be
		// freed on the render thread, and chunks are mapped there too; so do the cleanup on the main thread.
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(ParchmentAtlas::saveAndClose));
		// Saves are written in the background; make sure they finish before the game exits.
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			saveAndClose();
			BackgroundWork.finishSaves();
		});

		ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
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
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.level != null && client.level != storageLevel && storage != null) ensureStorage(client, client.level);
			while (openKey.consumeClick()) {
				if (client.level != null && client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new AtlasScreen());
				}
			}
			if (storage != null && ++ticksSinceSave >= AtlasConfig.get().autosaveMinutes * 60 * 20) {
				ticksSinceSave = 0;
				storage.save();
			}
			checkForDeath(client);
			if (storage != null && client.level != null && client.player != null && AtlasConfig.get().trails > 0) {
				storage.trails().record(dimensionId(client.level), client.player.getX(), client.player.getZ());
			}
		});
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
		storage.addMarker(death.dimension().identifier(),
			new Marker(death.pos().getX(), death.pos().getZ(), id("custom/skull"), "", 0x474F52, true));
	}

	/**
	 * Makes sure the open atlas belongs to the world {@code level} is in. Cheap when nothing changed: the world is
	 * only re-identified when the client's level object changes (joining, changing dimension, or a server network
	 * sending you to another world).
	 */
	private static void ensureStorage(Minecraft client, @Nullable ClientLevel level) {
		if (level == null || (level == storageLevel && storage != null)) return;
		storageLevel = level;
		String key = WorldIdentity.folderName(client, level);
		if (storage != null && storage.key().equals(key)) return; // same world, e.g. a new dimension
		saveAndClose();
		storage = AtlasStorage.forWorld(client, level);
		deathKnown = false;
		LOGGER.info("[Parchment Atlas] Using atlas folder {}", storage.folder());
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
