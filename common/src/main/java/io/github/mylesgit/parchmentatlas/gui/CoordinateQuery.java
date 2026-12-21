package io.github.mylesgit.parchmentatlas.gui;

import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads coordinates typed into the list's search box, so "120 -45", "120, -45" or "120 64 -45" (x y z, as F3 and
 * /tp write them) jumps there. Returns {x, z}, or null when the text isn't coordinates.
 */
final class CoordinateQuery {
	private static final String NUMBER = "(-?\\d+(?:\\.\\d+)?)";
	private static final Pattern XZ = Pattern.compile("^\\s*" + NUMBER + "\\s*[,\\s]\\s*" + NUMBER + "\\s*$");
	private static final Pattern XYZ = Pattern.compile("^\\s*" + NUMBER + "\\s*[,\\s]\\s*" + NUMBER + "\\s*[,\\s]\\s*" + NUMBER + "\\s*$");
	/** Further than any world border: anything bigger is a typo. */
	private static final double LIMIT = 30_000_000;

	private CoordinateQuery() {
	}

	/**
	 * Like {@link #parse}, but keeps the height when there is one: {x, z, y} for "x y z", {x, z} for "x z", or null.
	 */
	static int @Nullable [] parseWithHeight(String text) {
		int[] xz = parse(text);
		if (xz == null) return null;
		Matcher m = XYZ.matcher(text);
		if (!m.matches()) return xz;
		double y = Double.parseDouble(m.group(2));
		if (Math.abs(y) > 4096) return null; // no world is that tall: more likely a typo than a height
		return new int[]{xz[0], xz[1], (int) Math.floor(y)};
	}

	static int @Nullable [] parse(String text) {
		Matcher m = XYZ.matcher(text);
		double x, z;
		if (m.matches()) {
			x = Double.parseDouble(m.group(1));
			z = Double.parseDouble(m.group(3));
		} else if ((m = XZ.matcher(text)).matches()) {
			x = Double.parseDouble(m.group(1));
			z = Double.parseDouble(m.group(2));
		} else {
			return null;
		}
		if (Math.abs(x) > LIMIT || Math.abs(z) > LIMIT) return null;
		return new int[]{(int) Math.floor(x), (int) Math.floor(z)};
	}
}
