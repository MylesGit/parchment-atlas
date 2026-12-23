package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.Trails;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.render.RegionArt;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The setup guide's pictures: small maps of made-up country ({@link SampleMap}), drawn with the settings as they are
 * now by the same code as the real thing, so every setting beside a picture changes something in it. Close it when the
 * guide goes.
 */
final class SetupPreviews implements AutoCloseable {
	/** The frame round a picture: a line of ink, a line of paper. */
	private static final int FRAME = 2;
	private static final Identifier SAMPLE = ParchmentAtlas.id("setup_sample");
	/** Marker icons are drawn at this fraction of their texture size, as on the atlas up close. */
	private static final float MARKER_SCALE = 0.75F;

	private final Font font;
	private final SampleMap country = SampleMap.whole();
	/** The Page's sample, mapped only up to a torn edge in view, and the preview width that was worked out for. */
	private @Nullable SampleMap edge;
	private int edgeWidth;
	private final Trails walks = walks();
	private final Map<AtlasConfig.MinimapShape, MinimapArt> minimaps = new EnumMap<>(AtlasConfig.MinimapShape.class);

	SetupPreviews(Font font) {
		this.font = font;
	}

	/** A framed picture's drawing, in its own pixels: (0, 0) is its top-left corner. */
	@FunctionalInterface
	private interface Picture {
		void draw(int w, int h);
	}

