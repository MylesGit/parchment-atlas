package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Measured biome colors: when they're trusted, when the map repaints, and saving. */
class SurfaceColorsTest {
	private static final Identifier PLAINS = Identifier.withDefaultNamespace("plains");
	private static final Identifier OCEAN = Identifier.withDefaultNamespace("ocean");

	@Test
	void aBiomeIsTrustedAfterEnoughSamples() {
		SurfaceColors colors = new SurfaceColors();
		int generation = colors.generation();
		for (int i = 0; i < SurfaceColors.MIN_SAMPLES - 1; i++) colors.add(PLAINS, 0x6E8B45);
		assertEquals(0, colors.get(PLAINS));
		assertEquals(generation, colors.generation());
		colors.add(PLAINS, 0x6E8B45);
		assertEquals(0xFF6E8B45, colors.get(PLAINS));
		assertEquals(generation + 1, colors.generation(), "publishing a color repaints the map once");
	}

	@Test
	void smallDriftDoesNotRepaint() {
		SurfaceColors colors = new SurfaceColors();
		for (int i = 0; i < SurfaceColors.MIN_SAMPLES; i++) colors.add(PLAINS, 0x6E8B45);
		int generation = colors.generation();
		for (int i = 0; i < 5; i++) colors.add(PLAINS, 0x707070);
		assertEquals(generation, colors.generation());
	}

	@Test
	void samplesAreAveraged() {
		SurfaceColors colors = new SurfaceColors();
		for (int i = 0; i < SurfaceColors.MIN_SAMPLES / 2; i++) {
			colors.add(OCEAN, 0x3665C4);
			colors.add(OCEAN, 0x4C7A2E);
		}
		assertEquals(0xFF000000 | (0x36 + 0x4C) / 2 << 16 | (0x65 + 0x7A) / 2 << 8 | (0xC4 + 0x2E) / 2, colors.get(OCEAN));
	}

	@Test
	void oldSamplesFadeSoChangesShowUp() {
		SurfaceColors colors = new SurfaceColors();
		for (int i = 0; i < 40_000; i++) colors.add(PLAINS, 0x000000);
		for (int i = 0; i < 40_000; i++) colors.add(PLAINS, 0xFFFFFF);
		assertTrue((colors.get(PLAINS) & 0xFF) > 0xA0);
	}

	@Test
	void savesAndLoads() {
		SurfaceColors colors = new SurfaceColors();
		for (int i = 0; i < SurfaceColors.MIN_SAMPLES; i++) colors.add(PLAINS, 0x6E8B45);
		assertTrue(colors.isDirty());
		JsonObject json = colors.toJson();
		assertFalse(colors.isDirty());
		SurfaceColors loaded = new SurfaceColors();
		int generation = loaded.generation();
		loaded.readJson(JsonParser.parseString(json.toString()).getAsJsonObject());
		assertEquals(colors.get(PLAINS), loaded.get(PLAINS));
		assertNotEquals(generation, loaded.generation(), "loading repaints the map");
	}

	@Test
	void filesFromAnotherFormatAreMeasuredAgain() {
		SurfaceColors old = new SurfaceColors();
		old.readJson(JsonParser.parseString("{\"minecraft:swamp\":[120,120,110,500]}").getAsJsonObject());
		assertEquals(0, old.get(Identifier.withDefaultNamespace("swamp")));
		assertTrue(old.isDirty(), "the old file gets replaced");
	}

	@Test
	void brokenEntriesAreSkipped() {
		SurfaceColors colors = new SurfaceColors();
		colors.readJson(JsonParser.parseString("{\"version\":" + SurfaceColors.FORMAT
			+ ",\"biomes\":{\"bad id!\":[1,2,3,99],\"minecraft:x\":[1,2],\"minecraft:y\":\"no\",\"minecraft:z\":[1,2,3,-5]}}").getAsJsonObject());
		assertEquals(0, colors.get(Identifier.withDefaultNamespace("z")));
	}

	@Test
	void lavaSeaChunksAreSavedWithTheColors() {
		SurfaceColors colors = new SurfaceColors();
		assertTrue(colors.setLavaSea(3, -7, true));
		assertFalse(colors.setLavaSea(3, -7, true), "already lava: nothing changes");
		colors.setLavaSea(-2_000_000, 2_000_000, true);
		assertTrue(colors.isDirty());
		SurfaceColors loaded = new SurfaceColors();
		loaded.readJson(JsonParser.parseString(colors.toJson().toString()).getAsJsonObject());
		assertTrue(loaded.isLavaSea(3, -7));
		assertTrue(loaded.isLavaSea(-2_000_000, 2_000_000));
		assertFalse(loaded.isLavaSea(-7, 3));
		assertTrue(loaded.setLavaSea(3, -7, false));
		assertFalse(loaded.isLavaSea(3, -7));
	}
}
