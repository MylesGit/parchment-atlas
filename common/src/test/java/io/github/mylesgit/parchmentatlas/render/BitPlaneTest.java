package io.github.mylesgit.parchmentatlas.render;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Shapes of packed pixels behave like a plain grid of booleans, also where a row runs over from one word to the next. */
class BitPlaneTest {
	private static final int SIDE = 150; // two whole words and a part

	private static boolean[][] random(long seed, int oneIn) {
		Random random = new Random(seed);
		boolean[][] shape = new boolean[SIDE][SIDE];
		for (boolean[] row : shape) for (int x = 0; x < SIDE; x++) row[x] = random.nextInt(oneIn) == 0;
		return shape;
	}

	private static BitPlane plane(boolean[][] shape) {
		BitPlane plane = new BitPlane(SIDE);
		for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) if (shape[y][x]) plane.set(x, y);
		return plane;
	}

	private interface Expected {
		boolean at(int x, int y);
	}

	/** Checks a plane against what each pixel should be, by going over its runs. */
	private static void check(Expected expected, BitPlane plane) {
		boolean[][] found = new boolean[SIDE][SIDE];
		plane.forEachRun((from, to, y) -> {
			for (int x = from; x < to; x++) found[y][x] = true;
		});
		for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) assertEquals(expected.at(x, y), found[y][x], x + ", " + y);
	}

	@Test
	void runsCoverExactlyTheSetPixels() {
		for (int oneIn : new int[] {1, 2, 40}) {
			boolean[][] shape = random(oneIn, oneIn);
			check((x, y) -> shape[y][x], plane(shape));
		}
	}

	@Test
	void aRangeIsSetUpToItsEnd() {
		BitPlane plane = new BitPlane(SIDE);
		plane.set(3, 140, 7);
		plane.set(64, 128, 8);
		plane.set(9, 9, 9);
		check((x, y) -> y == 7 && x >= 3 && x < 140 || y == 8 && x >= 64 && x < 128, plane);
	}

	@Test
	void growingAddsEveryNeighbor() {
		boolean[][] shape = random(5, 60);
		check((x, y) -> {
			for (int ny = Math.max(0, y - 1); ny <= Math.min(SIDE - 1, y + 1); ny++) {
				for (int nx = Math.max(0, x - 1); nx <= Math.min(SIDE - 1, x + 1); nx++) if (shape[ny][nx]) return true;
			}
			return false;
		}, plane(shape).grown());
	}

	@Test
	void shapesCombine() {
		boolean[][] a = random(1, 2), b = random(2, 2);
		check((x, y) -> !a[y][x], plane(a).inverted());
		check((x, y) -> a[y][x] && b[y][x], plane(a).and(plane(b)));
		check((x, y) -> a[y][x] && !b[y][x], plane(a).minus(plane(b)));
	}
}
