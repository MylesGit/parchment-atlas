package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.render.RegionPainter;

/**
 * Where the atlas is looking: the world position at the middle of the map and the zoom, and every way they move
 * (panning, zooming about the cursor, centering on a spot). It hands out the {@link MapView} that places everything on
 * the page. Free of game classes, so it can be tested.
 *
 * <p>The zoom is remembered between openings, like a book left open at a page; the center is remembered per dimension
 * by the session.
 */
final class MapCamera {
	/** {tile size in book pixels, chunks per tile}; one tile shows one chunk until zoomed far out. */
	static final int[][] ZOOM_LEVELS = {{8, 16}, {8, 8}, {8, 4}, {8, 2}, {8, 1}, {16, 1}, {32, 1}, {64, 1}};
	static final int DEFAULT_ZOOM = 5;
	static final int CLOSEST = ZOOM_LEVELS.length - 1;
	/** Caps map regions on screen (each is one cached texture) by limiting how far out you can zoom on huge screens. */
	static final int MAX_VISIBLE_REGIONS = 160;

	private static int rememberedZoom = DEFAULT_ZOOM;

	private int zoom = rememberedZoom;
	private double centerX, centerZ;
	/** The map's rectangle on the page, in book pixels. */
	private int left, top, width = 1, height = 1;

	/** Where the map sits on the page; the zoom is pulled in if this map size can't show that far out. */
	void setMap(int left, int top, int width, int height) {
		this.left = left;
		this.top = top;
		this.width = width;
		this.height = height;
		setZoom(zoom);
	}

	int zoom() {
		return zoom;
	}

	boolean closest() {
		return zoom >= CLOSEST;
	}

	boolean farthest() {
		return zoom <= minZoom();
	}

	/** Tile size in book pixels. */
	int tilePixels() {
		return ZOOM_LEVELS[zoom][0];
	}

	/** Chunks per tile. */
	int tileChunks() {
		return ZOOM_LEVELS[zoom][1];
	}

	/** Book pixels per world block. */
	double pixelsPerBlock() {
		return pixelsPerBlock(zoom);
	}

	/** The same at one of the {@link #ZOOM_LEVELS}. */
	static double pixelsPerBlock(int zoom) {
		return ZOOM_LEVELS[zoom][0] / (16.0 * ZOOM_LEVELS[zoom][1]);
	}

	/** The zoom an atlas opened now would start at, for a map this size. */
	static int openingZoom(int width, int height) {
		return Math.max(minZoom(width, height), rememberedZoom);
	}

	double centerX() {
		return centerX;
	}

	double centerZ() {
		return centerZ;
	}

	/** Whether nothing has placed the map yet (it starts on world 0, 0). */
	boolean unplaced() {
		return centerX == 0 && centerZ == 0;
	}

	void setCenter(double x, double z) {
		centerX = x;
		centerZ = z;
	}

	/**
	 * Puts a world point in the middle of the part of the map you can see, which starts at {@code visibleLeft} (book
	 * pixels): with the list open that's the map to the right of the list, not the middle of the whole page.
	 */
	void centerOn(double worldX, double worldZ, int visibleLeft) {
		centerX = worldX - (visibleMiddleX(visibleLeft) - (left + width / 2.0)) / pixelsPerBlock();
		centerZ = worldZ;
	}

	/** The middle of the part of the map you can see, in book pixels (see {@link #centerOn}). */
	double visibleMiddleX(int visibleLeft) {
		return (visibleLeft + left + width) / 2.0;
	}

	double middleY() {
		return top + height / 2.0;
	}

	/** Moves the map with the mouse or keys: the art follows a drag of {@code dx}, {@code dy} book pixels. */
	void pan(double dx, double dy) {
		centerX -= dx / pixelsPerBlock();
		centerZ -= dy / pixelsPerBlock();
	}

	/**
	 * Turns one scroll event into whole zoom steps. A mouse wheel sends 1 per notch, so each notch is one step; a
	 * touchpad sends many small amounts, which add up until they make a step, so a light swipe doesn't race through
	 * every zoom level. Turning the other way starts the count again.
	 */
	int wheelSteps(double scroll) {
		if (scroll == 0) return 0;
		if (Math.signum(scroll) != Math.signum(wheelLeft)) wheelLeft = 0;
		wheelLeft += scroll;
		int steps = (int) wheelLeft; // toward zero
		wheelLeft -= steps;
		return steps;
	}

	/** Scrolling not yet turned into a zoom step (see {@link #wheelSteps}). */
	private double wheelLeft;

	/** Zooms by {@code steps} (positive is closer), keeping the middle of the map where it is. */
	void zoomBy(int steps) {
		setZoom(zoom + steps);
	}

	/** Zooms by {@code steps}, keeping the world point under the book pixel ({@code bx}, {@code by}) where it is. */
	void zoomAt(int steps, double bx, double by) {
		double wx = worldX(bx), wz = worldZ(by);
		setZoom(zoom + steps);
		centerX += wx - worldX(bx);
		centerZ += wz - worldZ(by);
	}

	/** The world x under a book pixel column, before the view's whole-screen-pixel nudge. */
	double worldX(double bx) {
		return centerX + (bx - left - width / 2.0) / pixelsPerBlock();
	}

	/** The world z under a book pixel row, the same way. */
	double worldZ(double by) {
		return centerZ + (by - top - height / 2.0) / pixelsPerBlock();
	}

	private void setZoom(int newZoom) {
		zoom = Math.max(minZoom(), Math.min(CLOSEST, newZoom));
		rememberedZoom = zoom;
	}

	/** The furthest zoom-out that keeps the number of map regions on screen reasonable for this map size. */
	int minZoom() {
		return minZoom(width, height);
	}

	static int minZoom(int width, int height) {
		for (int i = 0; i < ZOOM_LEVELS.length; i++) {
			int regionPixels = RegionPainter.REGION_TILES * ZOOM_LEVELS[i][0];
			long regions = (long) (width / regionPixels + 2) * (height / regionPixels + 2);
			if (regions <= MAX_VISIBLE_REGIONS) return i;
		}
		return CLOSEST;
	}

	/**
	 * Where the world sits on the page this frame, for a book whose top-left corner is at ({@code bookX},
	 * {@code bookY}) on screen, scaled by {@code bookScale}, on a window with GUI scale {@code guiScale}.
	 */
	MapView view(int bookX, int bookY, double bookScale, double guiScale) {
		return MapView.of(left, top, width, height, centerX, centerZ, pixelsPerBlock(), bookX, bookY, bookScale, guiScale);
	}
}
