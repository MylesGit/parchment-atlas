package io.github.mylesgit.parchmentatlas.render;

import org.jspecify.annotations.Nullable;

/**
 * Whose color each pixel of a painted region takes. Mostly its own tile's; but tile art draws its coast inside the
 * tile, so pixels past an outline (see {@link SheetMasks}) belong to what lies beyond it. For a water tile next to
 * land, the blank space before its shore line is the land's; for a land tile next to water, ripples it drew past its
 * outline (a beach) are the water's; everything past lava's rim is the shore's. Blank space toward unexplored ground
 * or the void belongs to no tile.
 */
final class PixelOwners {
	/** Tiles along one side of the tiles given to {@link #of}: the region's and one more all round. */
	static final int SIDE = RegionPainter.REGION_TILES + 2;

	private static final int N = RegionPainter.REGION_PX, PX = RegionPainter.TILE_PX;
	/** {@link #owner} value: beyond the map's ragged edge. */
	private static final int OUTSIDE = -1;
	/** {@link #owner} value: like {@link #OUTSIDE}, but out in the void (an uncolored tile) rather than unexplored. */
	private static final int VOID = -2;
	/** Lava pieces smaller than this, cut off from their lake, are flecks of the rim's art: they take the shore. */
	private static final int LAVA_FLECK = 24;

	private final Ground[] tiles;
	/** Per pixel: the index in {@link #tiles} of the tile it belongs to, or {@link #OUTSIDE} or {@link #VOID}. */
	private final int[] owner = new int[N * N];

	private PixelOwners(Ground[] tiles) {
		this.tiles = tiles;
		for (int i = 0; i < owner.length; i++) owner[i] = tileOf(i % N, i / N);
	}

	/**
	 * @param mask   from {@link RegionPainter#paint}; without it every pixel belongs to its own tile
	 * @param pixels the region's art, not yet colored
	 * @param tiles  the region's tiles and a ring of one ({@link TileGrid#region})
	 */
	static PixelOwners of(byte @Nullable [] mask, int[] pixels, Ground[] tiles) {
		PixelOwners owners = new PixelOwners(tiles);
		if (mask == null) return owners;
		owners.followOutlines(mask, pixels);
		owners.adoptLoneShorePixels(pixels);
		owners.dropLoneSpecksOutside();
		owners.dropLavaFlecks();
		return owners;
	}

	/** The index of the tile a pixel lies in, whoever owns it. */
	static int tileOf(int x, int y) {
		return (y / PX + 1) * SIDE + x / PX + 1;
	}

	/** The index of the tile pixel {@code i} belongs to, or a negative number if it's past the map's edge or in the void. */
	int tile(int i) {
		return owner[i];
	}

	/** Whether pixel {@code i} shows the void: out past an island's coast, or in a void tile. */
	boolean isVoid(int i) {
		return owner[i] == VOID || (owner[i] >= 0 && tiles[owner[i]].isVoid());
	}

	/** Whether a pixel is colored ground, not out past its coast; false outside the region. */
	boolean isGround(int x, int y) {
		if (x < 0 || y < 0 || x >= N || y >= N) return false;
		int o = owner[y * N + x];
		return o >= 0 && tiles[o].colored();
	}

	/** Hands the pixels past an outline to what's beyond it, one quarter-tile at a time. */
	private void followOutlines(byte[] mask, int[] pixels) {
		int sub = PX / 2;
		for (int sy = 0; sy < N; sy += sub) {
			for (int sx = 0; sx < N; sx += sub) {
				int own = tileOf(sx, sy);
				if (!tiles[own].explored()) continue;
				Surface surface = tiles[own].surface();
				int dx = (sx % PX) == 0 ? -1 : 1, dz = (sy % PX) == 0 ? -1 : 1;
				int atSide = beyond(own, own + dx), atEnd = beyond(own, own + dz * SIDE), atCorner = beyond(own, own + dx + dz * SIDE);
				// Water touching land only diagonally gives it nothing: the land tile rounds its own corner, and what
				// the water tile has there is the space between its shore line and its ripples.
				if (surface == Surface.WATER && atCorner >= 0) atCorner = own;
				if (atSide == own && atEnd == own && atCorner == own) continue;
				// Lava's rim is bold and has spikes reaching out from it: everything past the rim is the shore's.
				boolean lava = surface == Surface.LAVA;
				for (int ly = 0; ly < sub; ly++) {
					for (int lx = 0; lx < sub; lx++) {
						int i = (sy + ly) * N + sx + lx;
						byte m = mask[i];
						if (!pastOutline(m, lava)) continue;
						// Distance to the outer side and outer end: the nearer one is what this pixel looks out on.
						int toSide = dx < 0 ? lx : sub - 1 - lx, toEnd = dz < 0 ? ly : sub - 1 - ly;
						int to;
						if (atSide != own && atEnd != own) to = toSide <= toEnd ? atSide : atEnd;
						else if (atSide != own) to = atSide;
						else if (atEnd != own) to = atEnd;
						else to = atCorner;
						boolean past = (m & SheetMasks.BLANK) != 0 && pixels[i] >>> 24 == 0;
						// Land hands water the ripples it drew; anything else only gives away blank space.
						boolean ripples = to >= 0 && surface == Surface.LAND;
						if (lava || (ripples ? (m & (SheetMasks.DRAWN | SheetMasks.ALL_WATER)) != 0 : past)) owner[i] = to;
					}
				}
			}
		}
	}

