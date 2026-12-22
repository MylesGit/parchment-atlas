package io.github.mylesgit.parchmentatlas.render;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntBinaryOperator;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The colored map style: shores, blending, and readable ink. */
class BiomeColorsTest {
	private static final int OCEAN = 0xFF3665C4, FOREST = 0xFF4C7A2E, BADLANDS = 0xFFB5643A, BEACH = 0xFFDBCFA3, PLAINS = 0xFF6E8B45;
	private static final int W = RegionPainter.REGION_PX;

	/** Region (0, 0) at full zoom, painted and colored; {@code biomeAt} gives each tile's color (0 = unexplored). */
	private static int[] paint(IntBinaryOperator biomeAt, int blend) {
		int border = 4, size = RegionPainter.REGION_TILES + 2 * border;
		TileTexture[] tiles = new TileTexture[size * size];
		int[] colors = new int[size * size];
		Surface[] surfaces = new Surface[size * size];
		java.util.Arrays.fill(surfaces, Surface.LAND);
		for (int i = 0; i < tiles.length; i++) {
			int color = biomeAt.applyAsInt(i % size - border, i / size - border);
			if (color == 0) continue;
			colors[i] = color;
			surfaces[i] = color == OCEAN ? Surface.WATER : color == BiomeColors.LAVA ? Surface.LAVA : Surface.LAND;
			tiles[i] = TestSheets.texture(color == OCEAN ? "feature/water/water_1" : color == BEACH ? "biome/wetland/beach/sand_shore_water_1"
				: color == FOREST ? "biome/woodland/forest/oak_mixed" : "base/grass");
		}
		TileGrid grid = new TileGrid(-border, -border, 1, size, tiles, colors, surfaces);
		byte[] outline = new byte[W * W];
		int[] pixels = RegionPainter.paint(grid, 0, 0, 1, TestSheets::pixels, outline);
		BiomeColors.apply(pixels, outline, grid, 0, 0, 1, false, blend);
		return pixels;
	}

	private static boolean blue(int c) {
		int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
		return b > r + 30 && b > g;
	}

	private static boolean greenish(int c) {
		int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
		return g > b + 10 && g > r;
	}

	@Test
	void waterNeverTakesOnLandColors() {
		IntBinaryOperator coast = (x, z) -> x < 5 ? OCEAN : x < 11 ? FOREST : BADLANDS;
		int[] off = paint(coast, 0), high = paint(coast, 3);
		for (int y = 0; y < W; y++) {
			for (int x = 0; x < 4 * 16; x++) assertEquals(off[y * W + x], high[y * W + x], "open water at " + x + "," + y);
		}
		int blended = 0;
		for (int y = 0; y < W; y++) for (int x = 160; x < 192; x++) if (off[y * W + x] != high[y * W + x]) blended++;
		assertTrue(blended > 2000, "forest and badlands blend into each other: " + blended);
	}

	@Test
	void lavaGlowsAtNight() {
		// At night the ground dims, but lava keeps a bright paper under dark ink, so it still reads as molten.
		int paper = BiomeColors.paper(BiomeColors.LAVA, Surface.LAVA, false, true);
		int ink = BiomeColors.ink(BiomeColors.LAVA, paper, Surface.LAVA, true);
		int wastes = BiomeColors.paper(0xFF612727, true);
		assertTrue(BiomeColors.luminance(paper) > 2 * BiomeColors.luminance(wastes), "lava brighter than the wastes at night");
		assertTrue(BiomeColors.luminance(ink) < BiomeColors.luminance(paper) / 3, "dark crust on the lava, not pale ink");
	}

	@Test
	void netherBiomesStandOutAtNight() {
		// At night the Nether's papers keep their colors, dimmed, instead of all sinking to a near-black maroon;
		// lava still glows brighter than the ground round it.
		int wastes = 0xFFA0583E, crimson = 0xFFC01E3C, lava = BiomeColors.paper(BiomeColors.LAVA, Surface.LAVA, false, true);
		for (int wash : new int[]{wastes, crimson}) {
			int nether = BiomeColors.paper(wash, Surface.LAND, true, true), usual = BiomeColors.paper(wash, Surface.LAND, false, true);
			assertTrue(BiomeColors.luminance(nether) > BiomeColors.luminance(usual), "brighter than the usual night paper");
			assertTrue(BiomeColors.luminance(lava) > 1.5 * BiomeColors.luminance(nether), "lava still glows brighter");
		}
		assertNotEquals(BiomeColors.vividNightPaper(wastes), BiomeColors.vividNightPaper(crimson));
	}

	@Test
	void lavaKeepsItsColorAmongLand() {
		// One lava chunk in Nether wastes: blending must not fade it into the ground round it.
		int wastes = 0xFF6F3534;
		IntBinaryOperator pool = (x, z) -> x == 8 && z == 8 ? BiomeColors.LAVA : wastes;
		int[] off = paint(pool, 0), high = paint(pool, 3);
		int center = (8 * 16 + 8) * W + 8 * 16 + 8;
		assertEquals(off[center], high[center], "the lava's middle is the same with or without blending");
		long r = 0, g = 0, b = 0;
		for (int y = 8 * 16 + 4; y < 8 * 16 + 12; y++) {
			for (int x = 8 * 16 + 4; x < 8 * 16 + 12; x++) {
				int c = high[y * W + x];
				r += (c >> 16) & 0xFF;
				g += (c >> 8) & 0xFF;
				b += c & 0xFF;
			}
		}
		assertTrue(r > g && g > b + 20 * 64, "lava orange, not wastes maroon: " + r / 64 + "," + g / 64 + "," + b / 64);
	}

