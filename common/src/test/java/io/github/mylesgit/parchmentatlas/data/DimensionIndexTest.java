package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mylesgit.parchmentatlas.BackgroundWork;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class DimensionIndexTest {
	@Test
	void anAtlasOpenedRightAfterItWasClosedHasTheLastSave() throws Exception {
		Path folder = Files.createTempDirectory("aam-reopen");
		for (int walked = 1; walked <= 20; walked++) {
			AtlasStorage storage = new AtlasStorage("test", folder);
			assertEquals(walked - 1, storage.markers().in(OVERWORLD).size());
			storage.markers().add(OVERWORLD, new Marker(walked, 0, Identifier.withDefaultNamespace("point"), "", false));
			storage.trails().record(OVERWORLD, 10 * walked, 0);
			storage.save();
		}
		AtlasStorage last = new AtlasStorage("test", folder);
		assertEquals(20, last.markers().in(OVERWORLD).size());
		assertEquals(Trails.MAX_TRIPS, last.trails().trips().size());
	}

	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");
	private static final Identifier END = Identifier.withDefaultNamespace("the_end");
	private static final Identifier AETHER = Identifier.fromNamespaceAndPath("aether", "the_aether");
	private static final Identifier ZONE = Identifier.fromNamespaceAndPath("bmod", "dream_zone");

	private static TileKey plains() {
		return new TileKey(Identifier.withDefaultNamespace("plains"), null);
	}

	@Test
	void tabsListVanillaFirstThenOthersByName() throws Exception {
		AtlasStorage storage = new AtlasStorage("test", Files.createTempDirectory("aam-dims"));
		storage.getDimension(ZONE).put(0, 0, plains());
		storage.getDimension(END).put(0, 0, plains());
		storage.markers().add(AETHER, new Marker(5, 5, Identifier.withDefaultNamespace("point"), "Home", false));
		storage.getDimension(OVERWORLD).put(1, 1, plains());
		storage.getDimension(NETHER); // loaded but never explored: no tab
		assertEquals(List.of(OVERWORLD, END, AETHER, ZONE), storage.mappedDimensions());
	}

	@Test
	void theIndexSurvivesAReload() throws Exception {
		Path folder = Files.createTempDirectory("aam-dims");
		AtlasStorage storage = new AtlasStorage("test", folder);
		storage.getDimension(ZONE).put(0, 0, plains());
		storage.getDimension(NETHER).put(0, 0, plains());
		storage.save();
		BackgroundWork.finishSaves();
		assertTrue(Files.isRegularFile(folder.resolve("dimensions.json")));
		assertEquals(List.of(NETHER, ZONE), new AtlasStorage("test", folder).mappedDimensions(),
			"a modded dimension is listed without loading its map");
	}

	@Test
	void vanillaMapsWithoutAnIndexStillGetTabs() throws Exception {
		Path folder = Files.createTempDirectory("aam-dims");
		Files.createFile(folder.resolve("map_minecraft_the_end.dat"));
		assertEquals(List.of(END), new AtlasStorage("test", folder).mappedDimensions());
	}

	@Test
	void anUnreadableIndexIsRebuilt() throws Exception {
		Path folder = Files.createTempDirectory("aam-dims");
		Files.writeString(folder.resolve("dimensions.json"), "{not json");
		Files.createFile(folder.resolve("map_minecraft_overworld.dat"));
		assertEquals(List.of(OVERWORLD), new AtlasStorage("test", folder).mappedDimensions());
	}
}
