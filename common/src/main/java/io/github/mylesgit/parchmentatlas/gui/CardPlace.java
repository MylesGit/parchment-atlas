package io.github.mylesgit.parchmentatlas.gui;

import java.util.function.IntUnaryOperator;

/**
 * Where a card of wrapped text goes on the screen, and its size. It sits at its dock at the width it was given, but
 * never runs off the screen: it moves up first, and where it's still too tall it gets wider, so its text takes fewer
 * lines.
 */
record CardPlace(int x, int y, int w, int h) {
	/** Kept free between the card and the screen's edges. */
	static final int MARGIN = 4;
	private static final int WIDEN = 8;

	/**
	 * @param dockX    where the card's left edge goes if there's room
	 * @param dockY    the same for its top
	 * @param width    how wide it is unless it has to grow
	 * @param heightAt how tall it is at a given width
	 */
	static CardPlace fit(int screenW, int screenH, int dockX, int dockY, int width, IntUnaryOperator heightAt) {
		int maxW = Math.max(width, screenW - 2 * MARGIN), maxH = screenH - 2 * MARGIN;
		int w = width, h = heightAt.applyAsInt(w);
		while (h > maxH && w < maxW) {
			w = Math.min(maxW, w + WIDEN);
			h = heightAt.applyAsInt(w);
		}
		return new CardPlace(back(dockX, w, screenW), back(dockY, h, screenH), w, h);
	}

	/** Moves a start back so that {@code size} fits before the screen's far edge, but not past its near one. */
	private static int back(int dock, int size, int screen) {
		return Math.max(MARGIN, Math.min(dock, screen - MARGIN - size));
	}
}
