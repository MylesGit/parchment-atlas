package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeleportTest {
	@Test
	void aKeptHeightIsUsedAsItIs() {
		assertEquals("tp @s 100.5 -23 -40.5", Teleport.command(100, -23, -40, "minecraft:overworld"));
		assertEquals("tp @s 8.5 41 -3.5", Teleport.command(8, 41, -4, "minecraft:the_nether"));
	}

	@Test
	void withoutAHeightItLandsOnTheTopBlockWithAirAboveIncludingWater() {
		assertEquals("execute positioned 100.5 0 -40.5 positioned over world_surface run tp @s ~ ~ ~",
			Teleport.command(100, Marker.NO_Y, -40, "minecraft:overworld"));
	}

	@Test
	void withoutAHeightTheNetherLooksForTheFloorUnderTheRoof() {
		assertEquals("spreadplayers 8.5 -3.5 0 1 under 120 false @s", Teleport.command(8, Marker.NO_Y, -4, "minecraft:the_nether"));
	}

	@Test
	void withoutAHeightTheEndRefusesTheVoid() {
		assertEquals("spreadplayers 1000.5 0.5 0 1 false @s", Teleport.command(1000, Marker.NO_Y, 0, "minecraft:the_end"));
	}
}