	private static void framed(GuiGraphicsExtractor g, int x, int y, int w, int h, int border, Picture picture) {
		g.fill(x, y, x + w, y + h, border);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Theme.halo());
		g.enableScissor(x + FRAME, y + FRAME, x + w - FRAME, y + h - FRAME);
		g.pose().pushMatrix();
		g.pose().translate(x + FRAME, y + FRAME);
		try {
			picture.draw(w - 2 * FRAME, h - 2 * FRAME);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Error drawing a setup preview", e);
		}
		g.pose().popMatrix();
		g.disableScissor();
	}

	/** A view centered on a block of the sample; the picture's corner is at ({@code x}, {@code y}) on screen. */
	private static MapView view(int w, int h, double centerX, double centerZ, double pixelsPerBlock, int x, int y) {
		return MapView.of(0, 0, w, h, centerX, centerZ, pixelsPerBlock, x + FRAME, y + FRAME, 1.0, guiScale());
	}

	private static double guiScale() {
		return Minecraft.getInstance().getWindow().getGuiScale();
	}

	// ---- paper and map colors ----------------------------------------------------------------------------------------

	/** A stretch of coast on one kind of paper, in ink or in biome colors. */
	void drawCoast(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean dark, boolean colors, int border) {
		framed(g, x, y, w, h, border, (iw, ih) ->
			country.draw(g, view(iw, ih, 368, 328, 1, x, y), new RegionArt.Style(colors, AtlasConfig.get().biomeBlend, dark, false)));
	}

	// ---- the page ----------------------------------------------------------------------------------------------------

	/** The world position of the coordinates shown along The Page's edges. */
	private static final int TICK = 300;

	/** Everything on The Page: the fold, the torn edge, coordinates, the scale bar, a name and your arrow. */
	void drawPage(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		AtlasConfig c = AtlasConfig.get();
		framed(g, x, y, w, h, Theme.ink(), (iw, ih) -> {
			// The numbers along the edges keep clear of the corners, so the sample is moved to bring one into view.
			boolean narrow = w < SetupLayout.NARROW;
			SetupSamples.Page at = SetupSamples.page(iw, ih, narrow);
			int left = TICK - at.tick(), top = TICK - 24;
			MapView view = view(iw, ih, left + iw / 2.0, top + ih / 2.0, 1, x, y);
			edge(iw, left, narrow).draw(g, view, RegionArt.Style.current());
			// The fold of a book whose middle is the picture's; its other shading falls outside.
			if (c.bookCrease) BookRenderer.drawShade(g, -60, -40, iw + 120, ih + 80);
			if (c.edgeCoordinates) MapFurniture.drawEdgeTicks(g, font, view, 0);
			drawMarker(g, "custom/house", sample("home"), at.homeX(), at.homeY(), 1, true);
			if (c.showPlayer) PlayerArrow.draw(g, at.arrowX(), at.arrowY(), 112.5F, 1.0F, 0xFF);
			if (c.showScaleBar) MapFurniture.drawScaleBar(g, font, view, at.bar());
		});
	}

	/** The sample mapped from the left up to about four fifths of a picture this wide, with a step in the edge where there's room. */
	private SampleMap edge(int w, int left, boolean narrow) {
		if (edge == null || edgeWidth != w) {
			if (edge != null) edge.close();
			int last = Math.round((left + w * 0.8F) / 16), step = narrow ? 0 : 1, stepZ = (TICK - 24) / 16 + 2;
			edge = new SampleMap((cx, cz) -> cx < last + (cz >= stepZ ? step : 0));
			edgeWidth = w;
		}
		return edge;
	}

	// ---- markers and trails ------------------------------------------------------------------------------------------

	/** The block in the middle of the Markers picture. */
	private static final int MARKERS_X = 384, MARKERS_Z = 432;
	/** Where the sample's latest walk starts and ends, in blocks from the middle, and its length for each block it goes east. */
	private static final int WALK_WEST = 66, WALK_EAST = 42;
	private static final double WINDING = 1.09;
	/** How much of the walk in view each Trail Length shows; Unlimited shows it all. */
	private static final double[] SHOWN = {0.4, 0.65, 0.9};

	/**
	 * Two named markers, where you died and where you've walked. With names shown only when zoomed in it's zoomed in,
	 * and says so in its corner.
	 */
	void drawMarkers(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		AtlasConfig c = AtlasConfig.get();
		framed(g, x, y, w, h, Theme.ink(), (iw, ih) -> {
			int zoom = c.markerLabels == 1 ? 2 : 1, spread = SetupSamples.markerSpread(iw, ih, zoom);
			MapView view = view(iw, ih, MARKERS_X, MARKERS_Z, zoom, x, y), places = view(iw, ih, MARKERS_X, MARKERS_Z, spread, x, y);
			RegionArt.Style style = RegionArt.Style.current();
			country.draw(g, view, new RegionArt.Style(style.colors(), style.blend(), style.dark(), false));
			if (c.trails != 0) MapArt.drawTrails(g, places, shownWalks(c.trails == 1), reach(c.trailLength, iw / (double) spread));
			float size = c.markerSize.factor;
			if (c.deathMarkers == AtlasConfig.DeathMarkers.ALL) {
				drawMarker(g, "custom/skull", null, places.worldToBookX(MARKERS_X - 39), places.worldToBookY(MARKERS_Z + 7), size, false);
				drawMarker(g, "custom/skull", null, places.worldToBookX(MARKERS_X + 38), places.worldToBookY(MARKERS_Z - 7), size, false);
			}
			if (c.deathMarkers != AtlasConfig.DeathMarkers.OFF) {
				drawMarker(g, "custom/skull", null, places.worldToBookX(MARKERS_X), places.worldToBookY(MARKERS_Z - 7), size, false);
			}
			boolean names = c.markerLabels != 0;
			drawMarker(g, "custom/tent", sample("camp"), places.worldToBookX(MARKERS_X - 25), places.worldToBookY(MARKERS_Z - 6), size, names);
			drawMarker(g, "custom/pickaxe", sample("mine"), places.worldToBookX(MARKERS_X + 25), places.worldToBookY(MARKERS_Z + 1), size, names);
			String zoomed = MapText.zoomLabel(zoom);
			int zw = font.width(zoomed);
			g.fill(iw - zw - 4, 0, iw, 10, Theme.labelBacking());
			g.text(font, zoomed, iw - zw - 2, 1, Theme.inkSoft(), false);
		});
	}

	/**
	 * How far back the sample's trails reach for a Trail Length: the real lengths on the scale of a picture
	 * {@code blocksWide} wide, so that each one ends somewhere else in it.
	 */
	static double reach(int trailLength, double blocksWide) {
		if (trailLength >= SHOWN.length) return Double.POSITIVE_INFINITY;
		double half = blocksWide / 2, pastTheEdge = Math.max(0, WALK_EAST - half);
		double inView = Math.min(WALK_EAST, half) + Math.min(WALK_WEST, half);
		return WINDING * (pastTheEdge + SHOWN[Math.max(0, trailLength)] * inView);
	}

	/** A sample marker's name. */
	private static String sample(String name) {
		return Component.translatable("gui.parchment_atlas.setup.sample." + name).getString();
	}

	private void drawMarker(GuiGraphicsExtractor g, String icon, @Nullable String name, double x, double y, float size, boolean named) {
		MarkerTexture texture = MarkerTextures.get(ParchmentAtlas.id(icon));
		float scale = MARKER_SCALE * size;
		texture.drawHalo(g, (float) x, (float) y, scale, false, Theme.halo() & 0xFFFFFF | MarkerLook.HALO_ALPHA << 24);
		texture.draw(g, (float) x, (float) y, scale, false, 1.0F);
		if (named && name != null) MapFurniture.drawLabel(g, font, name, x, (int) Math.round(y + 10 * scale + 1), true, Theme.ink());
	}

	/** Three sessions' walks past the sample's markers, the latest last. */
	private static Trails walks() {
		int[][][] sessions = {
			{{-44, -4}, {-28, 2}, {-8, -1}, {10, 1}, {30, -4}, {46, -1}},
			{{-46, 12}, {-24, 7}, {-4, 11}, {16, 9}, {44, 12}},
			{{-WALK_WEST, 4}, {-50, 10}, {-34, 8}, {-18, 10}, {-6, 3}, {6, 1}, {14, 9}, {30, 10}, {WALK_EAST, 2}},
		};
		Trails trails = new Trails();
		for (int[][] session : sessions) {
			trails = trails.copy(); // recording into a copy starts a new session
			for (int[] at : session) trails.record(SAMPLE, MARKERS_X + at[0], MARKERS_Z + at[1]);
		}
		return trails;
	}

	/**
	 * The walks the picture shows. Each counts as walked back from its own end: older sessions only start where the
	 * latest one stops, and a picture this small would show none of them.
	 */
	private List<Trails.Shown> shownWalks(boolean latestOnly) {
		List<Trails.Shown> shown = new ArrayList<>();
		for (Trails.Shown walk : walks.shown(SAMPLE, latestOnly, Double.POSITIVE_INFINITY)) {
			shown.add(new Trails.Shown(walk.line(), walk.alpha(), 0));
		}
		return shown;
	}

	// ---- minimap -----------------------------------------------------------------------------------------------------

	private static final int LEATHER = 0xFF5F2513, GOLD = 0xFFE9C77B;
	/** Which way you face in the picture: north-east, so a map that turns with you is turned. */
	private static final float YAW = -140;
	/** The block in the middle of the minimap: well inside its region at every zoom. */
	private static final int MINIMAP_X = 648, MINIMAP_Z = 584;

	/** The game's view, hills on the horizon, with the minimap as it's set up in this shape, or without it for null. */
	void drawMinimap(GuiGraphicsExtractor g, int x, int y, int w, int h, AtlasConfig.@Nullable MinimapShape shape, int border) {
		framed(g, x, y, w, h, border, (iw, ih) -> {
			for (int i = 0; i < iw; i++) {
				int hill = (int) Math.round(ih * (0.74 - 0.09 * Math.sin(i * 0.2) - 0.07 * Math.sin(i * 0.083 + 1)));
				g.fill(i, hill, i + 1, hill + 1, Ink.faint(0x90));
				g.fill(i, hill + 1, i + 1, ih, Ink.faint(0x18));
			}
			if (shape != null) drawMinimap(g, iw, ih, x + FRAME, y + FRAME, shape);
		});
	}

	private void drawMinimap(GuiGraphicsExtractor g, int w, int h, int screenX, int screenY, AtlasConfig.MinimapShape shape) {
		AtlasConfig c = AtlasConfig.get();
		boolean left = c.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || c.minimapCorner == AtlasConfig.MinimapCorner.BOTTOM_LEFT;
		boolean top = c.minimapCorner == AtlasConfig.MinimapCorner.TOP_LEFT || c.minimapCorner == AtlasConfig.MinimapCorner.TOP_RIGHT;
		SetupSamples.Spot at = SetupSamples.minimap(w, h, c.minimapSize, left, top, c.minimapCoordinates);
		int x0 = at.x(), y0 = at.y(), size = at.size();
		boolean round = shape == AtlasConfig.MinimapShape.CIRCLE;
		boolean turns = c.minimapRotate && !VanillaOptions.reduceMotion();
		int gs = Math.max(1, (int) Math.round(guiScale()));
		Minimap.View view = new Minimap.View(x0, y0, size, round, MINIMAP_X, MINIMAP_Z, AtlasConfig.MINIMAP_ZOOMS[c.minimapZoom], gs,
			turns ? Math.PI - Math.toRadians(YAW) : 0);
		for (int row = y0 - 1; row <= y0 + size; row++) {
			int[] rim = round ? view.chord(size / 2.0 + 1, row) : new int[] {x0 - 1, x0 + size + 1};
			if (rim != null) g.fill(rim[0], row, rim[1], row + 1, LEATHER);
		}
		minimaps.computeIfAbsent(shape, MinimapArt::new).draw(g, view, country);
		PlayerArrow.draw(g, x0 + size / 2.0F, y0 + size / 2.0F, turns ? 180 : YAW, 0.6F, 0xFF);
		if (c.minimapCoordinates) {
			// The coordinates plate, too small to read: gold marks on leather.
			int marks = size < 12 ? 2 : 3, half = 1 + 2 * marks, px = x0 + size / 2 - half, py = y0 + size + 2;
			g.fill(px, py, px + 2 * half, py + 3, LEATHER);
			for (int i = 0; i < marks; i++) g.fill(px + 2 + 4 * i, py + 1, px + 4 + 4 * i, py + 2, GOLD);
		}
	}

	/** One shape's map, put together and cut out by the minimap's own {@link MinimapCanvas}, and again when it changes. */
	private static final class MinimapArt {
		private final Identifier id;
		private @Nullable Object shown;

		MinimapArt(AtlasConfig.MinimapShape shape) {
			id = ParchmentAtlas.id("setup_minimap/" + shape.name().toLowerCase(Locale.ROOT));
		}

		void draw(GuiGraphicsExtractor g, Minimap.View v, SampleMap country) {
			int step = Math.max(1, (int) v.blocksPerPixel()), regionBlocks = RegionPainter.REGION_TILES * step * 16;
			int rx = Math.floorDiv((int) v.centerX(), regionBlocks), rz = Math.floorDiv((int) v.centerZ(), regionBlocks);
			int[] region = country.pixels(step, rx, rz, RegionArt.Style.current());
			List<Object> look = Arrays.asList(v, region, Theme.dark());
			if (!look.equals(shown)) {
				int size = v.size() * v.gs();
				int[] pixels = new int[size * size];
				int originX = (int) Math.round(v.screenX((double) rx * regionBlocks) * v.gs()) - v.x0() * v.gs();
				int originY = (int) Math.round(v.screenY((double) rz * regionBlocks) * v.gs()) - v.y0() * v.gs();
				int scale = (int) Math.round(step / v.blocksPerPixel() * v.gs());
				MinimapCanvas.paint(pixels, v, new int[][] {region}, 1, originX, originY, scale, Theme.panel() | 0xFF000000, v.turn());
				NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
				Pixels.write(image, pixels);
				GuiTexture.register(id, image);
				shown = look;
			}
			GuiTexture.blit(g, id, v.x0(), v.y0(), 0.0F, 0.0F, v.size(), v.size(), v.size(), v.size());
		}

		void release() {
			if (shown != null) GuiTexture.release(id);
			shown = null;
		}
	}

	@Override
	public void close() {
		country.close();
		if (edge != null) edge.close();
		edge = null;
		for (MinimapArt art : minimaps.values()) art.release();
	}
}
