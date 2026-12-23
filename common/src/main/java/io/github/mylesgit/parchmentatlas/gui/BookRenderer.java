package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.function.IntUnaryOperator;
import java.util.function.UnaryOperator;

/**
 * Draws the atlas book at any size. The textures are Antique Atlas 4's "fullscreen" book: a left page with the
 * spine on a 256x256 sheet, and a mirrored right page on a second sheet. Each page is nine-sliced: corners stay
 * pixel-exact and the edges and parchment are repeated (not stretched), so the book looks hand-drawn at any
 * size and aspect ratio.
 */
public final class BookRenderer {
	public static final Identifier BOOK = ParchmentAtlas.id("textures/gui/book_fullscreen.png");
	public static final Identifier BOOK_R = ParchmentAtlas.id("textures/gui/book_fullscreen_r.png");
	public static final Identifier FRAME = ParchmentAtlas.id("textures/gui/book_frame_fullscreen.png");
	public static final Identifier FRAME_R = ParchmentAtlas.id("textures/gui/book_frame_fullscreen_r.png");

	private static final int SHEET = 256;
	private static final int PAGE_W = 140, PAGE_H = 218, SPINE_W = 29, BORDER = 50;

	/** Draws a rectangle from a texture; lets the slicing logic run outside the game for previews. */
	@FunctionalInterface
	public interface Blitter {
		void blit(Identifier texture, int x, int y, int u, int v, int w, int h);
	}

	private BookRenderer() {
	}

	public static Blitter of(GuiGraphicsExtractor g) {
		return (texture, x, y, u, v, w, h) -> GuiTexture.blit(g, Theme.texture(texture, Theme.Kind.PAPER), x, y, u, v, w, h, SHEET, SHEET);
	}

	/** The open book: left page, spine, right page. */
	public static void drawBook(Blitter b, int x, int y, int width, int height) {
		drawSpread(b, BOOK, BOOK_R, x, y, width, height);
	}

	/**
	 * The page's binder shading (spine fold, darker edges) as an overlay, for drawing over the map; see
	 * {@link Theme.Shade}.
	 */
	public static void drawShade(GuiGraphicsExtractor g, int x, int y, int width, int height) {
		Theme.Shade left = Theme.shade(BOOK), right = Theme.shade(BOOK_R);
		if (left == null || right == null) return;
		Blitter b = (texture, bx, by, u, v, w, h) -> GuiTexture.blit(g, (texture.equals(BOOK) ? left : right).texture(), bx, by, u, v, w, h, SHEET, SHEET);
		drawSpread(b, BOOK, BOOK_R, x, y, width, height);
	}

	/** Plain paper (no shading) in the current theme, to lay under the map before {@link #drawShade}. */
	public static int plainPaper() {
		return plainPaper(Theme.dark());
	}

	/** Plain paper as one of the themes has it, whichever is in use. */
	static int plainPaper(boolean dark) {
		Theme.Shade shade = Theme.shade(BOOK);
		int paper = shade == null ? 0xFFE7CC99 : shade.paper();
		return dark ? Theme.paper(paper) : paper;
	}

	/** The page border drawn over the map, so the map's edges fade into the parchment. */
	public static void drawFrame(Blitter b, int x, int y, int width, int height) {
		drawSpread(b, FRAME, FRAME_R, x, y, width, height);
	}

	/**
	 * Lays the open book's blank page (paper, shading and worn border) over a rectangle of it, each row as solid as
	 * {@code alphaAt} says (0 to 255), so what's drawn there fades into the page itself and not into a flat color.
	 *
	 * @param crease whether the page shows its binder shading, as in {@link #drawShade}
	 */
	public static void drawPageOver(GuiGraphicsExtractor g, int bookW, int bookH, int x0, int y0, int x1, int y1, boolean crease, IntUnaryOperator alphaAt) {
		int paper = plainPaper() & 0xFFFFFF;
		for (int y = y0; y < y1; y++) g.fill(x0, y, x1, y + 1, alphaAt.applyAsInt(y) << 24 | paper);
		Theme.Shade left = Theme.shade(BOOK), right = Theme.shade(BOOK_R);
		if (crease && left != null && right != null) {
			drawSpread(rows(g, t -> (t.equals(BOOK) ? left : right).texture(), x0, y0, x1, y1, alphaAt), BOOK, BOOK_R, 0, 0, bookW, bookH);
		}
		drawSpread(rows(g, t -> Theme.texture(t, Theme.Kind.PAPER), x0, y0, x1, y1, alphaAt), FRAME, FRAME_R, 0, 0, bookW, bookH);
	}

