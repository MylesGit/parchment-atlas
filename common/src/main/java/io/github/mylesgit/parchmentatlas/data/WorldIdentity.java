package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.storage.LevelData;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Works out which world the client is in, so each world gets its own atlas folder:
 * <ul>
 * <li>Singleplayer: the world's save-folder name, which is unique even when two worlds share a display name.</li>
 * <li>Multiplayer: the server address plus the world's hashed seed (which the server sends to every client), so a
 *     server with several worlds (lobby + survival, or a network that moves you between servers) keeps separate
 *     maps. Servers that hide the seed fall back to one map per address. From 26.4 on no server sends the seed, and the
 *     world's spawn point is used in its place; two worlds that spawn you at the same spot look alike then. The address is tidied first (see
 *     {@link WorldMatcher#normalizeAddress}): no default port, and none at all for LAN worlds, whose port changes
 *     every time they're opened.</li>
 * </ul>
 * Which folder is actually used is decided by {@link WorldAtlases}, which also finds the world under an old address.
 * Details are read by name via reflection: 26.x runs with Mojang's names, and if a name ever changes the mod
 * falls back to the previous behavior instead of failing to load.
 */
public final class WorldIdentity {
	private WorldIdentity() {
	}

	/** The atlas folder name for the world {@code level} belongs to (before any matching with other atlases). */
	public static String folderName(Minecraft client, @Nullable ClientLevel level) {
		return identify(client, level, level == null ? null : sentSpawn(level)).folder();
	}

	/**
	 * Who the world {@code level} belongs to: kind, tidied address or save folder, seed, spawn point (one of
	 * {@link #sentSpawn} and {@link #spawn}), a name, and its folder.
	 */
	public static WorldMatcher.Identity identify(Minecraft client, @Nullable ClientLevel level, WorldMatcher.@Nullable Spawn spawn) {
		try {
			Long seed = level == null ? null : hashedSeed(level);
			MinecraftServer server = client.getSingleplayerServer();
			if (server != null) {
				// From 26.4 on the client isn't told; it's this computer's own world, so ask the server side.
				if (seed == null) seed = BiomeManager.obfuscateSeed(server.overworld().getSeed());
				String levelName = server.getWorldData().getLevelName();
				String folder = saveFolder(server);
				String key = folder != null ? folder : levelName;
				return new WorldMatcher.Identity(WorldMatcher.Kind.SINGLEPLAYER, key, seed, levelName,
					sanitize("singleplayer_" + key), null);
			}
			ServerData data = client.getCurrentServer();
			String raw = data != null ? data.ip : "unknown_server";
			boolean lan = data != null && isLan(data);
			String address = WorldMatcher.normalizeAddress(raw, lan);
			if (address.isEmpty()) address = "unknown_server";
			String name = data != null && data.name != null && !data.name.isBlank() ? data.name : address;
			String suffix = WorldMatcher.folderSuffix(seed, spawn);
			String folder = sanitize((lan ? "lan_" : "server_") + address + suffix);
			String legacy = sanitize("server_" + raw + suffix);
			return new WorldMatcher.Identity(lan ? WorldMatcher.Kind.LAN : WorldMatcher.Kind.SERVER, address, seed, spawn, name,
				folder, legacy.equals(folder) ? null : legacy);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't work out the world name, using a shared folder", e);
			return new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "unknown_world", null, spawn, "unknown_world", "unknown_world", null);
		}
	}

	/** The world's spawn point, or null while the level still has the game's stand-in for one the server hasn't sent. */
	public static WorldMatcher.@Nullable Spawn sentSpawn(ClientLevel level) {
		return spawn(level).ifSent(dimension(level));
	}

	/** The dimension you're in, as {@link WorldMatcher.Spawn} writes it. */
	public static String dimension(ClientLevel level) {
		return level.dimension().identifier().toString();
	}

	/**
	 * The spawn point the level has now. Servers send it just before the first chunks, so from then on it's the
	 * world's own, even where that happens to be the same spot as the game's stand-in.
	 */
	public static WorldMatcher.Spawn spawn(ClientLevel level) {
		LevelData.RespawnData spawn = level.getRespawnData();
		return new WorldMatcher.Spawn(spawn.dimension().identifier().toString(), spawn.pos().getX(), spawn.pos().getY(), spawn.pos().getZ());
	}

	static String sanitize(String name) {
		return WorldMatcher.sanitize(name);
	}

	/** Whether the server list entry is a LAN world (ServerData.isLan(), or its type() named LAN). */
	private static boolean isLan(ServerData data) {
		try {
			Method isLan = findMethod(data.getClass(), "isLan");
			if (isLan != null) return Boolean.TRUE.equals(isLan.invoke(data));
			Method type = findMethod(data.getClass(), "type");
			if (type != null) {
				Object t = type.invoke(data);
				return t instanceof Enum<?> e && e.name().equals("LAN");
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.debug("[Parchment Atlas] Couldn't tell whether the server is a LAN world", e);
		}
		return false;
	}

	/** The world's folder under saves/, e.g. "New World (1)", or null if it can't be read. */
	private static @Nullable String saveFolder(MinecraftServer server) {
		// MinecraftServer.storageSource (a LevelStorageAccess) has getLevelId(): the folder name.
		try {
			Field field = findField(server.getClass(), "storageSource");
			if (field != null) {
				field.setAccessible(true);
				Object access = field.get(server);
				Method getLevelId = access.getClass().getMethod("getLevelId");
				Object id = getLevelId.invoke(access);
				if (id instanceof String s && !s.isBlank()) return s;
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.debug("[Parchment Atlas] Couldn't read the save folder name", e);
		}
		return null;
	}

	/** The hashed world seed the server sent with the world (BiomeManager.biomeZoomSeed), or null. */
	static @Nullable Long hashedSeed(ClientLevel level) {
		try {
			Method getBiomeManager = findMethod(level.getClass(), "getBiomeManager");
			if (getBiomeManager == null) return null;
			Object biomeManager = getBiomeManager.invoke(level);
			Field seed = findField(biomeManager.getClass(), "biomeZoomSeed");
			if (seed == null) return null;
			seed.setAccessible(true);
			return seed.getLong(biomeManager);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.debug("[Parchment Atlas] Couldn't read the world seed hash", e);
			return null;
		}
	}

	private static @Nullable Field findField(Class<?> type, String name) {
		for (Class<?> c = type; c != null; c = c.getSuperclass()) {
			try {
				return c.getDeclaredField(name);
			} catch (NoSuchFieldException ignored) {
			}
		}
		return null;
	}

	private static @Nullable Method findMethod(Class<?> type, String name) {
		for (Class<?> c = type; c != null; c = c.getSuperclass()) {
			for (Method m : c.getDeclaredMethods()) {
				if (m.getName().equals(name) && m.getParameterCount() == 0) {
					m.setAccessible(true);
					return m;
				}
			}
		}
		return null;
	}
}
