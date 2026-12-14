package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Trails;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * Where your trails are drawn on the atlas: dashes that fade with how long ago you walked them, and every so often an
 * arrowhead pointing the way you went. Only the geometry lives here, in book pixels; {@link AtlasScreen} draws it.
 */
final class TrailStrokes {
	/** One dash of a trail, or one arm of an arrowhead: a straight stroke from (x, y), {@code length} long at {@code angle}. */
	record Stroke(float x, float y, float angle, float length, int alpha) {
	}

	/**
	 * Where the map shows: world coordinates to book pixels ({@code x}, {@code y}), the area that is drawn (strokes
	 * wholly outside it are left out), and the line thickness.
	 */
	record View(DoubleUnaryOperator x, DoubleUnaryOperator y, double left, double top, double right, double bottom, int dot) {
	}

	private TrailStrokes() {
	}

	/**
	 * The strokes for the trips (oldest first) shown in {@code dimension}: the latest one only, or all of them. They
	 * reach {@code reach} blocks walked back from your latest step, counting walking in every dimension.
	 */
	static List<Stroke> of(List<Trails.Trip> trips, boolean latestOnly, Identifier dimension, double reach, View view) {
		List<Stroke> strokes = new ArrayList<>();
		int first = latestOnly ? Math.max(0, trips.size() - 1) : 0;
		// Newest line first, adding up how far behind your latest step each line ends.
		double behind = 0;
		for (int t = trips.size() - 1; t >= first && behind < reach; t--) {
			int age = trips.size() - 1 - t;
			int alpha = age == 0 ? 0xE6 : age == 1 ? 0xA0 : 0x70;
			List<Trails.Line> lines = trips.get(t).lines();
			for (int l = lines.size() - 1; l >= 0 && behind < reach; l--) {
				Trails.Line line = lines.get(l);
				double length = line.length();
				if (line.dimension().equals(dimension)) addDashes(strokes, line, alpha, behind, length, reach, view);
				behind += length;
			}
		}
		return strokes;
	}

	/**
	 * Adds one line's dashes and arrowheads. {@code endBehind} is how far (in blocks walked) the line's last point
	 * is behind your latest step; dashes fade with that distance, up to {@code reach}.
	 */
	private static void addDashes(List<Stroke> out, Trails.Line line, int alpha, double endBehind, double lineLength, double reach, View view) {
		if (line.size() < 2) return;
		int dot = view.dot();
		final double dash = dot == 2 ? 5 : 3, period = dash + (dot == 2 ? 3 : 2), arrowEvery = 48;
		double px = view.x().applyAsDouble(line.x(0) + 0.5), py = view.y().applyAsDouble(line.z(0) + 0.5);
		double along = 0; // distance drawn along the line so far, on screen
		double walked = 0; // blocks from the line's start to the current piece's start
		for (int i = 1; i < line.size(); i++) {
			double qx = view.x().applyAsDouble(line.x(i) + 0.5), qy = view.y().applyAsDouble(line.z(i) + 0.5);
			double blocks = Math.hypot(line.x(i) - line.x(i - 1), line.z(i) - line.z(i - 1));
			double startBehind = endBehind + lineLength - walked;
			walked += blocks;
			double length = Math.hypot(qx - px, qy - py);
			boolean offscreen = (px < view.left() && qx < view.left()) || (px > view.right() && qx > view.right())
				|| (py < view.top() && qy < view.top()) || (py > view.bottom() && qy > view.bottom());
			boolean faded = startBehind - blocks >= reach; // even this piece's newer end is past the trail's reach
			if (!offscreen && !faded && length > 0) {
				float angle = (float) Math.atan2(qy - py, qx - px);
				double ux = (qx - px) / length, uy = (qy - py) / length;
				// Dashes keep their rhythm from one piece to the next.
				double d = -(along % period);
				for (; d < length; d += period) {
					double s0 = Math.max(0, d), s1 = Math.min(length, d + dash);
					if (s1 - s0 < 0.5) continue;
					int a = Math.round(alpha * Trails.fade(startBehind - blocks * (s0 + s1) / 2 / length, reach));
					if (a < 8) continue;
					out.add(new Stroke((float) (px + ux * s0), (float) (py + uy * s0), angle, (float) (s1 - s0), a));
				}
				// An arrowhead every so often, pointing the way you walked.
				if (dot == 2) {
					double next = arrowEvery - (along % arrowEvery);
					for (double k = next; k < length; k += arrowEvery) {
						int a = Math.round(alpha * Trails.fade(startBehind - blocks * k / length, reach));
						if (a < 8) continue;
						float tx = (float) (px + ux * k), ty = (float) (py + uy * k);
						out.add(new Stroke(tx, ty, angle + (float) (Math.PI * 0.75), 4, a));
						out.add(new Stroke(tx, ty, angle - (float) (Math.PI * 0.75), 4, a));
					}
				}
			}
			along += length;
			px = qx;
			py = qy;
		}
	}
}
