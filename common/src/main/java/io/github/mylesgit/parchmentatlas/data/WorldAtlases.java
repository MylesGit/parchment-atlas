package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every atlas saved on this computer ({@code .minecraft/parchment_atlas/<folder>/}), for the World Atlases screen and
 * for finding a world again under a new address (see {@link WorldMatcher}). Reads and writes only the small
 * {@code world.json} of each folder; the maps and markers themselves are handled by {@link AtlasStorage}.
 */
public final class WorldAtlases {
	/** Folders in the atlas root that aren't atlases. */
	private static final List<String> NOT_ATLASES = List.of("exports");

	private WorldAtlases() {
	}

	/** An atlas folder as World Atlases lists it. */
	public record Entry(String folder, WorldInfo info, int markers, boolean hasMap, long lastPlayed) {
		/** The name to show: the saved one, or one made from the folder name for atlases from older versions. */
		public String displayName() {
			return info.name.isBlank() ? nameFromFolder(folder) : info.name;
		}

		/** The address or save folder to show under the name. */
		public String place() {
			if (!info.addresses.isEmpty()) return info.addresses.iterator().next();
			return nameFromFolder(folder);
		}

		public boolean singleplayer() {
			return info.kind.equals(WorldMatcher.Kind.SINGLEPLAYER.id()) || info.kind.isEmpty() && folder.startsWith("singleplayer_");
		}
	}

	/** Every atlas folder with what's in it, for {@link WorldMatcher#resolve}. */
	public static Map<String, WorldMatcher.Candidate> scan(Path root) {
		Map<String, WorldMatcher.Candidate> out = new LinkedHashMap<>();
		for (Path dir : folders(root)) {
			out.put(dir.getFileName().toString(), new WorldMatcher.Candidate(WorldInfo.read(dir), hasData(dir), lastModified(dir)));
		}
		return out;
	}

	/** The atlases to list, most recently played first. Atlases folded into another one aren't listed. */
	public static List<Entry> list(Path root) {
		List<Entry> out = new ArrayList<>();
		for (Path dir : folders(root)) {
			WorldInfo info = WorldInfo.read(dir);
			if (info == null) info = new WorldInfo();
			if (info.mergedInto != null) continue;
			long played = info.lastPlayed > 0 ? info.lastPlayed : lastModified(dir);
			out.add(new Entry(dir.getFileName().toString(), info, countMarkers(dir), hasMap(dir), played));
		}
		out.sort(Comparator.comparingLong(Entry::lastPlayed).reversed());
		return out;
	}

	/** The entry for one folder (e.g. a suggestion), or null if it isn't an atlas. */
	public static @Nullable Entry entry(Path root, String folder) {
		Path dir = root.resolve(folder);
		if (!isAtlasFolder(dir)) return null;
		WorldInfo info = WorldInfo.read(dir);
		if (info == null) info = new WorldInfo();
		return new Entry(folder, info, countMarkers(dir), hasMap(dir), info.lastPlayed > 0 ? info.lastPlayed : lastModified(dir));
	}

	/**
	 * Notes in the world's atlas folder that it was used just now, under this address, seed and spawn point. A folder that didn't
	 * exist yet stays "not decided" while {@code asking} (there's an atlas to offer for it); otherwise it's settled, so
	 * atlases made later are never offered for it.
	 */
	public static void recordUse(Path root, WorldMatcher.Identity id, String folder, boolean asking) {
		Path dir = root.resolve(folder);
		WorldInfo info = WorldInfo.read(dir);
		if (info == null) {
			info = new WorldInfo();
			// An atlas from an older version already has a map: it's this world's, nothing to ask.
			info.decided = hasData(dir);
		}
		if (!info.customName && !id.name().isBlank() && folder.equals(id.folder())) info.name = id.name();
		if (info.name.isBlank()) info.name = id.name();
		if (info.kind.isEmpty() || folder.equals(id.folder())) info.kind = id.kind().id();
		addTo(info, id);
		info.lastPlayed = System.currentTimeMillis();
		if (!asking) info.decided = true;
		write(dir, info);
	}

	/** Adds where and how this world was seen (address, seed, spawn point) to what an atlas goes by. */
	private static void addTo(WorldInfo info, WorldMatcher.Identity id) {
		info.addresses.add(id.address());
		if (id.seedHex() != null && id.seed() != 0) info.seeds.add(id.seedHex());
		if (id.spawn() != null) info.spawns.add(id.spawn().key());
	}

	/** "Start fresh": this world isn't the suggested one, so don't ask about it again. */
	public static void decline(Path root, String folder, String suggestion) {
		Path dir = root.resolve(folder);
		WorldInfo info = WorldInfo.read(dir);
		if (info == null) info = new WorldInfo();
		info.declined.add(suggestion);
		info.decided = true;
		write(dir, info);
	}

