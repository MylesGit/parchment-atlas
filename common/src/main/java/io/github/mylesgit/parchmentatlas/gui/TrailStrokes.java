package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Trails;

import java.util.ArrayList;
import java.util.List;

/**
 * Where your trails are drawn on the atlas: dashes that fade with how long ago you walked them, and every so often an
 * arrowhead pointing the way you went. Only the geometry lives here, in book pixels; {@link AtlasScreen} draws it.
 */
final class TrailStrokes {
	/** One dash of a trail, or one arm of an arrowhead: a straight stroke from (x, y), {@code length} long at {@code angle}. */
	record Stroke(float x, float y, float angle, float length, int alpha) {
	}

	/** How far past the map's edges strokes are still drawn, in book pixels: about an arrowhead. */
	private static final double MARGIN = 4;

	private TrailStrokes() {
	}

	/**
	 * The strokes for the trail lines the map shows (see {@link Trails#shown}), out to {@code reach} blocks walked
	 * back from your latest step. Strokes wholly outside the map are left out.
	 *
	 * @param dot the line's thickness: thick lines have longer dashes, and arrowheads
	 */
	static List<Stroke> of(List<Trails.Shown> shown, double reach, MapView view, int dot) {
		List<Stroke> strokes = new ArrayList<>();
		// Points are drawn at the middle of their block.
		double minX = view.bookToWorldX(view.left() - MARGIN) - 1, maxX = view.bookToWorldX(view.right() + MARGIN);
		double minZ = view.bookToWorldZ(view.top() - MARGIN) - 1, maxZ = view.bookToWorldZ(view.bottom() + MARGIN);
		for (Trails.Shown s : shown) {
			s.line().forEachPartIn(minX, minZ, maxX, maxZ, (first, end) -> {
				for (int i = first; i < end; i++) addDashes(strokes, s, i, reach, view, dot);
			});
		}
		return strokes;
	}

	/**
	 * Adds the dashes and arrowheads along one straight piece of a line, from point {@code i - 1} to {@code i}. Dashes
	 * fade with how far (in blocks walked) they are behind your latest step, up to {@code reach}.
	 */
	private static void addDashes(List<Stroke> out, Trails.Shown shown, int i, double reach, MapView view, int dot) {
		Trails.Line line = shown.line();
		double walked = line.walked(i - 1), blocks = line.walked(i) - walked;
		double startBehind = shown.endBehind() + line.length() - walked;
		if (blocks == 0 || startBehind - blocks >= reach) return; // even this piece's newer end is past the trail's reach
		double px = view.worldToBookX(line.x(i - 1) + 0.5), py = view.worldToBookY(line.z(i - 1) + 0.5);
		double qx = view.worldToBookX(line.x(i) + 0.5), qy = view.worldToBookY(line.z(i) + 0.5);
		double left = view.left() - MARGIN, top = view.top() - MARGIN, right = view.right() + MARGIN, bottom = view.bottom() + MARGIN;
		if ((px < left && qx < left) || (px > right && qx > right) || (py < top && qy < top) || (py > bottom && qy > bottom)) return;
		final double dash = dot == 2 ? 5 : 3, period = dash + (dot == 2 ? 3 : 2), arrowEvery = 48;
		int alpha = shown.alpha();
		// Everything is to scale, so distances on screen follow from the blocks walked.
		double along = walked * view.pixelsPerBlock(), length = blocks * view.pixelsPerBlock();
		float angle = (float) Math.atan2(qy - py, qx - px);
		double ux = (qx - px) / length, uy = (qy - py) / length;
		// Dashes keep their rhythm from one piece to the next.
		for (double d = -(along % period); d < length; d += period) {
			double s0 = Math.max(0, d), s1 = Math.min(length, d + dash);
			if (s1 - s0 < 0.5) continue;
			int a = Math.round(alpha * Trails.fade(startBehind - blocks * (s0 + s1) / 2 / length, reach));
			if (a < 8) continue;
			out.add(new Stroke((float) (px + ux * s0), (float) (py + uy * s0), angle, (float) (s1 - s0), a));
		}
		// An arrowhead every so often, pointing the way you walked.
		if (dot != 2) return;
		for (double k = arrowEvery - (along % arrowEvery); k < length; k += arrowEvery) {
			int a = Math.round(alpha * Trails.fade(startBehind - blocks * k / length, reach));
			if (a < 8) continue;
			float tx = (float) (px + ux * k), ty = (float) (py + uy * k);
			out.add(new Stroke(tx, ty, angle + (float) (Math.PI * 0.75), 4, a));
			out.add(new Stroke(tx, ty, angle - (float) (Math.PI * 0.75), 4, a));
		}
	}
}
