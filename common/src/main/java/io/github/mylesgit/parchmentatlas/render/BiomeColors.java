package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.Dimensions;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import org.jspecify.annotations.Nullable;

/**
 * The colored map style: each biome's parchment is washed with its color (from the biome's {@code "color"}),
 * the ink stays ink, and colors fade into each other across tile edges like watercolor. {@link PaperInk} picks each
 * biome's two colors, {@link PixelOwners} says which tile each pixel takes them from. Pure Java, so it runs on the
 * painter thread and in tests.
 */
public final class BiomeColors {
	private static final int TILES = RegionPainter.REGION_TILES;
	private static final int PX = RegionPainter.TILE_PX;
	/** Tiles along one side of the region with a ring of one round it, the layout every per-tile array here uses. */
	private static final int SIDE = PixelOwners.SIDE;

	private BiomeColors() {
	}

	/**
	 * @param outlineMask from {@link RegionPainter#paint}: which pixels lie past an edge piece's outline; without it
	 *                    shores and the map's ragged edge are drawn as plain squares
	 * @param blend how far colors blend into neighboring biomes, in tiles (0-3), like the game's Biome Blend
	 *              setting. Water and land never blend into each other, so coastlines stay crisp.
	 * @param tornEdge the torn edge ({@link TornEdge}) is drawn afterwards. Its tear wanders a few pixels either side
	 *                 of the explored tiles' border, so unexplored ground right next to colored land takes that
	 *                 land's paper color too; the tear then cuts it off. Without this, where the tear bulges out
	 *                 a strip of bare page shows between the colors and the tear.
	 */
	public static void apply(int[] pixels, byte @Nullable [] outlineMask, TileGrid grid, int regionX, int regionZ, int step, boolean dark, int blend, boolean tornEdge) {
		int radius = Math.max(0, Math.min(3, blend));
		Ground[] tiles = grid.region(regionX, regionZ, step, 1);
		// Each tile's paper and ink, worked out once here instead of for every pixel.
		int[] paperOf = new int[tiles.length], inkOf = new int[tiles.length];
		Ground[] wide = grid.region(regionX, regionZ, step, 1 + radius);
		for (int t = 0; t < tiles.length; t++) {
			Ground tile = tiles[t];
			if (!tile.colored()) continue;
			int color = radius == 0 ? tile.color() : blur(wide, SIDE + 2 * radius, t % SIDE + radius, t / SIDE + radius, radius);
			paperOf[t] = PaperInk.paper(color, tile.surface(), tile.style().vividNight(), dark);
			inkOf[t] = PaperInk.ink(color, paperOf[t], tile.surface(), dark);
		}
		PixelOwners owners = PixelOwners.of(outlineMask, pixels, tiles, tornEdge);
		Corners corners = new Corners(tiles, paperOf, inkOf, radius == 0, step);
		// A quarter of a tile at a time: its pixels share the four tile centers round them.
		int n = TILES * PX, sub = PX / 2;
		for (int top = 0; top < n; top += sub) {
			for (int left = 0; left < n; left += sub) {
				Ground own = tiles[PixelOwners.tileOf(left, top)];
				if (own.colored()) {
					corners.moveTo(left, top);
					for (int y = top; y < top + sub; y++) {
						for (int x = left; x < left + sub; x++) {
							int i = y * n + x, tile = owners.tile(i);
							if (tile >= 0) pixels[i] = corners.color(pixels[i], x, y, tile, dark);
							else if (dark) pixels[i] = plain(pixels[i], true);
						}
					}
					continue;
				}
				// No color (the void, unexplored): as in the plain style, but for the paper the torn edge will cut off.
				Shades edge = null;
				if (tornEdge && !own.explored()) {
					corners.moveTo(left, top);
					edge = corners.edge();
				}
				if (edge == null && !dark) continue;
				for (int y = top; y < top + sub; y++) {
					for (int x = left; x < left + sub; x++) {
						int i = y * n + x;
						int bleed = edge == null ? 0 : corners.edgePaper(edge, x, y);
						pixels[i] = bleed != 0 ? 0xFF000000 | bleed : plain(pixels[i], dark);
					}
				}
			}
		}
		castShadows(pixels, owners, tiles);
	}

