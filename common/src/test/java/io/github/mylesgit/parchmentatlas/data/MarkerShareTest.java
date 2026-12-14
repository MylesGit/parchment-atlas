package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class MarkerShareTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier HOUSE = Identifier.fromNamespaceAndPath("parchment_atlas", "custom/house");

	@Test
	void sharedTextRoundTrips() {
		String text = MarkerShare.shareText("Home", 120, -45);
		assertEquals("Home (120, -45)", text);
		MarkerShare.Shared s = MarkerShare.parseShared(text);
		assertNotNull(s);
		assertEquals("Home", s.name());
		assertEquals(120, s.x());
		assertEquals(-45, s.z());
	}

	@Test
	void sharedTextIsForgiving() {
		MarkerShare.Shared s = MarkerShare.parseShared("  Wheat farm (big) ( 10 , 64 , -3 ) ");
		assertNotNull(s, "x y z, extra spaces, and brackets in the name");
		assertEquals("Wheat farm (big)", s.name());
		assertEquals(10, s.x());
		assertEquals(-3, s.z(), "the middle number is height");
	}

	@Test
	void otherTextIsNotShared() {
		assertNull(MarkerShare.parseShared("120 -45"), "plain coordinates have no name");
		assertNull(MarkerShare.parseShared("Diamonds at y=-58"));
		assertNull(MarkerShare.parseShared("Village (north)"));
		assertNull(MarkerShare.parseShared("Far (99999999, 0)"), "past the world border");
	}

	@Test
	void markerFilesRoundTripWithoutDeaths() {
		Marker home = new Marker(10, 20, HOUSE, "Home", true).withTask(Marker.Task.OPEN).withNote("Bring a bucket");
		Marker death = new Marker(5, 5, HOUSE, "", false, true);
		JsonObject json = MarkerShare.toJson(Map.of(OVERWORLD, List.of(home, death)));
		Map<Identifier, List<Marker>> read = MarkerShare.fromJson(JsonParser.parseString(json.toString()).getAsJsonObject());
		assertEquals(List.of(home), read.get(OVERWORLD), "same marker, same id; deaths stay private");
	}

	@Test
	void heightsRoundTripAndOldMarkersHaveNone() {
		Marker cave = new Marker(10, 20, HOUSE, "Cave", false).withY(-40);
		Marker old = new Marker(1, 2, HOUSE, "Old", false);
		JsonObject json = MarkerShare.toJson(Map.of(OVERWORLD, List.of(cave, old)));
		List<Marker> read = MarkerShare.fromJson(JsonParser.parseString(json.toString()).getAsJsonObject()).get(OVERWORLD);
		assertEquals(List.of(cave, old), read);
		assertEquals(OptionalInt.of(-40), read.getFirst().y());
		assertTrue(read.get(1).y().isEmpty(), "markers from before heights were kept have none");
		// Moving a marker drops its height (the ground there is looked up again); editing it in place keeps it.
		assertTrue(cave.edited(11, 20, HOUSE, "Cave", false, Marker.Task.NONE).y().isEmpty());
		assertEquals(OptionalInt.of(-40), cave.edited(10, 20, HOUSE, "Cave!", false, Marker.Task.NONE).y());
	}

	@Test
	void bareFilesAndBadEntriesAreRead() {
		String bare = "{\"minecraft:overworld\": [{\"x\": 1, \"z\": 2, \"icon\": \"parchment_atlas:custom/house\"}, {\"x\": \"oops\"}, 7]}";
		List<Marker> read = MarkerShare.fromJson(JsonParser.parseString(bare).getAsJsonObject()).get(OVERWORLD);
		assertEquals(1, read.size());
		assertEquals("", read.getFirst().label());
		assertEquals("", read.getFirst().note(), "no note");
	}

	@Test
	void importingTwiceAddsNothing() {
		Marker mine = new Marker(10, 20, HOUSE, "Home", false);
		Marker copy = new Marker(10, 20, HOUSE, "Home", false); // a friend's own marker at the same spot: new id
		Marker theirs = new Marker(30, 40, HOUSE, "Mine", false);
		List<Marker> fresh = MarkerShare.newOnes(List.of(mine), List.of(mine, copy, theirs, theirs));
		assertEquals(List.of(theirs), fresh);
		assertTrue(MarkerShare.newOnes(List.of(mine, theirs), List.of(theirs)).isEmpty());
	}
}
