package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
	void everyFollowerHearsEveryChangeSinceItLastLooked() {
		TileKey forest = new TileKey(Identifier.withDefaultNamespace("forest"), TileElevation.MID);
		DimensionAtlas atlas = new DimensionAtlas();
		DimensionAtlas.Changes one = atlas.followChanges(), two = atlas.followChanges();
		atlas.put(5, -1, forest);
		assertEquals(List.of("1,-1"), cells(one));
		assertEquals(List.of(), cells(one));
		assertEquals(List.of("1,-1"), cells(two), "taken by the other one, still new to this one");

		atlas.put(5, -1, forest);
		assertEquals(List.of(), cells(one), "the same tile again is no change");
		one.close();
		atlas.remove(new long[]{DimensionAtlas.pack(5, -1)});
		assertEquals(List.of(), cells(one));
		assertEquals(List.of("1,-1"), cells(two));
	}

	private static List<String> cells(DimensionAtlas.Changes changes) {
		List<String> cells = new ArrayList<>();
		changes.take((x, z) -> cells.add(x + "," + z));
		return cells;
	}

	@Test
	void refusesAnUnknownFormat() {
		byte[] future = {0, 0, 0x7F, 0x7F, 0, 0, 0, 0};
		assertThrows(IOException.class, () -> DimensionAtlas.read(new DataInputStream(new ByteArrayInputStream(future))));
	}

	@Test
	void lavaIsPartOfTheKeyAndIsSaved() throws IOException {
		Identifier wastes = Identifier.withDefaultNamespace("nether_wastes");
		TileKey ground = new TileKey(wastes, TileElevation.LOW), lava = new TileKey(wastes, TileElevation.LOW, true);
		DimensionAtlas atlas = new DimensionAtlas();
		atlas.put(0, 0, lava);
		atlas.put(2, 2, ground);
		atlas.put(5, 5, new TileKey(wastes, null, true));
		// A 4x4 tile shows chunk (2, 2), its middle, which is ground: lava goes with the chunk the tile shows.
		assertEquals(DimensionAtlas.pack(0, 0), atlas.shownChunk(0, 0, 1));
		assertEquals(DimensionAtlas.pack(2, 2), atlas.shownChunk(0, 0, 4));
		assertEquals(ground, atlas.get(2, 2));
		// With its middle unexplored, a tile shows a corner that isn't.
		assertEquals(DimensionAtlas.pack(5, 5), atlas.shownChunk(4, 4, 2));
		assertEquals(DimensionAtlas.pack(0, 0), atlas.shownChunk(0, 0, 8));

		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			DimensionAtlas.write(atlas.snapshotForSave(), out);
		}
		DimensionAtlas loaded = DimensionAtlas.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
		assertEquals(lava, loaded.get(0, 0));
		assertEquals(ground, loaded.get(2, 2));
		assertEquals(new TileKey(wastes, null, true), loaded.get(5, 5));
	}

	@Test
	void keysWithoutLavaReadAndWriteAsBefore() {
		Identifier wastes = Identifier.withDefaultNamespace("nether_wastes");
		assertEquals(new TileKey(wastes, TileElevation.MID), TileKey.deserialize("minecraft:nether_wastes|mid"));
		assertEquals("minecraft:nether_wastes|mid", new TileKey(wastes, TileElevation.MID).serialize());
		assertEquals(new TileKey(wastes, null, true), TileKey.deserialize("minecraft:nether_wastes|lava"));
		assertEquals(new TileKey(wastes, TileElevation.MID, true), TileKey.deserialize(new TileKey(wastes, TileElevation.MID, true).serialize()));
	}
}
