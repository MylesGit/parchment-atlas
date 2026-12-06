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

/**
 * A small parchment map in a corner of the screen, drawn from the same region textures as the atlas (so it costs a
 * few quads per frame and shares the atlas's cache). Square or round, north always up, your arrow in the middle.
 * The loader registers {@link #extract} as a HUD layer.
 */
public final class Minimap {
	private static final Identifier PLAYER = ParchmentAtlas.id("textures/gui/player.png");
	private static final int EDGE = 4;
	private static final int LABEL_H = 11;
	/** Marker icons are drawn at this fraction of their texture size (times the Marker Size setting). */
	private static final float MARKER_SCALE = 0.4F;

	private Minimap() {
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		AtlasConfig config = AtlasConfig.get();
		if (!config.minimap) return;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		// F1 hides the HUD; the game notes it on the frame's GUI state before the HUD layers draw.
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null
			|| minecraft.gameRenderer.gameRenderState().guiRenderState.isHudHidden) return;
		AtlasStorage storage = ParchmentAtlas.storage();
		DimensionAtlas atlas = ParchmentAtlas.currentDimension();
		if (storage == null || atlas == null) return;

		int size = AtlasConfig.MINIMAP_SIZES[config.minimapSize];
		int screenW = minecraft.getWindow().getGuiScaledWidth(), screenH = minecraft.getWindow().getGuiScaledHeight();
		boolean left = config.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || config.minimapCorner == AtlasConfig.MinimapCorner.BOTTOM_LEFT;
		boolean top = config.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || config.minimapCorner == AtlasConfig.MinimapCorner.TOP_RIGHT;
		int labelH = config.minimapCoordinates ? LABEL_H : 0;
		int x0 = left ? EDGE : screenW - EDGE - size;
		int y0 = top ? EDGE : screenH - EDGE - size - labelH;
		boolean round = config.minimapShape == AtlasConfig.MinimapShape.CIRCLE;

		float partial = delta.getGameTimeDeltaPartialTick(false);
		double px = Mth.lerp(partial, player.xo, player.getX());
		double pz = Mth.lerp(partial, player.zo, player.getZ());
		double blocksPerPixel = AtlasConfig.MINIMAP_ZOOMS[config.minimapZoom];
		View view = new View(x0, y0, size, round, px, pz, blocksPerPixel);

