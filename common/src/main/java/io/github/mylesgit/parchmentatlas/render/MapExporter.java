package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.BackgroundWork;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.gui.BookRenderer;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Trails;
import io.github.mylesgit.parchmentatlas.gui.IconOutline;
import io.github.mylesgit.parchmentatlas.gui.MapLettering;
import io.github.mylesgit.parchmentatlas.gui.MarkerLook;
import io.github.mylesgit.parchmentatlas.gui.MapText;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/**
 * Saves the whole explored map of a dimension as a PNG: parchment background, hand-drawn tiles, markers and the
 * player's position. The game data is copied on the main thread (a few tens of milliseconds for a big map) and the
 * image is painted and written on a background thread. Very large maps are drawn with several chunks per tile so the
 * image stays at most {@value #MAX_SIDE} pixels on a side.
 */
public final class MapExporter {
	public static final int MAX_SIDE = 4096;
	private static final int MARGIN = 24;
	/** Regions painted side by side before they're put into the image, 256 KiB each. */
	private static final int PAINTED_AT_ONCE = 16;
	private static final float MARKER_SCALE = 1.0F;
	private static final Identifier PLAYER = ParchmentAtlas.id("textures/gui/player_ink.png");
	private static final Identifier PLAYER_HALO = ParchmentAtlas.id("textures/gui/player_halo.png");
	private static final Identifier COMPASS_ROSE = ParchmentAtlas.id("textures/gui/compass_rose.png");
	/** Image pixels per texture pixel for the player arrow and the compass rose, so they read on a big image. */
	private static final int ICON_SCALE = 2;
	private static volatile boolean running;

	/** Where the export ended up, or why it failed. */
	public record Result(@Nullable Path file, int width, int height, @Nullable String error) {
	}

	private MapExporter() {
	}

	public static boolean isRunning() {
		return running;
	}

