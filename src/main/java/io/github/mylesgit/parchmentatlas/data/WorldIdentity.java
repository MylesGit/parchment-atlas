package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Works out which world the client is in, so each world gets its own atlas folder:
 * <ul>
 * <li>Singleplayer: the world's save-folder name, which is unique even when two worlds share a display name.</li>
 * <li>Multiplayer: the server address plus the world's hashed seed (which the server sends to every client), so a
 *     server with several worlds (lobby + survival, or a network that moves you between servers) keeps separate
 *     maps. Servers that hide the seed fall back to one map per address.</li>
 * </ul>
 * Both details are read by name via reflection: 26.x runs with Mojang's names, and if a name ever changes the mod
 * falls back to the previous behavior instead of failing to load.
 */
public final class WorldIdentity {
	private WorldIdentity() {
	}

	/** The atlas folder name for the world {@code level} belongs to. */
	public static String folderName(Minecraft client, @Nullable ClientLevel level) {
		String name = null;
		try {
			MinecraftServer server = client.getSingleplayerServer();
			if (server != null) {
				String folder = saveFolder(server);
				name = "singleplayer_" + (folder != null ? folder : server.getWorldData().getLevelName());
			} else {
				ServerData data = client.getCurrentServer();
				String address = data != null ? data.ip : "unknown_server";
				Long seed = level == null ? null : hashedSeed(level);
				name = "server_" + address + (seed != null && seed != 0 ? "_w" + Long.toHexString(seed) : "");
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't work out the world name, using a shared folder", e);
		}
		return sanitize(name == null ? "unknown_world" : name);
	}

	static String sanitize(String name) {
		String safe = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
		return safe.length() > 80 ? safe.substring(0, 80) : safe;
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
