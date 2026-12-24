package io.github.mylesgit.parchmentatlas.tiles;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mod's own tiling rules and biome files, read straight from its resources. */
class TilingRulesTest {
	private static final String OURS = "parchment_atlas:";

	private static Path assets(String path) throws URISyntaxException {
		return Path.of(TilingRulesTest.class.getResource("/assets/" + path).toURI());
	}

	private static JsonObject json(Path file) throws IOException {
		return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
	}

	/** A tile sheet's tags, its parents' included. */
	private static Set<String> tags(String sheet) throws IOException, URISyntaxException {
		Set<String> tags = new HashSet<>();
		for (String at = sheet; at != null; ) {
			Path file = assets(OURS.replace(":", "")).resolve("atlas/tile/" + at.substring(OURS.length()) + ".json");
			if (!Files.exists(file)) break;
			JsonObject rules = json(file);
			if (rules.has("tags")) for (JsonElement tag : rules.getAsJsonArray("tags")) tags.add(tag.getAsString());
			at = rules.has("parent") ? rules.get("parent").getAsString() : null;
		}
		return tags;
	}

	/** Every tile sheet named anywhere in a biome file's textures. */
	private static void sheets(JsonElement json, Set<String> into) {
		if (json.isJsonPrimitive() && json.getAsString().startsWith(OURS)) into.add(json.getAsString());
		else if (json.isJsonArray()) json.getAsJsonArray().forEach(e -> sheets(e, into));
		else if (json.isJsonObject()) {
			json.getAsJsonObject().entrySet().forEach(e -> {
				if (e.getKey().startsWith(OURS)) into.add(e.getKey());
				sheets(e.getValue(), into);
			});
		}
	}

	@Test
	void onlySeasAndRiversAreDrawnWithWaterArt() throws Exception {
		// Water art joins up with anything tagged as water and draws no shore there. A biome colored as land
		// (BiomeTileProviders.isWater goes by name) would be a bare square of its color in the sea, as swamps were.
		List<Path> biomes;
		try (Stream<Path> files = Files.list(assets("minecraft/atlas/biome"))) {
			biomes = files.filter(f -> f.toString().endsWith(".json")).toList();
		}
		int checked = 0;
		for (Path biome : biomes) {
			String name = biome.getFileName().toString();
			JsonObject file = json(biome);
			if (name.contains("ocean") || name.contains("river") || !file.has("textures")) continue;
			Set<String> sheets = new HashSet<>();
			sheets(file.get("textures"), sheets);
			for (String sheet : sheets) assertFalse(tags(sheet).contains(OURS + "water"), name + " uses " + sheet);
			checked++;
		}
		assertTrue(checked > 10, "found the biome files: " + checked);
		assertTrue(tags(OURS + "feature/water/water_2").contains(OURS + "water"), "tags come from parents too");
	}
}