	/** A pixel of art that takes no biome color, as the plain map style draws it. */
	private static int plain(int pixel, boolean dark) {
		return dark && pixel >>> 24 != 0 ? ArtColor.of(pixel).night() : pixel;
	}

	/**
	 * Weighted average of the colored tiles of the same kind within {@code radius} tiles of the tile at ({@code x},
	 * {@code z}), which is colored; falls off with distance. Lava only blends with lava, so a lava lake keeps its
	 * color instead of fading into the ground round it.
	 *
	 * @param side tiles along one side of {@code tiles}
	 */
	private static int blur(Ground[] tiles, int side, int x, int z, int radius) {
		int center = z * side + x;
		Surface kind = tiles[center].surface();
		float r = 0, g = 0, b = 0, total = 0, reach = (radius + 1) * (radius + 1);
		for (int dz = -radius; dz <= radius; dz++) {
			for (int dx = -radius; dx <= radius; dx++) {
				int d2 = dx * dx + dz * dz;
				if (d2 > radius * radius + radius) continue; // round, not square
				Ground tile = tiles[center + dz * side + dx];
				if (!tile.colored() || tile.surface() != kind) continue;
				int c = tile.color();
				float weight = 1 - d2 / reach;
				r += weight * ((c >> 16) & 0xFF);
				g += weight * ((c >> 8) & 0xFF);
				b += weight * (c & 0xFF);
				total += weight;
			}
		}
		return 0xFF000000 | Math.round(r / total) << 16 | Math.round(g / total) << 8 | Math.round(b / total);
	}

	/** A color at each of the four tiles round a pixel, by channel, ready to be mixed. */
	private static final class Mix {
		private final float[] r = new float[4], g = new float[4], b = new float[4];
		/** Whether the tiles that count all have one color, {@link #rgb}: open sea, flat plains. Then there's nothing to mix. */
		private boolean even;
		private int rgb;

		/** Takes the color of each of the four tiles that counts. */
		void set(int[] corner, boolean[] counts, int[] colorOf) {
			even = true;
			rgb = -1;
			for (int k = 0; k < 4; k++) {
				int color = colorOf[corner[k]] & 0xFFFFFF;
				set(k, color);
				if (!counts[k]) continue;
				if (rgb >= 0 && rgb != color) even = false;
				rgb = color;
			}
		}

		private void set(int corner, int rgb) {
			r[corner] = (rgb >> 16) & 0xFF;
			g[corner] = (rgb >> 8) & 0xFF;
			b[corner] = rgb & 0xFF;
		}

		/** The average color, each tile weighing this much. */
		int at(float w0, float w1, float w2, float w3) {
			if (even) return rgb;
			float total = w0 + w1 + w2 + w3;
			float red = w0 * r[0] + w1 * r[1] + w2 * r[2] + w3 * r[3];
			float green = w0 * g[0] + w1 * g[1] + w2 * g[2] + w3 * g[3];
			float blue = w0 * b[0] + w1 * b[1] + w2 * b[2] + w3 * b[3];
			return PaperInk.round(red / total) << 16 | PaperInk.round(green / total) << 8 | PaperInk.round(blue / total);
		}
	}

	/** The paper and ink of those of the four tiles round a pixel that are one surface; the others don't count. */
	private static final class Shades {
		private final boolean[] counts = new boolean[4];
		private final Mix paper = new Mix(), ink = new Mix();
		/** Which quarter-tile this was last worked out for ({@link Corners#quarter}). */
		private int quarter;
	}

	/**
	 * The four tiles whose centers are nearest round the pixels of a quarter-tile, and how much each counts in a
	 * pixel's color. One is reused for a whole region, so painting makes no garbage per pixel.
	 */
	private static final class Corners {
		private final Ground[] tiles;
		private final int[] paperOf, inkOf;
		private final boolean blendOff;
		/**
		 * Per pixel column or row: how far toward the next tile center the color is. Without blending it holds flat
		 * across most of a tile; with it, it glides from center to center.
		 */
		private final float[] weight = new float[TILES * PX];
		/**
		 * The same, always gliding. Within one biome only the shading of its hills changes from tile to tile, so a
		 * hill rises smoothly instead of in flat terraces, even with blending off.
		 */
		private final float[] glide = new float[TILES * PX];
		/**
		 * The same between Nether biomes with Biome Blend off: they meet at a line, as in the game, so the colors
		 * change over a few blocks only. With it on they blend like any other biomes.
		 */
		private final float[] crisp = new float[TILES * PX];
		private final int[] corner = new int[4];
		private final Shades[] shades = {new Shades(), new Shades(), new Shades()};
		/** Counts the quarter-tiles visited, so {@link #shades} knows when to look again. */
		private int quarter;
		/** The weights in use for this quarter-tile: {@link #weight}, {@link #glide} or {@link #crisp}. */
		private float[] across = weight;

