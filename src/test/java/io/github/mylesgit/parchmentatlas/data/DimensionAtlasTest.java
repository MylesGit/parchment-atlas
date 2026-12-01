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
	void refusesAnUnknownFormat() {
		byte[] future = {0, 0, 0x7F, 0x7F, 0, 0, 0, 0};
		assertThrows(IOException.class, () -> DimensionAtlas.read(new DataInputStream(new ByteArrayInputStream(future))));
	}
}
