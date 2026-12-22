package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The World Atlases list and the world.json bookkeeping behind "Use that atlas". */
class WorldAtlasesTest {
	@TempDir
	Path root;

	private static final WorldMatcher.Identity LAN = new WorldMatcher.Identity(WorldMatcher.Kind.LAN, "192.168.1.20", 0x5eedL, "Sam - Survival",
		"lan_192.168.1.20_w5eed", null);

	private Path atlas(String folder, int markers, boolean map) throws IOException {
		Path dir = Files.createDirectories(root.resolve(folder));
		StringBuilder list = new StringBuilder();
		for (int i = 0; i < markers; i++) list.append(i == 0 ? "" : ",").append("{\"x\":0,\"z\":0,\"icon\":\"a:b\"}");
		Files.writeString(dir.resolve("markers.json"), "{\"version\":1,\"markers\":{\"minecraft:overworld\":[" + list + "]}}");
		if (map) Files.write(dir.resolve("map_minecraft_overworld.dat"), new byte[]{1, 2, 3});
		return dir;
	}

	@Test
	void listsAtlasesWithTheirMarkersButNotOtherFolders() throws IOException {
		atlas("server_play.example.com_w1f", 42, true);
		atlas("singleplayer_creative_test", 5, false);
		Files.createDirectories(root.resolve("exports"));
		Files.createDirectories(root.resolve("some_other_folder"));
		List<WorldAtlases.Entry> list = WorldAtlases.list(root);
		assertEquals(2, list.size());
		WorldAtlases.Entry server = list.stream().filter(e -> e.folder().startsWith("server_")).findFirst().orElseThrow();
		assertEquals(42, server.markers());
		assertTrue(server.hasMap());
		assertEquals("play.example.com", server.displayName());
		assertFalse(server.singleplayer());
		WorldAtlases.Entry sp = list.stream().filter(e -> e.folder().startsWith("singleplayer_")).findFirst().orElseThrow();
		assertTrue(sp.singleplayer());
	}

	@Test
	void aNewWorldIsAskedAboutOnlyWhenThereIsSomethingToOffer() {
		WorldAtlases.recordUse(root, LAN, LAN.folder(), true);
		WorldInfo info = WorldInfo.read(root.resolve(LAN.folder()));
		assertNotNull(info);
		assertFalse(info.decided);
		assertEquals("Sam - Survival", info.name);
		assertTrue(info.addresses.contains("192.168.1.20"));
		assertTrue(info.seeds.contains("5eed"));

		WorldAtlases.recordUse(root, LAN, LAN.folder(), false);
		assertTrue(WorldInfo.read(root.resolve(LAN.folder())).decided);
	}

