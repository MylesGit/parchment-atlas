package io.github.mylesgit.parchmentatlas.tiles;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Picks which vanilla biome a modded biome should be drawn like, when no resource pack gives it tiles of its own.
 * Pure logic with no game classes, so it can be tested against real worldgen mods' biome lists.
 * <ol>
 * <li><b>Name.</b> The biome id is the most specific clue a mod gives ("lavender_forest", "volcanic_peaks",
 *     "snowy_maple_forest"), so recognizable words in it decide the kind of terrain first.</li>
 * <li><b>Tags.</b> Otherwise the biome's tags decide: vanilla {@code minecraft:is_*}, conventional tags in both the
 *     current ({@code c:is_snowy}) and older ({@code c:snowy}, {@code c:climate_hot}) naming, and Forge's
 *     {@code forge:is_*}.</li>
 * <li><b>Climate.</b> Otherwise temperature, rainfall and precipitation decide.</li>
 * </ol>
 * Then the climate picks the variant: a cold "forest" is drawn as a snowy grove, a cold beach as a snowy beach, and
 * so on.
 */
public final class BiomeLookalike {
	/** What the client knows about a biome's climate; {@code known} is false if it couldn't be read. */
	public record Climate(float temperature, float downfall, boolean precipitation, boolean known) {
		public static final Climate UNKNOWN = new Climate(0.8F, 0.4F, true, false);

		boolean cold() {
			return known && temperature <= 0.15F;
		}

		boolean hot() {
			return known && temperature >= 1.0F;
		}

		boolean dry() {
			return known && (!precipitation || downfall <= 0.2F);
		}

		boolean wet() {
			return known && downfall >= 0.8F;
		}
	}

	/** Kinds of terrain, each with the vanilla biome drawn for it in a normal and a cold climate. */
	enum Kind {
		CHERRY("cherry_grove", "cherry_grove"),
		MUSHROOM("mushroom_fields", "mushroom_fields"),
		MANGROVE("mangrove_swamp", "mangrove_swamp"),
		SWAMP("swamp", "swamp"),
		BAMBOO("bamboo_jungle", "bamboo_jungle"),
		JUNGLE("jungle", "jungle"),
		SAVANNA("savanna", "savanna"),
		BADLANDS("badlands", "badlands"),
		DESERT("desert", "snowy_plains"),
		ICE_SPIKES("ice_spikes", "ice_spikes"),
		TAIGA("taiga", "snowy_taiga"),
		BIRCH("birch_forest", "grove"),
		DARK_FOREST("dark_forest", "dark_forest"),
		FLOWER_FOREST("flower_forest", "flower_forest"),
		FLOWER_FIELD("sunflower_plains", "snowy_plains"),
		FOREST("forest", "grove"),
		MEADOW("meadow", "snowy_slopes"),
		PLAINS("plains", "snowy_plains"),
		PEAKS("stony_peaks", "frozen_peaks"),
		JAGGED_PEAKS("jagged_peaks", "jagged_peaks"),
		HILLS("windswept_hills", "snowy_slopes"),
		GRAVELLY_HILLS("windswept_gravelly_hills", "snowy_slopes"),
		STONY_SHORE("stony_shore", "stony_shore"),
		BEACH("beach", "snowy_beach"),
		OCEAN("ocean", "frozen_ocean"),
		WARM_OCEAN("warm_ocean", "frozen_ocean"),
		RIVER("river", "frozen_river"),
		VOLCANIC("basalt_deltas", "basalt_deltas"),
		LUSH_CAVES("lush_caves", "lush_caves"),
		CAVES("dripstone_caves", "dripstone_caves"),
		DEEP_DARK("deep_dark", "deep_dark"),
		NETHER_CRIMSON("crimson_forest", "crimson_forest"),
		NETHER_WARPED("warped_forest", "warped_forest"),
		NETHER_SOUL("soul_sand_valley", "soul_sand_valley"),
		NETHER_BASALT("basalt_deltas", "basalt_deltas"),
		NETHER("nether_wastes", "nether_wastes"),
		END_HIGHLANDS("end_highlands", "end_highlands"),
		END("end_barrens", "end_barrens"),
		VOID("the_void", "the_void");

		final String normal, cold;

		Kind(String normal, String cold) {
			this.normal = normal;
			this.cold = cold;
		}
	}