		Corners(Ground[] tiles, int[] paperOf, int[] inkOf, boolean blendOff, int step) {
			this.tiles = tiles;
			this.paperOf = paperOf;
			this.inkOf = inkOf;
			this.blendOff = blendOff;
			for (int p = 0; p < weight.length; p++) {
				float u = (p + 0.5F) / PX - 0.5F; // in tiles, 0 = center of the first tile
				float past = u - (int) Math.floor(u);
				weight[p] = blendOff ? smooth(past) : past;
				glide[p] = past;
				crisp[p] = BiomeColors.crisp(past, step);
			}
		}

		/** Moves to the quarter-tile whose top-left pixel this is. */
		void moveTo(int x, int y) {
			int half = PX / 2;
			corner[0] = (y + half) / PX * SIDE + (x + half) / PX;
			corner[1] = corner[0] + 1;
			corner[2] = corner[0] + SIDE;
			corner[3] = corner[2] + 1;
			quarter++;
			across = !blendOff ? weight : oneBiome() ? glide : crispBetween() ? crisp : weight;
		}

		/** The colors of the four tiles that are this surface (water, land, lava); tiles of another don't count. */
		Shades shades(Surface surface) {
			Shades of = shades[surface.ordinal()];
			if (of.quarter == quarter) return of;
			of.quarter = quarter;
			for (int k = 0; k < 4; k++) {
				Ground tile = tiles[corner[k]];
				of.counts[k] = tile.colored() && tile.surface() == surface;
			}
			of.paper.set(corner, of.counts, paperOf);
			of.ink.set(corner, of.counts, inkOf);
			return of;
		}

		/**
		 * A pixel of art in the colors round it. It belongs to {@code tile}, whose own colors it takes if none of the
		 * four counts.
		 */
		int color(int pixel, int x, int y, int tile, boolean dark) {
			Shades of = shades(tiles[tile].surface());
			boolean[] counts = of.counts;
			float wx = across[x], wz = across[y];
			float w0 = counts[0] ? (1 - wx) * (1 - wz) : 0, w1 = counts[1] ? wx * (1 - wz) : 0;
			float w2 = counts[2] ? (1 - wx) * wz : 0, w3 = counts[3] ? wx * wz : 0;
			boolean mixed = w0 + w1 + w2 + w3 != 0;
			int paper = mixed ? of.paper.at(w0, w1, w2, w3) : paperOf[tile] & 0xFFFFFF, alpha = pixel >>> 24;
			if (alpha == 0) return 0xFF000000 | paper; // the art's paper is transparent: inside the map it takes the biome's paper
			ArtColor art = ArtColor.of(pixel);
			int shade = art.detail() ? (dark ? art.night() : pixel) & 0xFFFFFF
				: PaperInk.mix(paper, mixed ? of.ink.at(w0, w1, w2, w3) : inkOf[tile], art.ink());
			// The art is one ink color at many opacities: the soft shading in trees, waves and mountains is
			// see-through ink. Lay it over the biome's paper so the page never shows through inside the map.
			return 0xFF000000 | (alpha == 255 ? shade : PaperInk.mix(paper, shade, alpha / 255F));
		}

		/**
		 * For unexplored ground: the colored tiles among the four whose paper reaches onto it (land preferred, then
		 * water), or null if there are none. Lava gives none: its color stays inside its art's rim.
		 */
		@Nullable Shades edge() {
			for (Surface want : EDGE_SURFACES) {
				Shades of = shades(want);
				for (boolean counts : of.counts) if (counts) return of;
			}
			return null;
		}

		/** The paper color of the {@link #edge} tiles at a pixel, weighted by nearness. */
		int edgePaper(Shades edge, int x, int y) {
			boolean[] counts = edge.counts;
			float wx = weight[x], wz = weight[y];
			return edge.paper.at(counts[0] ? Math.max((1 - wx) * (1 - wz), 0.001F) : 0, counts[1] ? Math.max(wx * (1 - wz), 0.001F) : 0,
				counts[2] ? Math.max((1 - wx) * wz, 0.001F) : 0, counts[3] ? Math.max(wx * wz, 0.001F) : 0);
		}

