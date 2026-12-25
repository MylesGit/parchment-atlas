package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** What a cartographer draws around the map itself: the compass rose, the coordinate ticks and the scale bar. */
final class MapFurniture {
	private static final Identifier COMPASS_ROSE = ParchmentAtlas.id("textures/gui/compass_rose.png");
	/** Compass rose size in book pixels, and how far its center sits from the map's top-right corner. */
	private static final int ROSE = 35, ROSE_INSET = 30;

	private MapFurniture() {
	}

	/**
	 * An ink compass rose in the map's top-right corner, north point in red, on a faint paper disc so it reads over
	 * the map. North is always up on the atlas, so it never turns.
	 */
	static void drawCompass(GuiGraphicsExtractor g, Font font, MapView view) {
		int cx = view.right() - ROSE_INSET, cy = view.top() + ROSE_INSET + 4;
		int disc = Theme.halo() & 0xFFFFFF | 0x90 << 24, radius = ROSE / 2 + 3;
		Quads paper = new Quads();
		for (int dy = -radius; dy <= radius; dy++) {
			int half = (int) Math.round(Math.sqrt(radius * radius - dy * dy + 0.25));
			paper.fill(g.pose(), cx - half, cy + dy, cx + half + 1, cy + dy + 1, disc);
		}
		paper.draw(g);
		GuiTexture.blit(g, Theme.texture(COMPASS_ROSE, Theme.Kind.INK), cx - ROSE / 2, cy - ROSE / 2, 0.0F, 0.0F, ROSE, ROSE, ROSE, ROSE);
		int top = cy - ROSE / 2 - 10;
		if (!MapLabels.draw(g, "N", cx + 0.5, top, Theme.ink())) {
			Component n = Component.literal("N");
			g.text(font, n, cx + 1 - font.width(n) / 2, top - 1, Theme.ink(), false);
		}
	}

	/**
	 * Ink ticks with lettered coordinates along the map's top and left edges, the left ones at {@code left} (beside
	 * the list when it's open), every round number of blocks that keeps them well apart at this zoom. Corners stay
	 * clear for the compass, the scale bar and the notice strip.
	 */
	static void drawEdgeTicks(GuiGraphicsExtractor g, Font font, MapView view, int left) {
		long step = MapText.tickStep(view.pixelsPerBlock(), 64);
		int halo = Theme.halo(), ink = Theme.ink(), soft = Theme.inkSoft();
		// The ticks are drawn together, as none of them touches a number.
		Quads ticks = new Quads();
		// Along the top: x coordinates.
		long firstX = Math.floorDiv((long) Math.ceil(view.bookToWorldX(left)), step) * step;
		for (long wx = firstX; ; wx += step) {
			int x = (int) Math.round(view.worldToBookX(wx));
			if (x > view.right() - ROSE_INSET - 36) break;
			if (x < left + 22) continue;
			ticks.fill(g.pose(), x - 1, view.top(), x + 2, view.top() + 5, halo);
			ticks.fill(g.pose(), x, view.top(), x + 1, view.top() + 4, ink);
			drawLabel(g, font, MapText.formatBlocks(wx), x + 0.5, view.top() + 7, true, soft);
		}
		// Down the left: z coordinates.
		long firstZ = Math.floorDiv((long) Math.ceil(view.bookToWorldZ(view.top())), step) * step;
		for (long wz = firstZ; ; wz += step) {
			int y = (int) Math.round(view.worldToBookY(wz));
			if (y > view.bottom() - 34) break;
			if (y < view.top() + 22) continue;
			ticks.fill(g.pose(), left, y - 1, left + 5, y + 2, halo);
			ticks.fill(g.pose(), left, y, left + 4, y + 1, ink);
			// The number sits under its tick, not after it: a tick in front of it read as a minus sign.
			drawLabel(g, font, MapText.formatBlocks(wz), left + 2, y + 4, false, soft);
		}
		ticks.draw(g);
	}

	/** A tick's number or another short label: lettered when Map Lettering is on, otherwise in the game's font on a parchment backing. */
	static void drawLabel(GuiGraphicsExtractor g, Font font, String text, double x, int top, boolean centered, int color) {
		if (centered ? MapLabels.draw(g, text, x, top, color) : MapLabels.drawAt(g, text, x, top, color)) return;
		Component label = Component.literal(text);
		int w = font.width(label), x0 = (int) Math.round(centered ? x - w / 2.0 : x);
		g.fill(x0 - 2, top - 1, x0 + w + 1, top + 9, Theme.labelBacking());
		g.text(font, label, x0, top, color, false);
	}

	private static Component scaleBarLabel(MapView view) {
		return Component.translatable("gui.parchment_atlas.blocks", MapText.formatBlocks(MapText.scaleBarBlocks(view.pixelsPerBlock())));
	}

	/** The right edge of the backing of a scale bar starting at {@code x0}, in book pixels. */
	static int scaleBarRight(Font font, MapView view, int x0) {
		int length = (int) Math.round(MapText.scaleBarBlocks(view.pixelsPerBlock()) * view.pixelsPerBlock());
		return x0 + Math.max(length, font.width(scaleBarLabel(view))) + 3;
	}

	/** The scale bar along the map's bottom edge, starting at {@code x0}. */
	static void drawScaleBar(GuiGraphicsExtractor g, Font font, MapView view, int x0) {
		int blocks = MapText.scaleBarBlocks(view.pixelsPerBlock());
		int length = (int) Math.round(blocks * view.pixelsPerBlock());
		int y = view.bottom() - 10;
		Component label = scaleBarLabel(view);
		String text = label.getString();
		if (MapLabels.letters(text)) {
			// Lettered like the marker names: the bar and its ends get the same paper halo as the letters.
			int halo = Theme.halo();
			g.fill(x0 - 2, y - 1, x0 + length + 2, y + 2, halo);
			g.fill(x0 - 1, y - 2, x0 + length + 1, y + 3, halo);
			g.fill(x0 - 2, y - 4, x0 + 3, y + 2, halo);
			g.fill(x0 + length - 3, y - 4, x0 + length + 2, y + 2, halo);
			g.fill(x0 + length / 2 - 1, y - 3, x0 + length / 2 + 2, y + 1, halo);
			drawBar(g, x0, y, length);
			MapLabels.drawAt(g, text, x0, y - 11, Theme.ink());
			return;
		}
		// Parchment backing so the bar stays readable over dark forests and oceans.
		g.fill(x0 - 3, y - 13, scaleBarRight(font, view, x0), y + 5, Theme.labelBacking());
		drawBar(g, x0, y, length);
		g.text(font, label, x0, y - 11, Theme.ink(), false);
	}

	/** The bar itself: a line with an end tick at each end and a shorter one in the middle. */
	private static void drawBar(GuiGraphicsExtractor g, int x0, int y, int length) {
		g.fill(x0, y, x0 + length, y + 1, Theme.ink());
		g.fill(x0, y - 3, x0 + 1, y + 2, Theme.ink());
		g.fill(x0 + length - 1, y - 3, x0 + length, y + 2, Theme.ink());
		g.fill(x0 + length / 2, y - 2, x0 + length / 2 + 1, y + 1, Theme.ink());
	}
}
