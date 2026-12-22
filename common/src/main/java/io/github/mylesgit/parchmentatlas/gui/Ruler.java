package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The ruler: a measured line between two points on the map, in world coordinates. Pressed and dragged in ruler mode,
 * or started from the map's menu ("Measure from here"), after which its far end follows the cursor until a click.
 */
final class Ruler {
	private double ax, az, bx, bz;
	private boolean visible, dragging, following;

	boolean visible() {
		return visible;
	}

	/** After "Measure from here": the far end follows the cursor until the next click sets it. */
	boolean following() {
		return following;
	}

	/** "Measure from here": starts at a point, with the far end following the cursor. */
	void measureFrom(double wx, double wz) {
		ax = bx = wx;
		az = bz = wz;
		visible = true;
		following = true;
	}

	/** A press in ruler mode: a new line from here, its far end dragged until release. */
	void start(double wx, double wz) {
		ax = bx = wx;
		az = bz = wz;
		visible = true;
		dragging = true;
	}

	/** Sets the far end, after "Measure from here" or while dragging. */
	void end(double wx, double wz) {
		bx = wx;
		bz = wz;
	}

	/** The click that ends following: sets the far end there. */
	void finish(double wx, double wz) {
		end(wx, wz);
		following = false;
	}

	boolean dragging() {
		return dragging;
	}

	void release() {
		dragging = false;
	}

	/** Leaves the ruler (Esc, right-click, another dimension): nothing measured, nothing following. */
	void clear() {
		visible = false;
		following = false;
	}

	private long across() {
		return Math.round(bx - ax);
	}

	private long down() {
		return Math.round(bz - az);
	}

	/** How long the line is in blocks: what both the label on the line and the notice strip show. */
	long distance() {
		return Math.round(Math.hypot(across(), down()));
	}

	/** The distance in blocks and chunks, and how far across and down, for the notice strip. */
	Component reading() {
		long dx = across(), dz = down(), distance = distance();
		return Component.translatable("gui.parchment_atlas.ruler_reading", MapText.formatBlocks(distance), MapText.formatBlocks(distance / 16),
			MapText.formatBlocks(Math.abs(dx)), MapText.formatBlocks(Math.abs(dz)));
	}

	/** A dotted line between the two points, with both ends marked; nothing when there's no measure. */
	void draw(GuiGraphicsExtractor g, Font font, MapView view) {
		if (!visible) return;
		// Drawn in whole pixels counted from the map's grid, so the dots and ends move with the map, not in steps.
		float gridX = view.gridX(), gridY = view.gridY();
		g.pose().pushMatrix();
		g.pose().translate(gridX, gridY);
		double x0 = view.worldToBookX(ax) - gridX, y0 = view.worldToBookY(az) - gridY;
		double x1 = view.worldToBookX(bx) - gridX, y1 = view.worldToBookY(bz) - gridY;
		double length = Math.hypot(x1 - x0, y1 - y0);
		int dots = (int) Math.min(2000, length / 3);
		// Each dot sits on a halo square, so the line shows over water, forests and anything else.
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i <= dots; i++) {
				double t = dots == 0 ? 0 : i / (double) dots;
				int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t);
				if (pass == 0) g.fill(x - 1, y - 1, x + 3, y + 3, Theme.halo());
				else g.fill(x, y, x + 2, y + 2, Theme.accent());
			}
		}
		for (double[] p : new double[][]{{x0, y0}, {x1, y1}}) {
			int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]);
			g.fill(x - 3, y - 3, x + 5, y + 5, Theme.halo());
			g.fill(x - 2, y - 2, x + 4, y + 4, Theme.ink());
			g.fill(x - 1, y - 1, x + 3, y + 3, Theme.accent());
		}
		if (length > 30) {
			Component label = Component.translatable("gui.parchment_atlas.blocks", MapText.formatBlocks(distance()));
			int lx = (int) Math.round((x0 + x1) / 2) - font.width(label) / 2, ly = (int) Math.round((y0 + y1) / 2) - 12;
			g.fill(lx - 2, ly - 2, lx + font.width(label) + 2, ly + 9, Theme.labelBacking());
			g.text(font, label, lx, ly, Theme.ink(), false);
		}
		g.pose().popMatrix();
	}
}
