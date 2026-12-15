package io.github.mylesgit.parchmentatlas.gui;

/**
 * Where the world sits on the atlas page this frame: the map's rectangle in book pixels, the world position at its
 * middle and the zoom. Everything placed by world position (art, markers, trails, the ruler, the portal overlay)
 * goes through it, so it all moves together. Free of game classes, so it can be tested.
 *
 * <p>The whole view is nudged by under half a screen pixel ({@code snapX}, {@code snapY}) so world 0 lands on a
 * whole screen pixel. Panning then moves everything in whole screen pixels: the art doesn't shimmer, and markers stay
 * locked to it instead of gliding over art that moves in steps.
 *
 * @param left           the map's left edge, in book pixels
 * @param top            the map's top edge, in book pixels
 * @param width          the map's width, in book pixels
 * @param height         the map's height, in book pixels
 * @param centerX        the world x at the middle of the map
 * @param centerZ        the world z at the middle of the map
 * @param pixelsPerBlock book pixels per world block
 * @param snapX          book pixels everything is moved right to land on whole screen pixels
 * @param snapY          book pixels everything is moved down to land on whole screen pixels
 */
record MapView(int left, int top, int width, int height, double centerX, double centerZ, double pixelsPerBlock,
		double snapX, double snapY) {
	/**
	 * The view of a map drawn in a book whose top-left corner is at ({@code bookX}, {@code bookY}) on screen and
	 * scaled by {@code bookScale}, on a window with GUI scale {@code guiScale}.
	 */
	static MapView of(int left, int top, int width, int height, double centerX, double centerZ, double pixelsPerBlock,
			int bookX, int bookY, double bookScale, double guiScale) {
		double perBookPixel = bookScale * guiScale;
		return new MapView(left, top, width, height, centerX, centerZ, pixelsPerBlock,
			snap(left + width / 2.0 - centerX * pixelsPerBlock, bookX, guiScale, perBookPixel),
			snap(top + height / 2.0 - centerZ * pixelsPerBlock, bookY, guiScale, perBookPixel));
	}

	/** How far, in book pixels, to move a point at {@code bookPos} so it falls on a whole screen pixel. */
	private static double snap(double bookPos, int bookOrigin, double guiScale, double perBookPixel) {
		double screen = bookOrigin * guiScale + bookPos * perBookPixel;
		return (Math.rint(screen) - screen) / perBookPixel;
	}

	int right() {
		return left + width;
	}

	int bottom() {
		return top + height;
	}

	double worldToBookX(double worldX) {
		return left + width / 2.0 + (worldX - centerX) * pixelsPerBlock + snapX;
	}

	double worldToBookY(double worldZ) {
		return top + height / 2.0 + (worldZ - centerZ) * pixelsPerBlock + snapY;
	}

	double bookToWorldX(double bookX) {
		return centerX + (bookX - snapX - left - width / 2.0) / pixelsPerBlock;
	}

	double bookToWorldZ(double bookY) {
		return centerZ + (bookY - snapY - top - height / 2.0) / pixelsPerBlock;
	}

	/**
	 * The map regions (squares of {@code regionBlocks} blocks, as the region cache paints them) that cover the map,
	 * plus {@code marginBlocks} on every side. {@code factor} is how many of this map's blocks one block of the
	 * regions' own world takes up: 1 for this dimension's map, {@link PortalOverlay#factor} for the other dimension's
	 * art laid over it.
	 */
	Regions regions(int regionBlocks, double factor, double marginBlocks) {
		return new Regions(
			Math.floorDiv((int) Math.floor((bookToWorldX(left) - marginBlocks) / factor), regionBlocks),
			Math.floorDiv((int) Math.floor((bookToWorldZ(top) - marginBlocks) / factor), regionBlocks),
			Math.floorDiv((int) Math.floor((bookToWorldX(right()) + marginBlocks) / factor), regionBlocks),
			Math.floorDiv((int) Math.floor((bookToWorldZ(bottom()) + marginBlocks) / factor), regionBlocks));
	}

	/** A block of map regions, by region index, inclusive at both ends. */
	record Regions(int minX, int minZ, int maxX, int maxZ) {
		int columns() {
			return maxX - minX + 1;
		}

		int rows() {
			return maxZ - minZ + 1;
		}

		long count() {
			return (long) columns() * rows();
		}

		boolean contains(int regionX, int regionZ) {
			return regionX >= minX && regionX <= maxX && regionZ >= minZ && regionZ <= maxZ;
		}
	}

	/**
	 * The fraction of a book pixel the map's chunk grid sits off whole book pixels. Shading drawn chunk by chunk with
	 * whole-pixel fills is moved by this, so it covers the map's chunks exactly and moves with them.
	 */
	float gridX() {
		double at = worldToBookX(0);
		return (float) (at - Math.floor(at));
	}

	float gridY() {
		double at = worldToBookY(0);
		return (float) (at - Math.floor(at));
	}
}
