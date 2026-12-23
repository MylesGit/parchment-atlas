package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The minimap's image shows, at every screen pixel, the map pixel that belongs there. */
class MinimapCanvasTest {
	private static final int REGION = RegionPainter.REGION_PX, PAPER = 0xFFE7CC99;

	/** Four regions of solid and clear pixels, one of them not painted yet. */
	private static int[][] regions() {
		Random random = new Random(4);
		int[][] regions = new int[4][];
		for (int i = 0; i < 3; i++) regions[i] = random.ints(REGION * REGION).map(c -> (c & 7) == 0 ? 0 : c | 0xFF000000).toArray();
		return regions;
	}

	private static int expected(int[][] regions, int texelX, int texelY) {
		if (texelX < 0 || texelY < 0 || texelX >= 2 * REGION || texelY >= 2 * REGION) return PAPER;
		int[] region = regions[texelY / REGION * 2 + texelX / REGION];
		int color = region == null ? 0 : region[texelY % REGION * REGION + texelX % REGION];
		return color == 0 ? PAPER : color;
	}

	@Test
	void everyPixelComesFromTheMapUnderIt() {
		int[][] regions = regions();
		int gs = 2, scale = 2;
		Random random = new Random(5);
		for (int[] origin : new int[][] {{-450, -430}, {35, 21}, {-901, -900}}) {
			for (boolean round : new boolean[] {true, false}) {
				for (double turn : new double[] {0, 0.8, -2.5}) {
					Minimap.View view = new Minimap.View(7, 9, 80, round, 0, 0, 1, gs, turn);
					int size = view.size() * gs;
					int[] pixels = random.ints(size * size).toArray(); // left over from another frame
					MinimapCanvas.paint(pixels, view, regions, 2, origin[0], origin[1], scale, PAPER, turn);
					for (int y = 0; y < size; y++) {
						int[] chord = view.chord(view.radius(), view.y0() + y / gs);
						for (int x = 0; x < size; x++) {
							boolean cut = round && (chord == null || x / gs + view.x0() < chord[0] || x / gs + view.x0() >= chord[1]);
							double dx = x + 0.5 - size / 2.0, dy = y + 0.5 - size / 2.0;
							int mapX = (int) Math.floor(size / 2.0 + dx * Math.cos(turn) + dy * Math.sin(turn));
							int mapY = (int) Math.floor(size / 2.0 - dx * Math.sin(turn) + dy * Math.cos(turn));
							int color = expected(regions, Math.floorDiv(mapX - origin[0], scale), Math.floorDiv(mapY - origin[1], scale));
							assertEquals(cut ? 0 : Pixels.swap(color), pixels[y * size + x], x + ", " + y + " turned " + turn);
						}
					}
				}
			}
		}
	}
}