	@Test
	void landFillsUpToTheShoreLine() {
		int[] px = paint((x, z) -> x < 5 ? OCEAN : FOREST, 2);
		int landInShoreTile = 0, landInOpenSea = 0;
		for (int y = 0; y < W; y++) {
			for (int x = 0; x < W; x++) {
				if (!greenish(px[y * W + x])) continue;
				if (x / 16 == 4 && x % 16 >= 8) landInShoreTile++;
				if (x / 16 <= 3) landInOpenSea++;
			}
		}
		assertTrue(landInShoreTile > 20, "past the shore curve: " + landInShoreTile);
		assertEquals(0, landInOpenSea);
	}

	@Test
	void beachRipplesAreWater() {
		int[] px = paint((x, z) -> x < 6 ? OCEAN : x < 9 ? BEACH : PLAINS, 2);
		int seaSide = 0, sand = 0;
		for (int y = 0; y < W; y++) {
			for (int x = 96; x < 144; x++) {
				if (!blue(px[y * W + x])) continue;
				if (x < 104) seaSide++;
				else sand++;
			}
		}
		assertTrue(seaSide > 300, "ripples on the sea side: " + seaSide);
		assertEquals(0, sand, "the beach's sand is never painted as water");
	}

	@Test
	void theMapEdgeStaysEmpty() {
		int[] px = paint((x, z) -> x < 8 ? PLAINS : 0, 2);
		for (int y = 0; y < W; y++) for (int x = 8 * 16; x < W; x++) assertEquals(0, px[y * W + x] >>> 24, "unexplored at " + x + "," + y);
	}

	@Test
	void paintingIsRepeatable() {
		IntBinaryOperator map = (x, z) -> (x + z) % 3 == 0 ? OCEAN : (x * z) % 2 == 0 ? FOREST : PLAINS;
		assertArrayEquals(paint(map, 2), paint(map, 2));
	}

	/** Every vanilla biome's color, from its biome file. */
	private static List<Integer> vanillaColors() throws IOException, URISyntaxException {
		Path folder = Path.of(BiomeColorsTest.class.getResource("/assets/minecraft/atlas/biome").toURI());
		List<Integer> colors = new ArrayList<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.toList()) {
				if (file.getFileName().toString().equals("the_void.json")) continue;
				JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				assertTrue(json.has("color"), file.getFileName() + " has a color");
				colors.add(0xFF000000 | Integer.parseInt(json.get("color").getAsString().substring(1), 16));
			}
		}
		return colors;
	}

	private static float contrast(int a, int b) {
		float la = BiomeColors.luminance(a), lb = BiomeColors.luminance(b);
		return (Math.max(la, lb) + 0.05F) / (Math.min(la, lb) + 0.05F);
	}

	/** A biome's color, from its biome file. */
	private static int colorOf(String biome) throws IOException, URISyntaxException {
		Path file = Path.of(BiomeColorsTest.class.getResource("/assets/minecraft/atlas/biome/" + biome + ".json").toURI());
		return 0xFF000000 | Integer.parseInt(JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("color").getAsString().substring(1), 16);
	}

	/** The color a valley tile gets (the darkest elevation shading). */
	private static int valley(int rgb) {
		int r = Math.round(((rgb >> 16) & 0xFF) * 0.92F), g = Math.round(((rgb >> 8) & 0xFF) * 0.92F), b = Math.round((rgb & 0xFF) * 0.92F);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	@Test
	void inkStaysReadableOnEveryBiome() throws Exception {
		for (int color : vanillaColors()) {
			for (int shaded : new int[]{color, valley(color)}) {
				for (boolean dark : new boolean[]{false, true}) {
					int paper = BiomeColors.paper(shaded, dark), ink = BiomeColors.ink(shaded, paper, dark);
					assertTrue(contrast(paper, ink) >= BiomeColors.MIN_INK_CONTRAST - 0.01,
						String.format("#%06X %s: %.2f", shaded & 0xFFFFFF, dark ? "night" : "day", contrast(paper, ink)));
				}
			}
		}
	}

	@Test
	void darkGroundStaysDarkerAfterLifting() throws Exception {
		// Lifting dark paper for readability keeps the order, so a dark forest still looks darker than a forest.
		String[][] darkerThan = {{"dark_forest", "forest"}, {"deep_ocean", "ocean"}, {"dark_forest", "plains"}};
		for (String[] pair : darkerThan) {
			float a = BiomeColors.luminance(BiomeColors.paper(colorOf(pair[0]), false));
			float b = BiomeColors.luminance(BiomeColors.paper(colorOf(pair[1]), false));
			assertTrue(a < b, pair[0] + " (" + a + ") should be darker than " + pair[1] + " (" + b + ")");
		}
	}

	@Test
	void iceSpikesReadAsSnowNotWater() throws Exception {
		// Its ground is snow; colored like frozen water it was mistaken for a lake.
		float spikes = BiomeColors.luminance(BiomeColors.paper(colorOf("ice_spikes"), false));
		float frozenOcean = BiomeColors.luminance(BiomeColors.paper(colorOf("frozen_ocean"), false));
		float snow = BiomeColors.luminance(BiomeColors.paper(colorOf("snowy_plains"), false));
		assertTrue(spikes > frozenOcean * 1.5F, "ice spikes " + spikes + " vs frozen ocean " + frozenOcean);
		assertTrue(spikes > snow * 0.8F, "ice spikes " + spikes + " should be close to snow " + snow);
	}

	@Test
	void everyVanillaBiomeHasAColor() throws Exception {
		assertTrue(vanillaColors().size() > 60);
		assertTrue(Arrays.stream(new int[]{OCEAN, FOREST}).allMatch(c -> c != 0));
	}
}
