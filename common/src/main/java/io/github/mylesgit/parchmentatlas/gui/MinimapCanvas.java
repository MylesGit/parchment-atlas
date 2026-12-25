package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * The map art of a round or see-through minimap: the regions in view and a little round them, laid on paper in one
 * texture ({@link Sheet}), and the minimap's shape cut out of that. Other minimaps get a round map by masking with the
 * stencil buffer or an offscreen framebuffer; this draws one strip per row of the circle, each showing its part of the
 * texture. Turning or moving the map only changes which part that is, so the texture is put together again just once
 * every few blocks you walk.
 * <p>
 * The strips are whole GUI pixels (see {@link Minimap.View#chord}), the same circle the leather rings are drawn from, so
 * every layer's edge meets the next exactly. All of them look at the texture through the same turn, so there are no
 * seams between them.
 */
final class MinimapCanvas {
	/** How far past the view the texture reaches on every side, in map pixels: how far you can walk before it's put together again. */
	static final int MARGIN = 8;

	/** Where the painted regions come from. */
	@FunctionalInterface
	interface Regions {
		/** A region's pixels ({@link RegionPainter#REGION_PX} square), or null where it's unexplored or not painted yet. */
		int @Nullable [] pixels(int regionX, int regionZ);
	}

	/**
	 * How the map lies on the screen before it's turned.
	 *
	 * @param originX where region 0's left edge is, in screen pixels from the minimap's left edge
	 * @param originY where its top edge is, in screen pixels from the minimap's top edge
	 * @param scale   screen pixels per map pixel (a whole number)
	 */
	record Place(int originX, int originY, int scale) {
	}

	/**
	 * The square of the map the texture holds, in map pixels counted from region 0: its left and top edge, and its side.
	 */
	record Sheet(int left, int top, int side) {
		/** The sheet for a view: everything it can see however it's turned, with {@link #MARGIN} to spare. */
		static Sheet of(Minimap.View v, Place place) {
			int size = v.size() * v.gs(), beyond = beyond(v);
			return new Sheet(Math.floorDiv(-beyond - place.originX(), place.scale()) - MARGIN, Math.floorDiv(-beyond - place.originY(), place.scale()) - MARGIN,
				(size + 2 * beyond) / place.scale() + 2 + 2 * MARGIN);
		}

		/** How far past the minimap's edges its map can lie, in screen pixels: a turned square's corners look past them. */
		private static int beyond(Minimap.View v) {
			return v.round() || v.turn() == 0 ? 1 : (int) Math.ceil(v.radius() * v.gs() * (Math.sqrt(2) - 1)) + 1;
		}

		/** Whether this sheet still holds all a view needs that {@code fresh} was made for. */
		boolean holds(Sheet fresh) {
			return side == fresh.side && Math.abs(left - fresh.left) <= MARGIN && Math.abs(top - fresh.top) <= MARGIN;
		}

		/** The regions it touches. */
		MapView.Regions regions() {
			int region = RegionPainter.REGION_PX;
			return new MapView.Regions(Math.floorDiv(left, region), Math.floorDiv(top, region),
				Math.floorDiv(left + side - 1, region), Math.floorDiv(top + side - 1, region));
		}

		/** Puts it together, row by row and in the image's own order (see {@link Pixels#swap}). {@code painted} are the {@link #regions}, in rows. */
		int[] paint(int[] @Nullable [] painted, int paper) {
			int region = RegionPainter.REGION_PX;
			MapView.Regions regions = regions();
			int[] art = new int[side * side];
			Arrays.fill(art, Pixels.swap(paper));
			for (int y = 0; y < side; y++) {
				int row = Math.floorDiv(top + y, region) - regions.minZ(), inY = Math.floorMod(top + y, region) * region;
				for (int x = 0, end; x < side; x = end) {
					int inX = Math.floorMod(left + x, region);
					end = Math.min(side, x + region - inX);
					int[] pixels = painted[row * regions.columns() + Math.floorDiv(left + x, region) - regions.minX()];
					if (pixels == null) continue;
					for (int i = x; i < end; i++) art[y * side + i] = Pixels.swap(over(pixels[inY + inX + i - x], paper));
				}
			}
			return art;
		}
	}

	/** Finds the spot on the sheet that shows at a point of the minimap. */
	record Look(Sheet sheet, Place place, double half, double cos, double sin) {
		static Look of(Minimap.View v, Place place, Sheet sheet) {
			return new Look(sheet, place, v.size() * v.gs() / 2.0, Math.cos(v.turn()), Math.sin(v.turn()));
		}

		/** For a point in screen pixels from the minimap's corner: how far across the sheet it is, from 0 to 1. */
		float across(double x, double y) {
			return (float) (((half + (x - half) * cos + (y - half) * sin - place.originX()) / place.scale() - sheet.left()) / sheet.side());
		}

		/** And how far down it. */
		float down(double x, double y) {
			return (float) (((half - (x - half) * sin + (y - half) * cos - place.originY()) / place.scale() - sheet.top()) / sheet.side());
		}
	}

	private final Identifier id;
	private @Nullable NativeImage image;
	private @Nullable GuiTexture texture;
	/** What the texture shows now; it is only put together again when one of these no longer fits. */
	private @Nullable Sheet sheet;
	private int @Nullable [] @Nullable [] shown;
	private int shownPaper;

	/** @param id the texture's name */
	MinimapCanvas(Identifier id) {
		this.id = id;
	}

	/** Draws the map over {@code paper}, {@code alpha} (0-255) solid. */
	void draw(GuiGraphicsExtractor g, Minimap.View v, Place place, Regions source, int paper, int alpha) {
		Sheet fresh = Sheet.of(v, place), current = sheet != null && sheet.holds(fresh) ? sheet : fresh;
		MapView.Regions touched = current.regions();
		int[][] regions = new int[(int) touched.count()][];
		for (int z = touched.minZ(), i = 0; z <= touched.maxZ(); z++) {
			for (int x = touched.minX(); x <= touched.maxX(); x++) regions[i++] = source.pixels(x, z);
		}
		if (current != sheet || paper != shownPaper || !Arrays.equals(regions, shown)) {
			show(current, current.paint(regions, paper));
			shown = regions;
			shownPaper = paper;
		}
		strips(g, v, Look.of(v, place, current), alpha << 24 | 0xFFFFFF).draw(g, id);
	}

	private void show(Sheet next, int[] pixels) {
		NativeImage img = image;
		GuiTexture tex = texture;
		if (img == null || tex == null || sheet == null || sheet.side() != next.side()) {
			img = new NativeImage(NativeImage.Format.RGBA, next.side(), next.side(), false);
			Pixels.write(img, pixels);
			// Registering under the same id replaces (and frees) the old texture and its image.
			texture = GuiTexture.register(id, img);
			image = img;
		} else {
			Pixels.write(img, pixels);
			tex.upload();
		}
		sheet = next;
	}

	/** The minimap's shape in as few strips as it takes: one for a square, one a row for a circle (alike rows share one). */
	private static Quads strips(GuiGraphicsExtractor g, Minimap.View v, Look look, int tint) {
		Quads strips = new Quads();
		if (!v.round()) {
			strip(strips, g, v, look, v.x0(), v.x0() + v.size(), v.y0(), v.y0() + v.size(), tint);
			return strips;
		}
		int bottom = v.y0() + v.size();
		for (int from = v.y0(), to; from < bottom; from = to) {
			int[] chord = v.chord(v.radius(), from);
			to = from + 1;
			while (to < bottom && Arrays.equals(chord, v.chord(v.radius(), to))) to++;
			if (chord != null) strip(strips, g, v, look, Math.max(v.x0(), chord[0]), Math.min(v.x0() + v.size(), chord[1]), from, to, tint);
		}
		return strips;
	}

	private static void strip(Quads strips, GuiGraphicsExtractor g, Minimap.View v, Look look, int x0, int x1, int y0, int y1, int tint) {
		double left = (x0 - v.x0()) * v.gs(), right = (x1 - v.x0()) * v.gs(), top = (y0 - v.y0()) * v.gs(), bottom = (y1 - v.y0()) * v.gs();
		strips.blitTurned(g.pose(), x0, y0, x1, y1, tint, look.across(left, top), look.down(left, top), look.across(left, bottom), look.down(left, bottom),
			look.across(right, bottom), look.down(right, bottom), look.across(right, top), look.down(right, top));
	}

	/** Frees the texture. */
	void release() {
		if (texture != null) GuiTexture.release(id);
		texture = null;
		image = null;
		sheet = null;
		shown = null;
	}

	/** An ARGB color laid over an opaque one. */
	private static int over(int top, int under) {
		int a = top >>> 24;
		if (a == 0xFF) return top;
		if (a == 0) return under;
		int r = ((top >> 16 & 0xFF) * a + (under >> 16 & 0xFF) * (255 - a)) / 255;
		int gr = ((top >> 8 & 0xFF) * a + (under >> 8 & 0xFF) * (255 - a)) / 255;
		int b = ((top & 0xFF) * a + (under & 0xFF) * (255 - a)) / 255;
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}
}
