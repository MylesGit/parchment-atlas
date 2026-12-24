package io.github.mylesgit.parchmentatlas.render;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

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
	private final boolean tornEdge;
	/** Per pixel: the index in {@link #tiles} of the tile it belongs to, or {@link #OUTSIDE} or {@link #VOID}. */
	private final int[] owner = new int[N * N];
	/** Per tile: whether water owns any pixel in it, and whether any isn't colored ground. Other tiles can be passed over. */
	private final boolean[] holdsWater, holdsBare;

	private PixelOwners(Ground[] tiles, boolean tornEdge) {
		this.tiles = tiles;
		this.tornEdge = tornEdge;
		holdsWater = new boolean[tiles.length];
		holdsBare = new boolean[tiles.length];
		for (int t = 0; t < tiles.length; t++) {
			holdsWater[t] = tiles[t].surface() == Surface.WATER;
			holdsBare[t] = !tiles[t].colored();
		}
		for (int y = 0; y < N; y++) {
			for (int x = 0; x < N; x += PX) Arrays.fill(owner, y * N + x, y * N + x + PX, tileOf(x, y));
		}
		if (tornEdge) runPastEdge();
	}

	/**
	 * @param mask   from {@link RegionPainter#paint}; without it every pixel belongs to its own tile
	 * @param pixels the region's art, not yet colored
	 * @param tiles  the region's tiles and a ring of one ({@link TileGrid#region})
	 * @param tornEdge the torn edge is drawn afterwards: tiles keep their pixels toward unexplored ground, and run on into
	 *                 it, and the tear cuts them off
	 */
	static PixelOwners of(byte @Nullable [] mask, int[] pixels, Ground[] tiles, boolean tornEdge) {
		PixelOwners owners = new PixelOwners(tiles, tornEdge);
		if (mask == null) return owners;
		owners.followOutlines(mask, pixels);
		owners.adoptLoneShorePixels(pixels);
		owners.dropLoneSpecksOutside();
		for (Ground tile : tiles) {
			if (tile.surface() != Surface.LAVA) continue;
			owners.dropLavaFlecks();
			break;
		}
		return owners;
	}

	/** Hands the unexplored ground the tear may bulge out over to the tiles that run on into it ({@link PastEdge}). */
	private void runPastEdge() {
		int sub = PX / 2;
		for (int sy = 0; sy < N; sy += sub) {
			for (int sx = 0; sx < N; sx += sub) {
				int in = tileOf(sx, sy);
				if (tiles[in].explored()) continue;
				int side = in + ((sx % PX) == 0 ? -1 : 1), end = in + ((sy % PX) == 0 ? -SIDE : SIDE), corner = side + end - in;
				PastEdge edge = PastEdge.of(tiles[side], tiles[end], tiles[corner]);
				if (edge == null) continue;
				for (int ly = 0; ly < sub; ly++) {
					for (int lx = 0; lx < sub; lx++) {
						give((sy + ly) * N + sx + lx, in, switch (edge.at(side < in ? lx : sub - 1 - lx, end < in ? ly : sub - 1 - ly)) {
							case SIDE -> side;
							case END -> end;
							case CORNER -> corner;
						});
					}
				}
			}
		}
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

	/** Hands a pixel, in tile {@code in}, to another tile, {@link #OUTSIDE} or {@link #VOID}. */
	private void give(int i, int in, int to) {
		owner[i] = to;
		if (to < 0 || !tiles[to].colored()) holdsBare[in] = true;
		if (to >= 0 && tiles[to].surface() == Surface.WATER) holdsWater[in] = true;
	}

	/** Whether a tile or one of the 8 round it is marked. */
	private static boolean near(boolean[] marked, int tile) {
		for (int row = tile - SIDE; row <= tile + SIDE; row += SIDE) {
			if (marked[row - 1] || marked[row] || marked[row + 1]) return true;
		}
		return false;
	}

	/** One pass over the region's pixels, all judged as they were before it: what each should be given to, if anything. */
	@FunctionalInterface
	private interface Judge {
		/** The new owner of the pixel at ({@code x}, {@code y}), index {@code i}, of tile {@code own}; {@code own} to leave it. */
		int owner(int x, int y, int i, int own);
	}

	/** Runs one pass over the tiles that are, or lie next to, a {@code marked} one, leaving out the region's outermost pixels. */
	private void judge(boolean[] marked, Predicate<Ground> which, Judge judge) {
		List<int[]> given = new ArrayList<>();
		for (int tz = 0; tz < N; tz += PX) {
			for (int tx = 0; tx < N; tx += PX) {
				int own = tileOf(tx, tz);
				if (!which.test(tiles[own]) || !near(marked, own)) continue;
				for (int y = Math.max(1, tz); y < Math.min(N - 1, tz + PX); y++) {
					for (int x = Math.max(1, tx); x < Math.min(N - 1, tx + PX); x++) {
						int i = y * N + x;
						if (owner[i] != own) continue;
						int to = judge.owner(x, y, i, own);
						if (to != own) given.add(new int[]{i, own, to});
					}
				}
			}
		}
		for (int[] g : given) give(g[0], g[1], g[2]);
	}

	/** Hands the pixels past an outline to what's beyond it, one quarter-tile at a time. */
	private void followOutlines(byte[] mask, int[] pixels) {
		int sub = PX / 2;
		for (int sy = 0; sy < N; sy += sub) {
			for (int sx = 0; sx < N; sx += sub) {
				int own = tileOf(sx, sy);
				if (!tiles[own].explored()) {
					if (tornEdge) followOutlinesPastEdge(mask, pixels, sx, sy);
					continue;
				}
				Surface surface = tiles[own].surface();
				int dx = (sx % PX) == 0 ? -1 : 1, dz = (sy % PX) == 0 ? -1 : 1;
				int atSide = beyond(own, own + dx), atEnd = beyond(own, own + dz * SIDE), atCorner = beyond(own, own + dx + dz * SIDE);
				// Water touching land only diagonally gives it nothing: the land tile rounds its own corner, and what
				// the water tile has there is the space between its shore line and its ripples.
				if (surface == Surface.WATER && atCorner >= 0) atCorner = own;
				if (atSide == own && atEnd == own && atCorner == own) continue;
				for (int ly = 0; ly < sub; ly++) {
					for (int lx = 0; lx < sub; lx++) {
						int i = (sy + ly) * N + sx + lx;
						// Distance to the outer side and outer end: the nearer one is what this pixel looks out on.
						int toSide = dx < 0 ? lx : sub - 1 - lx, toEnd = dz < 0 ? ly : sub - 1 - ly;
						int to;
						if (atSide != own && atEnd != own) to = toSide <= toEnd ? atSide : atEnd;
						else if (atSide != own) to = atSide;
						else if (atEnd != own) to = atEnd;
						else to = atCorner;
						if (givesAway(surface, mask[i], pixels[i], to >= 0)) give(i, own, to);
					}
				}
			}
		}
	}

	/**
	 * The same for a quarter of an unexplored tile, where the outlines of the tiles beside it run on: what's past them
	 * is still what the tiles have beyond them.
	 */
	private void followOutlinesPastEdge(byte[] mask, int[] pixels, int sx, int sy) {
		int in = tileOf(sx, sy), sub = PX / 2;
		int side = in + ((sx % PX) == 0 ? -1 : 1), end = in + ((sy % PX) == 0 ? -SIDE : SIDE), corner = side + end - in;
		for (int y = sy; y < sy + sub; y++) {
			for (int x = sx; x < sx + sub; x++) {
				int i = y * N + x, own = owner[i];
				if (mask[i] == SheetMasks.INSIDE || (own != side && own != end)) continue;
				int to = beyond(own, corner);
				// An inner corner: its line bends round the other tile.
				if (to == own) to = beyond(own, own == side ? end : side);
				if (to != own && givesAway(tiles[own].surface(), mask[i], pixels[i], to >= 0)) give(i, in, to);
			}
		}
	}

	/** Whose the ground past one side of a quarter-tile is: {@code own}, {@code neighbor}, {@link #OUTSIDE} or {@link #VOID}. */
	private int beyond(int own, int neighbor) {
		if (!tiles[neighbor].explored()) return tornEdge ? own : OUTSIDE;
		// An uncolored neighbor (the End's void): the color stops at the tile art's outline, like at the map's edge,
		// so an island's ground follows its drawn coast instead of filling the tile square.
		if (!tiles[neighbor].colored()) return tiles[own].colored() ? VOID : own;
		// Water runs on into shore art, which draws the coast inside its own tile: up to there it's all open water.
		if (tiles[own].surface() == Surface.WATER && SheetMasks.isShore(tiles[neighbor].art())) return own;
		return tiles[neighbor].surface() != tiles[own].surface() ? neighbor : own;
	}

	/**
	 * Whether a pixel of a tile piece lies past its outline (see {@link SheetMasks}), on ground that isn't the tile's.
	 *
	 * @param toGround whether other explored ground lies there, not the void or the map's edge
	 */
	static boolean givesAway(Surface surface, byte mask, int pixel, boolean toGround) {
		// Lava's rim is bold and has spikes reaching out from it: everything past the rim is the shore's.
		if (surface == Surface.LAVA) return (mask & (SheetMasks.PAST_RIM | SheetMasks.BLANK)) != 0;
		// Land hands water the ripples it drew; anything else only gives away blank space.
		if (surface == Surface.LAND && toGround) return (mask & (SheetMasks.DRAWN | SheetMasks.ALL_WATER)) != 0;
		return (mask & SheetMasks.BLANK) != 0 && pixel >>> 24 == 0;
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
			judge(holdsWater, tile -> !tile.surface().liquid(), (x, y, i, own) -> {
				if (pixels[i] >>> 24 == 0) return own;
				int waterNeighbors = 0, waterInk = 0, water = own;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						int j = i + dy * N + dx;
						if (j == i || !ownedBy(j, Surface.WATER)) continue;
						if (waterNeighbors++ == 0) water = owner[j];
						if (pixels[j] >>> 24 != 0) waterInk++;
					}
				}
				return waterNeighbors >= 4 && waterInk >= 2 ? water : own;
			});
		}
	}

	/**
	 * A lone pixel out past an outline (dust drawn beside an End island, or a corner the outline flood couldn't
	 * reach) with uncolored space all round joins that space, instead of showing as a dot of the island's color.
	 */
	private void dropLoneSpecksOutside() {
		judge(holdsBare, Ground::colored, (x, y, i, own) -> {
			int empty = 0;
			for (int dy = -1; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					if (!isGround(x + dx, y + dy)) empty++;
				}
			}
			return empty >= 6 ? VOID : own;
		});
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
