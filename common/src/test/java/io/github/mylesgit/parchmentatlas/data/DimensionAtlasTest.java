package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The explored-chunk map's save format. */
class DimensionAtlasTest {
	@Test
	void savesAndLoads() throws IOException {
		DimensionAtlas atlas = new DimensionAtlas();
		TileKey forest = new TileKey(Identifier.withDefaultNamespace("forest"), TileElevation.MID);
		TileKey ocean = new TileKey(Identifier.withDefaultNamespace("ocean"), null);
		atlas.put(0, 0, forest);
		atlas.put(-5, 12, ocean);
		atlas.put(1_000_000, -1_000_000, forest);

		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			DimensionAtlas.write(atlas.snapshotForSave(), out);
		}
		DimensionAtlas loaded = DimensionAtlas.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));

		assertEquals(3, loaded.size());
		assertEquals(forest, loaded.get(0, 0));
		assertEquals(ocean, loaded.get(-5, 12));
		assertEquals(forest, loaded.get(1_000_000, -1_000_000));
		assertNull(loaded.get(1, 1));
	}

	@Test
	void addsOnlyMissingChunksAndTakesThemBackOut() {
		TileKey forest = new TileKey(Identifier.withDefaultNamespace("forest"), TileElevation.MID);
		TileKey ocean = new TileKey(Identifier.withDefaultNamespace("ocean"), null);
		DimensionAtlas mine = new DimensionAtlas();
		mine.put(0, 0, forest);
		DimensionAtlas theirs = new DimensionAtlas();
		theirs.put(0, 0, ocean);
		theirs.put(40, -3, ocean);

		long[] added = mine.addMissing(theirs);
		assertEquals(1, added.length);
		assertEquals(forest, mine.get(0, 0));
		assertEquals(ocean, mine.get(40, -3));
		assertEquals(40, mine.bounds()[2]);

		mine.remove(added);
		assertEquals(1, mine.size());
		assertNull(mine.get(40, -3));
		assertEquals(0, mine.bounds()[2]);
	}

	@Test
	void refusesAnUnknownFormat() {
		byte[] future = {0, 0, 0x7F, 0x7F, 0, 0, 0, 0};
		assertThrows(IOException.class, () -> DimensionAtlas.read(new DataInputStream(new ByteArrayInputStream(future))));
	}

	@Test
	void zoomedOutLavaFollowsTheChunkTheTileShows() {
		DimensionAtlas atlas = new DimensionAtlas();
		TileKey wastes = new TileKey(Identifier.withDefaultNamespace("nether_wastes"), null);
		atlas.put(0, 0, wastes);
		atlas.put(2, 2, wastes);
		atlas.setLavaSea(0, 0, true);
		assertTrue(atlas.isLavaSea(0, 0, 1));
		// A 4x4 tile shows chunk (2, 2), its middle, which is ground.
		assertFalse(atlas.isLavaSea(0, 0, 4));
		atlas.setLavaSea(2, 2, true);
		assertTrue(atlas.isLavaSea(0, 0, 4));
		assertFalse(atlas.isLavaSea(8, 8, 4), "unexplored");
	}
}
