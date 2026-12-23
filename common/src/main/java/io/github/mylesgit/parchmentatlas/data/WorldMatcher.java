package io.github.mylesgit.parchmentatlas.data;

import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Picks the atlas folder for the world you just joined, so markers aren't "lost" when the same world turns up under
 * another address: a LAN world reopened on a new port, a server reached by its IP instead of its name, a server that
 * moved hosts, or a singleplayer world copied to another save folder.
 * <p>
 * In order: an atlas that was folded into another one leads to that one; then the world's own folder if it has
 * anything in it; then an atlas that has seen this address (and this seed, unless it was told to ignore seeds). A
 * server on 26.4 or later sends no seed, so there the world's spawn point takes its place.
 * Otherwise the world gets its own folder, and if that is new, a close match (same seed, or same address) is offered
 * as a suggestion for the player to accept or turn down. Nothing is merged without the player saying so.
 */
public final class WorldMatcher {
	public static final int DEFAULT_PORT = 25565;

	private WorldMatcher() {
	}

	public enum Kind {
		SINGLEPLAYER("singleplayer"), SERVER("server"), LAN("lan");

		private final String id;

		Kind(String id) {
			this.id = id;
		}

		public String id() {
			return id;
		}
	}

	/**
	 * The world you're in. {@code address} is the tidied server address, or the save folder in singleplayer;
	 * {@code seed} the hashed seed the server sent (null when it sends none); {@code spawn} the world's spawn point, on
	 * a server that has sent it; {@code folder} this world's own atlas folder name, and {@code legacyFolder} the name
	 * versions before 1.4 used for it, when that differs.
	 */
	public record Identity(Kind kind, String address, @Nullable Long seed, @Nullable Spawn spawn, String name, String folder,
		@Nullable String legacyFolder) {
		public Identity(Kind kind, String address, @Nullable Long seed, String name, String folder, @Nullable String legacyFolder) {
			this(kind, address, seed, null, name, folder, legacyFolder);
		}

		public @Nullable String seedHex() {
			return seed == null ? null : WorldInfo.seedHex(seed);
		}

		/** Whether only the spawn point can tell this world from others on the same server, and it hasn't come yet. */
		public boolean needsSpawn() {
			return kind != Kind.SINGLEPLAYER && seed == null && spawn == null;
		}

		/**
		 * Whether this was worked out before the server sent the spawn point of the level you're in, so it has to be
		 * looked at again once it comes.
		 */
		public boolean awaitsSpawn(String levelDimension) {
			return kind != Kind.SINGLEPLAYER && (spawn == null || spawn.equals(Spawn.unsent(levelDimension)));
		}

		/** Whether this is the same world. A different spawn point only counts when there's no seed to go by. */
		public boolean sameWorld(Identity other) {
			return kind == other.kind && address.equals(other.address) && Objects.equals(seed, other.seed)
				&& (seed != null || Objects.equals(spawn, other.spawn));
		}
	}

	/** A world's spawn point, where compasses point. */
	public record Spawn(String dimension, int x, int y, int z) {
		/** What the game fills in for a new level until the server sends its spawn point: the level's own dimension at 8, 64, 8. */
		static Spawn unsent(String levelDimension) {
			return new Spawn(levelDimension, 8, 64, 8);
		}

		/** This spawn point, read from a level in {@code levelDimension}, or null if it's only the game's stand-in. */
		public @Nullable Spawn ifSent(String levelDimension) {
			return equals(unsent(levelDimension)) ? null : this;
		}

		/** As kept in world.json: "minecraft:overworld 12 64 -30". */
		public String key() {
			return dimension + " " + x + " " + y + " " + z;
		}
	}

	/** What a server world's folder name ends with, to keep it apart from others at the same address. */
	static String folderSuffix(@Nullable Long seed, @Nullable Spawn spawn) {
		if (seed != null) return seed != 0 ? "_w" + Long.toHexString(seed) : "";
		if (spawn == null) return "";
		String at = "_s" + spawn.x() + "_" + spawn.y() + "_" + spawn.z();
		return spawn.dimension().equals("minecraft:overworld") ? at : at + "_" + spawn.dimension();
	}

	/** An atlas folder on disk: its world.json (null if it has none yet) and whether it holds a map or markers. */
	public record Candidate(@Nullable WorldInfo info, boolean hasData, long lastModified) {
		long lastPlayed() {
			return info != null && info.lastPlayed > 0 ? info.lastPlayed : lastModified;
		}
	}

	/** Which folder to use, and an atlas to offer ("This looks like ... Use that atlas?") or null. */
	public record Resolution(String folder, @Nullable String suggestion) {
	}

	/**
	 * Tidies a server address so the same server is always written the same way: lower case, no trailing dot, no
	 * default port. A LAN world drops its port entirely, since Open to LAN picks a new one every time.
	 */
	public static String normalizeAddress(@Nullable String raw, boolean lan) {
		if (raw == null) return "";
		String a = raw.trim().toLowerCase(Locale.ROOT);
		String host = a, port = null;
		if (a.startsWith("[")) {
			int end = a.indexOf(']');
			if (end > 0) {
				host = a.substring(0, end + 1);
				if (a.length() > end + 2 && a.charAt(end + 1) == ':') port = a.substring(end + 2);
			}
		} else {
			int colon = a.lastIndexOf(':');
			// One colon: host:port. More than one without brackets: a bare IPv6 address, no port.
			if (colon > 0 && a.indexOf(':') == colon) {
				host = a.substring(0, colon);
				port = a.substring(colon + 1);
			}
		}
		while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
		if (lan || port == null || port.isEmpty() || port.equals(Integer.toString(DEFAULT_PORT))) return host;
		return host + ":" + port;
	}