	/** Words in biome ids, most specific first. A word matches whole words in the id ("lavender_forest"). */
	// The mod's own End looks, drawn like no vanilla biome (assets/parchment_atlas/atlas/biome/end_*.json).
	static final String END_FOREST = "parchment_atlas:end_forest";
	static final String END_MUSHROOM = "parchment_atlas:end_mushroom";
	static final String END_CRYSTAL = "parchment_atlas:end_crystal";
	static final String END_CRACKED = "parchment_atlas:end_cracked";
	static final String END_WILDS = "parchment_atlas:end_wilds";
	static final String END_REEF = "parchment_atlas:end_reef";
	// ...and Nether looks (assets/parchment_atlas/atlas/biome/nether_*.json).
	static final String NETHER_MUSHROOM = "parchment_atlas:nether_mushroom";
	static final String NETHER_SWAMP = "parchment_atlas:nether_swamp";
	static final String NETHER_GRASS = "parchment_atlas:nether_grass";
	static final String NETHER_QUARTZ = "parchment_atlas:nether_quartz";

	/** Names that say the land is grass, so a hot, dry climate still draws grass rather than sand. */
	private static final List<String> GRASSY = List.of("steppe", "steppes", "prairie", "prairies", "grassland", "grasslands", "pasture",
		"pastures", "shrubland", "shrublands", "meadow", "meadows", "field", "fields");

	private record Word(Kind kind, List<String> words) {
	}

	private static final List<Word> WORDS = List.of(
		// Names whose usual word would mislead: a fungal jungle is a jungle, an ashen savanna
		// is a savanna, and a gravel or cold desert is stony ground rather than sand.
		new Word(Kind.JUNGLE, List.of("fungal_jungle")),
		new Word(Kind.SAVANNA, List.of("ashen_savanna")),
		new Word(Kind.GRAVELLY_HILLS, List.of("gravel_desert", "cold_desert")),
		// A burnt forest is dead woods, not a volcano; an arid forest is dry savanna woodland, not sand.
		new Word(Kind.DARK_FOREST, List.of("ashen_woodland", "ashen_forest", "burnt_forest")),
		new Word(Kind.SAVANNA, List.of("arid_forest", "dry_forest")),
		new Word(Kind.CHERRY, List.of("cherry", "sakura", "blossom", "blossoming")),
		new Word(Kind.DEEP_DARK, List.of("deep_dark", "sculk")),
		new Word(Kind.CAVES, List.of("cave", "caves", "cavern", "caverns", "underground", "depths", "dripstone", "grotto")),
		new Word(Kind.MANGROVE, List.of("mangrove", "mangroves")),
		new Word(Kind.MUSHROOM, List.of("mushroom", "mushrooms", "fungal", "mycelium", "shroom")),
		new Word(Kind.ICE_SPIKES, List.of("ice_spikes", "glacier", "glacial", "iceberg", "icebergs")),
		new Word(Kind.VOLCANIC, List.of("volcano", "volcanic", "volcanoes", "caldera", "ashen", "ash", "basalt", "magma", "lava")),
		new Word(Kind.WARM_OCEAN, List.of("reef", "coral", "tropical_ocean", "warm_ocean")),
		new Word(Kind.OCEAN, List.of("ocean", "sea", "seas", "abyss", "abyssal")),
		new Word(Kind.RIVER, List.of("river", "rivers", "creek", "stream", "lake", "lakes", "lagoon", "pond", "delta", "estuary", "fjord", "fjords")),
		new Word(Kind.STONY_SHORE, List.of("stony_shore", "rocky_shore", "cliffs_shore", "rocky_beach", "gravel_beach", "stony_beach")),
		new Word(Kind.BEACH, List.of("beach", "beaches", "shore", "shores", "coast", "coastal", "dune_beach")),
		new Word(Kind.MANGROVE, List.of("bayou")),
		new Word(Kind.SWAMP, List.of("swamp", "swamps", "marsh", "marshes", "marshland", "bog", "bogs", "fen", "fens", "wetland", "wetlands", "mire", "moor", "moors", "floodplain", "bayou")),
		new Word(Kind.BAMBOO, List.of("bamboo")),
		new Word(Kind.JUNGLE, List.of("jungle", "jungles", "rainforest", "rainforests", "tropics", "tropical", "rain_forest")),
		new Word(Kind.BADLANDS, List.of("badlands", "mesa", "mesas", "canyon", "canyons", "red_rock", "painted", "butte", "buttes", "outback", "terracotta")),
		new Word(Kind.SAVANNA, List.of("savanna", "savannah", "savannas", "veld", "scrubland", "acacia", "baobab", "chaparral")),
		new Word(Kind.DESERT, List.of("desert", "deserts", "dune", "dunes", "sand", "sandy", "sandstone", "oasis", "arid", "wasteland", "wastelands", "sahara", "barren", "salt_flats", "salt")),
		new Word(Kind.DARK_FOREST, List.of("dark_forest", "dark", "spooky", "haunted", "ominous", "shadow", "shadowed", "gloom", "gloomy", "pale", "dead", "deadwood", "eerie", "creaking")),
		new Word(Kind.TAIGA, List.of("taiga", "boreal", "conifer", "coniferous", "pine", "pines", "spruce", "redwood", "redwoods", "sequoia", "fir", "firs", "larch", "cedar", "evergreen")),
		new Word(Kind.BIRCH, List.of("birch", "aspen", "aspens", "silver_birch")),
		new Word(Kind.FLOWER_FOREST, List.of("flower", "flowers", "flowering", "floral", "lavender", "tulip", "tulips", "garden", "gardens", "blooming", "bloom", "wisteria", "orchard", "lilac", "poppy", "rose", "carnation", "marigold", "heather")),
		new Word(Kind.JAGGED_PEAKS, List.of("jagged", "spires", "spire", "crag", "crags")),
		// Adjectives like "alpine", "rocky" or "snowy" only describe; the noun ("grove", "shrubland") decides.
		new Word(Kind.PEAKS, List.of("peak", "peaks", "mountain", "mountains", "alps", "summit", "summits", "massif", "range", "ridge", "ridges", "cliff", "cliffs", "granite")),
		new Word(Kind.GRAVELLY_HILLS, List.of("gravel", "gravelly", "scree", "shingle")),
		new Word(Kind.HILLS, List.of("hills", "hill", "highlands", "highland", "uplands", "upland", "plateau", "plateaus", "windswept", "foothills", "mounds", "slopes", "slope")),
		new Word(Kind.FOREST, List.of("forest", "forests", "woods", "woodland", "woodlands", "grove", "groves", "thicket", "maple", "oak", "oaks", "beech", "willow", "timberland", "copse", "weald", "temperate_forest", "covert", "woody", "wooded", "forested")),
		new Word(Kind.MEADOW, List.of("meadow", "meadows", "glade", "glades")),
		new Word(Kind.PLAINS, List.of("plains", "plain", "prairie", "prairies", "field", "fields", "grassland", "grasslands", "pasture", "pastures", "lowland", "lowlands", "valley", "valleys", "shrubland", "shrublands", "heath", "heathland", "tundra", "steppe", "steppes", "clearing", "clearings", "wilds", "snowfield", "snowfields", "snowy", "frozen", "winter", "arctic", "frost", "frosty", "polar"))
	);

