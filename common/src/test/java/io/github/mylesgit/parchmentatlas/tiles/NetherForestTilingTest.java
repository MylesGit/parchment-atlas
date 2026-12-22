package io.github.mylesgit.parchmentatlas.tiles;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherForestTilingTest {
	private static final String TILES = "/assets/parchment_atlas/atlas/tile/biome/nether/";

	@Test
	void forestsEndInEdgePiecesAtTheirPatches() {
		// A forest tile that took a sparse patch for more forest would draw its interior pieces there, and the trees
		// that reach across them would be cut off where the patch's art begins. Like the Overworld's forests and
		// their grassy clearings, the patch tiles into the forest and the forest draws its own edge.
		assertOneWay("warped/warped_forest_low.json", "grass/nether_grass_1.json", "nether_grass", "warped_forest");
		assertOneWay("crimson/crimson_forest_low.json", "mushroom/nether_mushroom_1.json", "nether_mushroom", "crimson_forest");
	}

	private static void assertOneWay(String forest, String patch, String patchTag, String forestTag) {
		assertFalse(tilesTo(forest).contains(new JsonPrimitive("#parchment_atlas:" + patchTag)), forest + " must not tile into " + patchTag);
		assertTrue(tilesTo(patch).contains(new JsonPrimitive("#parchment_atlas:" + forestTag)), patch + " tiles into " + forestTag);
	}

	private static JsonArray tilesTo(String path) {
		try (InputStream in = NetherForestTilingTest.class.getResourceAsStream(TILES + path)) {
			JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			return json.getAsJsonArray("tilesTo");
		} catch (Exception e) {
			throw new IllegalStateException(path, e);
		}
	}
}