		drawPaper(g, view);
		drawTiles(g, view, atlas);
		drawMarkers(g, view, storage, ParchmentAtlas.dimensionId(minecraft.level));
		drawPlayer(g, view, player.getYRot());
		drawFrame(g, view);
		if (config.minimapCoordinates) {
			String text = Mth.floor(player.getX()) + ", " + Mth.floor(player.getY()) + ", " + Mth.floor(player.getZ());
			int w = minecraft.font.width(text);
			int lx = x0 + (size - w) / 2, ly = y0 + size + 2;
			g.fill(lx - 3, ly - 1, lx + w + 3, ly + LABEL_H - 2, Theme.labelBacking());
			g.text(minecraft.font, Component.literal(text), lx, ly, Theme.ink(), false);
		}
	}

	/**
	 * Where the minimap is and what it shows.
	 *
	 * @param blocksPerPixel world blocks per GUI pixel
	 */
	record View(int x0, int y0, int size, boolean round, double centerX, double centerZ, double blocksPerPixel) {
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

		/** Half the width of a round map at a height (screen y), or -1 above or below it. */
		double halfWidth(double sy) {
			double dy = sy - cy();
			double r = radius();
			return Math.abs(dy) >= r ? -1 : Math.sqrt(r * r - dy * dy);
		}
	}

	private static void drawPaper(GuiGraphicsExtractor g, View v) {
		int paper = Theme.panel() | 0xFF000000;
		if (!v.round()) {
			g.fill(v.x0(), v.y0(), v.x0() + v.size(), v.y0() + v.size(), paper);
			return;
		}
		for (int y = 0; y < v.size(); y++) {
			double hw = v.halfWidth(v.y0() + y + 0.5);
			if (hw <= 0) continue;
			g.fill((int) Math.round(v.cx() - hw), v.y0() + y, (int) Math.round(v.cx() + hw), v.y0() + y + 1, paper);
		}
	}

	/**
	 * The map art from the atlas's region cache. Zoom levels are picked so one image pixel is one or two GUI pixels,
	 * which lets a round map be cut into whole image rows: each row of each region is one quad as wide as the circle
	 * is at that height, all of a region's rows drawn together so they batch into one draw.
	 */
	private static void drawTiles(GuiGraphicsExtractor g, View v, DimensionAtlas atlas) {
		MapTileCache cache = ParchmentAtlas.mapCache(atlas);
		cache.beginFrame();
		int step = Math.max(1, (int) v.blocksPerPixel());
		float pixelsPerTexel = (float) (step / v.blocksPerPixel());
		int regionBlocks = RegionPainter.REGION_TILES * step * 16;
		int size = RegionPainter.REGION_PX;
		double reach = v.radius() * v.blocksPerPixel();
		int minRX = Math.floorDiv(Mth.floor(v.centerX() - reach), regionBlocks), maxRX = Math.floorDiv(Mth.floor(v.centerX() + reach), regionBlocks);
		int minRZ = Math.floorDiv(Mth.floor(v.centerZ() - reach), regionBlocks), maxRZ = Math.floorDiv(Mth.floor(v.centerZ() + reach), regionBlocks);
		if (!v.round()) g.enableScissor(v.x0(), v.y0(), v.x0() + v.size(), v.y0() + v.size());
		for (int rz = minRZ; rz <= maxRZ; rz++) {
			for (int rx = minRX; rx <= maxRX; rx++) {
				Identifier texture = cache.get(step, rx, rz);
				if (texture == null) continue;
				float left = (float) v.screenX((double) rx * regionBlocks);
				float top = (float) v.screenY((double) rz * regionBlocks);
				g.pose().pushMatrix();
				g.pose().translate(left, top);
				g.pose().scale(pixelsPerTexel, pixelsPerTexel);
				if (!v.round()) {
					g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, size, size, size, size);
				} else {
					for (int row = 0; row < size; row++) {
						double hw = v.halfWidth(top + (row + 0.5) * pixelsPerTexel);
						if (hw <= 0) continue;
						int u0 = Math.max(0, (int) Math.ceil((v.cx() - hw - left) / pixelsPerTexel));
						int u1 = Math.min(size, (int) Math.floor((v.cx() + hw - left) / pixelsPerTexel));
						if (u1 <= u0) continue;
						g.blit(RenderPipelines.GUI_TEXTURED, texture, u0, row, u0, row, u1 - u0, 1, size, size);
					}
				}
				g.pose().popMatrix();
			}
		}
		if (!v.round()) g.disableScissor();
	}

	private static void drawMarkers(GuiGraphicsExtractor g, View v, AtlasStorage storage, Identifier dimension) {
		for (Marker m : storage.getMarkers(dimension)) {
			double sx = v.screenX(m.x() + 0.5), sy = v.screenY(m.z() + 0.5);
			if (!v.contains(sx, sy, 4)) continue;
			MarkerTextures.get(m.icon()).draw(g, (float) sx, (float) sy, MARKER_SCALE * AtlasConfig.get().markerSize.factor, m.colored(), 1.0F);
		}
	}

	private static void drawPlayer(GuiGraphicsExtractor g, View v, float yaw) {
		g.pose().pushMatrix();
		g.pose().translate((float) v.cx(), (float) v.cy());
		g.pose().rotate((float) Math.toRadians(180 + yaw));
		g.pose().translate(-3.5F, -4.0F);
		g.blit(RenderPipelines.GUI_TEXTURED, PLAYER, 0, 0, 0.0F, 0.0F, 7, 8, 7, 8);
		g.pose().popMatrix();
	}

	/** A one-pixel border (a ring on a round map) and a small N at the top. */
	private static void drawFrame(GuiGraphicsExtractor g, View v) {
		int border = Theme.panelBorder();
		if (!v.round()) {
			int x0 = v.x0(), y0 = v.y0(), x1 = x0 + v.size(), y1 = y0 + v.size();
			g.fill(x0 - 1, y0 - 1, x1 + 1, y0, border);
			g.fill(x0 - 1, y1, x1 + 1, y1 + 1, border);
			g.fill(x0 - 1, y0, x0, y1, border);
			g.fill(x1, y0, x1 + 1, y1, border);
		} else {
			double outer = v.radius() + 1, inner = v.radius() - 0.5;
			for (int y = -1; y <= v.size(); y++) {
				double dy = v.y0() + y + 0.5 - v.cy();
				if (Math.abs(dy) >= outer) continue;
				double ho = Math.sqrt(outer * outer - dy * dy);
				double hi = Math.abs(dy) < inner ? Math.sqrt(inner * inner - dy * dy) : 0;
				int lo = (int) Math.round(v.cx() - ho), li = (int) Math.round(v.cx() - hi);
				int ri = (int) Math.round(v.cx() + hi), ro = (int) Math.round(v.cx() + ho);
				int yy = v.y0() + y;
				if (hi == 0) {
					g.fill(lo, yy, ro, yy + 1, border);
					continue;
				}
				g.fill(lo, yy, Math.max(li, lo + 1), yy + 1, border);
				g.fill(Math.min(ri, ro - 1), yy, ro, yy + 1, border);
			}
		}
		Minecraft minecraft = Minecraft.getInstance();
		int nx = (int) Math.round(v.cx()) - minecraft.font.width("N") / 2;
		int ny = v.y0() + 2;
		g.fill(nx - 2, ny - 1, nx + minecraft.font.width("N") + 2, ny + 9, Theme.labelBacking());
		g.text(minecraft.font, Component.literal("N"), nx, ny, Theme.ink(), false);
	}
}