	private static final List<String> OPEN_LAND = List.of("field", "fields", "meadow", "meadows", "plains", "plain", "valley", "valleys", "prairie", "shrubland", "glade");

	private BiomeLookalike() {
	}

	/**
	 * @param biomeId the modded biome, e.g. {@code terralith:lavender_forest}
	 * @param tags    every tag the biome is in, as strings like {@code c:is_snowy}
	 * @return the vanilla biome path to draw it like, e.g. {@code flower_forest}, or for End and Nether biomes possibly one
	 *         of the mod's own looks as a full id, e.g. {@code parchment_atlas:end_forest}
	 */
	public static String choose(String biomeId, Collection<String> tags, Climate climate) {
		Set<String> t = Set.copyOf(tags);
		String path = biomeId.substring(biomeId.indexOf(':') + 1).toLowerCase(Locale.ROOT);
		String words = "_" + path.replace('/', '_').replace('-', '_') + "_";

		// The dimension comes first: a "forest" in the Nether is a Nether forest.
		if (any(t, "c:is_void", "c:void", "forge:is_void")) return Kind.VOID.normal;
		if (any(t, "minecraft:is_end", "c:is_end", "c:in_the_end", "c:end_islands", "c:is_outer_end_island", "forge:is_end")) return end(words, t);
		if (any(t, "minecraft:is_nether", "c:is_nether", "c:in_nether", "forge:is_nether")) return nether(words, t);

		Kind kind = byName(words);
		if (kind == null) kind = byTags(t);
		if (kind == null) kind = byClimate(climate);
		// Flowers on open land are a flower field, not a forest.
		if (kind == Kind.FLOWER_FOREST && hasWord(words, OPEN_LAND)) kind = Kind.FLOWER_FIELD;
		// A generic name ("valley", "highlands") in a hot, rainless climate is desert country.
		if ((kind == Kind.PLAINS || kind == Kind.MEADOW) && climate.hot() && climate.dry() && !hasWord(words, GRASSY)) kind = climate.temperature >= 1.6F ? Kind.BADLANDS : Kind.DESERT;
		// Cave biomes with plants are lush caves; elsewhere "lush" just means green.
		if (kind == Kind.CAVES && hasWord(words, List.of("lush", "jungle", "moss", "mossy", "overgrown", "verdant", "garden"))) kind = Kind.LUSH_CAVES;
		boolean cold = climate.cold() || (!climate.known && any(t, "c:is_snowy", "c:snowy", "c:is_icy", "c:icy", "c:is_cold", "c:climate_cold",
			"c:is_cold/overworld", "forge:is_snowy", "forge:is_cold", "forge:is_cold/overworld", "minecraft:spawns_snow_foxes"));
		return cold ? kind.cold : kind.normal;
	}

