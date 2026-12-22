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
		PixelOwners owners = PixelOwners.of(outlineMask, pixels, tiles);
		Corners corners = new Corners(tiles, radius == 0, step);
		for (int y = 0; y < TILES * PX; y++) {
			for (int x = 0; x < TILES * PX; x++) {
				int i = y * TILES * PX + x;
				int pixel = pixels[i], alpha = pixel >>> 24;
				int own = PixelOwners.tileOf(x, y), tile = owners.tile(i);
				// No color (the void, unexplored), beyond the map's ragged edge, or out in the void: as in the plain style.
				if (!tiles[own].colored() || tile < 0) {
					int bleed = tornEdge && !tiles[own].explored() ? corners.edgePaper(x, y, paperOf) : 0;
					if (bleed != 0) pixels[i] = 0xFF000000 | bleed;
					else if (dark && alpha != 0) pixels[i] = Theme.ink(pixel);
					continue;
				}
				boolean mixed = corners.weigh(x, y, tiles[tile].surface());
				int paper = mixed ? corners.mix(paperOf) : paperOf[tile];
				if (alpha == 0) { // the art's paper is transparent: inside the map it takes the biome's paper
					pixels[i] = 0xFF000000 | paper;
					continue;
				}
				int shade;
				if (Theme.isColorDetail(pixel)) {
					shade = dark ? Theme.ink(pixel) & 0xFFFFFF : pixel & 0xFFFFFF;
				} else {
					shade = PaperInk.mix(paper, mixed ? corners.mix(inkOf) : inkOf[tile], Theme.inkAmount(pixel));
				}
				// The art is one ink color at many opacities: the soft shading in trees, waves and mountains is
				// see-through ink. Lay it over the biome's paper so the page never shows through inside the map.
				pixels[i] = 0xFF000000 | (alpha == 255 ? shade : PaperInk.mix(paper, shade, alpha / 255F));
			}
		}
		castShadows(pixels, owners, tiles);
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

	/**
	 * The four tiles whose centers are nearest round a pixel, and how much each counts in the pixel's color. One is
	 * reused for a whole region, so painting makes no garbage per pixel.
	 */
	private static final class Corners {
		private final Ground[] tiles;
		private final boolean blendOff;
		private final int step;
		/** Per pixel column or row: the nearer tile center before it, as an index into the ringed layout. */
		private final int[] near = new int[TILES * PX];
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
		private final int[] corner = new int[4];
		private final float[] w = new float[4];
		private float total;

		Corners(Ground[] tiles, boolean blendOff, int step) {
			this.tiles = tiles;
			this.blendOff = blendOff;
			this.step = step;
			for (int p = 0; p < near.length; p++) {
				float u = (p + 0.5F) / PX - 0.5F; // in tiles, 0 = center of the first tile
				int t0 = (int) Math.floor(u);
				near[p] = t0 + 1;
				weight[p] = blendOff ? smooth(u - t0) : u - t0;
				glide[p] = u - t0;
			}
		}

		/**
		 * Weighs the four tiles round a pixel; tiles of another surface (water, land, lava) don't count. False if
		 * none does.
		 */
		boolean weigh(int x, int y, Surface surface) {
			find(x, y);
			if (blendOff && oneBiome()) spread(glide[x], glide[y]);
			// With Biome Blend off, Nether biomes meet at a line, as in the game: the colors change over a few blocks
			// only. With it on they blend like any other biomes.
			else if (blendOff && crispBetween()) spread(crisp(glide[x], step), crisp(glide[y], step));
			else spread(weight[x], weight[y]);
			total = 0;
			for (int k = 0; k < 4; k++) {
				Ground tile = tiles[corner[k]];
				if (!tile.colored() || tile.surface() != surface) w[k] = 0;
				total += w[k];
			}
			return total != 0;
		}

		/** The average of a per-tile color over the four tiles, as last weighed. */
		int mix(int[] colorOf) {
			float r = 0, g = 0, b = 0;
			for (int k = 0; k < 4; k++) {
				if (w[k] == 0) continue;
				int c = colorOf[corner[k]];
				r += w[k] * ((c >> 16) & 0xFF);
				g += w[k] * ((c >> 8) & 0xFF);
				b += w[k] * (c & 0xFF);
			}
			return Math.round(r / total) << 16 | Math.round(g / total) << 8 | Math.round(b / total);
		}

		/**
		 * For unexplored ground beside colored tiles: the paper color of the colored tiles among the four round this
		 * pixel, weighted by nearness (land preferred, then water), or 0 if none of them is colored. Lava gives none:
		 * its color stays inside its art's rim.
		 */
		int edgePaper(int x, int y, int[] paperOf) {
			find(x, y);
			for (Surface want : EDGE_SURFACES) {
				spread(weight[x], weight[y]);
				total = 0;
				for (int k = 0; k < 4; k++) {
					Ground tile = tiles[corner[k]];
					w[k] = tile.colored() && tile.surface() == want ? Math.max(w[k], 0.001F) : 0;
					total += w[k];
				}
				if (total > 0) return mix(paperOf);
			}
			return 0;
		}

		private void find(int x, int y) {
			corner[0] = near[y] * SIDE + near[x];
			corner[1] = corner[0] + 1;
			corner[2] = corner[0] + SIDE;
			corner[3] = corner[2] + 1;
		}

		private void spread(float wx, float wz) {
			w[0] = (1 - wx) * (1 - wz);
			w[1] = wx * (1 - wz);
			w[2] = (1 - wx) * wz;
			w[3] = wx * wz;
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
