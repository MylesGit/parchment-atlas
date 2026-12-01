package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.BackgroundWork;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.gui.BookRenderer;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import io.github.mylesgit.parchmentatlas.tiles.TileTextures;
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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
	private static final float MARKER_SCALE = 1.0F;
	private static final Identifier PLAYER = ParchmentAtlas.id("textures/gui/player.png");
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
	 * export or an export is already running.
	 */
	public static boolean start(DimensionAtlas atlas, List<Marker> markers, Identifier dimension, Path folder,
	                            double playerX, double playerZ, float playerYaw, boolean playerHere, Consumer<Result> done) {
		int[] bounds = atlas.bounds();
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
		List<TileGrid> grids = new ArrayList<>();
		Map<TileTexture, int[]> sheets = new IdentityHashMap<>();
		for (int rz = minRZ; rz <= maxRZ; rz++) {
			for (int rx = minRX; rx <= maxRX; rx++) {
				TileGrid grid = TileGrid.capture(atlas, rx, rz, step, AtlasConfig.get().biomeColors);
				grids.add(grid);
				for (TileTexture t : grid.textures()) {
					int[] pixels = TileTextures.pixels(t);
					if (pixels != null) sheets.put(t, pixels);
				}
			}
		}
		List<Marker> markerCopy = List.copyOf(markers);
		Map<Identifier, BufferedImage> images = new HashMap<>();
		for (Marker m : markerCopy) {
			MarkerTexture t = MarkerTextures.get(m.icon());
			images.computeIfAbsent(t.texture(), MapExporter::readImage);
			if (t.accent() != null) images.computeIfAbsent(t.accent(), MapExporter::readImage);
		}
		BufferedImage parchment = readImage(BookRenderer.BOOK_R);
		BufferedImage playerIcon = readImage(PLAYER);
		Map<Identifier, MarkerTexture> markerTextures = new HashMap<>();
		for (Marker m : markerCopy) markerTextures.put(m.icon(), MarkerTextures.get(m.icon()));
		String fileName = dimension.getPath().replace('/', '_') + "_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".png";
		int finalStep = step;
		boolean dark = Theme.dark();
		boolean sky = BiomeColors.skyBackdrop(dimension, AtlasConfig.get().biomeColors, dark);
		int blend = AtlasConfig.get().biomeBlend;
		int border = Theme.ink();

		BackgroundWork.PAINTER.execute(() -> {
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

				int columns = maxRX - minRX + 1;
				for (int i = 0; i < grids.size(); i++) {
					int rx = minRX + i % columns, rz = minRZ + i / columns;
					byte[] outline = grids.get(i).hasColors() ? new byte[RegionPainter.REGION_PX * RegionPainter.REGION_PX] : null;
					int[] pixels = RegionPainter.paint(grids.get(i), rx, rz, finalStep, sheets::get, outline);
					if (pixels == null) continue;
					if (grids.get(i).hasColors()) BiomeColors.apply(pixels, outline, grids.get(i), rx, rz, finalStep, dark, blend);
					else if (dark) for (int p = 0; p < pixels.length; p++) pixels[p] = Theme.ink(pixels[p]);
					BufferedImage region = new BufferedImage(RegionPainter.REGION_PX, RegionPainter.REGION_PX, BufferedImage.TYPE_INT_ARGB);
					region.setRGB(0, 0, RegionPainter.REGION_PX, RegionPainter.REGION_PX, pixels, 0, RegionPainter.REGION_PX);
					g.drawImage(region, (i % columns) * RegionPainter.REGION_PX - cropX, (i / columns) * RegionPainter.REGION_PX - cropZ, null);
				}

				// Markers and the player, in world -> image coordinates.
				for (Marker m : markerCopy) {
					MarkerTexture t = markerTextures.get(m.icon());
					BufferedImage img = images.get(t.texture());
					if (img == null) continue;
					double x = ((m.x() + 0.5) - originChunkX * 16.0) * pixelsPerBlock - cropX;
					double y = ((m.z() + 0.5) - originChunkZ * 16.0) * pixelsPerBlock - cropZ;
					drawMarker(g, dark ? convert(img, false) : img, t.accent() == null ? null : images.get(t.accent()), t, m.color(), x, y);
				}
				if (playerHere && playerIcon != null) {
					double x = (playerX - originChunkX * 16.0) * pixelsPerBlock - cropX;
					double y = (playerZ - originChunkZ * 16.0) * pixelsPerBlock - cropZ;
					AffineTransform saved = g.getTransform();
					g.translate(x, y);
					g.scale(2, 2);
					g.rotate(Math.toRadians(180 + Math.round(playerYaw / 22.5F) * 22.5F));
					g.drawImage(playerIcon, -4, -4, null);
					g.setTransform(saved);
				}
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

	private static void drawMarker(Graphics2D g, BufferedImage img, @Nullable BufferedImage accent, MarkerTexture t, int color, double x, double y) {
		AffineTransform saved = g.getTransform();
		g.translate(x, y);
		g.scale(MARKER_SCALE, MARKER_SCALE);
		g.drawImage(img, t.offsetX(), t.offsetY(), t.offsetX() + t.width(), t.offsetY() + t.height(), 0, 0, t.width(), t.height(), null);
		if (accent != null) {
			g.drawImage(tint(accent, color), t.offsetX(), t.offsetY(), t.offsetX() + t.width(), t.offsetY() + t.height(), 0, 0, t.width(), t.height(), null);
		}
		g.setTransform(saved);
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

	private static BufferedImage tint(BufferedImage src, int rgb) {
		BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
		int tr = (rgb >> 16) & 0xFF, tg = (rgb >> 8) & 0xFF, tb = rgb & 0xFF;
		for (int y = 0; y < src.getHeight(); y++) {
			for (int x = 0; x < src.getWidth(); x++) {
				int p = src.getRGB(x, y);
				int r = ((p >> 16) & 0xFF) * tr / 255, gr = ((p >> 8) & 0xFF) * tg / 255, b = (p & 0xFF) * tb / 255;
				out.setRGB(x, y, (p & 0xFF000000) | (r << 16) | (gr << 8) | b);
			}
		}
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