	/** End biomes from other mods: their own End looks (trees, mushrooms, crystals...) where the name tells, else vanilla's. */
	private static String end(String words, Set<String> t) {
		// Cave biomes lie under the islands, so the surface is ordinary End stone.
		if (hasWord(words, List.of("cave", "caves", "cavern", "caverns"))) return Kind.END.normal;
		// Mostly-empty End biomes draw as scattered islands rather than solid ground.
		if (hasWord(words, List.of("void", "empty", "abyss", "islets", "islands", "shattered", "floating"))) return "small_end_islands";
		if (hasWord(words, List.of("chorus"))) return hasWord(words, FOREST_WORDS) ? "parchment_atlas:end_chorus_forest" : Kind.END_HIGHLANDS.normal;
		if (hasWord(words, List.of("mushroom", "mushrooms", "mushroomland", "fungal", "fungus", "fungi", "shroom", "shrooms", "mycelium", "celestial"))) return END_MUSHROOM;
		if (hasWord(words, List.of("starfield", "stars", "star"))) return "parchment_atlas:end_starfield";
		if (hasWord(words, List.of("crystal", "crystals", "crystalline", "amethyst", "geode", "shards", "ice", "icy", "frozen"))) return END_CRYSTAL;
		if (hasWord(words, List.of("reef", "reefs", "coral"))) return END_REEF;
		if (hasWord(words, List.of("jungle", "jungles", "rainforest"))) return "parchment_atlas:end_jungle";
		if (hasWord(words, List.of("amber", "ember", "embers"))) return "parchment_atlas:end_amber";
		if (hasWord(words, List.of("spires", "spire", "spikes", "pillars"))) return "parchment_atlas:end_spires";
		if (hasWord(words, FOREST_WORDS)) return END_FOREST;
		if (hasWord(words, List.of("graveyard", "graveyards", "bones", "boneyard"))) return "parchment_atlas:end_graveyard";
		if (hasWord(words, List.of("springs", "spring", "pools", "terraces"))) return "parchment_atlas:end_springs";
		if (hasWord(words, List.of("dust", "dusty", "dunes", "dune"))) return "parchment_atlas:end_dust";
		if (hasWord(words, List.of("corrupt", "corrupted", "corruption", "barrens", "shadow", "shadowlands", "shadows", "wastes",
			"wasteland", "wastelands", "blighted", "scorched", "cracked", "desolate", "sulphur", "sulfur", "brimstone",
			"umbra", "acid", "acidic", "acidburnt", "ash", "ashen"))) return END_CRACKED;
		if (hasWord(words, List.of("oasis", "cactus", "cacti"))) return "parchment_atlas:end_oasis";
		if (hasWord(words, List.of("shrubland", "shrublands", "shrub", "shrubs", "bushland", "dry"))) return "parchment_atlas:end_shrubland";
		if (hasWord(words, List.of("lake", "lakes", "megalake", "lagoon", "pond", "ponds"))) return "parchment_atlas:end_lake";
		if (hasWord(words, List.of("mesa", "mesas", "painted", "badlands", "canyon", "canyons"))) return "parchment_atlas:end_mesa";
		boolean grassy = hasWord(words, List.of("wilds", "grassland", "grasslands", "meadow", "meadows", "field", "fields", "prairie", "garden",
			"gardens", "bloom", "blooming", "overgrown", "lush"));
		if (grassy) return hasWord(words, List.of("glowing", "lush", "overgrown", "verdant")) ? "parchment_atlas:end_grassland" : END_WILDS;
		boolean lively = any(t, "c:is_dense_vegetation", "c:vegetation_dense", "c:is_sparse_vegetation", "c:vegetation_sparse", "c:is_lush", "forge:is_lush")
			|| hasWord(words, List.of("highlands", "swamp", "marsh"));
		return lively ? Kind.END_HIGHLANDS.normal : Kind.END.normal;
	}

