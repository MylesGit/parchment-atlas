package io.github.mylesgit.parchmentatlas.tiles;

import io.github.mylesgit.parchmentatlas.tiles.BiomeLookalike.Climate;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** How biomes without their own tiles pick the vanilla biome they're drawn like. */
class BiomeLookalikeTest {
	private static final Climate ANY = Climate.UNKNOWN;

	private static void drawnLike(String expected, String biome, Collection<String> tags, Climate climate) {
		assertEquals(expected, BiomeLookalike.choose(biome, tags, climate), biome);
	}

	@Test
	void namesDecideFirst() {
		drawnLike("flower_forest", "terralith:lavender_forest", List.of(), ANY);
		drawnLike("basalt_deltas", "terralith:volcanic_peaks", List.of(), ANY);
		drawnLike("mangrove_swamp", "biomesoplenty:bayou", List.of(), ANY);
		drawnLike("desert", "somemod:sandstone_valley", List.of(), ANY);
	}

	@Test
	void flowersOnOpenLandAreFlowerFields() {
		drawnLike("sunflower_plains", "natures_spirit:carnation_fields", List.of(), ANY);
	}

	@Test
	void lushMeansLushCavesOnlyUnderground() {
		drawnLike("plains", "somemod:lush_valley", List.of(), ANY);
		drawnLike("lush_caves", "somemod:lush_caves_deep", List.of("c:is_cave"), ANY);
	}

	@Test
	void tagsDecideWhenTheNameGivesNothingAway() {
		drawnLike("jungle", "somemod:place", List.of("minecraft:is_jungle"), ANY);
		drawnLike("taiga", "somemod:place", List.of("c:tree_coniferous"), ANY);
		drawnLike("grove", "somemod:place", List.of("forge:is_snowy", "minecraft:is_forest"), ANY);
		drawnLike("warm_ocean", "somemod:warm_reef_ocean", List.of("minecraft:is_ocean"), ANY);
	}

	@Test
	void climateDecidesLast() {
		drawnLike("badlands", "somemod:zone_42", List.of(), new Climate(2.0F, 0.0F, false, true));
		drawnLike("snowy_plains", "somemod:zone_43", List.of(), new Climate(-0.5F, 0.5F, true, true));
	}

	@Test
	void coldBiomesGetTheSnowyVersion() {
		drawnLike("grove", "somemod:maple_woods", List.of(), new Climate(-0.3F, 0.5F, true, true));
	}

	@Test
	void netherAndEndBiomesStayInTheirDimension() {
		drawnLike("basalt_deltas", "biomesoplenty:erupting_inferno", List.of("minecraft:is_nether"), ANY);
		drawnLike("soul_sand_valley", "biomesoplenty:withered_abyss", List.of("minecraft:is_nether"), ANY);
		drawnLike("end_highlands", "biomesoplenty:end_wilds", List.of("minecraft:is_end"), ANY);
		drawnLike("small_end_islands", "betterend:empty_end_void", List.of("minecraft:is_end"), ANY);
	}

	@Test
	void namesFromBigWorldgenPacksThatUsedToMislead() {
		drawnLike("jungle", "biomesoplenty:fungal_jungle", List.of("c:is_jungle"), ANY);
		drawnLike("savanna", "terralith:ashen_savanna", List.of("c:is_savanna"), ANY);
		drawnLike("windswept_gravelly_hills", "terralith:gravel_desert", List.of(), ANY);
		drawnLike("windswept_gravelly_hills", "biomesoplenty:cold_desert", List.of(), ANY);
	}

	@Test
	void magicalBiomesAreWoodsNotMushroomIslands() {
		drawnLike("forest", "biomeswevegone:enchanted_tangle", List.of("c:is_magical"), ANY);
		drawnLike("forest", "biomeswevegone:skyris_vale", List.of("c:is_magical"), ANY);
		drawnLike("mushroom_fields", "somemod:place", List.of("c:is_mushroom"), ANY);
	}

	@Test
	void moddedNetherAndEndWords() {
		drawnLike("crimson_forest", "incendium:weeping_valley", List.of("minecraft:is_nether"), ANY);
		drawnLike("end_highlands", "betterend:megalake", List.of("minecraft:is_end"), ANY);
		drawnLike("end_highlands", "betterend:glowing_grasslands", List.of("minecraft:is_end"), ANY);
	}
}