	/**
	 * "Use that atlas": from now on this world opens {@code into}. Its address, seed and spawn point are added to that atlas, and
	 * this world's own folder is marked as folded into it (it stays on disk). Returns {@code into}'s world.json as it
	 * was, so {@link #undoAdopt} can put it back.
	 */
	public static @Nullable JsonObject adopt(Path root, WorldMatcher.Identity id, String from, String into) {
		Path target = root.resolve(into);
		WorldInfo info = WorldInfo.read(target);
		JsonObject before = info == null ? null : info.toJson();
		if (info == null) info = new WorldInfo();
		// The same address with another seed: the server changes its seed (anti-cheat), so match on the address alone.
		if (info.addresses.contains(id.address()) && id.seedHex() != null && !info.seeds.isEmpty() && !info.seeds.contains(id.seedHex())) {
			info.anySeed = true;
		}
		addTo(info, id);
		info.lastPlayed = System.currentTimeMillis();
		if (info.name.isBlank()) info.name = id.name();
		write(target, info);

		if (!from.equals(into)) {
			Path own = root.resolve(from);
			WorldInfo mine = WorldInfo.read(own);
			if (mine == null) mine = new WorldInfo();
			mine.mergedInto = into;
			mine.decided = true;
			write(own, mine);
		}
		return before;
	}

	/** Takes back {@link #adopt}: the world opens its own atlas again, and won't ask about {@code into} again. */
	public static void undoAdopt(Path root, String from, String into, @Nullable JsonObject intoBefore) {
		if (intoBefore != null) write(root.resolve(into), WorldInfo.fromJson(intoBefore));
		else {
			try {
				Files.deleteIfExists(root.resolve(into).resolve(WorldInfo.FILE)); // it had none before
			} catch (IOException ignored) {
			}
		}
		Path own = root.resolve(from);
		WorldInfo mine = WorldInfo.read(own);
		if (mine == null) mine = new WorldInfo();
		mine.mergedInto = null;
		mine.decided = true;
		mine.declined.add(into);
		write(own, mine);
	}

	public static void rename(Path root, String folder, String name) {
		Path dir = root.resolve(folder);
		WorldInfo info = WorldInfo.read(dir);
		if (info == null) info = new WorldInfo();
		info.name = name.strip();
		info.customName = !info.name.isEmpty();
		write(dir, info);
	}

	/** "Survival" from "server_play.example.com_w1f3", for atlases saved before world.json. */
	static String nameFromFolder(String folder) {
		String name = folder;
		for (String prefix : new String[]{"singleplayer_", "server_", "lan_"}) {
			if (name.startsWith(prefix)) {
				name = name.substring(prefix.length());
				break;
			}
		}
		return name.replaceFirst("(_w[0-9a-f]+|_s-?\\d+_-?\\d+_-?\\d+(_[a-z0-9._-]+)?)$", "");
	}

	static boolean isAtlasFolder(Path dir) {
		if (!Files.isDirectory(dir) || NOT_ATLASES.contains(dir.getFileName().toString()) || dir.getFileName().toString().startsWith(".")) {
			return false;
		}
		if (Files.isRegularFile(dir.resolve("markers.json")) || Files.isRegularFile(dir.resolve("dimensions.json"))
			|| Files.isRegularFile(dir.resolve("trails.json")) || Files.isRegularFile(dir.resolve(WorldInfo.FILE))) {
			return true;
		}
		return hasMap(dir);
	}

	/** Whether the folder has explored chunks or markers: something worth keeping. */
	static boolean hasData(Path dir) {
		return hasMap(dir) || countMarkers(dir) > 0;
	}

	static boolean hasMap(Path dir) {
		try (DirectoryStream<Path> maps = Files.newDirectoryStream(dir, "map_*.dat")) {
			for (Path p : maps) {
				if (Files.size(p) > 0) return true;
			}
		} catch (IOException ignored) {
		}
		return false;
	}

	/** Markers in the folder's markers.json (any version of its layout); 0 if there is none or it can't be read. */
	static int countMarkers(Path dir) {
		Path file = dir.resolve("markers.json");
		if (!Files.isRegularFile(file)) return 0;
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
			JsonObject root = json.has("version") && json.has("markers") ? json.getAsJsonObject("markers") : json;
			int n = 0;
			for (Map.Entry<String, JsonElement> e : root.entrySet()) if (e.getValue().isJsonArray()) n += e.getValue().getAsJsonArray().size();
			return n;
		} catch (Exception e) {
			return 0;
		}
	}

	private static List<Path> folders(Path root) {
		List<Path> out = new ArrayList<>();
		if (!Files.isDirectory(root)) return out;
		try (DirectoryStream<Path> dirs = Files.newDirectoryStream(root)) {
			for (Path dir : dirs) if (isAtlasFolder(dir)) out.add(dir);
		} catch (IOException ignored) {
		}
		return out;
	}

	private static long lastModified(Path dir) {
		try {
			return Files.getLastModifiedTime(dir).toMillis();
		} catch (IOException e) {
			return 0;
		}
	}

	private static void write(Path dir, WorldInfo info) {
		try {
			info.write(dir);
		} catch (IOException e) {
			org.slf4j.LoggerFactory.getLogger("Parchment Atlas").warn("[Parchment Atlas] Couldn't save {}", dir.resolve(WorldInfo.FILE), e);
		}
	}
}
