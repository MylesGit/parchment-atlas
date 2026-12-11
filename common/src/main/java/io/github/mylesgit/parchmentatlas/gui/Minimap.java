package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A small parchment map in a corner of the screen, drawn from the same region textures as the atlas (so it costs a
 * few quads per frame and shares the atlas's cache). Square or round, north always up, your arrow in the middle.
 * The loader registers {@link #extract} as a HUD layer.
 */
public final class Minimap {
	private static final int EDGE = 4;
	/** The leather rim around the map, like the book's cover: dark edge, leather, a tooled line, dark inner edge. */
	private static final int RIM = 5;
	/** How far the coordinates plate hangs below the rim. */
	private static final int PLATE_BELOW = 12;
	private static final int LEATHER_EDGE = 0xFF1C0F00, LEATHER_LIGHT = 0xFF75321E, LEATHER = 0xFF5F2513, LEATHER_DARK = 0xFF4C1A0B,
		TOOLING = 0xFF6E2F1A, GOLD = 0xFFE9C77B, GOLD_SHADOW = 0xFF2A1206;
	/** The rim markers' pointers: the red of the player arrow's heart. */
	private static final int POINTER = 0xFFB02E26;
	/** Marker icons are drawn at this fraction of their texture size (times the Marker Size setting). */
	private static final float MARKER_SCALE = 0.4F;
	/** How far beyond the visible area map regions are painted ahead of time, in blocks. */
	private static final int PREFETCH_BLOCKS = 48;

	private Minimap() {
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		AtlasConfig config = AtlasConfig.get();
		if (!config.minimap) return;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		// F1 hides the HUD; the game notes it on the frame's GUI state before the HUD layers draw. The F3 screen
		// fills the corners with text, so the minimap steps aside for it too.
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null
			|| minecraft.gameRenderer.gameRenderState().guiRenderState.isHudHidden
			|| minecraft.gui.hud.getDebugOverlay().showDebugScreen()) return;
		AtlasStorage storage = ParchmentAtlas.storage();
		DimensionAtlas atlas = ParchmentAtlas.currentDimension();
		if (storage == null || atlas == null) return;

		int size = AtlasConfig.MINIMAP_SIZES[config.minimapSize];
		int screenW = minecraft.getWindow().getGuiScaledWidth(), screenH = minecraft.getWindow().getGuiScaledHeight();
		boolean left = config.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || config.minimapCorner == AtlasConfig.MinimapCorner.BOTTOM_LEFT;
		boolean top = config.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || config.minimapCorner == AtlasConfig.MinimapCorner.TOP_RIGHT;
		int labelH = config.minimapCoordinates ? PLATE_BELOW : 0;
		int x0 = left ? EDGE + RIM : screenW - EDGE - RIM - size;
		int y0 = top ? EDGE + RIM : screenH - EDGE - RIM - size - labelH;
		boolean round = config.minimapShape == AtlasConfig.MinimapShape.CIRCLE;

		float partial = delta.getGameTimeDeltaPartialTick(false);
		double px = Mth.lerp(partial, player.xo, player.getX());
		double pz = Mth.lerp(partial, player.zo, player.getZ());
		double blocksPerPixel = AtlasConfig.MINIMAP_ZOOMS[config.minimapZoom];
		int gs = Math.max(1, (int) Math.round(minecraft.getWindow().getGuiScale()));
		View view = new View(x0, y0, size, round, px, pz, blocksPerPixel, gs);

		drawRim(g, view);
		drawPaper(g, view);
		drawTiles(g, view, atlas);
		drawMarkers(g, view, storage, ParchmentAtlas.dimensionId(minecraft.level));
		drawPlayer(g, view, player.getYRot());
		drawNorth(g, view);
		if (config.minimapCoordinates) {
			// The coordinates on a leather plate hanging under the rim, lettered in gold like the book's spine.
			String text = Mth.floor(player.getX()) + ", " + Mth.floor(player.getY()) + ", " + Mth.floor(player.getZ());
			int w = minecraft.font.width(text);
			int lx = x0 + (size - w) / 2, top0 = y0 + size + 3, bottom = top0 + 13;
			g.fill(lx - 7, top0, lx + w + 7, bottom + 1, LEATHER_EDGE);
			g.fill(lx - 6, top0, lx + w + 6, bottom, LEATHER);
			g.fill(lx - 6, bottom - 1, lx + w + 6, bottom, LEATHER_DARK);
			gold(g, minecraft, text, lx, top0 + 3);
		}
	}

	/** Gold lettering with a dark shadow, as tooled into leather. */
	private static void gold(GuiGraphicsExtractor g, Minecraft minecraft, String text, int x, int y) {
		Component c = Component.literal(text);
		g.text(minecraft.font, c, x + 1, y + 1, GOLD_SHADOW, false);
		g.text(minecraft.font, c, x, y, GOLD, false);
	}

	/**
	 * Where the minimap is and what it shows.
	 *
	 * @param blocksPerPixel world blocks per GUI pixel
	 */
	record View(int x0, int y0, int size, boolean round, double centerX, double centerZ, double blocksPerPixel, int gs) {
		double cx() {
			return x0 + size / 2.0;
		}

		double cy() {
			return y0 + size / 2.0;
		}

		double radius() {
			return size / 2.0;
		}

		double screenX(double worldX) {
			return cx() + (worldX - centerX) / blocksPerPixel;
		}

		double screenY(double worldZ) {
			return cy() + (worldZ - centerZ) / blocksPerPixel;
		}

		/** Whether a point is inside the map, at least {@code inset} pixels from its edge. */
		boolean contains(double sx, double sy, double inset) {
			if (round) return Math.hypot(sx - cx(), sy - cy()) <= radius() - inset;
			return sx >= x0 + inset && sx <= x0 + size - inset && sy >= y0 + inset && sy <= y0 + size - inset;
		}

		/**
		 * The one circle every layer of a round map is cut from. For a circle of radius {@code r} (GUI pixels) round
		 * the map's middle, the left and right edge on one row of screen pixels, in screen pixels (right exclusive),
		 * or null if the row misses it. The rim, the paper and the map art all use this, at screen-pixel precision,
		 * so their edges meet exactly and stay put while the map scrolls under them.
		 */
		int @Nullable [] chord(double r, int pixelRow) {
			double rp = r * gs, dy = pixelRow + 0.5 - cy() * gs;
			if (Math.abs(dy) >= rp) return null;
			double hw = Math.sqrt(rp * rp - dy * dy);
			int left = (int) Math.round(cx() * gs - hw), right = (int) Math.round(cx() * gs + hw);
			return right > left ? new int[] {left, right} : null;
		}

		/** The first and last-plus-one row of screen pixels a circle of radius {@code r} can touch. */
		int firstRow(double r) {
			return (int) Math.floor((cy() - r) * gs);
		}

		int endRow(double r) {
			return (int) Math.ceil((cy() + r) * gs);
		}
	}

	private static void drawPaper(GuiGraphicsExtractor g, View v) {
		int paper = Theme.panel() | 0xFF000000;
		if (!v.round()) {
			g.fill(v.x0(), v.y0(), v.x0() + v.size(), v.y0() + v.size(), paper);
			return;
		}
		fillDisc(g, v, v.radius(), paper);
	}

	/**
	 * A filled circle of radius {@code r} round the map's middle, cut from {@link View#chord} in screen pixels.
	 * Rows of the same width are one fill.
	 */
	private static void fillDisc(GuiGraphicsExtractor g, View v, double r, int color) {
		g.pose().pushMatrix();
		g.pose().scale(1.0F / v.gs(), 1.0F / v.gs());
		int end = v.endRow(r), runFrom = -1, runA = 0, runB = 0;
		for (int y = v.firstRow(r); y <= end; y++) {
			int[] c = y < end ? v.chord(r, y) : null;
			int a = c == null ? 0 : c[0], b = c == null ? 0 : c[1];
			if (runFrom >= 0 && a == runA && b == runB && y < end) continue;
			if (runFrom >= 0 && runB > runA) g.fill(runA, runFrom, runB, y, color);
			runFrom = y;
			runA = a;
			runB = b;
		}
		g.pose().popMatrix();
	}

	/**
	 * The map art from the atlas's region cache. A square map draws one quad per region (a 96-pixel map shows two
	 * to four) clipped to its box. A round one cuts the same regions into screen-pixel strips that end where the
	 * circle does, so it scrolls as smoothly as the square one and its edge stays put.
	 */
	private static void drawTiles(GuiGraphicsExtractor g, View v, DimensionAtlas atlas) {
		MapTileCache cache = ParchmentAtlas.mapCache(atlas);
		cache.beginFrame();
		int step = Math.max(1, (int) v.blocksPerPixel());
		float pixelsPerTexel = (float) (step / v.blocksPerPixel());
		int regionBlocks = RegionPainter.REGION_TILES * step * 16;
		double reach = v.radius() * v.blocksPerPixel();
		int minRX = Math.floorDiv(Mth.floor(v.centerX() - reach), regionBlocks), maxRX = Math.floorDiv(Mth.floor(v.centerX() + reach), regionBlocks);
		int minRZ = Math.floorDiv(Mth.floor(v.centerZ() - reach), regionBlocks), maxRZ = Math.floorDiv(Mth.floor(v.centerZ() + reach), regionBlocks);
		// The first region starts on a whole screen pixel, so the art doesn't shimmer as it scrolls by fractions,
		// and the rest follow at whole-pixel steps from it, so neighbors meet without a hairline gap between them.
		double snap = v.gs();
		float originX = (float) (Math.round(v.screenX((double) minRX * regionBlocks) * snap) / snap);
		float originY = (float) (Math.round(v.screenY((double) minRZ * regionBlocks) * snap) / snap);
		int regionPixels = Math.round(RegionPainter.REGION_PX * pixelsPerTexel);
		// Regions just outside the view are asked for too, so they are painted before you walk them into view.
		// Otherwise a region coming in where the circle touches its edge shows as bare paper for a frame or two.
		double ahead = reach + PREFETCH_BLOCKS;
		for (int rz = Math.floorDiv(Mth.floor(v.centerZ() - ahead), regionBlocks); rz <= Math.floorDiv(Mth.floor(v.centerZ() + ahead), regionBlocks); rz++) {
			for (int rx = Math.floorDiv(Mth.floor(v.centerX() - ahead), regionBlocks); rx <= Math.floorDiv(Mth.floor(v.centerX() + ahead), regionBlocks); rx++) {
				if (rx < minRX || rx > maxRX || rz < minRZ || rz > maxRZ) cache.get(step, rx, rz);
			}
		}
		List<Identifier> textures = new ArrayList<>();
		List<float[]> origins = new ArrayList<>();
		for (int rz = minRZ; rz <= maxRZ; rz++) {
			for (int rx = minRX; rx <= maxRX; rx++) {
				Identifier texture = cache.get(step, rx, rz);
				if (texture == null) continue;
				textures.add(texture);
				origins.add(new float[] {originX + (rx - minRX) * regionPixels, originY + (rz - minRZ) * regionPixels});
			}
		}
		if (textures.isEmpty()) return;
		if (!v.round()) {
			g.enableScissor(v.x0(), v.y0(), v.x0() + v.size(), v.y0() + v.size());
			drawRegions(g, textures, origins, pixelsPerTexel);
			g.disableScissor();
			return;
		}
		// Round: each region is cut into strips, one per row of screen pixels (not GUI pixels), each as wide as the
		// circle is on that row. The regions start on whole screen pixels as on the square map, so they scroll just
		// as smoothly and a region border never falls inside a strip; the circle's edge is worked out on fixed
		// screen rows, so it stays put. Consecutive rows with the same width are drawn as one quad.
		int gs = v.gs();
		// Each region is exactly one stride wide, so neighbors meet with no gap or overlap.
		int span = regionPixels * gs;
		g.pose().pushMatrix();
		g.pose().scale(1.0F / gs, 1.0F / gs);
		for (int i = 0; i < textures.size(); i++) {
			int left = Math.round(origins.get(i)[0] * gs), top = Math.round(origins.get(i)[1] * gs);
			int rowFrom = Math.max(v.firstRow(v.radius()), top), rowTo = Math.min(v.endRow(v.radius()), top + span);
			int runFrom = -1, runA = 0, runB = 0;
			for (int y = rowFrom; y <= rowTo; y++) {
				int a = 0, b = 0;
				int[] c = y < rowTo ? v.chord(v.radius(), y) : null;
				if (c != null) {
					a = Math.max(c[0], left);
					b = Math.min(c[1], left + span);
				}
				if (runFrom >= 0 && a == runA && b == runB && y < rowTo) continue;
				if (runFrom >= 0 && runB > runA) {
					g.blit(RenderPipelines.GUI_TEXTURED, textures.get(i), runA, runFrom, runA - left, runFrom - top, runB - runA, y - runFrom, span, span);
				}
				runFrom = y;
				runA = a;
				runB = b;
			}
		}
		g.pose().popMatrix();
	}

	private static void drawRegions(GuiGraphicsExtractor g, List<Identifier> textures, List<float[]> origins, float pixelsPerTexel) {
		int size = RegionPainter.REGION_PX;
		for (int i = 0; i < textures.size(); i++) {
			g.pose().pushMatrix();
			g.pose().translate(origins.get(i)[0], origins.get(i)[1]);
			g.pose().scale(pixelsPerTexel, pixelsPerTexel);
			g.blit(RenderPipelines.GUI_TEXTURED, textures.get(i), 0, 0, 0.0F, 0.0F, size, size, size, size);
			g.pose().popMatrix();
		}
	}

	/** How many markers past the edge get a place on the rim: the nearest ones. */
	private static final int RIM_MARKERS = 4;
	/** How far in from the edge their icons sit, in GUI pixels. */
	private static final int RIM_INSET = 9;

	/**
	 * Markers on the map, then the nearest few past its edge, each on the rim with a small pointer showing which
	 * way it lies.
	 */
	private static void drawMarkers(GuiGraphicsExtractor g, View v, AtlasStorage storage, Identifier dimension) {
		float scale = MARKER_SCALE * AtlasConfig.get().markerSize.factor;
		List<Marker> far = new ArrayList<>();
		for (Marker m : storage.getMarkers(dimension)) {
			double sx = v.screenX(m.x() + 0.5), sy = v.screenY(m.z() + 0.5);
			if (!v.contains(sx, sy, 4)) {
				far.add(m);
				continue;
			}
			MarkerTextures.get(m.icon()).draw(g, (float) sx, (float) sy, scale, m.colored(), 1.0F);
		}
		far.sort(Comparator.comparingDouble(m -> Math.hypot(m.x() + 0.5 - v.centerX(), m.z() + 0.5 - v.centerZ())));
		int halo = Theme.halo();
		for (int i = 0; i < Math.min(RIM_MARKERS, far.size()); i++) {
			Marker m = far.get(i);
			double dx = v.screenX(m.x() + 0.5) - v.cx(), dy = v.screenY(m.z() + 0.5) - v.cy();
			double[] at = MapText.rimPoint(dx, dy, v.radius() - RIM_INSET, v.round());
			float ix = (float) (v.cx() + at[0]), iy = (float) (v.cy() + at[1]);
			// The thin paper outline the atlas uses round its icons, so it reads over the map without a big disc.
			MarkerTextures.get(m.icon()).drawHalo(g, ix, iy, scale * 0.85F, m.colored(), halo);
			MarkerTextures.get(m.icon()).draw(g, ix, iy, scale * 0.85F, m.colored(), 1.0F);
			// The pointer: a red arrowhead just outside the icon, on a paper outline so it shows over any terrain.
			g.pose().pushMatrix();
			g.pose().translate(ix, iy);
			g.pose().rotate((float) Math.atan2(dy, dx));
			for (int k = 0; k < 6; k++) g.fill(6 + k, -4 + Math.max(0, k - 1), 7 + k, 5 - Math.max(0, k - 1), halo);
			for (int k = 0; k < 4; k++) g.fill(7 + k, -3 + k, 8 + k, 4 - k, POINTER);
			g.pose().popMatrix();
		}
	}

	private static void drawPlayer(GuiGraphicsExtractor g, View v, float yaw) {
		PlayerArrow.draw(g, (float) v.cx(), (float) v.cy(), yaw, 1.0F, 0xFF);
	}

	/**
	 * The leather rim, drawn before the paper (the paper and the map cover its middle). A round map gets concentric
	 * rings cut from the same {@link View#chord}s as the paper, so they meet it without gaps.
	 */
	private static void drawRim(GuiGraphicsExtractor g, View v) {
		int[] colors = {LEATHER_EDGE, LEATHER_LIGHT, LEATHER, TOOLING, LEATHER_EDGE};
		if (!v.round()) {
			int x0 = v.x0(), y0 = v.y0(), x1 = x0 + v.size(), y1 = y0 + v.size();
			// The outer edge with its corner pixels left off, so the rim's corners look rounded.
			g.fill(x0 - RIM + 1, y0 - RIM, x1 + RIM - 1, y1 + RIM, LEATHER_EDGE);
			g.fill(x0 - RIM, y0 - RIM + 1, x1 + RIM, y1 + RIM - 1, LEATHER_EDGE);
			for (int i = 1; i < colors.length; i++) {
				int out = RIM - i;
				g.fill(x0 - out, y0 - out, x1 + out, y1 + out, colors[i]);
			}
			// Light catches the top and left of the leather, shadow sits along its bottom.
			g.fill(x0 - RIM + 1, y0 - RIM + 2, x0 - RIM + 2, y1 + RIM - 1, LEATHER_LIGHT);
			g.fill(x0 - RIM + 1, y1 + RIM - 2, x1 + RIM - 1, y1 + RIM - 1, LEATHER_DARK);
			return;
		}
		for (int i = 0; i < colors.length; i++) fillDisc(g, v, v.radius() + RIM - i, colors[i]);
	}

	/** A gold N on a small leather notch set into the top of the rim. */
	private static void drawNorth(GuiGraphicsExtractor g, View v) {
		Minecraft minecraft = Minecraft.getInstance();
		int cx = (int) Math.round(v.cx()), top = v.y0() - 7;
		g.fill(cx - 5, top, cx + 5, top + 12, LEATHER_EDGE);
		g.fill(cx - 4, top + 1, cx + 4, top + 11, LEATHER);
		g.fill(cx - 4, top + 1, cx + 4, top + 2, LEATHER_LIGHT);
		gold(g, minecraft, "N", cx - minecraft.font.width("N") / 2, top + 3);
	}
}
