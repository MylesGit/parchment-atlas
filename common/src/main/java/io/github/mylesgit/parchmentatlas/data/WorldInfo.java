package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What an atlas folder knows about the world it maps, saved as {@code world.json} next to its markers: a name to show
 * in the World Atlases screen, and every address, world seed and spawn point it has been used for, so the same world is
 * found again when its address, port or save folder changes. Version 1 of the file had no spawn points.
 */
public final class WorldInfo {
	public static final String FILE = "world.json";
	static final int FORMAT = 2;

	/** Shown in World Atlases. Taken from the server list or the world's name until the player renames it. */
	public String name = "";
	/** True once the player has renamed this atlas: joining doesn't overwrite the name then. */
	public boolean customName;
	/** "singleplayer", "server" or "lan". */
	public String kind = "";
	/** Tidied server addresses (see {@link WorldMatcher#normalizeAddress}), or save-folder names in singleplayer. */
	public final Set<String> addresses = new LinkedHashSet<>();
	/** Hashed world seeds (hex) seen with those addresses. Empty when the server hides the seed. */
	public final Set<String> seeds = new LinkedHashSet<>();
	/** Spawn points seen with those addresses (see {@link WorldMatcher.Spawn#key}), for servers that send no seed. */
	public final Set<String> spawns = new LinkedHashSet<>();
	/**
	 * Use this atlas for its addresses whatever seed the server sends: set when the player picks this atlas for a
	 * server whose seed keeps changing (some anti-cheat plugins send a random one on every join).
	 */
	public boolean anySeed;
	/** When the atlas was last used, in milliseconds since 1970; 0 if never recorded. */
	public long lastPlayed;
	/** False only for an atlas the mod started blank and hasn't asked about yet ("Use that atlas?"). */
	public boolean decided = true;
	/** Atlases the player said this world isn't ("Start fresh"), so the question isn't asked again for them. */
	public final Set<String> declined = new LinkedHashSet<>();
	/** Set when this atlas was folded into another one ("Use that atlas"): joining this world opens that one instead. */
	public @Nullable String mergedInto;

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("version", FORMAT);
		o.addProperty("name", name);
		if (customName) o.addProperty("customName", true);
		o.addProperty("kind", kind);
		o.add("addresses", array(addresses));
		o.add("seeds", array(seeds));
		if (!spawns.isEmpty()) o.add("spawns", array(spawns));
		if (anySeed) o.addProperty("anySeed", true);
		o.addProperty("lastPlayed", lastPlayed);
		if (!decided) o.addProperty("decided", false);
		if (!declined.isEmpty()) o.add("declined", array(declined));
		if (mergedInto != null) o.addProperty("mergedInto", mergedInto);
		return o;
	}

	public static WorldInfo fromJson(JsonObject o) {
		WorldInfo info = new WorldInfo();
		info.name = string(o, "name");
		info.customName = bool(o, "customName", false);
		info.kind = string(o, "kind");
		read(o, "addresses", info.addresses);
		read(o, "seeds", info.seeds);
		read(o, "spawns", info.spawns);
		info.anySeed = bool(o, "anySeed", false);
		info.lastPlayed = o.has("lastPlayed") && o.get("lastPlayed").isJsonPrimitive() ? o.get("lastPlayed").getAsLong() : 0;
		info.decided = bool(o, "decided", true);
		read(o, "declined", info.declined);
		String merged = string(o, "mergedInto");
		info.mergedInto = merged.isEmpty() ? null : merged;
		return info;
	}

	/** Reads {@code world.json} from an atlas folder, or null if there is none or it can't be read. */
	public static @Nullable WorldInfo read(Path folder) {
		Path file = folder.resolve(FILE);
		if (!Files.isRegularFile(file)) return null;
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return fromJson(JsonParser.parseReader(reader).getAsJsonObject());
		} catch (Exception e) {
			return null; // only a convenience: the atlas itself is in the other files
		}
	}

	/** Writes {@code world.json} into an atlas folder, through a temp file so a crash keeps the old one. */
	public void write(Path folder) throws IOException {
		Files.createDirectories(folder);
		Path tmp = folder.resolve(FILE + ".tmp");
		Files.writeString(tmp, new GsonBuilder().setPrettyPrinting().create().toJson(toJson()), StandardCharsets.UTF_8);
		Files.move(tmp, folder.resolve(FILE), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	public static String seedHex(long seed) {
		return Long.toHexString(seed);
	}

	private static JsonArray array(Set<String> values) {
		JsonArray a = new JsonArray();
		values.forEach(a::add);
		return a;
	}

	private static void read(JsonObject o, String key, Set<String> into) {
		if (!o.has(key) || !o.get(key).isJsonArray()) return;
		for (JsonElement e : o.getAsJsonArray(key)) if (e.isJsonPrimitive()) into.add(e.getAsString());
	}

	private static String string(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	private static boolean bool(JsonObject o, String key, boolean fallback) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : fallback;
	}
}
