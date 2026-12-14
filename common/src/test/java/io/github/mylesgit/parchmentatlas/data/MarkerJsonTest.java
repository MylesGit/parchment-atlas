package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class MarkerJsonTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");
	private static final Identifier HOUSE = Identifier.fromNamespaceAndPath("parchment_atlas", "custom/house");

	private static JsonObject parse(String json) {
		return JsonParser.parseString(json).getAsJsonObject();
	}

	@Test
	void everyFieldRoundTrips() {
		Marker death = new Marker(5, -5, HOUSE, "Fell", true, true, Marker.Task.DONE, UUID.randomUUID(), "Lava", OptionalInt.of(-12));
		JsonObject o = MarkerJson.write(death);
		assertTrue(MarkerJson.isDeath(o));
		assertTrue(MarkerJson.hasId(o));
		assertEquals(death, MarkerJson.read(parse(o.toString())));
	}

	@Test
	void defaultsAreLeftOut() {
		JsonObject o = MarkerJson.write(new Marker(1, 2, HOUSE, "", false));
		assertEquals(List.of("x", "z", "icon", "label", "id"), List.copyOf(o.keySet()));
	}

	@Test
	void aMissingOrBadIdGetsANewOne() {
		JsonObject none = parse("{\"x\": 1, \"z\": 2, \"icon\": \"parchment_atlas:custom/house\"}");
		JsonObject bad = parse("{\"x\": 1, \"z\": 2, \"icon\": \"parchment_atlas:custom/house\", \"id\": \"nope\"}");
		assertFalse(MarkerJson.hasId(none));
		assertFalse(MarkerJson.hasId(bad));
		assertNotNull(MarkerJson.read(none));
		assertNotNull(MarkerJson.read(bad));
	}

	@Test
	void aBadIconIsSkipped() {
		assertNull(MarkerJson.read(parse("{\"x\": 1, \"z\": 2, \"icon\": \"Not An Id\"}")));
	}

	@Test
	void filesLeaveOutEmptyDimensions() {
		Marker home = new Marker(10, 20, HOUSE, "Home", false);
		JsonObject file = MarkerJson.file(Map.of(OVERWORLD, List.of(home), NETHER, List.of()));
		assertEquals(MarkerJson.FORMAT, file.get("version").getAsInt());
		JsonObject markers = file.getAsJsonObject("markers");
		assertEquals(1, markers.size());
		assertEquals(1, markers.getAsJsonArray("minecraft:overworld").size());
	}
}