	@Test
	void anOldAtlasWithAMapIsNeverNew() throws IOException {
		atlas("server_old.net", 3, true);
		WorldMatcher.Identity id = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "old.net", null, "Old", "server_old.net", null);
		WorldAtlases.recordUse(root, id, "server_old.net", true);
		assertTrue(WorldInfo.read(root.resolve("server_old.net")).decided);
	}

	@Test
	void usingThatAtlasAndUndoingIt() throws IOException {
		atlas("server_192.168.1.20_52814_w5eed", 17, true);
		WorldAtlases.recordUse(root, LAN, LAN.folder(), true);
		JsonObject before = WorldAtlases.adopt(root, LAN, LAN.folder(), "server_192.168.1.20_52814_w5eed");
		assertNull(before); // the old atlas had no world.json yet

		// The next session finds it straight away.
		WorldMatcher.Resolution next = WorldMatcher.resolve(LAN, WorldAtlases.scan(root));
		assertEquals("server_192.168.1.20_52814_w5eed", next.folder());
		// Folded atlases aren't listed.
		assertEquals(1, WorldAtlases.list(root).size());

		WorldAtlases.undoAdopt(root, LAN.folder(), "server_192.168.1.20_52814_w5eed", before);
		WorldMatcher.Resolution after = WorldMatcher.resolve(LAN, WorldAtlases.scan(root));
		assertEquals(LAN.folder(), after.folder());
		assertNull(after.suggestion()); // turned down now
	}

	@Test
	void aServerThatChangesItsSeedIsMatchedOnItsAddress() throws IOException {
		WorldMatcher.Identity first = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", 0x1L, "Survival",
			"server_play.example.com_w1", null);
		atlas(first.folder(), 4, true);
		WorldAtlases.recordUse(root, first, first.folder(), false);
		WorldMatcher.Identity second = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", 0x2L, "Survival",
			"server_play.example.com_w2", null);
		assertEquals(first.folder(), WorldMatcher.resolve(second, WorldAtlases.scan(root)).suggestion());
		WorldAtlases.adopt(root, second, second.folder(), first.folder());
		assertTrue(WorldInfo.read(root.resolve(first.folder())).anySeed);
		WorldMatcher.Identity third = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", 0x3L, "Survival",
			"server_play.example.com_w3", null);
		assertEquals(first.folder(), WorldMatcher.resolve(third, WorldAtlases.scan(root)).folder());
	}

	@Test
	void anAtlasPlayedBeforeTheUpdateIsFoundByItsSpawnPointAfterwards() throws IOException {
		WorldMatcher.Spawn at = new WorldMatcher.Spawn("minecraft:overworld", 12, 64, -30);
		WorldMatcher.Identity before = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", 0x1L, at, "Survival",
			"server_play.example.com_w1", null);
		atlas(before.folder(), 4, true);
		WorldAtlases.recordUse(root, before, before.folder(), false);
		WorldMatcher.Identity after = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", null, at, "Survival",
			"server_play.example.com_s12_64_-30", null);
		WorldMatcher.Resolution r = WorldMatcher.resolve(after, WorldAtlases.scan(root));
		assertEquals(before.folder(), r.folder());
		assertNull(r.suggestion());
	}

	@Test
	void anAnswerForOneSpawnPointIsNotAnAnswerForTheWholeServer() throws IOException {
		WorldMatcher.Identity survival = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", null,
			new WorldMatcher.Spawn("minecraft:overworld", 12, 64, -30), "Survival", "server_play.example.com_s12_64_-30", null);
		atlas("server_play.example.com_w1", 4, true);
		WorldAtlases.recordUse(root, new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", 0x1L, "Survival",
			"server_play.example.com_w1", null), "server_play.example.com_w1", false);
		assertEquals("server_play.example.com_w1", WorldMatcher.resolve(survival, WorldAtlases.scan(root)).suggestion());
		WorldAtlases.adopt(root, survival, survival.folder(), "server_play.example.com_w1");
		assertEquals("server_play.example.com_w1", WorldMatcher.resolve(survival, WorldAtlases.scan(root)).folder());

		WorldMatcher.Identity lobby = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", null,
			new WorldMatcher.Spawn("minecraft:overworld", 0, 64, 0), "Survival", "server_play.example.com_s0_64_0", null);
		WorldMatcher.Resolution r = WorldMatcher.resolve(lobby, WorldAtlases.scan(root));
		assertEquals(lobby.folder(), r.folder());
		assertEquals("server_play.example.com_w1", r.suggestion());
	}

	@Test
	void renaming() throws IOException {
		atlas("server_play.example.com", 1, false);
		WorldAtlases.rename(root, "server_play.example.com", "  Our town ");
		WorldInfo info = WorldInfo.read(root.resolve("server_play.example.com"));
		assertEquals("Our town", info.name);
		assertTrue(info.customName);
		// Joining keeps the player's name.
		WorldMatcher.Identity id = new WorldMatcher.Identity(WorldMatcher.Kind.SERVER, "play.example.com", null, "Server list name",
			"server_play.example.com", null);
		WorldAtlases.recordUse(root, id, "server_play.example.com", false);
		assertEquals("Our town", WorldInfo.read(root.resolve("server_play.example.com")).name);
	}

	@Test
	void namesFromOldFolders() {
		assertEquals("play.example.com", WorldAtlases.nameFromFolder("server_play.example.com_w1f3"));
		assertEquals("play.example.com", WorldAtlases.nameFromFolder("server_play.example.com_s-12_64_30"));
		assertEquals("play.example.com", WorldAtlases.nameFromFolder("server_play.example.com_s0_64_0_minecraft_lobby"));
		assertEquals("new_world_1_", WorldAtlases.nameFromFolder("singleplayer_new_world_1_"));
	}

	@Test
	void worldInfoRoundTrips() {
		WorldInfo info = new WorldInfo();
		info.name = "Survival";
		info.kind = "server";
		info.addresses.add("a");
		info.seeds.add("1f");
		info.spawns.add("minecraft:overworld 12 64 -30");
		info.anySeed = true;
		info.decided = false;
		info.declined.add("x");
		info.mergedInto = "y";
		info.lastPlayed = 123;
		WorldInfo back = WorldInfo.fromJson(info.toJson());
		assertEquals(info.toJson(), back.toJson());
	}
}
