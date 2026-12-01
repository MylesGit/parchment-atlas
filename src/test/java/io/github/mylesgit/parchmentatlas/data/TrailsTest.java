package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class TrailsTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");

	@Test
	void recordsAPointEveryFewBlocks() {
		Trails trails = new Trails();
		for (int tick = 0; tick <= 300; tick++) trails.record(OVERWORLD, tick / 5.0, 0); // walking, a tick at a time
		Trails.Line line = trails.trips().getLast().lines().getFirst();
		assertEquals(11, line.size(), "0, 6, 12 ... 60");
		assertTrue(trails.isDirty());
	}

	@Test
	void portalsAndTeleportsBreakTheLine() {
		Trails trails = new Trails();
		trails.record(OVERWORLD, 0, 0);
		trails.record(OVERWORLD, 10, 0);
		trails.record(NETHER, 1, 0);         // through a portal
		trails.record(NETHER, 8, 0);
		trails.record(NETHER, 500, 0);       // teleported
		assertEquals(1, trails.trips().size());
		assertEquals(3, trails.trips().getLast().lines().size());
	}

	@Test
	void eachSessionIsATripAndOnlyTheLastThreeAreKept() {
		Trails trails = new Trails();
		for (int session = 0; session < 5; session++) {
			trails = Trails.fromJson(trails.toJson()); // leaving and joining again
			trails.record(OVERWORLD, session * 100, 0);
			trails.record(OVERWORLD, session * 100 + 10, 0);
		}
		assertEquals(Trails.MAX_TRIPS, trails.trips().size());
		assertEquals(400, trails.trips().getLast().lines().getFirst().x(0), "the newest session is last");
	}

	@Test
	void longTripsDropTheirOldestPoints() {
		Trails trails = new Trails();
		for (int i = 0; i < Trails.MAX_POINTS + 50; i++) trails.record(OVERWORLD, i * Trails.STEP, 0);
		Trails.Trip trip = trails.trips().getLast();
		assertEquals(Trails.MAX_POINTS, trip.lines().getFirst().size());
		assertEquals(50 * Trails.STEP, trip.lines().getFirst().x(0));
	}

	@Test
	void survivesSavingAndALooseFile() {
		Trails trails = new Trails();
		trails.record(OVERWORLD, 0, 0);
		trails.record(OVERWORLD, 0, 20);
		Trails back = Trails.fromJson(JsonParser.parseString(trails.toJson().toString()).getAsJsonObject());
		assertEquals(20, back.trips().getFirst().lines().getFirst().z(1));
		assertEquals(0, Trails.fromJson(JsonParser.parseString("{\"version\":1}").getAsJsonObject()).trips().size());
	}
}
