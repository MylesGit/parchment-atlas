package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Paints one region of the map the way it looks on the page, in every map style: the tiles ({@link RegionPainter})
 * and the Nether's cliffs ({@link Cliffs}),
 * then biome colors ({@link BiomeColors}) or, without them, the night theme's ink, then the torn edge
 * ({@link TornEdge}). The atlas, the minimap (both through {@link MapTileCache}) and Export Map all paint through
 * here, so they always match.
 *
 * <p>{@link #capture} copies what a region needs on the main thread (quick); {@link Job#paint} does the work and is
 * safe on any thread.
 */
public final class RegionArt {
	private RegionArt() {
	}

	/**
	 * The settings that change how the map is painted. Two equal styles paint the same pixels, so a cache can keep its
	 * regions until the style changes. The blend is 0 without biome colors, since it only matters with them.
	 */
	public record Style(boolean colors, int blend, boolean dark, boolean torn) {
		public Style {
			if (!colors) blend = 0;
		}

		/** The style the settings and theme ask for now. */
		public static Style current() {
			AtlasConfig config = AtlasConfig.get();
			return new Style(config.biomeColors, config.biomeBlend, Theme.dark(), config.tornEdge);
		}
	}

	/** One region ready to paint: its tiles, the tile sheets they use, and the style. */
	public record Job(TileGrid grid, int regionX, int regionZ, int step, Function<TileTexture, int @Nullable []> sheets, Style style) {
		/** The region's pixels (ARGB, {@link RegionPainter#REGION_PX} square), or null if there's nothing to show. */
		public int @Nullable [] paint() {
			return RegionArt.paint(grid, regionX, regionZ, step, sheets, style);
		}
	}

	/** Copies region ({@code regionX}, {@code regionZ}) at {@code step} chunks per tile; null if nothing near it is explored. */
	public static @Nullable Job capture(DimensionAtlas atlas, int regionX, int regionZ, int step, Style style) {
		TileGrid grid = TileGrid.capture(atlas, regionX, regionZ, step, style.colors());
		if (grid.isEmpty()) return null;
		Map<TileTexture, int[]> sheets = new IdentityHashMap<>();
		for (TileTexture t : grid.textures()) {
			int[] pixels = TileTextures.pixels(t);
			if (pixels != null) sheets.put(t, pixels);
		}
		return new Job(grid, regionX, regionZ, step, sheets::get, style);
	}

	/** Paints a region from its tiles; see {@link Job#paint}. */
	static int @Nullable [] paint(TileGrid grid, int regionX, int regionZ, int step, Function<TileTexture, int @Nullable []> sheets, Style style) {
		boolean colored = grid.hasColors();
		byte[] outline = colored ? new byte[RegionPainter.REGION_PX * RegionPainter.REGION_PX] : null;
		int[] pixels = RegionPainter.paint(grid, regionX, regionZ, step, sheets, outline, style.torn());
		// Colored land may reach a few pixels into a neighboring region that has nothing explored (see TornEdge).
		if (pixels == null && style.torn() && colored) pixels = new int[RegionPainter.REGION_PX * RegionPainter.REGION_PX];
		if (pixels != null) {
			Cliffs.draw(pixels, grid, regionX, regionZ, step);
			if (colored) BiomeColors.apply(pixels, outline, grid, regionX, regionZ, step, style.dark(), style.blend(), style.torn());
			else if (style.dark()) for (int i = 0; i < pixels.length; i++) if (pixels[i] >>> 24 != 0) pixels[i] = ArtColor.of(pixels[i]).night();
		}
		if (style.torn()) pixels = TornEdge.apply(pixels, grid, regionX, regionZ, step, style.dark());
		return pixels;
	}
}
