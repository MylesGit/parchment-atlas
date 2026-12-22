package io.github.mylesgit.parchmentatlas.tiles;

import com.google.gson.JsonObject;

/**
 * How a biome's map departs from the defaults, from flags in its biome file. All off for most biomes; the Nether's
 * set them.
 *
 * @param fixedColor  "fixed_color": the map color is always the file's "color", never the one measured from the
 *                    biome's ground (the Nether's floors measure as near-identical dull reds and grays)
 * @param crispBorder "crisp_border": with Biome Blend off, meets other biomes at a line, as Nether biomes do in the
 *                    game, rather than fading over a tile
 * @param vividNight  "vivid_night": the Night theme keeps its colors, dimmed, instead of the usual night paper,
 *                    which turns dark reds a near-black maroon
 * @param cliffs      "cliffs": sharp drops in its floor are inked as cliffs (off for biomes whose art draws its
 *                    own edges, like the soul sand valley's plateaus)
 */
public record BiomeStyle(boolean fixedColor, boolean crispBorder, boolean vividNight, boolean cliffs) {
	public static final BiomeStyle PLAIN = new BiomeStyle(false, false, false, false);

	static BiomeStyle parse(JsonObject json) {
		return new BiomeStyle(flag(json, "fixed_color"), flag(json, "crisp_border"), flag(json, "vivid_night"), flag(json, "cliffs"));
	}

	/**
	 * The style a biome gets from one it is drawn like (its parent, or the lookalike of a modded biome): everything
	 * but the fixed color, so a modded biome still shows its own ground's color.
	 */
	BiomeStyle inherited() {
		return fixedColor ? new BiomeStyle(false, crispBorder, vividNight, cliffs) : this;
	}

	/** This style with anything the file didn't set taken from {@code parent}. */
	BiomeStyle or(BiomeStyle parent) {
		return new BiomeStyle(fixedColor || parent.fixedColor, crispBorder || parent.crispBorder, vividNight || parent.vividNight, cliffs || parent.cliffs);
	}

	private static boolean flag(JsonObject json, String name) {
		return json.has(name) && json.get(name).getAsBoolean();
	}
}
