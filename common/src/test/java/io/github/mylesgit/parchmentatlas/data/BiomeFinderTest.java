package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class BiomeFinderTest {
	private static final Identifier CHERRY = Identifier.withDefaultNamespace("cherry_grove");
	private static final Identifier PLAINS = Identifier.withDefaultNamespace("plains");
	private static final Identifier RIVER = Identifier.withDefaultNamespace("river");

	private static void fill(DimensionAtlas atlas, Identifier biome, int x0, int z0, int x1, int z1) {
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) atlas.put(x, z, new TileKey(biome, null));
	}

	@Test
	void separateGrovesAreSeparateAreasNearestFirst() {
		DimensionAtlas atlas = new DimensionAtlas();
		fill(atlas, PLAINS, -40, -40, 40, 40);
		fill(atlas, CHERRY, 30, 0, 33, 3);   // far grove, 16 chunks
		fill(atlas, CHERRY, 5, 5, 6, 6);     // near grove, 4 chunks
		BiomeFinder finder = BiomeFinder.build(atlas, Set.of());
		BiomeFinder.Result cherry = finder.nearest(0, 0).stream().filter(r -> r.biome().equals(CHERRY)).findFirst().orElseThrow();
		assertEquals(20, cherry.chunkCount());
		assertEquals(2, cherry.areas().size());
		assertEquals(4, cherry.areas().get(0).chunks().length, "nearest grove first");
		// The jump target is the grove's chunk nearest to you, not its middle.
		assertEquals(5 * 16 + 8, cherry.targets().get(0)[0]);
		assertEquals(5 * 16 + 8, cherry.targets().get(0)[1]);
		assertEquals(30 * 16 + 8, cherry.targets().get(1)[0]);
	}

	@Test
	void aRiverBrokenByAOneChunkGapStaysOneArea() {
		DimensionAtlas atlas = new DimensionAtlas();
		fill(atlas, RIVER, 0, 0, 10, 0);
		fill(atlas, RIVER, 12, 0, 20, 0); // gap at x = 11
		assertEquals(1, BiomeFinder.build(atlas, Set.of()).areas(RIVER).size());
	}

	@Test
	void biomesSortByNearestAndSkipPseudoBiomes() {
		DimensionAtlas atlas = new DimensionAtlas();
		fill(atlas, PLAINS, 100, 100, 101, 101);
		fill(atlas, CHERRY, 0, 0, 0, 0);
		fill(atlas, ChunkScanner.END_VOID, 50, 50, 50, 50);
		List<BiomeFinder.Result> results = BiomeFinder.build(atlas, Set.of(ChunkScanner.END_VOID)).nearest(0, 0);
		assertEquals(2, results.size(), "the void isn't a biome to find");
		assertEquals(CHERRY, results.get(0).biome());
		assertTrue(results.get(0).distance() < results.get(1).distance());
	}

	@Test
	void versionTracksMapChanges() {
		DimensionAtlas atlas = new DimensionAtlas();
		int v0 = atlas.version();
		atlas.put(0, 0, new TileKey(PLAINS, null));
		assertTrue(atlas.version() > v0);
		int v1 = atlas.version();
		atlas.put(0, 0, new TileKey(PLAINS, null));
		assertEquals(v1, atlas.version(), "the same tile again is no change");
		assertEquals(v1, BiomeFinder.build(atlas, Set.of()).version());
	}
}
