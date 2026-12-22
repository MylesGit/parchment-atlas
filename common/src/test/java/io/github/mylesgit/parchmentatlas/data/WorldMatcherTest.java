package io.github.mylesgit.parchmentatlas.data;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Finding a world's atlas again when its address, port, seed or save folder changes. */
class WorldMatcherTest {
	private static WorldMatcher.Identity server(String address, Long seed) {
		String suffix = seed != null && seed != 0 ? "_w" + Long.toHexString(seed) : "";
		return new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, address, seed, address, WorldMatcher.sanitize("server_" + address + suffix), null);
	}

	private static WorldMatcher.Identity lan(String host, Long seed) {
		return new WorldMatcher.Identity(WorldMatcher.Kind.LAN, host, seed, "LAN", WorldMatcher.sanitize("lan_" + host + "_w" + Long.toHexString(seed)), null);
	}

	/** A world on a server that sends no seed (26.4 and later). */
	private static WorldMatcher.Identity seedless(String address, WorldMatcher.Spawn spawn) {
		return new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, address, null, spawn, address,
			WorldMatcher.sanitize("server_" + address + WorldMatcher.folderSuffix(null, spawn)), null);
	}

	private static WorldMatcher.Spawn spawn(int x, int z) {
		return new WorldMatcher.Spawn("minecraft:overworld", x, 64, z);
	}

	private static WorldInfo info(String address, String seed, boolean decided) {
		WorldInfo info = new WorldInfo();
		info.addresses.add(address);
		if (seed != null) info.seeds.add(seed);
		info.decided = decided;
		info.lastPlayed = 1000;
		return info;
	}

	@Test
	void addressesAreTidied() {
		assertEquals("play.example.com", WorldMatcher.normalizeAddress(" Play.Example.com:25565 ", false));
		assertEquals("play.example.com", WorldMatcher.normalizeAddress("play.example.com.", false));
		assertEquals("play.example.com:25566", WorldMatcher.normalizeAddress("play.example.com:25566", false));
		assertEquals("192.168.1.20", WorldMatcher.normalizeAddress("192.168.1.20:52814", true));
		assertEquals("[2001:db8::1]", WorldMatcher.normalizeAddress("[2001:DB8::1]:25565", false));
		assertEquals("[2001:db8::1]:1234", WorldMatcher.normalizeAddress("[2001:db8::1]:1234", false));
		assertEquals("2001:db8::1", WorldMatcher.normalizeAddress("2001:db8::1", false));
		assertEquals("", WorldMatcher.normalizeAddress(null, false));
	}

	@Test
	void aWorldWithItsOwnAtlasUsesIt() {
		WorldMatcher.Identity id = server("play.example.com", 0x1fL);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put(id.folder(), new WorldMatcher.Candidate(info("play.example.com", "1f", true), true, 0));
		folders.put("server_other.net", new WorldMatcher.Candidate(info("other.net", "1f", true), true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(id, folders);
		assertEquals(id.folder(), r.folder());
		assertNull(r.suggestion());
	}

	@Test
	void theOldFolderNameStillWorks() {
		WorldMatcher.Identity id = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", null, "x",
			"server_play.example.com", "server_play.example.com_25565");
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_play.example.com_25565", new WorldMatcher.Candidate(null, true, 0));
		assertEquals("server_play.example.com_25565", WorldMatcher.resolve(id, folders).folder());
	}

	@Test
	void aNewAddressWithTheSameSeedIsOffered() {
		WorldMatcher.Identity id = server("203.0.113.5", 0xabcL);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_play.example.com_wabc", new WorldMatcher.Candidate(info("play.example.com", "abc", true), true, 0));
		folders.put("server_unrelated.net_w99", new WorldMatcher.Candidate(info("unrelated.net", "99", true), true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(id, folders);
		assertEquals(id.folder(), r.folder());
		assertEquals("server_play.example.com_wabc", r.suggestion());
	}

	@Test
	void atlasesFromOlderVersionsAreOfferedByTheirFolderName() {
		// No world.json yet: the seed is read from the folder name.
		WorldMatcher.Identity id = lan("192.168.1.20", 0x5eedL);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_192.168.1.20_52814_w5eed", new WorldMatcher.Candidate(null, true, 0));
		assertEquals("server_192.168.1.20_52814_w5eed", WorldMatcher.resolve(id, folders).suggestion());
	}

	@Test
	void anAtlasThatKnowsTheAddressIsUsedWithoutAsking() {
		// After "Use that atlas" for a LAN world, the next session (new port, same host) opens it straight away.
		WorldMatcher.Identity id = lan("192.168.1.20", 0x5eedL);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("survival", new WorldMatcher.Candidate(info("192.168.1.20", "5eed", true), true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(id, folders);
		assertEquals("survival", r.folder());
		assertNull(r.suggestion());
	}

	@Test
	void anotherSeedOnTheSameAddressIsAskedNotTaken() {
		// A network's lobby and survival share an address: a new world there is offered, never merged by itself.
		WorldMatcher.Identity id = server("play.example.com", 0x2L);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_play.example.com_w1", new WorldMatcher.Candidate(info("play.example.com", "1", true), true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(id, folders);
		assertEquals(id.folder(), r.folder());
		assertEquals("server_play.example.com_w1", r.suggestion());
	}

	@Test
	void anAtlasThatIgnoresSeedsTakesAnySeed() {
		WorldMatcher.Identity id = server("play.example.com", 0x77L);
		WorldInfo i = info("play.example.com", "1", true);
		i.anySeed = true;
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_play.example.com_w1", new WorldMatcher.Candidate(i, true, 0));
		assertEquals("server_play.example.com_w1", WorldMatcher.resolve(id, folders).folder());
	}

	@Test
	void withoutASeedTheSpawnPointFindsTheAtlas() {
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		WorldInfo survival = info("play.example.com", "1", true);
		survival.spawns.add(spawn(12, -30).key());
		WorldInfo lobby = info("play.example.com", "2", true);
		lobby.spawns.add(spawn(0, 0).key());
		lobby.lastPlayed = 2000;
		folders.put("server_play.example.com_w1", new WorldMatcher.Candidate(survival, true, 0));
		folders.put("server_play.example.com_w2", new WorldMatcher.Candidate(lobby, true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(seedless("play.example.com", spawn(12, -30)), folders);
		assertEquals("server_play.example.com_w1", r.folder());
		assertNull(r.suggestion());
	}

	@Test
	void aNewSpawnPointIsAskedAboutNotTaken() {
		WorldMatcher.Identity id = seedless("play.example.com", spawn(500, 500));
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		// One atlas with another spawn point, and a later one from before spawn points were kept.
		WorldInfo lobby = info("play.example.com", "2", true);
		lobby.spawns.add(spawn(0, 0).key());
		folders.put("server_play.example.com_w2", new WorldMatcher.Candidate(lobby, true, 0));
		WorldInfo older = info("play.example.com", "1", true);
		older.lastPlayed = 2000;
		folders.put("server_play.example.com_w1", new WorldMatcher.Candidate(older, true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(id, folders);
		assertEquals(id.folder(), r.folder());
		assertEquals("server_play.example.com_w1", r.suggestion());
	}

	@Test
	void anAtlasForTheWholeAddressGivesWayToOneThatKnowsTheSpawnPoint() {
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		WorldInfo whole = info("play.example.com", "1", true);
		whole.anySeed = true;
		whole.lastPlayed = 2000;
		WorldInfo survival = info("play.example.com", "2", true);
		survival.spawns.add(spawn(12, -30).key());
		folders.put("whole", new WorldMatcher.Candidate(whole, true, 0));
		folders.put("survival", new WorldMatcher.Candidate(survival, true, 0));
		assertEquals("survival", WorldMatcher.resolve(seedless("play.example.com", spawn(12, -30)), folders).folder());
		assertEquals("whole", WorldMatcher.resolve(seedless("play.example.com", spawn(9, 9)), folders).folder());
	}

	@Test
	void theSameSpawnPointAtAnotherAddressIsOnlyOffered() {
		WorldMatcher.Identity id = seedless("203.0.113.5", spawn(12, -30));
		WorldInfo known = info("play.example.com", "1", true);
		known.spawns.add(spawn(12, -30).key());
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("survival", new WorldMatcher.Candidate(known, true, 0));
		WorldMatcher.Resolution r = WorldMatcher.resolve(id, folders);
		assertEquals(id.folder(), r.folder());
		assertEquals("survival", r.suggestion());
	}

	@Test
	void theSpawnPointIsLeftAloneWhereThereIsASeed() {
		WorldMatcher.Identity here = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "a.net", 0x1L, spawn(0, 0), "a", "server_a.net_w1", null);
		WorldMatcher.Identity moved = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "a.net", 0x1L, spawn(5, 5), "a", "server_a.net_w1", null);
		assertTrue(here.sameWorld(moved));
		assertFalse(seedless("a.net", spawn(0, 0)).sameWorld(seedless("a.net", spawn(5, 5))));

		WorldMatcher.Identity another = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "a.net", 0x2L, spawn(0, 0), "a", "server_a.net_w2", null);
		WorldInfo first = info("a.net", "1", true);
		first.spawns.add(spawn(0, 0).key());
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_a.net_w1", new WorldMatcher.Candidate(first, true, 0));
		assertEquals("server_a.net_w2", WorldMatcher.resolve(another, folders).folder());
	}

	@Test
	void onlyAServerWithoutASeedHasToWaitForItsSpawnPoint() {
		assertTrue(seedless("a.net", null).needsSpawn());
		assertFalse(seedless("a.net", spawn(0, 0)).needsSpawn());
		assertFalse(server("a.net", 0x1L).needsSpawn());
	}

	@Test
	void foldersAreNamedAfterTheSeedOrTheSpawnPoint() {
		assertEquals("_w1f", WorldMatcher.folderSuffix(0x1fL, spawn(1, 2)));
		assertEquals("", WorldMatcher.folderSuffix(0L, spawn(1, 2)));
		assertEquals("", WorldMatcher.folderSuffix(null, null));
		assertEquals("_s-12_64_30", WorldMatcher.folderSuffix(null, spawn(-12, 30)));
		assertEquals("_s0_64_0_minecraft:lobby", WorldMatcher.folderSuffix(null, new WorldMatcher.Spawn("minecraft:lobby", 0, 64, 0)));
	}

	@Test
	void aFoldedAtlasLeadsToTheOneItWasFoldedInto() {
		WorldMatcher.Identity id = server("203.0.113.5", 0xabcL);
		WorldInfo own = info("203.0.113.5", "abc", true);
		own.mergedInto = "server_play.example.com_wabc";
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put(id.folder(), new WorldMatcher.Candidate(own, true, 0));
		folders.put("server_play.example.com_wabc", new WorldMatcher.Candidate(info("play.example.com", "abc", true), true, 0));
		assertEquals("server_play.example.com_wabc", WorldMatcher.resolve(id, folders).folder());
	}

	@Test
	void decidedOrDeclinedAtlasesAreNotOfferedAgain() {
		WorldMatcher.Identity id = server("203.0.113.5", 0xabcL);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_play.example.com_wabc", new WorldMatcher.Candidate(info("play.example.com", "abc", true), true, 0));

		WorldInfo declined = info("203.0.113.5", "abc", false);
		declined.declined.add("server_play.example.com_wabc");
		folders.put(id.folder(), new WorldMatcher.Candidate(declined, false, 0));
		assertNull(WorldMatcher.resolve(id, folders).suggestion());

		folders.put(id.folder(), new WorldMatcher.Candidate(info("203.0.113.5", "abc", true), true, 0));
		assertNull(WorldMatcher.resolve(id, folders).suggestion());

		// An atlas from before this version with a map in it is this world's own: nothing to ask.
		folders.put(id.folder(), new WorldMatcher.Candidate(null, true, 0));
		assertNull(WorldMatcher.resolve(id, folders).suggestion());
	}

	@Test
	void aCopiedSingleplayerWorldIsOffered() {
		WorldMatcher.Identity id = new WorldMatcher.Identity(WorldMatcher.Kind.SINGLEPLAYER, "New World (1)", 0x42L, "New World",
			"singleplayer_new_world_1_", null);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		WorldInfo original = info("New World", "42", true);
		original.kind = "singleplayer";
		folders.put("singleplayer_new_world", new WorldMatcher.Candidate(original, true, 0));
		assertEquals("singleplayer_new_world", WorldMatcher.resolve(id, folders).suggestion());
	}

	@Test
	void emptyAtlasesAreNeverOffered() {
		WorldMatcher.Identity id = server("203.0.113.5", 0xabcL);
		Map<String, WorldMatcher.Candidate> folders = new LinkedHashMap<>();
		folders.put("server_play.example.com_wabc", new WorldMatcher.Candidate(info("play.example.com", "abc", true), false, 0));
		assertNull(WorldMatcher.resolve(id, folders).suggestion());
	}

	@Test
	void theGamesStandInIsNotTheServersSpawnPoint() {
		// A new level says 8, 64, 8 in its own dimension until the server's spawn point arrives.
		assertNull(new WorldMatcher.Spawn("minecraft:overworld", 8, 64, 8).ifSent("minecraft:overworld"));
		assertNull(new WorldMatcher.Spawn("minecraft:the_nether", 8, 64, 8).ifSent("minecraft:the_nether"));
		// In the Nether, the server sends the Overworld's.
		WorldMatcher.Spawn sent = new WorldMatcher.Spawn("minecraft:overworld", 8, 64, 8);
		assertEquals(sent, sent.ifSent("minecraft:the_nether"));
		assertEquals(spawn(0, 0), spawn(0, 0).ifSent("minecraft:overworld"));
	}

	@Test
	void aWorldKnownOnlyByTheStandInWaitsForItsSpawnPoint() {
		assertTrue(seedless("a.net", null).awaitsSpawn("minecraft:overworld"));
		assertTrue(seedless("a.net", new WorldMatcher.Spawn("minecraft:overworld", 8, 64, 8)).awaitsSpawn("minecraft:overworld"));
		assertFalse(seedless("a.net", spawn(0, 0)).awaitsSpawn("minecraft:overworld"));
		// With a seed too: the spawn point still has to be saved for when there's no seed any more.
		assertTrue(server("a.net", 0x1L).awaitsSpawn("minecraft:overworld"));
	}
}