	private static final List<String> FOREST_WORDS = List.of("forest", "forests", "woods", "woodland", "woodlands", "grove", "groves", "thicket",
		"trees", "umbrella", "blossom", "blossoming");

	private static String nether(String words, Set<String> t) {
		if (hasWord(words, List.of("warped", "blue", "cyan", "teal", "azure"))) return Kind.NETHER_WARPED.normal;
		if (hasWord(words, List.of("crimson", "weeping", "red", "blood", "bloody", "flesh", "fleshy", "scarlet", "visceral", "gore"))) return Kind.NETHER_CRIMSON.normal;
		if (hasWord(words, List.of("soul", "souls", "ghost", "bone", "bones", "fossil", "wither", "withered", "abyss", "bleak", "desolate", "ashen"))) return Kind.NETHER_SOUL.normal;
		if (hasWord(words, List.of("magma", "magmatic"))) return "parchment_atlas:nether_magma";
		if (hasWord(words, List.of("basalt", "volcanic", "volcano", "ash", "obsidian", "blackstone", "inferno", "erupting", "fire", "fiery", "lava", "molten", "scorched", "infernal", "ashy", "cinder", "cinders", "smouldering", "burning"))) return Kind.NETHER_BASALT.normal;
		// The mod's own Nether looks, for land no vanilla Nether biome looks like.
		if (hasWord(words, List.of("quartz", "crystal", "crystals", "crystalline", "amethyst", "geode", "prism", "prismatic"))) return NETHER_QUARTZ;
		if (hasWord(words, List.of("swamp", "swamps", "swampland", "swamplands", "marsh", "marshes", "bog", "fen", "mire", "wetland", "wetlands", "flooded", "mud", "muddy"))) return NETHER_SWAMP;
		if (hasWord(words, List.of("mushroom", "mushrooms", "fungal", "fungus", "fungi", "fungiwoods", "shroom", "shrooms", "mycelium", "mycotoxic"))) return NETHER_MUSHROOM;
		if (hasWord(words, List.of("grass", "grassy", "grassland", "grasslands", "meadow", "meadows", "field", "fields", "plain", "plains", "prairie", "glistering", "pasture"))) {
			return hasWord(words, List.of("poor", "sparse", "barren", "dry", "patchy")) ? "parchment_atlas:nether_grass_sparse" : NETHER_GRASS;
		}
		// Uncolored Nether forests are drawn crimson: closer to most of them than blue.
		if (hasWord(words, List.of("forest", "jungle", "grove", "garden", "woods", "woodland", "undergrowth", "thicket", "overgrown", "bush", "bushes", "treeway", "pinewood"))
			|| any(t, "c:is_nether_forest", "c:nether_forests", "c:is_dense_vegetation", "c:vegetation_dense")) return Kind.NETHER_CRIMSON.normal;
		return Kind.NETHER.normal;
	}

	private static @Nullable Kind byName(String words) {
		for (Word w : WORDS) {
			if (hasWord(words, w.words())) return w.kind();
		}
		return null;
	}

	/** True if any of {@code list} appears in the id as whole underscore-separated words. */
	private static boolean hasWord(String words, List<String> list) {
		for (String w : list) {
			if (words.contains("_" + w + "_")) return true;
		}
		return false;
	}