	/**
	 * Starts an export; {@code done} is called on the main thread when finished. Returns false if there's nothing to
	 * export or an export is already running. {@code area} ({minChunkX, minChunkZ, maxChunkX, maxChunkZ}) exports
	 * just that part, e.g. what's on screen; null exports everything explored.
	 */
	public static boolean start(DimensionAtlas atlas, List<Marker> markers, Identifier dimension, Path folder,
	                            double playerX, double playerZ, float playerYaw, boolean playerHere, int @Nullable [] area,
	                            Consumer<Result> done) {
		int[] bounds = area != null ? area : atlas.bounds();
		if (bounds == null || running) return false;
		running = true;

		// Pick the finest scale that fits: 16 px per tile, step chunks per tile, a power of two.
		int widthChunks = bounds[2] - bounds[0] + 1, heightChunks = bounds[3] - bounds[1] + 1;
		int step = 1;
		while ((Math.max(widthChunks, heightChunks) / step + 1) * RegionPainter.TILE_PX + 2 * MARGIN > MAX_SIDE && step < 1024) step *= 2;
		int span = RegionPainter.REGION_TILES * step;
		int minRX = Math.floorDiv(bounds[0], span), minRZ = Math.floorDiv(bounds[1], span);
		int maxRX = Math.floorDiv(bounds[2], span), maxRZ = Math.floorDiv(bounds[3], span);

		// Copy everything the background thread needs.
		RegionArt.Style style = RegionArt.Style.current();
		List<RegionArt.Job> regions = new ArrayList<>();
		for (int rz = minRZ; rz <= maxRZ; rz++) {
			for (int rx = minRX; rx <= maxRX; rx++) {
				RegionArt.Job job = RegionArt.capture(atlas, rx, rz, step, style);
				if (job != null) regions.add(job);
			}
		}
		List<Marker> markerCopy = List.copyOf(markers);
		Map<Identifier, BufferedImage> images = new HashMap<>();
		for (Marker m : markerCopy) {
			MarkerTexture t = MarkerTextures.get(m.icon());
			images.computeIfAbsent(t.texture(), MapExporter::readImage);
			if (m.colored() && t.hasColored()) images.computeIfAbsent(t.colored(), MapExporter::readImage);
		}
		BufferedImage parchment = readImage(BookRenderer.BOOK_R);
		BufferedImage playerIcon = readImage(PLAYER);
		BufferedImage playerHalo = readImage(PLAYER_HALO);
		BufferedImage rose = readImage(COMPASS_ROSE);
		int halo = Theme.halo();
		int soft = Theme.inkSoft();
		boolean ticks = AtlasConfig.get().edgeCoordinates;
		List<Route> routes = routes(dimension);
		int trailRgb = Theme.trail() & 0xFFFFFF;
		Map<Identifier, MarkerTexture> markerTextures = new HashMap<>();
		for (Marker m : markerCopy) markerTextures.put(m.icon(), MarkerTextures.get(m.icon()));
		String fileName = dimension.getPath().replace('/', '_') + (area != null ? "_view" : "") + "_"
			+ LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".png";
		int finalStep = step;
		boolean dark = style.dark();
		boolean sky = BiomeColors.skyBackdrop(dimension, style.colors(), dark);
		int border = Theme.ink();
		int badgePaper = BookRenderer.plainPaper();

		BackgroundWork.EXPORTER.execute(() -> {
			Result result;
			try {
				// Crop the region grid to the explored area plus a margin.
				double pixelsPerBlock = RegionPainter.TILE_PX / (16.0 * finalStep);
				int originChunkX = minRX * span, originChunkZ = minRZ * span;
				int cropX = (int) Math.floor((bounds[0] - originChunkX) * 16 * pixelsPerBlock) - MARGIN;
				int cropZ = (int) Math.floor((bounds[1] - originChunkZ) * 16 * pixelsPerBlock) - MARGIN;
				int width = (int) Math.ceil(widthChunks * 16 * pixelsPerBlock) + 2 * MARGIN;
				int height = (int) Math.ceil(heightChunks * 16 * pixelsPerBlock) + 2 * MARGIN;
				BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = out.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
				drawParchment(g, sky ? null : parchment, width, height, dark, border, sky);

				for (int from = 0; from < regions.size(); from += PAINTED_AT_ONCE) {
					List<RegionArt.Job> batch = regions.subList(from, Math.min(regions.size(), from + PAINTED_AT_ONCE));
					List<Future<int[]>> painted = new ArrayList<>();
					for (RegionArt.Job job : batch) painted.add(BackgroundWork.PAINTERS.submit(job::paint));
					for (int i = 0; i < batch.size(); i++) {
						RegionArt.Job job = batch.get(i);
						int[] pixels = painted.get(i).get();
						if (pixels == null) continue;
						BufferedImage region = new BufferedImage(RegionPainter.REGION_PX, RegionPainter.REGION_PX, BufferedImage.TYPE_INT_ARGB);
						region.setRGB(0, 0, RegionPainter.REGION_PX, RegionPainter.REGION_PX, pixels, 0, RegionPainter.REGION_PX);
						g.drawImage(region, (job.regionX() - minRX) * RegionPainter.REGION_PX - cropX, (job.regionZ() - minRZ) * RegionPainter.REGION_PX - cropZ, null);
					}
				}

				// Trails under the markers, as on the atlas.
				double offX = originChunkX * 16.0, offZ = originChunkZ * 16.0;
				drawRoutes(g, routes, pixelsPerBlock, offX, offZ, cropX, cropZ, halo, trailRgb);

				// Markers and the player, in world -> image coordinates.
				for (Marker m : markerCopy) {
					MarkerTexture t = markerTextures.get(m.icon());
					BufferedImage img = images.get(m.colored() && t.hasColored() ? t.colored() : t.texture());
					if (img == null) continue;
					double x = ((m.x() + 0.5) - originChunkX * 16.0) * pixelsPerBlock - cropX;
					double y = ((m.z() + 0.5) - originChunkZ * 16.0) * pixelsPerBlock - cropZ;
					drawMarker(g, dark ? convert(img, false) : img, t, x, y, halo, MarkerLook.of(m, false), border, badgePaper);
				}
				if (playerHere && playerIcon != null) {
					double x = (playerX - originChunkX * 16.0) * pixelsPerBlock - cropX;
					double y = (playerZ - originChunkZ * 16.0) * pixelsPerBlock - cropZ;
					AffineTransform saved = g.getTransform();
					g.translate(x, y);
					g.scale(ICON_SCALE, ICON_SCALE);
					g.rotate(Math.toRadians(180 + Math.round(playerYaw / 22.5F) * 22.5F));
					g.translate(-5.5, -5.5);
					if (playerHalo != null) g.drawImage(tint(playerHalo, halo & 0xFFFFFF | 0xE0 << 24), 0, 0, null);
					g.drawImage(dark ? convert(playerIcon, false) : playerIcon, 1, 1, null);
					g.setTransform(saved);
				}
				if (rose != null) drawCompass(g, dark ? convert(rose, false) : rose, width, halo);
				if (ticks) drawTicks(out, g, pixelsPerBlock, offX, offZ, cropX, cropZ, width, height, rose != null ? rose.getWidth() * ICON_SCALE : 0,
					border, soft, halo);
				g.dispose();

				Files.createDirectories(folder);
				Path file = folder.resolve(fileName);
				ImageIO.write(out, "png", file.toFile());
				result = new Result(file, width, height, null);
			} catch (Throwable t) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Map export failed", t);
				result = new Result(null, 0, 0, String.valueOf(t.getMessage()));
			}
			Result finished = result;
			Minecraft.getInstance().execute(() -> {
				running = false;
				done.accept(finished);
			});
		});
		return true;
	}

	/** Tiles the plain middle of the book page across the image. */
	private static void drawParchment(Graphics2D g, @Nullable BufferedImage page, int width, int height, boolean dark, int border, boolean sky) {
		if (page == null) {
			g.setColor(new java.awt.Color(sky ? BiomeColors.END_SKY : dark ? Theme.paper(0xFFE7CC99) : 0xFFE7CC99, true));
			g.fillRect(0, 0, width, height);
			return;
		}
		BufferedImage paper = page.getSubimage(50, 50, 40, 118);
		if (dark) paper = convert(paper, true);
		for (int y = 0; y < height; y += paper.getHeight()) {
			for (int x = 0; x < width; x += paper.getWidth()) g.drawImage(paper, x, y, null);
		}
		g.setColor(new java.awt.Color(border, true));
		g.drawRect(0, 0, width - 1, height - 1);
		g.drawRect(2, 2, width - 5, height - 5);
	}

	/** A marker icon on its paper halo, dimmed and with a to-do checkbox as on the atlas (see {@link MarkerLook}). */
	private static void drawMarker(Graphics2D g, BufferedImage img, MarkerTexture t, double x, double y, int halo,
			MarkerLook look, int ink, int paper) {
		AffineTransform saved = g.getTransform();
		g.translate(x, y);
		g.scale(MARKER_SCALE, MARKER_SCALE);
		int w = Math.min(t.width(), img.getWidth()), h = Math.min(t.height(), img.getHeight()), grow = IconOutline.GROW;
		int[] silhouette = IconOutline.grow(img.getRGB(0, 0, w, h, null, 0, w), w, w, h);
		BufferedImage outline = new BufferedImage(w + 2 * grow, h + 2 * grow, BufferedImage.TYPE_INT_ARGB);
		outline.setRGB(0, 0, w + 2 * grow, h + 2 * grow, silhouette, 0, w + 2 * grow);
		g.drawImage(tint(outline, halo & 0xFFFFFF | MarkerLook.HALO_ALPHA << 24), t.offsetX() - grow, t.offsetY() - grow, null);
		BufferedImage icon = look.brightness() < 1 ? dimmed(img, look.brightness()) : img;
		g.drawImage(icon, t.offsetX(), t.offsetY(), t.offsetX() + t.width(), t.offsetY() + t.height(), 0, 0, t.width(), t.height(), null);
		if (look.badge() != null) drawTaskBadge(g, 5, -13, look.badge(), halo, ink, paper);
		g.setTransform(saved);
	}

	/** The atlas's to-do checkbox, its top-left corner at x, y. */
	private static void drawTaskBadge(Graphics2D g, int x, int y, Marker.Task task, int halo, int ink, int paper) {
		int size = MarkerLook.BADGE_SIZE;
		g.setColor(new java.awt.Color(halo, true));
		g.fillRect(x - 1, y - 1, size, size);
		g.setColor(new java.awt.Color(ink, true));
		g.fillRect(x, y, size - 2, size - 2);
		g.setColor(new java.awt.Color(paper, true));
		g.fillRect(x + 1, y + 1, size - 4, size - 4);
		if (task == Marker.Task.DONE) {
			g.setColor(new java.awt.Color(MarkerLook.CHECK, true));
			for (int[] p : MarkerLook.CHECK_PIXELS) g.fillRect(x + p[0], y + p[1], 1, 1);
		}
	}

	/** A copy of an icon with its color scaled by {@code brightness}, as the atlas draws a checked-off to-do. */
	private static BufferedImage dimmed(BufferedImage img, float brightness) {
		BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
		int[] pixels = img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
		for (int i = 0; i < pixels.length; i++) {
			int p = pixels[i];
			int r = Math.round(((p >> 16) & 0xFF) * brightness), gr = Math.round(((p >> 8) & 0xFF) * brightness), b = Math.round((p & 0xFF) * brightness);
			pixels[i] = p & 0xFF000000 | r << 16 | gr << 8 | b;
		}
		out.setRGB(0, 0, img.getWidth(), img.getHeight(), pixels, 0, img.getWidth());
		return out;
	}

	/** A trail line copied for the export thread: x, z block pairs and how strongly to draw it (0-255). */
	private record Route(int[] points, int alpha) {
	}

	/**
	 * The trails to export, as the atlas shows them (Trails setting, Trail Length, older sessions fainter). Read
	 * on the main thread; each line gets one strength, from how far behind your latest step its newer end is.
	 */
	private static List<Route> routes(Identifier dimension) {
		List<Route> out = new ArrayList<>();
		AtlasStorage storage = ParchmentAtlas.storage();
		int setting = AtlasConfig.get().trails;
		if (storage == null || setting == 0) return out;
		double reach = Trails.reach(AtlasConfig.get().trailLength);
		for (Trails.Shown shown : storage.trails().shown(dimension, setting == 1, reach)) {
			// One strength per line, from its newest point (the atlas fades along each dash instead).
			int a = shown.newestAlpha(reach);
			Trails.Line line = shown.line();
			if (line.size() < 2 || a < 8) continue;
			int[] points = new int[line.size() * 2];
			for (int i = 0; i < line.size(); i++) {
				points[2 * i] = line.x(i);
				points[2 * i + 1] = line.z(i);
			}
			out.add(new Route(points, a));
		}
		return out;
	}

	/** Dashed routes on a paper halo with an arrowhead every so often, like the atlas's trails. */
	private static void drawRoutes(Graphics2D g, List<Route> routes, double ppb, double offX, double offZ, int cropX, int cropZ,
			int halo, int rgb) {
		if (routes.isEmpty()) return;
		Object aa = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		float[] dash = {6, 4};
		java.awt.Stroke saved = g.getStroke();
		for (int pass = 0; pass < 2; pass++) {
			boolean haloPass = pass == 0;
			g.setStroke(new java.awt.BasicStroke(haloPass ? 4 : 2, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_ROUND, 10, dash, 0));
			for (Route r : routes) {
				int color = haloPass ? halo & 0xFFFFFF | (r.alpha() * 0xB0 / 255) << 24 : rgb | r.alpha() << 24;
				g.setColor(new java.awt.Color(color, true));
				java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
				int n = r.points().length / 2;
				for (int i = 0; i < n; i++) {
					double x = (r.points()[2 * i] + 0.5 - offX) * ppb - cropX, y = (r.points()[2 * i + 1] + 0.5 - offZ) * ppb - cropZ;
					if (i == 0) path.moveTo(x, y);
					else path.lineTo(x, y);
				}
				g.draw(path);
				// Arrowheads every 48 pixels along the line, pointing the way you walked.
				g.setStroke(new java.awt.BasicStroke(haloPass ? 4 : 2, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
				double along = 0, next = 48;
				for (int i = 1; i < n; i++) {
					double x0 = (r.points()[2 * i - 2] + 0.5 - offX) * ppb - cropX, y0 = (r.points()[2 * i - 1] + 0.5 - offZ) * ppb - cropZ;
					double x1 = (r.points()[2 * i] + 0.5 - offX) * ppb - cropX, y1 = (r.points()[2 * i + 1] + 0.5 - offZ) * ppb - cropZ;
					double len = Math.hypot(x1 - x0, y1 - y0);
					while (len > 0 && next <= along + len) {
						double k = (next - along) / len, tx = x0 + (x1 - x0) * k, ty = y0 + (y1 - y0) * k, ang = Math.atan2(y1 - y0, x1 - x0);
						for (int side = -1; side <= 1; side += 2) {
							double a = ang + side * Math.PI * 0.75;
							g.draw(new java.awt.geom.Line2D.Double(tx, ty, tx + Math.cos(a) * 5, ty + Math.sin(a) * 5));
						}
						next += 48;
					}
					along += len;
				}
				g.setStroke(new java.awt.BasicStroke(haloPass ? 4 : 2, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_ROUND, 10, dash, 0));
			}
		}
		g.setStroke(saved);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aa == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : aa);
	}

	/**
	 * Coordinate ticks along the image's top and left edges, lettered like the atlas's, at round numbers far
	 * enough apart for the image's scale. The top-right corner stays clear for the compass rose.
	 */
	private static void drawTicks(BufferedImage out, Graphics2D g, double ppb, double offX, double offZ, int cropX, int cropZ,
			int width, int height, int roseSize, int ink, int soft, int halo) {
		long step = MapText.tickStep(ppb, 96);
		g.setColor(new java.awt.Color(ink, true));
		long firstX = (long) Math.ceil(((cropX + MARGIN) / ppb + offX) / step) * step;
		for (long wx = firstX; ; wx += step) {
			int x = (int) Math.round((wx - offX) * ppb - cropX);
			if (x > width - MARGIN - roseSize - 40) break;
			g.fillRect(x, 4, 1, 6);
			drawLettering(out, String.format(java.util.Locale.ROOT, "%,d", wx), x, 13, true, soft, halo);
		}
		long firstZ = (long) Math.ceil(((cropZ + MARGIN + 20) / ppb + offZ) / step) * step;
		for (long wz = firstZ; ; wz += step) {
			int y = (int) Math.round((wz - offZ) * ppb - cropZ);
			if (y > height - MARGIN) break;
			g.fillRect(4, y, 6, 1);
			drawLettering(out, String.format(java.util.Locale.ROOT, "%,d", wz), 13, y - 4, false, soft, halo);
		}
	}

	/** Lettered text (see {@link MapLettering}) painted onto the image, centered on x or starting at it. */
	private static void drawLettering(BufferedImage out, String text, int x, int top, boolean centered, int ink, int halo) {
		int[] pixels = MapLettering.paint(text, ink, halo);
		int w = MapLettering.width(text) + 2 * MapLettering.HALO, h = MapLettering.LINE_H + 2 * MapLettering.HALO;
		int left = (centered ? x - MapLettering.width(text) / 2 : x) - MapLettering.HALO, y0 = top - MapLettering.HALO;
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				int px = left + i, py = y0 + j, src = pixels[j * w + i];
				if (px < 0 || py < 0 || px >= out.getWidth() || py >= out.getHeight() || src >>> 24 == 0) continue;
				out.setRGB(px, py, blend(out.getRGB(px, py), src));
			}
		}
	}

	/** {@code top} over {@code bottom}, both ARGB. */
	private static int blend(int bottom, int top) {
		int a = top >>> 24;
		if (a == 255) return top;
		int r = ((top >> 16 & 255) * a + (bottom >> 16 & 255) * (255 - a)) / 255;
		int gr = ((top >> 8 & 255) * a + (bottom >> 8 & 255) * (255 - a)) / 255;
		int b = ((top & 255) * a + (bottom & 255) * (255 - a)) / 255;
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	/** The atlas's compass rose in the image's top-right corner, on a faint paper disc. */
	private static void drawCompass(Graphics2D g, BufferedImage rose, int width, int halo) {
		int size = rose.getWidth() * ICON_SCALE, cx = width - MARGIN - size / 2 - 8, cy = MARGIN + size / 2 + 8;
		int radius = size / 2 + 3 * ICON_SCALE;
		g.setColor(new java.awt.Color(halo & 0xFFFFFF | 0x90 << 24, true));
		g.fillOval(cx - radius, cy - radius, 2 * radius, 2 * radius);
		g.drawImage(rose, cx - size / 2, cy - size / 2, size, size, null);
	}

	/** A copy of a white silhouette in one color (its alpha times the silhouette's). */
	private static BufferedImage tint(BufferedImage src, int argb) {
		int w = src.getWidth(), h = src.getHeight();
		int[] pixels = src.getRGB(0, 0, w, h, null, 0, w);
		int alpha = argb >>> 24;
		for (int i = 0; i < pixels.length; i++) {
			int a = (pixels[i] >>> 24) * alpha / 255;
			pixels[i] = a == 0 ? 0 : a << 24 | argb & 0xFFFFFF;
		}
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		out.setRGB(0, 0, w, h, pixels, 0, w);
		return out;
	}

	/** A dark-theme copy of an image: {@link Theme#paper} for parchment, {@link Theme#ink} for drawings. */
	private static BufferedImage convert(BufferedImage src, boolean paper) {
		int w = src.getWidth(), h = src.getHeight();
		int[] pixels = src.getRGB(0, 0, w, h, null, 0, w);
		for (int i = 0; i < pixels.length; i++) pixels[i] = paper ? Theme.paper(pixels[i]) : Theme.ink(pixels[i]);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		out.setRGB(0, 0, w, h, pixels, 0, w);
		return out;
	}

	private static @Nullable BufferedImage readImage(Identifier texture) {
		try {
			Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
			if (resource.isEmpty()) return null;
			try (InputStream in = resource.get().open()) {
				return ImageIO.read(in);
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't read {} for export", texture, e);
			return null;
		}
	}
}
