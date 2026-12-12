package io.github.mylesgit.parchmentatlas.gui;

import java.util.HashMap;
import java.util.Map;

/**
 * The hand-lettered style of place names on the map: spaced small capitals, with full-height capitals where the name
 * has a capital letter, knocked out of the map with a paper halo the way cartographers letter names over terrain.
 * <p>
 * Pure pixel work (no Minecraft classes), so it can be tested and drawn on any thread. Glyphs sit on a shared
 * baseline in a 7-pixel-high line: capitals use all 7 rows, small capitals, figures and most punctuation the lower 5.
 * Letters are spaced one pixel wider than the game's font. Names with characters outside this alphabet (accented or
 * non-Latin letters, symbols) are drawn in the game's font instead: see {@link #canLetter}.
 */
public final class MapLettering {
	/** Height of a line of glyphs, and how far the halo reaches around each inked pixel. */
	public static final int LINE_H = 7, HALO = 2;
	private static final int TRACKING = 2, SPACE = 3;

	private static final Map<Character, boolean[][]> GLYPHS = new HashMap<>();

	static {
		caps("A", ".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#");
		caps("B", "####.", "#...#", "####.", "#...#", "#...#", "#...#", "####.");
		caps("C", ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###.");
		caps("D", "####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####.");
		caps("E", "#####", "#....", "###..", "#....", "#....", "#....", "#####");
		caps("F", "#####", "#....", "###..", "#....", "#....", "#....", "#....");
		caps("G", ".####", "#....", "#..##", "#...#", "#...#", "#...#", ".###.");
		caps("H", "#...#", "#...#", "#####", "#...#", "#...#", "#...#", "#...#");
		caps("I", "###", ".#.", ".#.", ".#.", ".#.", ".#.", "###");
		caps("J", "....#", "....#", "....#", "....#", "....#", "#...#", ".###.");
		caps("K", "#...#", "#..#.", "###..", "#..#.", "#...#", "#...#", "#...#");
		caps("L", "#....", "#....", "#....", "#....", "#....", "#....", "#####");
		caps("M", "#...#", "##.##", "#.#.#", "#...#", "#...#", "#...#", "#...#");
		caps("N", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#");
		caps("O", ".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.");
		caps("P", "####.", "#...#", "####.", "#....", "#....", "#....", "#....");
		caps("Q", ".###.", "#...#", "#...#", "#...#", "#...#", "#..#.", ".##.#");
		caps("R", "####.", "#...#", "####.", "#...#", "#...#", "#...#", "#...#");
		caps("S", ".####", "#....", ".###.", "....#", "....#", "#...#", ".###.");
		caps("T", "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#..");
		caps("U", "#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.");
		caps("V", "#...#", "#...#", "#...#", "#...#", ".#.#.", ".#.#.", "..#..");
		caps("W", "#...#", "#...#", "#...#", "#...#", "#.#.#", "##.##", "#...#");
		caps("X", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#", "#...#");
		caps("Y", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#..", "..#..");
		caps("Z", "#####", "....#", "...#.", "..#..", ".#...", "#....", "#####");

		glyph('a', ".#.", "#.#", "###", "#.#", "#.#");
		glyph('b', "##.", "#.#", "##.", "#.#", "##.");
		glyph('c', ".##", "#..", "#..", "#..", ".##");
		glyph('d', "##.", "#.#", "#.#", "#.#", "##.");
		glyph('e', "###", "#..", "##.", "#..", "###");
		glyph('f', "###", "#..", "##.", "#..", "#..");
		glyph('g', ".##", "#..", "#.#", "#.#", ".##");
		glyph('h', "#.#", "#.#", "###", "#.#", "#.#");
		glyph('i', "#", "#", "#", "#", "#");
		glyph('j', "..#", "..#", "..#", "#.#", ".#.");
		glyph('k', "#.#", "#.#", "##.", "#.#", "#.#");
		glyph('l', "#..", "#..", "#..", "#..", "###");
		glyph('m', "#...#", "##.##", "#.#.#", "#...#", "#...#");
		glyph('n', "#..#", "##.#", "#.##", "#..#", "#..#");
		glyph('o', ".#.", "#.#", "#.#", "#.#", ".#.");
		glyph('p', "##.", "#.#", "##.", "#..", "#..");
		glyph('q', ".#.", "#.#", "#.#", "#.#", ".##");
		glyph('r', "##.", "#.#", "##.", "#.#", "#.#");
		glyph('s', ".##", "#..", ".#.", "..#", "##.");
		glyph('t', "###", ".#.", ".#.", ".#.", ".#.");
		glyph('u', "#.#", "#.#", "#.#", "#.#", "###");
		glyph('v', "#.#", "#.#", "#.#", "#.#", ".#.");
		glyph('w', "#...#", "#...#", "#.#.#", "##.##", "#...#");
		glyph('x', "#.#", "#.#", ".#.", "#.#", "#.#");
		glyph('y', "#.#", "#.#", ".#.", ".#.", ".#.");
		glyph('z', "###", "..#", ".#.", "#..", "###");

		glyph('0', ".#.", "#.#", "#.#", "#.#", ".#.");
		glyph('1', ".#.", "##.", ".#.", ".#.", "###");
		glyph('2', "##.", "..#", ".#.", "#..", "###");
		glyph('3', "##.", "..#", ".#.", "..#", "##.");
		glyph('4', "#.#", "#.#", "###", "..#", "..#");
		glyph('5', "###", "#..", "##.", "..#", "##.");
		glyph('6', ".##", "#..", "##.", "#.#", ".#.");
		glyph('7', "###", "..#", ".#.", ".#.", ".#.");
		glyph('8', ".#.", "#.#", ".#.", "#.#", ".#.");
		glyph('9', ".#.", "#.#", ".##", "..#", "##.");

		glyph('-', "...", "...", "###", "...", "...");
		glyph('+', "...", ".#.", "###", ".#.", "...");
		glyph('.', ".", ".", ".", ".", "#");
		glyph(',', ".", ".", ".", "#", "#");
		glyph(':', ".", "#", ".", ".", "#");
		glyph('#', ".#.#.", "#####", ".#.#.", "#####", ".#.#.");
		glyph('&', ".#..", "#.#.", ".#.#", "#.#.", ".#.#");
		glyph('…', ".....", ".....", ".....", ".....", "#.#.#");
		glyph('\'', "#", "#", ".", ".", ".", ".", ".");
		glyph('!', "#", "#", "#", "#", "#", ".", "#");
		glyph('?', ".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#..");
		glyph('(', ".#", "#.", "#.", "#.", "#.", "#.", ".#");
		glyph(')', "#.", ".#", ".#", ".#", ".#", ".#", "#.");
		glyph('/', "....#", "...#.", "...#.", "..#..", ".#...", ".#...", "#....");
	}

	private MapLettering() {
	}

	private static void caps(String letter, String... rows) {
		glyph(letter.charAt(0), rows);
	}

	private static void glyph(char c, String... rows) {
		boolean[][] g = new boolean[rows.length][];
		for (int r = 0; r < rows.length; r++) {
			g[r] = new boolean[rows[r].length()];
			for (int x = 0; x < rows[r].length(); x++) g[r][x] = rows[r].charAt(x) == '#';
		}
		GLYPHS.put(c, g);
	}

	/** Whether every character of the text has a glyph here, so the name can be lettered. */
	public static boolean canLetter(String text) {
		if (text.isBlank()) return false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c != ' ' && !GLYPHS.containsKey(c)) return false;
		}
		return true;
	}

	/** Width of the lettered text in pixels, without the halo. */
	public static int width(String text) {
		int w = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			boolean[][] g = GLYPHS.get(c);
			w += (g == null ? SPACE : g[0].length) + TRACKING;
		}
		return Math.max(0, w - TRACKING);
	}

	/** The text shortened with "…" to fit the given width (unchanged if it already fits). */
	public static String fit(String text, int maxWidth) {
		if (width(text) <= maxWidth) return text;
		String cut = text;
		while (cut.length() > 1 && width(cut.strip() + "…") > maxWidth) cut = cut.substring(0, cut.length() - 1);
		return cut.strip() + "…";
	}

	/**
	 * Paints the lettered text with its halo: {@code (width(text) + 2 * HALO) x (LINE_H + 2 * HALO)} ARGB pixels,
	 * row by row, transparent where there is neither ink nor halo. The text's top-left is at (HALO, HALO).
	 */
	public static int[] paint(String text, int ink, int halo) {
		int w = width(text) + 2 * HALO, h = LINE_H + 2 * HALO;
		boolean[] mask = new boolean[w * h];
		int x = HALO;
		for (int i = 0; i < text.length(); i++) {
			boolean[][] g = GLYPHS.get(text.charAt(i));
			if (g == null) {
				x += SPACE + TRACKING;
				continue;
			}
			int top = HALO + LINE_H - g.length;
			for (int r = 0; r < g.length; r++) {
				for (int c = 0; c < g[r].length; c++) if (g[r][c]) mask[(top + r) * w + x + c] = true;
			}
			x += g[0].length + TRACKING;
		}
		int[] pixels = new int[w * h];
		for (int py = 0; py < h; py++) {
			for (int px = 0; px < w; px++) {
				if (mask[py * w + px]) {
					pixels[py * w + px] = ink;
					continue;
				}
				// The halo: every pixel within two steps (no diagonal corners) of an inked one.
				search:
				for (int dy = -HALO; dy <= HALO; dy++) {
					for (int dx = -HALO; dx <= HALO; dx++) {
						if (Math.abs(dx) + Math.abs(dy) > HALO) continue;
						int nx = px + dx, ny = py + dy;
						if (nx >= 0 && ny >= 0 && nx < w && ny < h && mask[ny * w + nx]) {
							pixels[py * w + px] = halo;
							break search;
						}
					}
				}
			}
		}
		return pixels;
	}
}