	private static @Nullable Kind byTags(Set<String> t) {
		if (any(t, "c:is_mushroom", "c:mushroom", "forge:is_mushroom")) return Kind.MUSHROOM;
		// Magical biomes are mostly enchanted woods, not mushroom islands.
		if (any(t, "c:is_cave", "c:caves", "c:is_underground", "c:underground", "forge:is_underground", "forge:is_cave")) return Kind.CAVES;
		if (any(t, "c:is_magical", "c:magical", "forge:is_magical")) return Kind.FOREST;
		if (any(t, "minecraft:is_deep_ocean", "minecraft:is_ocean", "c:is_ocean", "c:ocean", "c:is_deep_ocean", "c:deep_ocean", "c:is_shallow_ocean", "c:shallow_ocean", "forge:is_water")) {
			return any(t, "c:is_hot", "c:climate_hot", "forge:is_hot") ? Kind.WARM_OCEAN : Kind.OCEAN;
		}
		if (any(t, "minecraft:is_river", "c:is_river", "c:river", "c:is_aquatic", "c:aquatic")) return Kind.RIVER;
		if (any(t, "c:is_stony_shores", "c:stony_shores")) return Kind.STONY_SHORE;
		if (any(t, "minecraft:is_beach", "c:is_beach", "c:beach", "forge:is_beach")) return Kind.BEACH;
		if (any(t, "c:is_swamp", "c:swamp", "forge:is_swamp", "c:is_wet/overworld")) return any(t, "c:tree_mangrove", "c:is_tree/mangrove", "c:primary_wood_type/mangrove") ? Kind.MANGROVE : Kind.SWAMP;
		if (any(t, "minecraft:is_jungle", "c:is_jungle", "c:jungle", "c:tree_jungle", "c:is_tree/jungle", "forge:is_jungle")) return Kind.JUNGLE;
		if (any(t, "minecraft:is_badlands", "c:is_badlands", "c:badlands", "c:mesa", "forge:is_mesa")) return Kind.BADLANDS;
		if (any(t, "minecraft:is_savanna", "c:is_savanna", "c:savanna", "c:tree_savanna", "c:is_tree/savanna", "forge:is_savanna")) return Kind.SAVANNA;
		if (any(t, "c:is_desert", "c:desert", "c:is_wasteland", "c:wasteland", "c:is_dead", "c:dead", "forge:is_desert", "forge:is_sandy", "forge:is_dead", "forge:is_wasteland", "c:is_sandy")) return Kind.DESERT;
		if (any(t, "c:is_mountain/peak", "c:mountain_peak", "forge:is_peak")) return Kind.PEAKS;
		if (any(t, "minecraft:is_mountain", "c:is_mountain", "c:mountain", "c:is_mountain/slope", "c:mountain_slope", "forge:is_mountain", "forge:is_slope")) return Kind.PEAKS;
		if (any(t, "c:is_windswept", "c:windswept", "c:extreme_hills", "minecraft:is_hill", "c:is_hill", "forge:is_plateau", "c:is_plateau")) return Kind.HILLS;
		if (any(t, "c:is_flower_forest", "c:flower_forests", "c:is_floral", "c:floral")) return Kind.FLOWER_FOREST;
		if (any(t, "c:is_dark_forest", "c:is_spooky", "forge:is_spooky")) return Kind.DARK_FOREST;
		if (any(t, "minecraft:is_taiga", "c:is_taiga", "c:taiga", "c:is_tree/coniferous", "c:tree_coniferous", "forge:is_coniferous")) return Kind.TAIGA;
		if (any(t, "c:is_birch_forest", "c:birch_forest")) return Kind.BIRCH;
		if (any(t, "minecraft:is_forest", "c:is_forest", "c:forest", "c:is_tree/deciduous", "c:tree_deciduous", "c:is_dense_vegetation/overworld",
			"c:is_dense_vegetation", "c:vegetation_dense", "forge:is_dense", "forge:is_dense/overworld")) return Kind.FOREST;
		if (any(t, "c:is_plains", "c:plains", "c:is_snowy_plains", "c:snowy_plains", "forge:is_plains", "c:is_sparse_vegetation", "c:vegetation_sparse")) return Kind.PLAINS;
		if (any(t, "c:is_icy", "c:icy")) return Kind.ICE_SPIKES;
		return null;
	}

	private static Kind byClimate(Climate c) {
		if (!c.known) return Kind.PLAINS;
		if (c.hot() && c.dry()) return c.temperature >= 1.6F ? Kind.BADLANDS : Kind.DESERT;
		if (c.hot()) return c.wet() ? Kind.JUNGLE : Kind.SAVANNA;
		if (c.wet()) return Kind.FOREST;
		return Kind.PLAINS;
	}

	private static boolean any(Set<String> tags, String... names) {
		for (String n : names) {
			if (tags.contains(n)) return true;
		}
		return false;
	}
}
