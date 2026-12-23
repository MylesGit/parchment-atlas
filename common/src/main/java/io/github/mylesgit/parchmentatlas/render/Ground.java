package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.data.SurfaceColors;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Everything the map draws one tile from.
 *
 * @param art       the tile's art, or null where nothing is explored
 * @param surface   land, water or lava, so colors don't blend across coastlines and lava keeps to its rim
 * @param color     its biome color, or 0 for none (the void) or a map drawn without colors
 * @param biome     which biome it's drawn as (equal values, same biome), so shading can glide across one biome's
 *                  hills; 0 for none or a map drawn without colors
 * @param style     how its biome departs from the defaults; plain on a map drawn without colors
 * @param cliffBand its floor's height band ({@link TileElevation} ordinal) where the map draws cliffs at big drops
 *                  ({@link BiomeStyle#cliffs}), or -1
 */
record Ground(@Nullable TileTexture art, Surface surface, int color, int biome, BiomeStyle style, int cliffBand) {
	/** Unexplored. */
	static final Ground NONE = plain(null);

	/** The color of lava ({@link TileKey#lava}), in place of its biome's: the glowing orange of lava. */
	static final int LAVA = 0xFFD5631A;

	/** Land with this art and nothing else known about it. */
	static Ground plain(@Nullable TileTexture art) {
		return new Ground(art, Surface.LAND, 0, 0, BiomeStyle.PLAIN, -1);
	}

	/**
	 * The ground of an explored tile. Lava is drawn as its own kind of ground over the biome: its art, its color, no
	 * cliffs or biome style.
	 *
	 * @param measured   the colors measured from the real blocks of the dimension's biomes
	 * @param withColors for the colored map style; without it the ground has no color, biome or style
	 */
	static Ground of(TileTexture art, TileKey key, SurfaceColors measured, boolean withColors) {
		Surface surface = key.lava() ? Surface.LAVA : BiomeTileProviders.isWater(key.biome()) ? Surface.WATER : Surface.LAND;
		BiomeStyle style = key.lava() ? BiomeStyle.PLAIN : BiomeTileProviders.style(key.biome());
		TileElevation elevation = key.elevation();
		// Water and lava have no ground to draw cliffs on.
		int cliffBand = style.cliffs() && !surface.liquid() && elevation != null ? elevation.ordinal() : -1;
		if (!withColors) return new Ground(art, surface, 0, 0, BiomeStyle.PLAIN, cliffBand);
		Identifier drawnAs = key.lava() ? BiomeTileProviders.LAVA : key.biome();
		return new Ground(art, surface, color(key, measured), drawnAs.hashCode() | 1, style, cliffBand);
	}

	/**
	 * A tile's color: what its biome measured from the real blocks seen there, else the biome file's built-in
	 * color; then lightened or darkened a little by height, so hills and valleys read at a glance. 0 for none.
	 */
	private static int color(TileKey key, SurfaceColors measured) {
		if (key.lava()) return LAVA;
		int color = BiomeTileProviders.style(key.biome()).fixedColor() ? 0 : measured.get(key.biome());
		if (color == 0) {
			// Biomes with special tiles (the void) stay uncolored even if something was measured there.
			color = BiomeTileProviders.colorFor(key.biome());
			if (color == 0) return 0;
		}
		TileElevation elevation = key.elevation();
		if (elevation == null) return color;
		float shade = switch (elevation) {
			case VALLEY -> 0.92F;
			case LOW -> 1.0F;
			case MID -> 1.06F;
			case HIGH -> 1.12F;
			case PEAK -> 1.18F;
		};
		return 0xFF000000 | lift(color, shade);
	}

	private static int lift(int rgb, float f) {
		int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * f));
		int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * f));
		int b = Math.min(255, Math.round((rgb & 0xFF) * f));
		return r << 16 | g << 8 | b;
	}

	/** The same ground drawn with another of its tiles. */
	Ground with(TileTexture other) {
		return other == art ? this : new Ground(other, surface, color, biome, style, cliffBand);
	}

	boolean explored() {
		return art != null;
	}

	boolean colored() {
		return color != 0;
	}

	/** Explored but uncolored: the End's void. Only means something on a colored map. */
	boolean isVoid() {
		return explored() && !colored();
	}
}
