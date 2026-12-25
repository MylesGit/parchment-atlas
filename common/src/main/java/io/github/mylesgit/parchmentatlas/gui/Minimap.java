package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.AtlasSession;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.BiomeColors;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A small parchment map in a corner of the screen, drawn from the same region textures as the atlas (so it costs a
 * few quads per frame and shares the atlas's cache). Square or round, north-up or turning with you, your arrow in the
 * middle; the rim and the map inside can each be made see-through, and a held key makes it bigger for a moment.
 * The loader registers {@link #extract} as a HUD layer.
 */
public final class Minimap {
	private static final int EDGE = 4;
	/** Marker icons are drawn at this fraction of their texture size (times the Marker Size setting). */
	private static final float MARKER_SCALE = 0.4F;
	/** How far beyond the visible area map regions are painted ahead of time, in blocks. */
	private static final int PREFETCH_BLOCKS = 48;
	private static final MinimapCanvas CANVAS = new MinimapCanvas(ParchmentAtlas.id("minimap"));

	private Minimap() {
	}

	/** Draws the minimap; {@code partial} is how far the game is between two ticks, 0 to 1. */
	public static void draw(GuiGraphicsExtractor g, float partial) {
		AtlasConfig config = AtlasConfig.get();
		if (!config.minimap) return;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		// F1 hides the HUD; the game notes it on the frame's GUI state before the HUD layers draw. The F3 screen
		// fills the corners with text, so the minimap steps aside for it too. Other screens cover the game, except
		// chat, which is typed over it.
		Screen screen = minecraft.gui.screen();
		if (player == null || minecraft.level == null || (screen != null && !(screen instanceof ChatScreen))
			|| minecraft.gameRenderer.gameRenderState().guiRenderState.isHudHidden
			|| minecraft.debugEntries.isOverlayVisible()) return;
		AtlasStorage storage = ParchmentAtlas.storage();
		DimensionAtlas atlas = ParchmentAtlas.currentDimension();
		if (storage == null || atlas == null) return;

		BorderStyle border = MinimapRim.style();
		int rim = border.width(), plateBelow = border.plateBelow();
		int size = AtlasConfig.MINIMAP_SIZES[config.minimapSize];
		int screenW = minecraft.getWindow().getGuiScaledWidth(), screenH = minecraft.getWindow().getGuiScaledHeight();
		// Held, the enlarge key doubles the map (as far as the screen has room), for a quick wider look.
		if (ParchmentAtlas.minimapEnlargeKey != null && ParchmentAtlas.minimapEnlargeKey.isDown()) {
			size = Math.max(size, Math.min(size * 2, Math.min(screenW, screenH) - 2 * (EDGE + rim) - plateBelow - 20));
		}
		boolean left = config.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || config.minimapCorner == AtlasConfig.MinimapCorner.BOTTOM_LEFT;
		boolean top = config.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || config.minimapCorner == AtlasConfig.MinimapCorner.TOP_RIGHT;
		int labelH = config.minimapCoordinates ? plateBelow : 0;
		int x0 = left ? EDGE + rim : screenW - EDGE - rim - size;
		// Debug entries set to "always on" (F3 + F5) show at the top of the screen without F3: the minimap moves
		// below them rather than hiding or sitting under their text. Most entries are one line each.
		int debugLines = top ? Math.min(10, minecraft.debugEntries.getCurrentlyEnabled().size()) : 0;
		int y0 = top ? EDGE + rim + (debugLines > 0 ? debugLines * 9 + 4 : 0) : screenH - EDGE - rim - size - labelH;
		boolean round = config.minimapShape == AtlasConfig.MinimapShape.CIRCLE;

		double px = Mth.lerp(partial, player.xo, player.getX());
		double pz = Mth.lerp(partial, player.zo, player.getZ());
		double blocksPerPixel = AtlasConfig.MINIMAP_ZOOMS[config.minimapZoom];
		int gs = Math.max(1, (int) Math.round(minecraft.getWindow().getGuiScale()));
		// Turning with you: the map is rotated so the way you face points up (north-up is no turn at all).
		float yaw = Mth.lerp(partial, player.yRotO, player.getYRot());
		// With Reduce Motion the map stays north-up: a turning map is a lot of movement at the edge of your eye.
		boolean rotate = config.minimapRotate && !VanillaOptions.reduceMotion();
		double turn = rotate ? Math.PI - Math.toRadians(yaw) : 0;
		// Opacity: the rim (border, north badge, coordinates plate) and the map inside each have their own. The
		// arrow, markers and lettering stay solid, so what the map tells you never fades with its decoration.
		int rimAlpha = alpha(config.minimapRimOpacity), mapAlpha = alpha(config.minimapMapOpacity);
		View view = new View(x0, y0, size, round, px, pz, blocksPerPixel, gs, turn);

		MinimapRim.draw(g, view, rimAlpha);
		int paper = paper();
		if (mapAlpha == 0xFF && !round) g.fill(x0, y0, x0 + size, y0 + size, paper);
		drawTiles(g, view, atlas, paper, mapAlpha);
		drawMarkers(g, view, storage, ParchmentAtlas.dimensionId(minecraft.level));
		drawPlayer(g, view, rotate ? 180.0F : yaw);
		MinimapRim.drawNorth(g, minecraft.font, view, rimAlpha);
		if (config.minimapCoordinates) {
			String text = Mth.floor(player.getX()) + ", " + Mth.floor(player.getY()) + ", " + Mth.floor(player.getZ());
			MinimapRim.drawCoordinates(g, minecraft.font, view, text, rimAlpha);
		}
	}

	/** A percent setting as an alpha, 0-255. */
	private static int alpha(int percent) {
		return Math.clamp(Math.round(percent * 2.55F), 0, 255);
	}

	/**
	 * Where the minimap is and what it shows.
	 *
	 * @param blocksPerPixel world blocks per GUI pixel
	 * @param turn           how far the map is turned clockwise, in radians (0: north up)
	 */
	record View(int x0, int y0, int size, boolean round, double centerX, double centerZ, double blocksPerPixel, int gs, double turn) {
		double cx() {
			return x0 + size / 2.0;
		}

		double cy() {
			return y0 + size / 2.0;
		}

		double radius() {
			return size / 2.0;
		}

		/**
		 * The minimap as a {@link MapView}, the atlas page's own world-to-screen math: the map art is moved by under
		 * half a screen pixel so world 0 lands on a whole screen pixel, so it doesn't shimmer as it scrolls by
		 * fractions. Markers go through screenX and toScreen too, so they get the same nudge and stay on the spot
		 * they mark instead of gliding over the art as you walk.
		 */
		MapView map() {
			return MapView.of(x0, y0, size, size, centerX, centerZ, 1 / blocksPerPixel, 0, 0, 1, gs);
		}

		double screenX(double worldX) {
			return map().worldToBookX(worldX);
		}

		double screenY(double worldZ) {
			return map().worldToBookY(worldZ);
		}

		/** Where the map lies for a {@link MinimapCanvas}, painted at {@code step} chunks a tile: on whole screen pixels, as in {@link #map}. */
		MinimapCanvas.Place place(int step) {
			MapView map = map();
			return new MinimapCanvas.Place((int) Math.round(map.worldToBookX(0) * gs) - x0 * gs, (int) Math.round(map.worldToBookY(0) * gs) - y0 * gs,
				(int) Math.round(step / blocksPerPixel * gs));
		}

		/** Finds where world points are on screen, with the map's turn. ({@link #screenX} and Y leave the turn out.) */
		Turned turned() {
			return new Turned(map(), cx(), cy(), Math.cos(turn), Math.sin(turn));
		}

		/** Whether a point is inside the map, at least {@code inset} pixels from its edge. */
		boolean contains(double sx, double sy, double inset) {
			if (round) {
				double dx = sx - cx(), dy = sy - cy(), reach = radius() - inset;
				return dx * dx + dy * dy <= reach * reach;
			}
			return sx >= x0 + inset && sx <= x0 + size - inset && sy >= y0 + inset && sy <= y0 + size - inset;
		}

		/**
		 * The one circle every layer of a round map is cut from: for a circle of radius {@code r} round the map's
		 * middle, the left and right edge (whole GUI pixels, right exclusive) on one GUI row, or null if the row
		 * misses it. The border's bands, the paper and the map art all use this, so their edges meet exactly and stay
		 * put while the map scrolls under them.
		 */
		int @Nullable [] chord(double r, int row) {
			double dy = row + 0.5 - cy();
			if (Math.abs(dy) >= r) return null;
			double hw = Math.sqrt(r * r - dy * dy);
			int left = (int) Math.round(cx() - hw), right = (int) Math.round(cx() + hw);
			return right > left ? new int[] {left, right} : null;
		}
	}

	/** The map turned round its middle ({@code cx}, {@code cy}), worked out once for all the points of a frame. */
	record Turned(MapView map, double cx, double cy, double cos, double sin) {
		/** Where a world point is on screen: {x, y}. */
		double[] toScreen(double worldX, double worldZ) {
			double dx = map.worldToBookX(worldX) - cx, dz = map.worldToBookY(worldZ) - cy;
			return new double[]{cx + dx * cos - dz * sin, cy + dx * sin + dz * cos};
		}
	}

	/** What shows behind the map art: the dark sky behind the End's islands, as in the atlas, or parchment. */
	private static int paper() {
		boolean sky = BiomeColors.skyBackdrop(ParchmentAtlas.dimensionId(Minecraft.getInstance().level), AtlasConfig.get().biomeColors, Theme.dark());
		return sky ? BiomeColors.END_SKY : Theme.panel() | 0xFF000000;
	}

	/**
	 * The map art from the atlas's region cache. A square map draws one quad per region (a 96-pixel map shows two
	 * to four) clipped to its box. A round one is cut out of the same regions by a {@link MinimapCanvas}.
	 */
	private static void drawTiles(GuiGraphicsExtractor g, View v, DimensionAtlas atlas, int paper, int alpha) {
		AtlasSession session = ParchmentAtlas.session();
		if (session == null) return;
		MapTileCache cache = session.mapCache(atlas);
		cache.beginFrame();
		int step = Math.max(1, (int) v.blocksPerPixel());
		float pixelsPerTexel = (float) (step / v.blocksPerPixel());
		int regionBlocks = RegionPainter.REGION_TILES * step * 16;
		// A turned square map shows its corners from farther out, up to the half-diagonal.
		double corners = v.turn() != 0 && !v.round() ? v.radius() * v.blocksPerPixel() * (Math.sqrt(2) - 1) : 0;
		MapView map = v.map();
		MapView.Regions shown = map.regions(regionBlocks, 1, corners);
		int minRX = shown.minX(), maxRX = shown.maxX(), minRZ = shown.minZ(), maxRZ = shown.maxZ();
		// The first region starts on a whole screen pixel (View#screenX sees to that, for markers too), and the rest
		// follow at whole-pixel steps from it, so neighbors meet without a hairline gap between them.
		float originX = (float) v.screenX((double) minRX * regionBlocks);
		float originY = (float) v.screenY((double) minRZ * regionBlocks);
		int regionPixels = Math.round(RegionPainter.REGION_PX * pixelsPerTexel);
		// Regions just outside the view are asked for too, so they are painted before you walk them into view.
		// Otherwise a region coming in where the circle touches its edge shows as bare paper for a frame or two.
		MapView.Regions ahead = map.regions(regionBlocks, 1, corners + PREFETCH_BLOCKS);
		for (int rz = ahead.minZ(); rz <= ahead.maxZ(); rz++) {
			for (int rx = ahead.minX(); rx <= ahead.maxX(); rx++) {
				if (!shown.contains(rx, rz)) {
					// The round map reads the pixels, so it asks for those, and they're kept ready too.
					if (v.round() || alpha < 0xFF) cache.pixels(step, rx, rz);
					else cache.get(step, rx, rz);
				}
			}
		}
		// A see-through square map goes through the canvas too: paper and map in one image, so they fade as one
		// instead of the map doubling up over its paper.
		if (v.round() || alpha < 0xFF) {
			CANVAS.draw(g, v, v.place(step), (rx, rz) -> cache.pixels(step, rx, rz), paper, alpha);
			return;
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
		g.enableScissor(v.x0(), v.y0(), v.x0() + v.size(), v.y0() + v.size());
		g.pose().pushMatrix();
		if (v.turn() != 0) {
			g.pose().translate((float) v.cx(), (float) v.cy());
			g.pose().rotate((float) v.turn());
			g.pose().translate((float) -v.cx(), (float) -v.cy());
		}
		drawRegions(g, textures, origins, pixelsPerTexel);
		g.pose().popMatrix();
		g.disableScissor();
	}

	private static void drawRegions(GuiGraphicsExtractor g, List<Identifier> textures, List<float[]> origins, float pixelsPerTexel) {
		int size = RegionPainter.REGION_PX;
		for (int i = 0; i < textures.size(); i++) {
			g.pose().pushMatrix();
			g.pose().translate(origins.get(i)[0], origins.get(i)[1]);
			g.pose().scale(pixelsPerTexel, pixelsPerTexel);
			GuiTexture.blit(g, textures.get(i), 0, 0, 0.0F, 0.0F, size, size, size, size);
			g.pose().popMatrix();
		}
	}

	/** How many markers past the edge get a place on the rim: the nearest ones. */
	private static final int RIM_MARKERS = 5;
	/** How far in from the edge their icons sit, in GUI pixels. */
	private static final int RIM_INSET = 9;
	/** How close two rim markers may sit along the rim before the later one is moved aside, in GUI pixels. */
	private static final int RIM_SPACING = 10;
	/** Past this many blocks a rim marker is drawn smaller: far things look far. */
	private static final int FAR_BLOCKS = 128;

	/**
	 * Markers on the map, then the nearest few past its edge, each on the rim with a small ink pointer showing which
	 * way it lies (ink, so it can't be taken for the player arrow's red), smaller when it's far. Rim markers that
	 * would overlap are moved apart along the rim.
	 */
	private static void drawMarkers(GuiGraphicsExtractor g, View v, AtlasStorage storage, Identifier dimension) {
		float scale = MARKER_SCALE * AtlasConfig.get().markerSize.factor;
		Turned turned = v.turned();
		List<Marker> past = new ArrayList<>();
		for (Marker m : storage.markers().in(dimension)) {
			double[] at = turned.toScreen(m.x() + 0.5, m.z() + 0.5);
			double sx = at[0], sy = at[1];
			if (!v.contains(sx, sy, 4)) {
				past.add(m);
				continue;
			}
			MarkerTextures.get(m.icon()).draw(g, (float) sx, (float) sy, scale, m.colored(), MarkerLook.of(m, false).brightness());
		}
		List<Marker> far = nearest(past, v.centerX(), v.centerZ(), RIM_MARKERS);
		int halo = Theme.halo(), ink = Theme.ink();
		double reach = v.radius() - RIM_INSET;
		List<Double> placed = new ArrayList<>();
		for (Marker m : far) {
			double[] on = turned.toScreen(m.x() + 0.5, m.z() + 0.5);
			double angle = spread(Math.atan2(on[1] - v.cy(), on[0] - v.cx()), placed, RIM_SPACING / reach);
			placed.add(angle);
			double dx = Math.cos(angle), dy = Math.sin(angle);
			double[] at = MapText.rimPoint(dx, dy, reach, v.round());
			float ix = (float) (v.cx() + at[0]), iy = (float) (v.cy() + at[1]);
			double blocks = Math.hypot(m.x() + 0.5 - v.centerX(), m.z() + 0.5 - v.centerZ());
			float size = scale * (blocks > FAR_BLOCKS ? 0.65F : 0.85F);
			// The thin paper outline the atlas uses round its icons, so it reads over the map without a big disc.
			MarkerTexture icon = MarkerTextures.get(m.icon());
			icon.drawHalo(g, ix, iy, size, m.colored(), halo);
			icon.draw(g, ix, iy, size, m.colored(), MarkerLook.of(m, false).brightness());
			// The pointer: an ink arrowhead just outside the icon, on a paper outline so it shows over any terrain. It
			// points the true way, even when the icon was moved aside.
			g.pose().pushMatrix();
			g.pose().translate(ix, iy);
			g.pose().rotate((float) Math.atan2(on[1] - v.cy(), on[0] - v.cx()));
			Quads pointer = new Quads();
			for (int k = 0; k < 5; k++) pointer.fill(g.pose(), 6 + k, -3 + Math.max(0, k - 1), 7 + k, 4 - Math.max(0, k - 1), halo);
			for (int k = 0; k < 3; k++) pointer.fill(g.pose(), 7 + k, -2 + k, 8 + k, 3 - k, ink);
			pointer.draw(g);
			g.pose().popMatrix();
		}
	}

	/** The {@code count} markers nearest to a spot, nearest first; of two just as far, the one listed first. */
	static List<Marker> nearest(List<Marker> markers, double x, double z, int count) {
		List<Marker> nearest = new ArrayList<>();
		double farthest = Double.MAX_VALUE; // of a full list
		for (Marker m : markers) {
			double distance = squaredDistance(m, x, z);
			if (distance >= farthest) continue;
			int at = nearest.size();
			while (at > 0 && squaredDistance(nearest.get(at - 1), x, z) > distance) at--;
			nearest.add(at, m);
			if (nearest.size() > count) nearest.removeLast();
			if (nearest.size() == count) farthest = squaredDistance(nearest.getLast(), x, z);
		}
		return nearest;
	}

	private static double squaredDistance(Marker m, double x, double z) {
		double dx = m.x() + 0.5 - x, dz = m.z() + 0.5 - z;
		return dx * dx + dz * dz;
	}

	/**
	 * {@code angle}, moved along the rim until it's at least {@code gap} radians from every angle already
	 * {@code placed}: away from the one it's too close to, so a crowd of markers fans out instead of stacking.
	 */
	static double spread(double angle, List<Double> placed, double gap) {
		for (int tries = 0; tries < placed.size() * 2 + 1; tries++) {
			boolean moved = false;
			for (double other : placed) {
				double diff = Math.atan2(Math.sin(angle - other), Math.cos(angle - other));
				if (Math.abs(diff) < gap) {
					angle = other + (diff >= 0 ? gap : -gap);
					moved = true;
				}
			}
			if (!moved) break;
		}
		return angle;
	}

	private static void drawPlayer(GuiGraphicsExtractor g, View v, float yaw) {
		PlayerArrow.draw(g, (float) v.cx(), (float) v.cy(), yaw, 1.0F, 0xFF);
	}
}
