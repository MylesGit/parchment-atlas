package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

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

	@Test
	void trailIsFullNearYouAndFadesToNothingAtItsReach() {
		double reach = Trails.reach(1); // Medium
		assertEquals(2_000.0, reach);
		assertEquals(1F, Trails.fade(0, reach));
		assertEquals(1F, Trails.fade(1_000, reach), "the newer half is drawn in full");
		assertEquals(0.5F, Trails.fade(1_500, reach), 0.001F);
		assertEquals(0F, Trails.fade(2_000, reach));
		assertEquals(0F, Trails.fade(50_000, reach));
		float previous = 1;
		for (int behind = 0; behind <= 2_000; behind += 50) {
			float f = Trails.fade(behind, reach);
			assertTrue(f <= previous, "never gets stronger further back");
			previous = f;
		}
	}

	@Test
	void unlimitedNeverFades() {
		double reach = Trails.reach(3);
		assertTrue(Double.isInfinite(reach));
		assertEquals(1F, Trails.fade(1_000_000, reach));
	}

	@Test
	void lengthsGrowAndOutOfRangeSettingsAreClamped() {
		assertTrue(Trails.reach(0) < Trails.reach(1) && Trails.reach(1) < Trails.reach(2) && Trails.reach(2) < Trails.reach(3));
		assertEquals(Trails.reach(0), Trails.reach(-5));
		assertEquals(Trails.reach(3), Trails.reach(99));
	}

	@Test
	void lineLengthIsBlocksWalked() {
		Trails trails = new Trails();
		for (int x = 0; x <= 60; x += 6) trails.record(OVERWORLD, x, 0);
		for (int z = 6; z <= 30; z += 6) trails.record(OVERWORLD, 60, z);
		assertEquals(90, trails.trips().getLast().lines().getFirst().length(), 0.001);
	}

	/** Three sessions, each a 30-block walk east in the Overworld, then 30 blocks in the Nether in the latest one. */
	private static Trails threeSessions() {
		Trails trails = new Trails();
		for (int session = 0; session < 3; session++) {
			trails = Trails.fromJson(trails.toJson());
			for (int x = 0; x <= 30; x += 6) trails.record(OVERWORLD, session * 1000 + x, 0);
		}
		for (int x = 0; x <= 30; x += 6) trails.record(NETHER, x, 500);
		return trails;
	}

	@Test
	void theMapShowsOnlyItsOwnDimensionNewestFirstAndOlderSessionsFainter() {
		List<Trails.Shown> shown = threeSessions().shown(OVERWORLD, false, Double.POSITIVE_INFINITY);
		assertEquals(3, shown.size());
		assertEquals(2000, shown.get(0).line().x(0), "the latest session first");
		assertEquals(List.of(0xE6, 0xA0, 0x70), shown.stream().map(Trails.Shown::alpha).toList());
		// The Nether walk counts toward how far behind you the Overworld lines are.
		assertEquals(30, shown.get(0).endBehind(), 0.001);
		assertEquals(60, shown.get(1).endBehind(), 0.001);
	}

	@Test
	void thisSessionOnlyAndTheReachCutLinesOff() {
		Trails trails = threeSessions();
		assertEquals(1, trails.shown(OVERWORLD, true, Double.POSITIVE_INFINITY).size());
		// 30 blocks in the Nether, then 30 in the latest Overworld line: a reach of 45 stops inside it.
		List<Trails.Shown> near = trails.shown(OVERWORLD, false, 45);
		assertEquals(1, near.size());
		assertTrue(near.getFirst().newestAlpha(45) < 0xE6, "fading toward the reach");
		assertEquals(0xE6, trails.shown(NETHER, false, 45).getFirst().newestAlpha(45));
	}
}
