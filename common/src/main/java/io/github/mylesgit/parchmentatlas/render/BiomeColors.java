package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.Dimensions;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import org.jspecify.annotations.Nullable;

/**
 * The colored map style: each biome's parchment is washed with its color (from the biome's {@code "color"}),
 * the ink stays ink, and colors fade into each other across tile edges like watercolor. Pure Java, so it runs
 * on the painter thread and in tests.
 */
public final class BiomeColors {
	private static final int TILES = RegionPainter.REGION_TILES;
	private static final int PX = RegionPainter.TILE_PX;

	private BiomeColors() {
	}

	/** The color of lava ({@link TileKey#lava}), in place of its biome's: the glowing orange of lava. */
	public static final int LAVA = 0xFFD5631A;

	/** Lava at night keeps glowing instead of dimming like the ground: a hot orange paper with a dark crust for ink. */
	private static final int LAVA_NIGHT_PAPER = 0xC2531A, LAVA_NIGHT_INK = 0x2E1206;

	/**
	 * A tile's color: what its biome measured from the real blocks seen there, else the biome file's built-in
	 * color; then lightened or darkened a little by height, so hills and valleys read at a glance. 0 for none.
	 */
	public static int tileColor(DimensionAtlas atlas, TileKey key) {
		if (key.lava()) return LAVA;
		int color = BiomeTileProviders.style(key.biome()).fixedColor() ? 0 : atlas.surfaceColors().get(key.biome());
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

	/**
	 * @param outlineMask from {@link RegionPainter#paint}: which pixels lie past an edge piece's outline; without it
	 *                    shores and the map's ragged edge are drawn as plain squares
	 * @param blend how far colors blend into neighboring biomes, in tiles (0-3), like the game's Biome Blend
	 *              setting. Water and land never blend into each other, so coastlines stay crisp.
	 */
	public static void apply(int[] pixels, byte @Nullable [] outlineMask, TileGrid grid, int regionX, int regionZ, int step, boolean dark, int blend) {
		apply(pixels, outlineMask, grid, regionX, regionZ, step, dark, blend, false);
	}

	/**
	 * @param tornEdge the torn edge ({@link TornEdge}) is drawn afterwards. Its tear wanders a few pixels either side
	 *                 of the explored tiles' border, so unexplored ground right next to colored land takes that
	 *                 land's paper color too; the tear then cuts it off. Without this, where the tear bulges out
	 *                 a strip of bare page shows between the colors and the tear.
	 */
	public static void apply(int[] pixels, byte @Nullable [] outlineMask, TileGrid grid, int regionX, int regionZ, int step, boolean dark, int blend, boolean tornEdge) {
		int radius = Math.max(0, Math.min(3, blend));
		// Raw colors for the region's tiles plus a ring wide enough for the blur, plus one for interpolation.
		int ring = radius + 1, rawSide = TILES + 2 * ring;
		int[] raw = new int[rawSide * rawSide];
		Surface[] rawSurface = new Surface[raw.length];
		for (int tz = 0; tz < rawSide; tz++) {
			for (int tx = 0; tx < rawSide; tx++) {
				int cx = (regionX * TILES + tx - ring) * step, cz = (regionZ * TILES + tz - ring) * step;
				raw[tz * rawSide + tx] = grid.getColor(cx, cz);
				rawSurface[tz * rawSide + tx] = grid.surface(cx, cz);
			}
		}
		// Each tile's color blurred with its neighbors (same surface only: water with water, land with land).
		int side = TILES + 2;
		int[] colors = new int[side * side];
		Surface[] surface = new Surface[side * side];
		int[] biome = new int[side * side];
		boolean[] crisp = new boolean[side * side];
		// Paper and ink colors per tile, worked out once here instead of for every pixel.
		int[] paperOf = new int[colors.length], inkOf = new int[colors.length];
		for (int tz = 0; tz < side; tz++) {
			for (int tx = 0; tx < side; tx++) {
				int k = tz * side + tx, center = (tz + radius) * rawSide + tx + radius;
				int cx = (regionX * TILES + tx - 1) * step, cz = (regionZ * TILES + tz - 1) * step;
				BiomeStyle style = grid.style(cx, cz);
				biome[k] = grid.getBiome(cx, cz);
				crisp[k] = style.crispBorder();
				surface[k] = rawSurface[center];
				colors[k] = radius == 0 ? raw[center] : blur(raw, rawSurface, rawSide, center, radius);
				if (colors[k] == 0) continue;
				paperOf[k] = paper(colors[k], surface[k], style.vividNight(), dark);
				inkOf[k] = ink(colors[k], paperOf[k], surface[k], dark);
			}
		}
		// Per pixel column/row: the two nearest tile centers and how far toward the second one we are. Without
		// blending the color holds flat across most of a tile; with it, it glides from center to center.
		int[] near = new int[TILES * PX];
		float[] weight = new float[TILES * PX];
		// Within one biome only the shading of its hills changes from tile to tile: that glides straight from center
		// to center, so a hill rises smoothly instead of in flat terraces, even with blending off.
		float[] glide = new float[TILES * PX];
		for (int p = 0; p < near.length; p++) {
			float u = (p + 0.5F) / PX - 0.5F; // in tiles, 0 = center of the first tile
			int t0 = (int) Math.floor(u);
			near[p] = t0 + 1; // index into the ringed array
			weight[p] = radius == 0 ? smooth(u - t0) : u - t0;
			glide[p] = u - t0;
		}
		int[] owners = owners(outlineMask, pixels, grid, regionX, regionZ, step, colors, surface);
		int[] corner = new int[4];
		float[] w = new float[4];
		for (int y = 0; y < TILES * PX; y++) {
			int ownZ = y / PX + 1;
			int z0 = near[y];
			float wz = weight[y];
			for (int x = 0; x < TILES * PX; x++) {
				int i = y * TILES * PX + x;
				int pixel = pixels[i];
				int ownIndex = ownZ * side + x / PX + 1;
				if (colors[ownIndex] == 0) { // no color (the void, unexplored): drawn as in the plain style
					boolean unexplored = !grid.isExplored((regionX * TILES + x / PX) * step, (regionZ * TILES + y / PX) * step);
					int bleed = tornEdge && unexplored ? edgePaper(colors, surface, paperOf, near[x], near[y], weight[x], weight[y], side) : 0;
					if (bleed != 0) pixels[i] = 0xFF000000 | bleed;
					else if (dark && pixel >>> 24 != 0) pixels[i] = Theme.ink(pixel);
					continue;
				}
				int alpha = pixel >>> 24;
				if (owners[i] == OUTSIDE || owners[i] == VOID) { // beyond the map's ragged edge, or out in the void: uncolored
					if (dark && alpha != 0) pixels[i] = Theme.ink(pixel);
					continue;
				}
				if (owners[i] > 0) ownIndex = owners[i] - 1; // past a shore line: the neighbor's ground or water
				// Blend weights of the four surrounding tiles; tiles of another surface (water, land, lava) don't count.
				int x0 = near[x];
				float wx = weight[x];
				corner[0] = z0 * side + x0;
				corner[1] = corner[0] + 1;
				corner[2] = corner[0] + side;
				corner[3] = corner[2] + 1;
				int b = biome[corner[0]];
				if (radius == 0 && b != 0 && biome[corner[1]] == b && biome[corner[2]] == b && biome[corner[3]] == b) {
					wx = glide[x];
					float gz = glide[y];
					w[0] = (1 - wx) * (1 - gz);
					w[1] = wx * (1 - gz);
					w[2] = (1 - wx) * gz;
					w[3] = wx * gz;
				} else {
					if (radius == 0 && crispBetween(biome, crisp, corner)) {
						// With Biome Blend off, Nether biomes meet at a line, as in the game: the colors change over a
						// few blocks only. With it on they blend like any other biomes.
						wx = crisp(glide[x], step);
						wz = crisp(glide[y], step);
					}
					w[0] = (1 - wx) * (1 - wz);
					w[1] = wx * (1 - wz);
					w[2] = (1 - wx) * wz;
					w[3] = wx * wz;
				}
				Surface own = surface[ownIndex];
				float total = 0;
				for (int k = 0; k < 4; k++) {
					if (colors[corner[k]] == 0 || surface[corner[k]] != own) w[k] = 0;
					total += w[k];
				}
				int paper, ink;
				if (total == 0) {
					paper = paperOf[ownIndex];
					ink = inkOf[ownIndex];
				} else {
					paper = weighted(paperOf, corner, w, total);
					ink = weighted(inkOf, corner, w, total);
				}
				if (alpha == 0) { // the art's paper is transparent: inside the map it takes the biome's paper
					pixels[i] = 0xFF000000 | paper;
					continue;
				}
				int shade;
				if (Theme.isColorDetail(pixel)) {
					shade = dark ? Theme.ink(pixel) & 0xFFFFFF : pixel & 0xFFFFFF;
				} else {
					shade = mix(paper, ink, Theme.inkAmount(pixel));
				}
				// The art is one ink color at many opacities: the soft shading in trees, waves and mountains is
				// see-through ink. Lay it over the biome's paper so the page never shows through inside the map.
				pixels[i] = 0xFF000000 | (alpha == 255 ? shade : mix(paper, shade, alpha / 255F));
			}
		}
		castShadows(pixels, owners, grid, regionX, regionZ, step, colors);
	}

	/**
	 * For unexplored ground beside colored tiles: the paper color of the colored tiles among the four round this
	 * pixel, weighted by nearness (land preferred, then water), or 0 if none of them is colored. Lava gives none: its
	 * color stays inside its art's rim.
	 */
	private static int edgePaper(int[] colors, Surface[] surface, int[] paperOf, int x0, int z0, float wx, float wz, int side) {
		int[] corner = {z0 * side + x0, z0 * side + x0 + 1, (z0 + 1) * side + x0, (z0 + 1) * side + x0 + 1};
		float[] base = {(1 - wx) * (1 - wz), wx * (1 - wz), (1 - wx) * wz, wx * wz};
		for (Surface want : new Surface[] {Surface.LAND, Surface.WATER}) {
			float[] w = new float[4];
			float total = 0;
			for (int k = 0; k < 4; k++) {
				if (colors[corner[k]] == 0 || surface[corner[k]] != want) continue;
				w[k] = Math.max(base[k], 0.001F);
				total += w[k];
			}
			if (total > 0) return weighted(paperOf, corner, w, total);
		}
		return 0;
	}

	/** How dark an island's shadow on the void is, one and two pixels below its coast (alpha of black, 0-255). */
	private static final int SHADOW_NEAR = 0x58, SHADOW_FAR = 0x28;

	/**
	 * Islands over the void cast a short shadow down and to the right onto it, so they read as floating rather than
	 * as holes cut in the page. Only onto the void: the map's ragged edge toward unexplored ground gets none.
	 */
	private static void castShadows(int[] pixels, int[] owners, TileGrid grid, int regionX, int regionZ, int step, int[] colors) {
		int n = TILES * PX, side = TILES + 2;
		boolean[] voidTile = new boolean[side * side];
		boolean any = false;
		for (int tz = 0; tz < side; tz++) {
			for (int tx = 0; tx < side; tx++) {
				int cx = (regionX * TILES + tx - 1) * step, cz = (regionZ * TILES + tz - 1) * step;
				boolean v = colors[tz * side + tx] == 0 && grid.isExplored(cx, cz);
				voidTile[tz * side + tx] = v;
				any |= v;
			}
		}
		if (!any) return;
		int[] shade = new int[n * n];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				int i = y * n + x;
				boolean sky = owners[i] == VOID || (owners[i] == OWN && voidTile[tileOf(x, y, side)]);
				if (!sky) continue;
				if (island(owners, colors, voidTile, n, side, x - 1, y - 1) || island(owners, colors, voidTile, n, side, x, y - 1)) {
					shade[i] = SHADOW_NEAR;
				} else if (island(owners, colors, voidTile, n, side, x - 1, y - 2) || island(owners, colors, voidTile, n, side, x - 2, y - 2)
					|| island(owners, colors, voidTile, n, side, x, y - 2) || island(owners, colors, voidTile, n, side, x - 2, y - 1)) {
					shade[i] = SHADOW_FAR;
				}
			}
		}
		for (int i = 0; i < shade.length; i++) {
			if (shade[i] != 0) pixels[i] = darken(pixels[i], shade[i]);
		}
	}

	/** Whether a pixel is island ground: part of a colored tile, not out past its coast. */
	private static boolean island(int[] owners, int[] colors, boolean[] voidTile, int n, int side, int x, int y) {
		if (x < 0 || y < 0 || x >= n || y >= n) return false;
		int o = owners[y * n + x];
		if (o == OUTSIDE || o == VOID) return false;
		int tile = o > 0 ? o - 1 : tileOf(x, y, side);
		return colors[tile] != 0 && !voidTile[tile];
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

	private static int weighted(int[] values, int[] corner, float[] w, float total) {
		float r = 0, g = 0, b = 0;
		for (int k = 0; k < 4; k++) {
			if (w[k] == 0) continue;
			int c = values[corner[k]];
			r += w[k] * ((c >> 16) & 0xFF);
			g += w[k] * ((c >> 8) & 0xFF);
			b += w[k] * (c & 0xFF);
		}
		return Math.round(r / total) << 16 | Math.round(g / total) << 8 | Math.round(b / total);
	}

	/**
	 * A tile's paper color: what bare ground of that color is drawn as. At night lava keeps glowing, and vivid-night
	 * biomes ({@link BiomeStyle#vividNight}) keep their colors.
	 */
	static int paper(int wash, Surface surface, boolean vividNight, boolean dark) {
		if (!dark) return paper(wash, false);
		if (surface == Surface.LAVA) return LAVA_NIGHT_PAPER;
		return vividNight ? vividNightPaper(wash) : paper(wash, true);
	}

	/** A tile's ink color, on its {@code paper}: see {@link #ink(int, int, boolean)}. Lava at night gets a dark crust. */
	static int ink(int wash, int paper, Surface surface, boolean dark) {
		return dark && surface == Surface.LAVA ? LAVA_NIGHT_INK : ink(wash, paper, dark);
	}

	/** The paper color for a biome color: what bare ground in that biome is drawn as. */
	static int paper(int wash, boolean dark) {
		wash &= 0xFFFFFF;
		// Night: scaled in RGB (not HSL) so near-white snow dims to gray instead of picking up a hue.
		return dark ? scale(saturate(wash, PAPER_SATURATION), Math.min(0.5F, 0.3F / Math.max(0.01F, lightness(wash)))) : paperFor(wash);
	}

	/** How bright vivid-night paper is: the biome colors at this share of their day brightness. */
	private static final float VIVID_NIGHT = 0.55F;

	/**
	 * The Night theme's paper for {@link BiomeStyle#vividNight} biomes (the Nether's): their own colors dimmed, at
	 * full saturation. The usual night paper turns the wastes and crimson forests a near-black maroon, lost against
	 * the dark page.
	 */
	static int vividNightPaper(int wash) {
		return scale(wash & 0xFFFFFF, VIVID_NIGHT);
	}

	/** The ink color for a biome color: a deep shade of it by day, a pale one at night. */
	static int ink(int wash, int paper, boolean dark) {
		wash &= 0xFFFFFF;
		if (dark) return mix(saturate(wash, PAPER_SATURATION), 0xF2EAD8, 0.6F);
		// The ink is a deep shade of the ground's own color (dark green lines in a forest, navy at sea), so the
		// whole tile carries the color instead of brown lines on top of it.
		return dayInk(wash, paper);
	}

	/**
	 * The light theme's ink: a soft deep shade on light ground (sand, snow), going nearly black on darker ground
	 * (forest, ocean), so the drawing reads everywhere without the paper having to wash out.
	 */
	private static int dayInk(int wash, int paper) {
		// Measured by luminance, not HSL lightness: blues look lighter in HSL than they read.
		float t = Math.max(0, Math.min(1, (luminance(paper) - 0.3F) / 0.2F)); // 0 on dark ground, 1 on light
		return withLightness(wash, Math.min(0.08F + 0.12F * t, lightness(paper) * 0.3F), 0.6F);
	}

	/**
	 * Weighted average of the colored tiles of the same kind within {@code radius} tiles; falls off with distance.
	 * Lava only blends with lava, so a lava lake keeps its color instead of fading into the ground round it.
	 */
	private static int blur(int[] raw, Surface[] rawSurface, int rawSide, int center, int radius) {
		int own = raw[center];
		if (own == 0) return 0;
		Surface kind = rawSurface[center];
		float r = 0, g = 0, b = 0, total = 0, reach = (radius + 1) * (radius + 1);
		for (int dz = -radius; dz <= radius; dz++) {
			for (int dx = -radius; dx <= radius; dx++) {
				int d2 = dx * dx + dz * dz;
				if (d2 > radius * radius + radius) continue; // round, not square
				int k = center + dz * rawSide + dx;
				int c = raw[k];
				if (c == 0 || rawSurface[k] != kind) continue;
				float weight = 1 - d2 / reach;
				r += weight * ((c >> 16) & 0xFF);
				g += weight * ((c >> 8) & 0xFF);
				b += weight * (c & 0xFF);
				total += weight;
			}
		}
		return 0xFF000000 | Math.round(r / total) << 16 | Math.round(g / total) << 8 | Math.round(b / total);
	}

	/** {@link #owners} value: the pixel belongs to its own tile. */
	private static final int OWN = 0;
	/** {@link #owners} value: the pixel is beyond the map's ragged edge and stays empty. */
	private static final int OUTSIDE = -1;
	/** {@link #owners} value: like {@link #OUTSIDE}, but out in the void (an uncolored tile) rather than unexplored. */
	private static final int VOID = -2;

	/**
	 * Who each pixel past an outline belongs to (see {@link SheetMasks}), for quarter-tiles facing a different
	 * neighbor: {@link #OUTSIDE} for blank space toward unexplored land, {@link #VOID} toward an uncolored tile (the
	 * End's void); for a water tile next to land, the blank
	 * space before its shore line is the land's; for a land tile next to water, ripples it drew past its outline
	 * (a beach) are the water's. Everything else stays {@link #OWN}.
	 *
	 * @param colors tile colors in the ringed layout (side = TILES + 2), 0 = none
	 */
	private static int[] owners(byte @Nullable [] mask, int[] pixels, TileGrid grid, int regionX, int regionZ, int step, int[] colors, Surface[] surface) {
		int n = TILES * PX, sub = PX / 2, side = TILES + 2;
		int[] owner = new int[n * n];
		if (mask == null) return owner;
		for (int sy = 0; sy < n; sy += sub) {
			for (int sx = 0; sx < n; sx += sub) {
				int tx = regionX * TILES + sx / PX, tz = regionZ * TILES + sy / PX;
				if (!grid.isExplored(tx * step, tz * step)) continue;
				int own = (sy / PX + 1) * side + sx / PX + 1;
				int dx = (sx % PX) == 0 ? -1 : 1, dz = (sy % PX) == 0 ? -1 : 1;
				int sideLabel = beyond(grid, (tx + dx) * step, tz * step, own + dx, colors, surface, own);
				int endLabel = beyond(grid, tx * step, (tz + dz) * step, own + dz * side, colors, surface, own);
				int cornerLabel = beyond(grid, (tx + dx) * step, (tz + dz) * step, own + dx + dz * side, colors, surface, own);
				// Water touching land only diagonally gives it nothing: the land tile rounds its own corner, and what
				// the water tile has there is the space between its shore line and its ripples.
				if (surface[own] == Surface.WATER && cornerLabel > 0) cornerLabel = OWN;
				if (sideLabel == OWN && endLabel == OWN && cornerLabel == OWN) continue;
				// Lava's rim is bold and has spikes reaching out from it: everything past the rim is the shore's.
				boolean lava = surface[own] == Surface.LAVA;
				for (int ly = 0; ly < sub; ly++) {
					for (int lx = 0; lx < sub; lx++) {
						int i = (sy + ly) * n + sx + lx;
						byte m = mask[i];
						if (!pastOutline(m, lava)) continue;
						// Distance to the outer side and outer end: the nearer one is what this pixel looks out on.
						int toSide = dx < 0 ? lx : sub - 1 - lx, toEnd = dz < 0 ? ly : sub - 1 - ly;
						int label;
						if (sideLabel != OWN && endLabel != OWN) label = toSide <= toEnd ? sideLabel : endLabel;
						else if (sideLabel != OWN) label = sideLabel;
						else if (endLabel != OWN) label = endLabel;
						else label = cornerLabel;
						if (label == OWN) continue;
						boolean blank = pixels[i] >>> 24 == 0;
						boolean past = (m & SheetMasks.BLANK) != 0 && blank;
						if (label == OUTSIDE || label == VOID) {
							if (lava || past) owner[i] = label;
						} else if (lava || (surface[own] == Surface.WATER ? past : (m & (SheetMasks.DRAWN | SheetMasks.ALL_WATER)) != 0)) {
							owner[i] = label;
						}
					}
				}
			}
		}
		adoptLoneShorePixels(owner, pixels, surface, n, side);
		dropLoneSpecksOutside(owner, colors, n, side);
		dropLavaFlecks(owner, surface, n, side);
		return owner;
	}

	/**
	 * Whether a pixel of a tile piece lies past its outline (see {@link SheetMasks}). For lava, past its bold rim,
	 * spikes included; for anything else, past its outline, through light marks.
	 */
	private static boolean pastOutline(byte mask, boolean lava) {
		if (lava) return (mask & (SheetMasks.PAST_RIM | SheetMasks.BLANK)) != 0;
		return (mask & ~SheetMasks.PAST_RIM) != SheetMasks.INSIDE;
	}

	/**
	 * A land ink pixel that's a gap in a water-colored line (at least 4 water neighbors, 2 of them water ink) joins
	 * the water. Tile pieces are judged one at a time, so where four tiles meet, the last pixel or two of a shore
	 * line can otherwise keep the land's ink, a speck of sand in the sea. Two passes close two-pixel gaps.
	 */
	private static void adoptLoneShorePixels(int[] owner, int[] pixels, Surface[] surface, int n, int side) {
		for (int pass = 0; pass < 2; pass++) {
			int[] adopted = new int[owner.length];
			for (int y = 1; y < n - 1; y++) {
				for (int x = 1; x < n - 1; x++) {
					int i = y * n + x;
					if (owner[i] != OWN || pixels[i] >>> 24 == 0 || surface[tileOf(x, y, side)].liquid()) continue;
					int waterNeighbors = 0, waterInk = 0, label = OWN;
					for (int dy = -1; dy <= 1; dy++) {
						for (int dx = -1; dx <= 1; dx++) {
							if (dx == 0 && dy == 0) continue;
							int j = (y + dy) * n + x + dx;
							int o = owner[j], waterLabel = OWN;
							if (o > 0 && surface[o - 1] == Surface.WATER) waterLabel = o;
							else if (o == OWN && surface[tileOf(x + dx, y + dy, side)] == Surface.WATER) waterLabel = tileOf(x + dx, y + dy, side) + 1;
							if (waterLabel == OWN) continue;
							waterNeighbors++;
							if (pixels[j] >>> 24 != 0) waterInk++;
							if (label == OWN) label = waterLabel;
						}
					}
					if (waterNeighbors >= 4 && waterInk >= 2) adopted[i] = label;
				}
			}
			for (int i = 0; i < owner.length; i++) if (adopted[i] != OWN) owner[i] = adopted[i];
		}
	}

	/** A pixel's tile, in the ringed layout {@link #owners} uses. */
	/**
	 * A lone pixel out past an outline (dust drawn beside an End island, or a corner the outline flood couldn't
	 * reach) with uncolored space all round joins that space, instead of showing as a dot of the island's color.
	 */
	private static void dropLoneSpecksOutside(int[] owner, int[] colors, int n, int side) {
		int[] dropped = new int[0];
		for (int y = 1; y < n - 1; y++) {
			for (int x = 1; x < n - 1; x++) {
				int i = y * n + x;
				if (owner[i] != OWN || colors[tileOf(x, y, side)] == 0) continue;
				int empty = 0;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						if (dx == 0 && dy == 0) continue;
						int o = owner[i + dy * n + dx];
						if (o == OUTSIDE || o == VOID || (o == OWN && colors[tileOf(x + dx, y + dy, side)] == 0)) empty++;
					}
				}
				if (empty >= 6) {
					dropped = java.util.Arrays.copyOf(dropped, dropped.length + 1);
					dropped[dropped.length - 1] = i;
				}
			}
		}
		for (int i : dropped) owner[i] = VOID;
	}

	/** Lava pieces smaller than this, cut off from their lake, are flecks of the rim's art: they take the shore. */
	private static final int LAVA_FLECK = 24;

	/**
	 * Lava-colored flecks out past a lava rim (faint marks of the art round a one-chunk pond, where the rim is too
	 * small for its outline to be traced) join the ground round them, so lava's color only shows inside its rim.
	 * A fleck is a small patch of lava-owned pixels with no path to the rest of the lake; ones touching the region's
	 * edge are left alone, as the lake may go on in the next region.
	 */
	private static void dropLavaFlecks(int[] owner, Surface[] surface, int n, int side) {
		boolean[] seen = new boolean[owner.length];
		int[] queue = new int[owner.length];
		for (int start = 0; start < owner.length; start++) {
			if (seen[start] || !lavaOwned(owner, surface, start, n, side)) continue;
			int tail = 0;
			queue[tail++] = start;
			seen[start] = true;
			boolean edge = false;
			int land = OWN;
			for (int head = 0; head < tail; head++) {
				int i = queue[head], x = i % n, y = i / n;
				if (x == 0 || y == 0 || x == n - 1 || y == n - 1) edge = true;
				for (int d = 0; d < 4; d++) {
					int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
					if (nx < 0 || ny < 0 || nx >= n || ny >= n) continue;
					int j = ny * n + nx;
					if (lavaOwned(owner, surface, j, n, side)) {
						if (!seen[j]) {
							seen[j] = true;
							queue[tail++] = j;
						}
					} else if (land == OWN) {
						land = owner[j] == OWN ? tileOf(nx, ny, side) + 1 : owner[j];
					}
				}
			}
			if (edge || tail >= LAVA_FLECK || land == OWN) continue;
			for (int k = 0; k < tail; k++) owner[queue[k]] = land;
		}
	}

	private static boolean lavaOwned(int[] owner, Surface[] surface, int i, int n, int side) {
		int o = owner[i];
		if (o == OWN) return surface[tileOf(i % n, i / n, side)] == Surface.LAVA;
		return o > 0 && surface[o - 1] == Surface.LAVA;
	}

	private static int tileOf(int x, int y, int side) {
		return (y / PX + 1) * side + x / PX + 1;
	}

	/**
	 * What lies past one side of a quarter-tile: {@link #OWN} (same kind), {@link #OUTSIDE}, {@link #VOID}, or a
	 * neighbor's index + 1.
	 */
	private static int beyond(TileGrid grid, int chunkX, int chunkZ, int neighbor, int[] colors, Surface[] surface, int own) {
		if (!grid.isExplored(chunkX, chunkZ)) return OUTSIDE;
		// An uncolored neighbor (the End's void): the color stops at the tile art's outline, like at the map's edge,
		// so an island's ground follows its drawn coast instead of filling the tile square.
		if (colors[neighbor] == 0 && colors[own] != 0) return VOID;
		if (colors[neighbor] != 0 && surface[neighbor] != surface[own]) return neighbor + 1;
		return OWN;
	}

	/** How many blocks a crisp border's colors take to change (see {@link BiomeStyle#crispBorder}). */
	private static final float CRISP_BLOCKS = 5;

	/** Whether the four tiles round a pixel meet at a crisp border: two biomes, one of them crisp. */
	private static boolean crispBetween(int[] biome, boolean[] crispTile, int[] corner) {
		int first = biome[corner[0]];
		boolean crisp = false, mixed = false;
		for (int k = 0; k < 4; k++) {
			int b = biome[corner[k]];
			if (b == 0) continue;
			if (b != first) mixed = true;
			if (crispTile[corner[k]]) crisp = true;
		}
		return crisp && mixed;
	}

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

	/** Below 1 = a little calmer than the raw game color. */
	private static final float PAPER_SATURATION = 0.88F;
	private static final java.util.Map<Integer, Integer> PAPER_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

	/** How much brighter the paper is than the ink drawn on it, at least (WCAG's ratio for small text). */
	static final double MIN_INK_CONTRAST = 4.5;

	/**
	 * The light theme's paper for a wash: the color softened slightly, and lifted toward a lighter shade of itself
	 * for darker ground (forest, ocean, jungle) until the ink drawn on it stands out at least
	 * {@link #MIN_INK_CONTRAST}:1, so the tile art always reads.
	 */
	static int paperFor(int wash) {
		return PAPER_CACHE.computeIfAbsent(wash & 0xFFFFFF, w -> {
			// The game's color, softened slightly the way a map print would be. Dark ground (swamp, dark forest,
			// deep ocean) is lifted toward a lighter shade of its own color until the ink reads on it, so a swamp
			// stays dark olive green instead of going gray.
			int base = saturate(w, PAPER_SATURATION);
			int lighter = withLightness(base, 0.62F, 0.85F);
			// Lighter ground aims a little higher, so lifting keeps the order: a dark forest stays darker than a
			// forest, a deep ocean darker than an ocean.
			double target = MIN_INK_CONTRAST + 1.5 * luminance(base);
			if (contrast(base, dayInk(w, base)) >= target) return base;
			// The smallest lift that reaches the target (a binary search, so each biome lands right on its own
			// target and the order between biomes holds).
			float low = 0, high = 1;
			for (int i = 0; i < 14; i++) {
				float mid = (low + high) / 2;
				int p = mix(base, lighter, mid);
				if (contrast(p, dayInk(w, p)) >= target) high = mid;
				else low = mid;
			}
			return mix(base, lighter, high);
		});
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

	/** WCAG contrast ratio between two colors (1 to 21). */
	static double contrast(int a, int b) {
		double la = luminance(a), lb = luminance(b);
		return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
	}

	// HSL helpers -------------------------------------------------------------------------------------------------

	static float lightness(int rgb) {
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		return (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 510F;
	}

	/** The same hue at another lightness, with its saturation scaled by {@code saturation}. */
	static int withLightness(int rgb, float lightness, float saturation) {
		float[] hsl = hsl(rgb);
		return fromHsl(hsl[0], Math.min(1, hsl[1] * saturation), Math.max(0, Math.min(1, lightness)));
	}

	private static int saturate(int rgb, float factor) {
		float[] hsl = hsl(rgb);
		return fromHsl(hsl[0], Math.min(1, hsl[1] * factor), hsl[2]);
	}

	private static float[] hsl(int rgb) {
		float r = ((rgb >> 16) & 0xFF) / 255F, g = ((rgb >> 8) & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), l = (max + min) / 2, d = max - min;
		if (d == 0) return new float[]{0, 0, l};
		float sat = d / (1 - Math.abs(2 * l - 1));
		float h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
		return new float[]{(h * 60 + 360) % 360, sat, l};
	}

	private static int fromHsl(float h, float s, float l) {
		float c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = l - c / 2;
		float r, g, b;
		if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; } else if (h < 180) { r = 0; g = c; b = x; }
		else if (h < 240) { r = 0; g = x; b = c; } else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
		return Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
	}

	/** Relative luminance (WCAG), 0-1. */
	static float luminance(int rgb) {
		return 0.2126F * linear((rgb >> 16) & 0xFF) + 0.7152F * linear((rgb >> 8) & 0xFF) + 0.0722F * linear(rgb & 0xFF);
	}

	private static float linear(int c) {
		float s = c / 255F;
		return s <= 0.04045F ? s / 12.92F : (float) Math.pow((s + 0.055F) / 1.055F, 2.4F);
	}

	private static int scale(int rgb, float f) {
		return Math.round(((rgb >> 16) & 0xFF) * f) << 16 | Math.round(((rgb >> 8) & 0xFF) * f) << 8 | Math.round((rgb & 0xFF) * f);
	}

	private static int mix(int from, int to, float t) {
		int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
		int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
		int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
		return r << 16 | g << 8 | b;
	}
}