	/** Draws only what falls inside a rectangle, one pixel row at a time, each with its own opacity. */
	private static Blitter rows(GuiGraphicsExtractor g, UnaryOperator<Identifier> textures, int x0, int y0, int x1, int y1, IntUnaryOperator alphaAt) {
		return (texture, x, y, u, v, w, h) -> {
			int left = Math.max(x, x0), right = Math.min(x + w, x1);
			if (left >= right) return;
			for (int row = Math.max(y, y0); row < Math.min(y + h, y1); row++) {
				GuiTexture.blit(g, textures.apply(texture), left, row, u + left - x, v + row - y, right - left, 1, SHEET, SHEET,
					alphaAt.applyAsInt(row) << 24 | 0xFFFFFF);
			}
		};
	}

	/**
	 * A single closed parchment page with a cover border on all four sides, used for panels. The right page's
	 * left edge is the spine side (bare paper), so the left cover strip is borrowed from the left page.
	 */
	public static void drawPage(Blitter b, int x, int y, int width, int height) {
		int strip = Math.min(PAGE_EDGE, width / 2);
		nineSlice(b, BOOK, x, y, strip, height, 0, 0, strip, PAGE_H);
		nineSlice(b, BOOK_R, x + strip, y, width - strip, height, strip, 0, PAGE_W - strip, PAGE_H);
	}

	/** Cover plus curled paper edge on the outer side of a page, in pixels. */
	public static final int PAGE_EDGE = 16;
	/** Insets that keep panel contents clear of the page's cover and curled edges. */
	public static final int PAGE_INSET_X = 14, PAGE_INSET_TOP = 11, PAGE_INSET_BOTTOM = 13;

	private static void drawSpread(Blitter b, Identifier left, Identifier right, int x, int y, int width, int height) {
		int leftWidth = width / 2 - 15;
		int rightWidth = width - leftWidth - SPINE_W;
		nineSlice(b, left, x, y, leftWidth, height, 0, 0, PAGE_W, PAGE_H);
		nineSlice(b, left, x + leftWidth, y, SPINE_W, height, PAGE_W, 0, SPINE_W, PAGE_H);
		nineSlice(b, right, x + leftWidth + SPINE_W, y, rightWidth, height, 0, 0, PAGE_W, PAGE_H);
	}

	/**
	 * Draws the source region (u, v, regionW, regionH) into (x, y, width, height). A 50px border is kept at native
	 * size where the region is big enough to have one; the middle is repeated.
	 */
	static void nineSlice(Blitter b, Identifier tex, int x, int y, int width, int height, int u, int v, int regionW, int regionH) {
		if (width <= 0 || height <= 0) return;
		int[][] cols = slices(x, width, u, regionW);
		int[][] rows = slices(y, height, v, regionH);
		for (int[] col : cols) {
			for (int[] row : rows) {
				tile(b, tex, col[0], row[0], col[1], row[1], col[2], row[2], col[3], row[3]);
			}
		}
	}

	/** Splits one axis into {destStart, destSize, srcStart, srcSize} for the start border, middle and end border. */
	private static int[][] slices(int dest, int size, int src, int region) {
		int border = region > 2 * BORDER ? BORDER : 0;
		if (border == 0) {
			return new int[][]{{dest, size, src, region}};
		}
		int start = Math.min(border, size / 2);
		int end = Math.min(border, size - start);
		int middle = size - start - end;
		return new int[][]{
			{dest, start, src, start},
			{dest + start, middle, src + border, region - 2 * border},
			{dest + size - end, end, src + region - end, end}
		};
	}

	/** Fills the destination rectangle by repeating the source rectangle, clipping the last copies. */
	private static void tile(Blitter b, Identifier tex, int x, int y, int width, int height, int u, int v, int srcW, int srcH) {
		if (width <= 0 || height <= 0 || srcW <= 0 || srcH <= 0) return;
		for (int dy = 0; dy < height; dy += srcH) {
			int h = Math.min(srcH, height - dy);
			for (int dx = 0; dx < width; dx += srcW) {
				int w = Math.min(srcW, width - dx);
				b.blit(tex, x + dx, y + dy, u, v, w, h);
			}
		}
	}
}
