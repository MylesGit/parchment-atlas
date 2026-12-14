package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.AtlasSession;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.BiomeFinder;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Trails;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * What the atlas draws on the map page by world position, under the markers: the explored map itself, the portal
 * overlay, the hovered biome's shading and your trails. Everything is placed through one {@link MapView}, so it all
 * moves together.
 */
final class MapArt {
	/** How opaque the Overworld map is drawn over the Nether map. */
	private static final int PORTAL_OVERLAY_ALPHA = 0x5A;
	/** The explored Nether on the Overworld map: a purple area (the portal bookmark's color) with a stronger edge. */
	private static final int NETHER_AREA_FILL = 0x388932B8, NETHER_AREA_EDGE = 0xB06A1F96;

	/** The order regions are visited in (see {@link #centerFirstOrder}), kept while the number that fit stays the same. */
	private int @Nullable [] regionOrder;
	private int regionOrderColumns, regionOrderRows;

	/**
	 * Draws the explored map from cached region textures (see {@link MapTileCache}): one quad per 16x16-tile region,
	 * so the cost per frame stays small no matter how far out you zoom.
	 */
	void drawTiles(GuiGraphicsExtractor g, MapView view, DimensionAtlas atlas, int chunksPerTile, int tilePixels) {
		AtlasSession session = ParchmentAtlas.session();
		if (session == null) return;
		MapTileCache tileCache = session.mapCache(atlas);
		tileCache.beginFrame();
		int step = chunksPerTile;
		int regionBlocks = RegionPainter.REGION_TILES * step * 16;
		int minRegionX = Math.floorDiv(Mth.floor(view.bookToWorldX(view.left())), regionBlocks);
		int minRegionZ = Math.floorDiv(Mth.floor(view.bookToWorldZ(view.top())), regionBlocks);
		int maxRegionX = Math.floorDiv(Mth.floor(view.bookToWorldX(view.right())), regionBlocks);
		int maxRegionZ = Math.floorDiv(Mth.floor(view.bookToWorldZ(view.bottom())), regionBlocks);

		// Regions are laid out from one origin at whole-pixel spacing, so they meet without seams. The origin isn't
		// rounded here: worldToBookX already keeps the view on whole screen pixels, and rounding again would let the
		// art step away from the markers while panning.
		int regionPixels = RegionPainter.REGION_TILES * tilePixels;
		float originX = (float) view.worldToBookX((double) minRegionX * regionBlocks);
		float originY = (float) view.worldToBookY((double) minRegionZ * regionBlocks);
		float scale = regionPixels / (float) RegionPainter.REGION_PX;
		int size = RegionPainter.REGION_PX;
		// Visit regions nearest the center first, so the middle of the map is painted first after zooming.
		// The visiting order only depends on how many regions fit, so it is rebuilt only when that changes.
		int columns = maxRegionX - minRegionX + 1, rows = maxRegionZ - minRegionZ + 1;
		if (regionOrder == null || regionOrderColumns != columns || regionOrderRows != rows) {
			regionOrder = centerFirstOrder(columns, rows);
			regionOrderColumns = columns;
			regionOrderRows = rows;
		}
		for (int i = 0; i < regionOrder.length; i += 2) {
			int ox = regionOrder[i], oz = regionOrder[i + 1];
			Identifier texture = tileCache.get(step, minRegionX + ox, minRegionZ + oz);
			if (texture == null) continue;
			g.pose().pushMatrix();
			g.pose().translate(originX + ox * regionPixels, originY + oz * regionPixels);
			g.pose().scale(scale, scale);
			g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, size, size, size, size);
			g.pose().popMatrix();
		}
	}

	/**
	 * The other dimension at its 8:1 scale (see {@link PortalOverlay}). On the Nether map, the Overworld's map art,
	 * faint, from its own region cache at whichever zoom step gives about one image pixel per screen pixel. On the
	 * Overworld map, where the Nether's art would be magnified 8x into blur, just its explored area.
	 */
	static void drawPortalOverlay(GuiGraphicsExtractor g, MapView view, AtlasStorage storage, Identifier dimension) {
		Identifier partner = PortalOverlay.partner(dimension);
		if (partner == null) return;
		DimensionAtlas other = storage.getDimension(partner);
		if (other.size() == 0) return;
		if (PortalOverlay.factor(dimension) > 1) {
			drawPartnerArea(g, view, other, PortalOverlay.factor(dimension));
			return;
		}
		AtlasSession session = ParchmentAtlas.session();
		if (session == null) return;
		MapTileCache cache = session.overlayCache(other);
		cache.beginFrame();
		double factor = PortalOverlay.factor(dimension);
		double partnerPixelsPerBlock = view.pixelsPerBlock() * factor;
		// The visible area, in the other dimension's block coordinates.
		double x0 = view.bookToWorldX(view.left()) / factor, x1 = view.bookToWorldX(view.right()) / factor;
		double z0 = view.bookToWorldZ(view.top()) / factor, z1 = view.bookToWorldZ(view.bottom()) / factor;
		int step = PortalOverlay.step(partnerPixelsPerBlock);
		int regionBlocks, minRX, minRZ, maxRX, maxRZ;
		while (true) {
			regionBlocks = RegionPainter.REGION_TILES * step * 16;
			minRX = Math.floorDiv(Mth.floor(x0), regionBlocks);
			maxRX = Math.floorDiv(Mth.floor(x1), regionBlocks);
			minRZ = Math.floorDiv(Mth.floor(z0), regionBlocks);
			maxRZ = Math.floorDiv(Mth.floor(z1), regionBlocks);
			long count = (long) (maxRX - minRX + 1) * (maxRZ - minRZ + 1);
			if (count <= PortalOverlay.MAX_REGIONS || step >= 16) break;
			step *= 2;
		}
		int color = ARGB.color(PORTAL_OVERLAY_ALPHA, 0xFF, 0xFF, 0xFF);
		int size = RegionPainter.REGION_PX;
		for (int rz = minRZ; rz <= maxRZ; rz++) {
			for (int rx = minRX; rx <= maxRX; rx++) {
				Identifier texture = cache.get(step, rx, rz);
				if (texture == null) continue;
				// Edges from shared positions, so neighboring regions meet without seams. Not rounded, so the faint art
				// moves with the map and its markers rather than in steps of its own.
				float left = (float) view.worldToBookX((double) rx * regionBlocks * factor);
				float right = (float) view.worldToBookX((double) (rx + 1) * regionBlocks * factor);
				float top = (float) view.worldToBookY((double) rz * regionBlocks * factor);
				float bottom = (float) view.worldToBookY((double) (rz + 1) * regionBlocks * factor);
				if (right <= left || bottom <= top) continue;
				g.pose().pushMatrix();
				g.pose().translate(left, top);
				g.pose().scale((right - left) / (float) size, (bottom - top) / (float) size);
				g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, size, size, size, size, color);
				g.pose().popMatrix();
			}
		}
	}

	/** The other dimension's explored chunks as a flat area with an edge where exploration stops. */
	private static void drawPartnerArea(GuiGraphicsExtractor g, MapView view, DimensionAtlas other, double factor) {
		int minCX = Math.floorDiv(Mth.floor(view.bookToWorldX(view.left()) / factor), 16), maxCX = Math.floorDiv(Mth.floor(view.bookToWorldX(view.right()) / factor), 16);
		int minCZ = Math.floorDiv(Mth.floor(view.bookToWorldZ(view.top()) / factor), 16), maxCZ = Math.floorDiv(Mth.floor(view.bookToWorldZ(view.bottom()) / factor), 16);
		float gridX = view.gridX(), gridY = view.gridY();
		g.pose().pushMatrix();
		g.pose().translate(gridX, gridY);
		for (int cz = minCZ; cz <= maxCZ; cz++) {
			int top = (int) Math.round(view.worldToBookY(cz * 16 * factor) - gridY), bottom = (int) Math.round(view.worldToBookY((cz + 1) * 16 * factor) - gridY);
			for (int cx = minCX; cx <= maxCX; cx++) {
				if (other.get(cx, cz) == null) continue;
				int left = (int) Math.round(view.worldToBookX(cx * 16 * factor) - gridX), right = (int) Math.round(view.worldToBookX((cx + 1) * 16 * factor) - gridX);
				g.fill(left, top, right, bottom, NETHER_AREA_FILL);
				if (other.get(cx - 1, cz) == null) g.fill(left, top, left + 1, bottom, NETHER_AREA_EDGE);
				if (other.get(cx + 1, cz) == null) g.fill(right - 1, top, right, bottom, NETHER_AREA_EDGE);
				if (other.get(cx, cz - 1) == null) g.fill(left, top, right, top + 1, NETHER_AREA_EDGE);
				if (other.get(cx, cz + 1) == null) g.fill(left, bottom - 1, right, bottom, NETHER_AREA_EDGE);
			}
		}
		g.pose().popMatrix();
	}

	/** Offsets (x, z pairs) into a columns x rows grid, nearest the center first. */
	private static int[] centerFirstOrder(int columns, int rows) {
		Integer[] cells = new Integer[columns * rows];
		for (int i = 0; i < cells.length; i++) cells[i] = i;
		double cx = (columns - 1) / 2.0, cz = (rows - 1) / 2.0;
		Arrays.sort(cells, Comparator.comparingDouble(c -> Math.hypot(c % columns - cx, c / columns - cz)));
		int[] order = new int[cells.length * 2];
		for (int i = 0; i < cells.length; i++) {
			order[2 * i] = cells[i] % columns;
			order[2 * i + 1] = cells[i] / columns;
		}
		return order;
	}

	/** Shades every explored chunk (or zoomed-out tile) of a biome, for the hovered row in the biome list. */
	static void drawBiomeHighlight(GuiGraphicsExtractor g, MapView view, BiomeFinder finder, Identifier biome, int chunksPerTile) {
		int step = chunksPerTile, shift = Integer.numberOfTrailingZeros(step);
		int minCX = Mth.floor(view.bookToWorldX(view.left())) >> 4, maxCX = Mth.floor(view.bookToWorldX(view.right())) >> 4;
		int minCZ = Mth.floor(view.bookToWorldZ(view.top())) >> 4, maxCZ = Mth.floor(view.bookToWorldZ(view.bottom())) >> 4;
		int color = (Theme.accent() & 0xFFFFFF) | 0x70000000;
		LongOpenHashSet drawn = new LongOpenHashSet();
		int budget = 8000;
		float gridX = view.gridX(), gridY = view.gridY();
		g.pose().pushMatrix();
		g.pose().translate(gridX, gridY);
		areas:
		for (BiomeFinder.Area area : finder.areas(biome)) {
			for (long c : area.chunks()) {
				int cx = (int) (c >> 32), cz = (int) c;
				if (cx < minCX || cx > maxCX || cz < minCZ || cz > maxCZ) continue;
				int tx = cx >> shift, tz = cz >> shift;
				if (!drawn.add(DimensionAtlas.pack(tx, tz))) continue;
				int left = (int) Math.round(view.worldToBookX((double) (tx << shift) * 16) - gridX);
				int right = (int) Math.round(view.worldToBookX((double) ((tx + 1) << shift) * 16) - gridX);
				int top = (int) Math.round(view.worldToBookY((double) (tz << shift) * 16) - gridY);
				int bottom = (int) Math.round(view.worldToBookY((double) ((tz + 1) << shift) * 16) - gridY);
				g.fill(left, top, right, bottom, color);
				if (--budget == 0) break areas;
			}
		}
		g.pose().popMatrix();
	}

	/**
	 * Dashed routes where you've walked in this dimension, with small arrowheads pointing the way you went; older
	 * sessions fainter. The trail reaches back as far as the Trail Length setting allows, measured in blocks walked
	 * from your latest step, and fades out toward that end. Every dash sits on a thin paper halo so the route reads
	 * over forest and water.
	 */
	static void drawTrails(GuiGraphicsExtractor g, MapView view, AtlasStorage storage, Identifier dimension) {
		int setting = AtlasConfig.get().trails;
		if (setting == 0) return;
		int dot = trailWidth(view);
		TrailStrokes.View strokeView = new TrailStrokes.View(view::worldToBookX, view::worldToBookY,
			view.left() - 4, view.top() - 4, view.right() + 4, view.bottom() + 4, dot);
		List<TrailStrokes.Stroke> strokes = TrailStrokes.of(storage.trails().trips(), setting == 1, dimension,
			Trails.reach(AtlasConfig.get().trailLength), strokeView);
		// Halos first, all of them, so no halo covers another line's ink where trails cross.
		int halo = Theme.halo() & 0xFFFFFF, ink = Theme.trail() & 0xFFFFFF;
		for (TrailStrokes.Stroke stroke : strokes) drawStroke(g, stroke, dot, true, halo | (stroke.alpha() * 0xB0 / 255) << 24);
		for (TrailStrokes.Stroke stroke : strokes) drawStroke(g, stroke, dot, false, ink | stroke.alpha() << 24);
	}

	/** Trail line thickness in book pixels: thinner when zoomed far out, where a whole trip shrinks to a few pixels. */
	private static int trailWidth(MapView view) {
		return view.pixelsPerBlock() >= 0.5 ? 2 : 1;
	}

	private static void drawStroke(GuiGraphicsExtractor g, TrailStrokes.Stroke stroke, int dot, boolean halo, int color) {
		int length = Math.max(1, Math.round(stroke.length()));
		g.pose().pushMatrix();
		g.pose().translate(stroke.x(), stroke.y());
		g.pose().rotate(stroke.angle());
		g.pose().translate(0, -dot / 2.0F);
		if (halo) g.fill(-1, -1, length + 1, dot + 1, color);
		else g.fill(0, 0, length, dot, color);
		g.pose().popMatrix();
	}
}