	/** Whose the ground past one side of a quarter-tile is: {@code own}, {@code neighbor}, {@link #OUTSIDE} or {@link #VOID}. */
	private int beyond(int own, int neighbor) {
		if (!tiles[neighbor].explored()) return OUTSIDE;
		// An uncolored neighbor (the End's void): the color stops at the tile art's outline, like at the map's edge,
		// so an island's ground follows its drawn coast instead of filling the tile square.
		if (!tiles[neighbor].colored()) return tiles[own].colored() ? VOID : own;
		return tiles[neighbor].surface() != tiles[own].surface() ? neighbor : own;
	}

	/**
	 * Whether a pixel of a tile piece lies past its outline (see {@link SheetMasks}). For lava, past its bold rim,
	 * spikes included; for anything else, past its outline, through light marks.
	 */
	private static boolean pastOutline(byte mask, boolean lava) {
		if (lava) return (mask & (SheetMasks.PAST_RIM | SheetMasks.BLANK)) != 0;
		return (mask & ~SheetMasks.PAST_RIM) != SheetMasks.INSIDE;
	}

	private boolean ownedBy(int i, Surface surface) {
		return owner[i] >= 0 && tiles[owner[i]].surface() == surface;
	}

	/**
	 * A land ink pixel that's a gap in a water-colored line (at least 4 water neighbors, 2 of them water ink) joins
	 * the water. Tile pieces are judged one at a time, so where four tiles meet, the last pixel or two of a shore
	 * line can otherwise keep the land's ink, a speck of sand in the sea. Two passes close two-pixel gaps.
	 */
	private void adoptLoneShorePixels(int[] pixels) {
		for (int pass = 0; pass < 2; pass++) {
			int[] next = owner.clone();
			for (int y = 1; y < N - 1; y++) {
				for (int x = 1; x < N - 1; x++) {
					int i = y * N + x, own = tileOf(x, y);
					if (owner[i] != own || pixels[i] >>> 24 == 0 || tiles[own].surface().liquid()) continue;
					int waterNeighbors = 0, waterInk = 0, water = own;
					for (int dy = -1; dy <= 1; dy++) {
						for (int dx = -1; dx <= 1; dx++) {
							int j = i + dy * N + dx;
							if (j == i || !ownedBy(j, Surface.WATER)) continue;
							if (waterNeighbors++ == 0) water = owner[j];
							if (pixels[j] >>> 24 != 0) waterInk++;
						}
					}
					if (waterNeighbors >= 4 && waterInk >= 2) next[i] = water;
				}
			}
			System.arraycopy(next, 0, owner, 0, owner.length);
		}
	}

	/**
	 * A lone pixel out past an outline (dust drawn beside an End island, or a corner the outline flood couldn't
	 * reach) with uncolored space all round joins that space, instead of showing as a dot of the island's color.
	 */
	private void dropLoneSpecksOutside() {
		int[] next = owner.clone();
		for (int y = 1; y < N - 1; y++) {
			for (int x = 1; x < N - 1; x++) {
				int i = y * N + x, own = tileOf(x, y);
				if (owner[i] != own || !tiles[own].colored()) continue;
				int empty = 0;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						if (!isGround(x + dx, y + dy)) empty++;
					}
				}
				if (empty >= 6) next[i] = VOID;
			}
		}
		System.arraycopy(next, 0, owner, 0, owner.length);
	}

	/**
	 * Lava-colored flecks out past a lava rim (faint marks of the art round a one-chunk pond, where the rim is too
	 * small for its outline to be traced) join the ground round them, so lava's color only shows inside its rim.
	 * A fleck is a small patch of lava-owned pixels with no path to the rest of the lake; ones touching the region's
	 * edge are left alone, as the lake may go on in the next region.
	 */
	private void dropLavaFlecks() {
		boolean[] seen = new boolean[owner.length];
		int[] queue = new int[owner.length];
		for (int start = 0; start < owner.length; start++) {
			if (seen[start] || !ownedBy(start, Surface.LAVA)) continue;
			int tail = 0;
			queue[tail++] = start;
			seen[start] = true;
			boolean edge = false;
			int shore = -1; // the first pixel found beside the patch
			for (int head = 0; head < tail; head++) {
				int i = queue[head], x = i % N, y = i / N;
				if (x == 0 || y == 0 || x == N - 1 || y == N - 1) edge = true;
				for (int d = 0; d < 4; d++) {
					int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
					if (nx < 0 || ny < 0 || nx >= N || ny >= N) continue;
					int j = ny * N + nx;
					if (!ownedBy(j, Surface.LAVA)) {
						if (shore < 0) shore = j;
					} else if (!seen[j]) {
						seen[j] = true;
						queue[tail++] = j;
					}
				}
			}
			if (edge || tail >= LAVA_FLECK || shore < 0) continue;
			int to = owner[shore];
			for (int k = 0; k < tail; k++) owner[queue[k]] = to;
		}
	}
}