	/** Picks the folder for {@code id} among the atlas folders on disk ({@code folders}: folder name to what's in it). */
	public static Resolution resolve(Identity id, Map<String, Candidate> folders) {
		// An atlas folded into another one: follow it (a few steps at most, in case of a loop).
		String own = id.folder();
		Candidate ownCandidate = folders.get(own);
		for (int i = 0; i < 4 && ownCandidate != null && ownCandidate.info() != null && ownCandidate.info().mergedInto != null; i++) {
			String next = ownCandidate.info().mergedInto;
			Candidate target = folders.get(next);
			if (target == null) break;
			own = next;
			ownCandidate = target;
		}
		if (!own.equals(id.folder())) return new Resolution(own, null);

		if (ownCandidate != null && ownCandidate.hasData()) return new Resolution(own, suggestionFor(id, ownCandidate, folders));

		// The name an older version used for this world (e.g. with ":25565" in it).
		if (id.legacyFolder() != null) {
			Candidate legacy = folders.get(id.legacyFolder());
			if (legacy != null && legacy.hasData()) return new Resolution(id.legacyFolder(), null);
		}

		// An atlas that has already been used under this address.
		String best = null;
		long bestTime = Long.MIN_VALUE;
		boolean bestKnowsSpawn = false;
		for (Map.Entry<String, Candidate> e : folders.entrySet()) {
			WorldInfo info = e.getValue().info();
			if (info == null || info.mergedInto != null || !e.getValue().hasData() || e.getKey().equals(id.folder())) continue;
			if (!info.addresses.contains(id.address())) continue;
			if (!info.anySeed && !mayBe(id, info)) continue;
			// The player chose an anySeed atlas for the address as a whole; one that has seen this very spawn point is surer.
			boolean knowsSpawn = id.seed() == null && knowsSpawn(id, info);
			if (knowsSpawn == bestKnowsSpawn ? e.getValue().lastPlayed() > bestTime : knowsSpawn) {
				best = e.getKey();
				bestTime = e.getValue().lastPlayed();
				bestKnowsSpawn = knowsSpawn;
			}
		}
		if (best != null) return new Resolution(best, null);

		return new Resolution(own, suggestionFor(id, ownCandidate, folders));
	}

	/** Whether an atlas for the same address can be this world's, going by the seed, or by the spawn point without one. */
	private static boolean mayBe(Identity id, WorldInfo info) {
		if (id.seed() != null) return info.seeds.isEmpty() || info.seeds.contains(id.seedHex());
		return id.spawn() == null || knowsSpawn(id, info);
	}

	private static boolean knowsSpawn(Identity id, WorldInfo info) {
		return id.spawn() != null && info.spawns.contains(id.spawn().key());
	}

	/**
	 * The atlas to offer for a world that has none of its own yet, or null. Only asked while this world's atlas is
	 * new (not decided), and never for an atlas the player already turned down.
	 */
	static @Nullable String suggestionFor(Identity id, @Nullable Candidate own, Map<String, Candidate> folders) {
		if (own != null && own.info() != null && own.info().decided) return null;
		if (own != null && own.info() == null && own.hasData()) return null; // made before this version: not new
		String seed = id.seedHex();
		String best = null;
		int bestScore = 0;
		long bestTime = Long.MIN_VALUE;
		for (Map.Entry<String, Candidate> e : folders.entrySet()) {
			String folder = e.getKey();
			Candidate c = e.getValue();
			if (folder.equals(id.folder()) || !c.hasData()) continue;
			WorldInfo info = c.info();
			if (info != null && info.mergedInto != null) continue;
			if (own != null && own.info() != null && own.info().declined.contains(folder)) continue;
			int score = 0;
			boolean sameSeed = seed != null && id.seed() != 0 && (info != null ? info.seeds.contains(seed) : folder.endsWith("_w" + seed));
			if (sameSeed) score = 3;
			else if (info != null && info.addresses.contains(id.address())) score = 2;
			else if (info != null && id.seed() == null && knowsSpawn(id, info)) score = 1; // maybe the server moved
			else if (info == null && id.kind() != Kind.SINGLEPLAYER && sameServerFolder(folder, id)) score = 1;
			if (score == 0) continue;
			if (score > bestScore || score == bestScore && c.lastPlayed() > bestTime) {
				best = folder;
				bestScore = score;
				bestTime = c.lastPlayed();
			}
		}
		return best;
	}

	/** A folder name that's safe on every system: lower case letters, digits, dots, dashes and underscores, at most 80. */
	public static String sanitize(String name) {
		String safe = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
		return safe.length() > 80 ? safe.substring(0, 80) : safe;
	}

	/** An atlas from before world.json existed, named for the same server ("server_<address>" or "server_<address>_w<seed>"). */
	private static boolean sameServerFolder(String folder, Identity id) {
		String prefix = sanitize("server_" + id.address());
		return folder.equals(prefix) || folder.startsWith(prefix + "_w");
	}
}
