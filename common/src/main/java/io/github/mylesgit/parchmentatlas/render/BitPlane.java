package io.github.mylesgit.parchmentatlas.render;

/**
 * A square of yes-or-no pixels, packed 64 to a word, so growing a shape by a pixel or finding what lies beyond it takes
 * a few operations per 64 pixels instead of a look at every pixel's neighbors.
 */
final class BitPlane {
	private final int side, stride;
	private final long[] words;

	BitPlane(int side) {
		this(side, new long[side * ((side + 63) >> 6)]);
	}

	private BitPlane(int side, long[] words) {
		this.side = side;
		this.stride = (side + 63) >> 6;
		this.words = words;
	}

	void set(int x, int y) {
		words[y * stride + (x >> 6)] |= 1L << x;
	}

	/** Sets the pixels of row {@code y} from {@code from} up to, not including, {@code to}. */
	void set(int from, int to, int y) {
		for (int x = from; x < to; ) {
			int end = Math.min(to, (x | 63) + 1);
			words[y * stride + (x >> 6)] |= -1L >>> (64 - (end - x)) << x;
			x = end;
		}
	}

	/** This shape and every pixel touching it, corners included. */
	BitPlane grown() {
		long[] wide = new long[words.length];
		for (int i = 0; i < wide.length; i++) {
			int column = i % stride;
			long w = words[i], out = w | w << 1 | w >>> 1;
			if (column > 0) out |= words[i - 1] >>> 63;
			if (column < stride - 1) out |= words[i + 1] << 63;
			wide[i] = out;
		}
		long[] out = wide.clone();
		for (int i = stride; i < out.length; i++) {
			out[i] |= wide[i - stride];
			out[i - stride] |= wide[i];
		}
		return new BitPlane(side, out).cropped();
	}

	/** The pixels not in this shape. */
	BitPlane inverted() {
		long[] out = new long[words.length];
		for (int i = 0; i < out.length; i++) out[i] = ~words[i];
		return new BitPlane(side, out).cropped();
	}

	/** The pixels in both shapes. */
	BitPlane and(BitPlane other) {
		long[] out = new long[words.length];
		for (int i = 0; i < out.length; i++) out[i] = words[i] & other.words[i];
		return new BitPlane(side, out);
	}

	/** The pixels in this shape that aren't in the other. */
	BitPlane minus(BitPlane other) {
		long[] out = new long[words.length];
		for (int i = 0; i < out.length; i++) out[i] = words[i] & ~other.words[i];
		return new BitPlane(side, out);
	}

	/** Pixels in a row from {@code from} up to, not including, {@code to}. */
	@FunctionalInterface
	interface Run {
		void at(int from, int to, int y);
	}

	/** Every unbroken run of set pixels, row by row. */
	void forEachRun(Run visitor) {
		for (int y = 0; y < side; y++) {
			for (int x = next(0, y, 0L); x < side; ) {
				int end = next(x, y, -1L);
				visitor.at(x, end, y);
				x = next(end, y, 0L);
			}
		}
	}

	/** The first pixel of row {@code y} from {@code x} on that's set ({@code flip} 0) or clear ({@code flip} -1); {@link #side} if none is. */
	private int next(int x, int y, long flip) {
		for (int at = x; at < side; at = (at | 63) + 1) {
			long rest = (words[y * stride + (at >> 6)] ^ flip) >>> at;
			if (rest != 0) return Math.min(side, at + Long.numberOfTrailingZeros(rest));
		}
		return side;
	}

	/** Clears the unused bits past the end of each row. */
	private BitPlane cropped() {
		if ((side & 63) != 0) for (int i = stride - 1; i < words.length; i += stride) words[i] &= (1L << side) - 1;
		return this;
	}
}
