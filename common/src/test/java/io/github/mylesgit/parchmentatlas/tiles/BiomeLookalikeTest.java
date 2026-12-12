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
		drawnLike("parchment_atlas:end_wilds", "biomesoplenty:end_wilds", List.of("minecraft:is_end"), ANY);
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
		drawnLike("parchment_atlas:end_lake", "betterend:megalake", List.of("minecraft:is_end"), ANY);
	}

	@Test
	void moddedEndBiomesGetTheirOwnLooks() {
		List<String> end = List.of("minecraft:is_end");
		drawnLike("parchment_atlas:end_forest", "enderscape:veiled_woodlands", end, ANY);
		drawnLike("parchment_atlas:end_mushroom", "enderscape:celestial_grove", end, ANY);
		drawnLike("parchment_atlas:end_wilds", "enderscape:magnia_fields", end, ANY);
		drawnLike("parchment_atlas:end_cracked", "enderscape:corrupt_barrens", end, ANY);
		drawnLike("small_end_islands", "enderscape:void_sky_islands", end, ANY);
		drawnLike("parchment_atlas:end_crystal", "nullscape:crystal_peaks", end, ANY);
		drawnLike("parchment_atlas:end_cracked", "nullscape:shadowlands", end, ANY);
		drawnLike("small_end_islands", "nullscape:void_barrens", end, ANY);
		drawnLike("parchment_atlas:end_reef", "biomesoplenty:end_reef", end, ANY);
		drawnLike("parchment_atlas:end_cracked", "biomesoplenty:end_corruption", end, ANY);
		drawnLike("parchment_atlas:end_grassland", "betterend:glowing_grasslands", end, ANY);
		drawnLike("parchment_atlas:end_mushroom", "betterend:foggy_mushroomland", end, ANY);
		drawnLike("parchment_atlas:end_jungle", "betterend:umbrella_jungle", end, ANY);
		drawnLike("parchment_atlas:end_chorus_forest", "betterend:chorus_forest", end, ANY);
		drawnLike("end_barrens", "biomesoplenty:end_flats", end, ANY);
		drawnLike("parchment_atlas:end_forest", "betterend:shadow_forest", end, ANY);
		drawnLike("parchment_atlas:end_spires", "betterend:blossoming_spires", end, ANY);
		drawnLike("parchment_atlas:end_starfield", "betterend:ice_starfield", end, ANY);
		drawnLike("parchment_atlas:end_springs", "betterend:sulphur_springs", end, ANY);
		drawnLike("parchment_atlas:end_graveyard", "betterend:dragon_graveyards", end, ANY);
		drawnLike("parchment_atlas:end_oasis", "betterend:neon_oasis", end, ANY);
		drawnLike("parchment_atlas:end_cracked", "phantasm:acidburnt_abysses", end, ANY);
		drawnLike("parchment_atlas:end_amber", "betterend:amber_land", end, ANY);
		drawnLike("parchment_atlas:end_dust", "betterend:dust_wastelands", end, ANY);
		drawnLike("parchment_atlas:end_shrubland", "betterend:dry_shrubland", end, ANY);
		drawnLike("parchment_atlas:end_mesa", "betterend:painted_mountains", end, ANY);
		drawnLike("parchment_atlas:end_forest", "betterend:megalake_grove", end, ANY);
		// Cave biomes lie under the islands; empty caves aren't open void.
		drawnLike("end_barrens", "betterend:empty_aurora_cave", end, ANY);
	}

	@Test
	void regionsUnexploredAndWilderWild() {
		Climate hotDry = new Climate(1.5F, 0.15F, true, true);
		drawnLike("plains", "regions_unexplored:steppe", List.of(), hotDry);
		drawnLike("desert", "somemod:sunbaked_valley", List.of(), hotDry);
		drawnLike("dark_forest", "regions_unexplored:ashen_woodland", List.of(), ANY);
		drawnLike("dripstone_caves", "regions_unexplored:prismachasm", List.of("c:is_cave", "c:is_magical"), ANY);
		drawnLike("savanna", "wilderwild:arid_forest", List.of(), ANY);
	}

	@Test
	void moddedNetherBiomesGetTheirOwnLooks() {
		List<String> nether = List.of("minecraft:is_nether");
		drawnLike("parchment_atlas:nether_mushroom", "betternether:nether_mushroom_forest", nether, ANY);
		drawnLike("parchment_atlas:nether_mushroom", "betternether:old_fungiwoods", nether, ANY);
		drawnLike("parchment_atlas:nether_mushroom", "regions_unexplored:mycotoxic_undergrowth", nether, ANY);
		drawnLike("parchment_atlas:nether_swamp", "betternether:nether_swampland", nether, ANY);
		drawnLike("parchment_atlas:nether_swamp", "betternether:flooded_deltas", nether, ANY);
		drawnLike("parchment_atlas:nether_grass", "betternether:nether_grasslands", nether, ANY);
		drawnLike("parchment_atlas:nether_grass", "regions_unexplored:glistering_meadow", nether, ANY);
		drawnLike("parchment_atlas:nether_grass_sparse", "betternether:nether_poor_grasslands", nether, ANY);
		drawnLike("parchment_atlas:nether_magma", "betternether:nether_magma_land", nether, ANY);
		drawnLike("parchment_atlas:nether_quartz", "cinderscapes:quartz_cavern", nether, ANY);
		drawnLike("parchment_atlas:nether_quartz", "biomesoplenty:crystalline_chasm", nether, ANY);
		// Colors and vanilla Nether kinds still come first.
		drawnLike("crimson_forest", "betternether:crimson_glowing_woods", nether, ANY);
		drawnLike("warped_forest", "betternether:old_warped_woods", nether, ANY);
		drawnLike("soul_sand_valley", "betternether:nether_soul_plain", nether, ANY);
		drawnLike("crimson_forest", "betternether:nether_jungle", nether, ANY);
	}
}