		private boolean oneBiome() {
			int b = tiles[corner[0]].biome();
			return b != 0 && tiles[corner[1]].biome() == b && tiles[corner[2]].biome() == b && tiles[corner[3]].biome() == b;
		}

		/** Whether the four tiles meet at a crisp border: two biomes, one of them crisp. */
		private boolean crispBetween() {
			int first = tiles[corner[0]].biome();
			boolean crisp = false, mixed = false;
			for (int c : corner) {
				Ground tile = tiles[c];
				if (tile.biome() == 0) continue;
				if (tile.biome() != first) mixed = true;
				if (tile.style().crispBorder()) crisp = true;
			}
			return crisp && mixed;
		}
	}

	private static final Surface[] EDGE_SURFACES = {Surface.LAND, Surface.WATER};

	/** How many blocks a crisp border's colors take to change (see {@link BiomeStyle#crispBorder}). */
	private static final float CRISP_BLOCKS = 5;

	/**
	 * From one tile center (0) to the next (1): the weight of the second tile, changing over {@link #CRISP_BLOCKS}
	 * around the tiles' shared edge.
	 */
	private static float crisp(float f, int step) {
		float width = CRISP_BLOCKS / (16F * Math.max(1, step));
		float t = Math.min(1, Math.max(0, (f - 0.5F) / width + 0.5F));
		return t * t * (3 - 2 * t);
	}

	/** Holds the color flat in the middle of a tile and fades over the middle half of the gap between centers. */
	private static float smooth(float f) {
		float t = Math.min(1, Math.max(0, (f - 0.25F) * 2));
		return t * t * (3 - 2 * t);
	}

	/** How dark an island's shadow on the void is, one and two pixels below its coast (alpha of black, 0-255). */
	private static final int SHADOW_NEAR = 0x58, SHADOW_FAR = 0x28;

	/**
	 * Islands over the void cast a short shadow down and to the right onto it, so they read as floating rather than
	 * as holes cut in the page. Only onto the void: the map's ragged edge toward unexplored ground gets none.
	 */
	private static void castShadows(int[] pixels, PixelOwners owners, Ground[] tiles) {
		boolean anyVoid = false;
		for (Ground tile : tiles) anyVoid |= tile.isVoid();
		if (!anyVoid) return;
		for (int i = 0; i < pixels.length; i++) {
			if (!owners.isVoid(i)) continue;
			int x = i % (TILES * PX), y = i / (TILES * PX);
			if (owners.isGround(x - 1, y - 1) || owners.isGround(x, y - 1)) {
				pixels[i] = darken(pixels[i], SHADOW_NEAR);
			} else if (owners.isGround(x - 1, y - 2) || owners.isGround(x - 2, y - 2) || owners.isGround(x, y - 2) || owners.isGround(x - 2, y - 1)) {
				pixels[i] = darken(pixels[i], SHADOW_FAR);
			}
		}
	}

	/** Lays black at the given alpha over a pixel, which may be transparent (the sky behind shows through). */
	private static int darken(int argb, int shadow) {
		int a = argb >>> 24;
		if (a == 0) return shadow << 24;
		float keep = 1 - shadow / 255F;
		int outA = Math.min(255, a + Math.round(shadow * (1 - a / 255F)));
		int r = Math.round(((argb >> 16) & 0xFF) * keep), g = Math.round(((argb >> 8) & 0xFF) * keep), b = Math.round((argb & 0xFF) * keep);
		return outA << 24 | r << 16 | g << 8 | b;
	}

	/**
	 * Behind the End's islands in Biomes color mode (day theme): the dark of the End sky. The void tile is clear, so
	 * plain parchment there would look like unexplored paper and barely differ from pale end stone; the night
	 * theme's dark page already does this.
	 */
	public static final int END_SKY = 0xFF2A2433;

	/** Whether a dimension's map gets {@link #END_SKY} behind it instead of parchment. */
	public static boolean skyBackdrop(net.minecraft.resources.Identifier dimension, boolean colors, boolean dark) {
		return colors && !dark && Dimensions.END.equals(dimension);
	}
}
