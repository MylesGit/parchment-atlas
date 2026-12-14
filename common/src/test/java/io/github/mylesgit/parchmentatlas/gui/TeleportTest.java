package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.Dimensions;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeleportTest {
	@Test
	void aKeptHeightIsUsedAsItIs() {
		assertEquals("tp @s 100.5 -23 -39.5", Teleport.command(100, OptionalInt.of(-23), -40, Dimensions.OVERWORLD));
		assertEquals("tp @s 8.5 41 -3.5", Teleport.command(8, OptionalInt.of(41), -4, Dimensions.NETHER));
	}

	@Test
	void withoutAHeightItLandsOnTheTopBlockWithAirAboveIncludingWater() {
		assertEquals("execute positioned 100.5 0 -39.5 positioned over world_surface run tp @s ~ ~ ~",
			Teleport.command(100, OptionalInt.empty(), -40, Dimensions.OVERWORLD));
	}

	@Test
	void withoutAHeightTheNetherLooksForTheFloorUnderTheRoof() {
		assertEquals("spreadplayers 8.5 -3.5 0 1 under 120 false @s", Teleport.command(8, OptionalInt.empty(), -4, Dimensions.NETHER));
	}

	@Test
	void withoutAHeightTheEndRefusesTheVoid() {
		assertEquals("spreadplayers 1000.5 0.5 0 1 false @s", Teleport.command(1000, OptionalInt.empty(), 0, Dimensions.END));
	}

	@Test
	void aHeightAtTheWorldsFloorOrOutsideItIsNotUsed() {
		assertEquals(OptionalInt.of(64), Teleport.usableHeight(OptionalInt.of(64), 0, 255));
		assertEquals(OptionalInt.empty(), Teleport.usableHeight(OptionalInt.of(0), 0, 255), "the End's empty void reads as its floor");
		assertEquals(OptionalInt.empty(), Teleport.usableHeight(OptionalInt.of(-70), -64, 319), "a death in the void");
		assertEquals(OptionalInt.empty(), Teleport.usableHeight(OptionalInt.of(400), -64, 319));
		assertEquals(OptionalInt.empty(), Teleport.usableHeight(OptionalInt.empty(), -64, 319));
	}
}
