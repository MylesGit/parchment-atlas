package io.github.mylesgit.parchmentatlas;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.ChunkScanner;
import io.github.mylesgit.parchmentatlas.data.DeathWatcher;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.data.MapShare;
import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.gui.AtlasScreen;
import io.github.mylesgit.parchmentatlas.gui.AtlasSounds;
import io.github.mylesgit.parchmentatlas.gui.EarlyMap;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.BlockColorSampler;
import io.github.mylesgit.parchmentatlas.render.SheetMasks;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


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
	/** Held, makes the minimap bigger for a moment; unbound by default. */
	public static KeyMapping minimapEnlargeKey;
	/** Your time in the world you're in: who it is and the atlas open for it. A new one starts on every join. */
	private static WorldVisit visit = new WorldVisit();

	/** The death marked since the atlas was last opened, if any; asking clears it, so it's shown once. */
	public static DeathWatcher.@Nullable Notice takeDeathNotice() {
		AtlasSession session = session();
		return session == null ? null : session.deaths().takeNotice();
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** The atlas open for the world you're in; null outside a world. */
	public static @Nullable AtlasSession session() {
		return visit.atlas();
	}

	public static @Nullable AtlasStorage storage() {
		AtlasSession session = session();
		return session == null ? null : session.storage();
	}

	public static Identifier dimensionId(ClientLevel level) {
		return level.dimension().identifier();
	}

	/** Loads the settings and creates the key mapping. Called once by the loader's entry point, before anything else. */
	public static void init() {
		AtlasConfig.load();
		// Dark copies of the art are made again on demand when the theme changes; the map repaints itself.
		Settings.onThemeChange(Theme::clear);
		// Keys are named through InputConstants (GLFW codes on 26.2, SDL from 26.3 on); the 3-argument constructor means
		// "a keyboard key" on both.
		openKey = new KeyMapping("key.parchment_atlas.open", InputConstants.KEY_M, KeyMapping.Category.MISC);
		minimapKey = new KeyMapping("key.parchment_atlas.minimap", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);
		minimapZoomInKey = new KeyMapping("key.parchment_atlas.minimap_zoom_in", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);
		minimapZoomOutKey = new KeyMapping("key.parchment_atlas.minimap_zoom_out", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);
		minimapEnlargeKey = new KeyMapping("key.parchment_atlas.minimap_enlarge", InputConstants.KEY_N, KeyMapping.Category.MISC);
	}

	private static void zoomMinimap(int direction) {
		AtlasConfig config = AtlasConfig.get();
		int before = config.minimapZoom;
		if (!config.minimap) return;
		Settings.MINIMAP_ZOOM.set(config, before + direction);
		if (config.minimapZoom != before) AtlasConfig.save();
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
		leave();
		BiomeTileProviders.clearFallbacks();
		visit.follow(client, client.level);
	}

	/** The game is closing. Saves are written in the background; make sure they finish before it exits. */
	public static void onStopping() {
		leave();
		BackgroundWork.finishSaves();
	}

	/** The client received a chunk. */
	public static void onChunkLoad(ClientLevel level, LevelChunk chunk) {
		// A server network can move you to another world without reconnecting: switch maps before mapping.
		visit.followForChunk(Minecraft.getInstance(), level);
		AtlasStorage storage = storage();
		if (storage == null) return;
		ChunkPos pos = chunk.getPos();
		try {
			DimensionAtlas atlas = storage.getDimension(dimensionId(level));
			TileKey key = ChunkScanner.scan(level, chunk, atlas.surfaceColors());
			if (key != null) atlas.put(pos.x(), pos.z(), key);
		} catch (Exception e) {
			LOGGER.warn("[Parchment Atlas] Couldn't map chunk {}", pos, e);
		}
	}

	/** The end of every client tick. */
	public static void onEndTick(Minecraft client) {
		// Leaving a world is noticed here rather than from the loaders' disconnect events: those can fire on the network
		// thread, and work queued from them for this one can be thrown away while the game disconnects.
		if (session() != null && client.level == null) leave();
		visit.follow(client, client.level);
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
		// Still waiting to learn which world this is: the open atlas may be another world's.
		if (visit.isNew(client.level)) return;
		AtlasSession session = session();
		if (session != null) {
			session.tick();
			EarlyMap.tick(client, session);
			checkForDeath(client, session);
		}
		AtlasStorage storage = storage();
		if (storage != null && client.level != null && client.player != null && AtlasConfig.get().trails > 0) {
			storage.trails().record(dimensionId(client.level), client.player.getX(), client.player.getZ());
		}
	}

	public static @Nullable DimensionAtlas currentDimension() {
		ClientLevel level = Minecraft.getInstance().level;
		AtlasStorage storage = storage();
		if (storage == null || level == null) return null;
		return storage.getDimension(dimensionId(level));
	}

	/** Passes on the death location the game already sends to the client, for death markers (see {@link DeathWatcher}). */
	private static void checkForDeath(Minecraft client, AtlasSession session) {
		if (client.player == null) return;
		GlobalPos death = client.player.getLastDeathLocation().orElse(null);
		DeathWatcher.Death reported = death == null ? null
			: new DeathWatcher.Death(death.dimension().identifier(), death.pos().getX(), death.pos().getY(), death.pos().getZ());
		session.deaths().observe(reported, AtlasConfig.get().deathMarkers, session.storage().markers());
	}

	/** The atlas offered for this world ("This looks like a world you've mapped before"), or null. */
	public static WorldAtlases.@Nullable Entry suggestion() {
		return visit.suggestion();
	}

	/** "Start fresh": keep this world's own atlas, and don't offer that one again. */
	public static void declineSuggestion() {
		visit.declineSuggestion();
	}

	/**
	 * "Use that atlas" (or World Atlases' "Use for this world"): from now on this world opens the atlas in folder
	 * {@code into}. What was explored and marked in the atlas you had open is added to it first, so nothing is lost,
	 * and that atlas stays on disk. Returns false if there's no world open or it's the atlas already in use.
	 */
	public static boolean useAtlas(String into) {
		return visit.useAtlas(into);
	}

	/** Takes back the last {@link #useAtlas}: this world opens its own atlas again. Returns false if there's none. */
	public static boolean undoUseAtlas() {
		return visit.undoUseAtlas();
	}

	/**
	 * World Atlases' "Merge into this world": adds the chunks and markers of the atlas in {@code folder} that this
	 * world's atlas doesn't have. That atlas is left as it was. Returns what was added, or null with no world open.
	 */
	public static MapShare.@Nullable Added mergeIntoCurrent(String folder) {
		return visit.mergeIntoCurrent(folder);
	}

	/** Saves and closes the open atlas, and forgets the world: the next join starts a new visit. */
	private static void leave() {
		visit.close();
		visit = new WorldVisit();
	}
}
