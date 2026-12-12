package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** Shared map files: what goes in comes back out. */
class MapShareTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier HOUSE = Identifier.fromNamespaceAndPath("parchment_atlas", "custom/house");

	@Test
	void roundTrips() throws IOException {
		DimensionAtlas atlas = new DimensionAtlas();
		TileKey forest = new TileKey(Identifier.withDefaultNamespace("forest"), TileElevation.MID);
		atlas.put(3, -7, forest);
		Marker home = new Marker(10, 20, HOUSE, "Home", false);

		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		MapShare.write(Map.of(OVERWORLD, atlas.snapshot()), Map.of(OVERWORLD, List.of(home)), bytes);
		MapShare.Shared shared = MapShare.read(new ByteArrayInputStream(bytes.toByteArray()));

		assertEquals(forest, shared.maps().get(OVERWORLD).get(3, -7));
		assertEquals(1, shared.maps().get(OVERWORLD).size());
		assertEquals(home.id(), shared.markers().get(OVERWORLD).get(0).id());
	}

	@Test
	void refusesOtherFiles() {
		assertThrows(IOException.class, () -> MapShare.read(new ByteArrayInputStream("{\"markers\":{}}".getBytes())));
	}
}
