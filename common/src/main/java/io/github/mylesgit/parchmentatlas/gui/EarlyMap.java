package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasSession;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.render.MapTileCache;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Paints the map the atlas will open on while it's still closed, so that it's there at once: a region at a time, in
 * the background, starting with the view you'd get and going on to the ones you'd get by zooming out. A region that's
 * ready stays ready, and only one that has never been painted is painted here; one that changed since is painted again
 * once you look at it, as always.
 */
public final class EarlyMap {
	/** The most regions kept ready: half of what a {@link MapTileCache} holds, 256 KiB of graphics memory each. */
	static final int MAX_REGIONS = 96;

	/** A region of the map, at a number of chunks per tile. */
	record Place(int step, int regionX, int regionZ) {
	}

	private EarlyMap() {
	}

	/** Call every tick in a world. */
	public static void tick(Minecraft client, AtlasSession session) {
		// The first time takes a while, so it happens before the world is on screen.
		BookRenderer.prepare();
		// An open atlas paints what it shows, which can be another dimension.
		if (client.gui.screen() != null) return;
		LocalPlayer player = client.player;
		DimensionAtlas atlas = ParchmentAtlas.currentDimension();
		if (player == null || client.level == null || atlas == null || atlas.size() == 0) return;
		MapTileCache cache = session.mapCache(atlas);
		cache.beginFrame();
		if (cache.painting()) return;
		AtlasScreen.Layout book = AtlasScreen.Layout.compute(client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight());
		int w = book.bookW() - 2 * AtlasScreen.MAP_X, h = book.bookH() - 2 * AtlasScreen.MAP_Y;
		double[] left = session.mapCenter(ParchmentAtlas.dimensionId(client.level));
		double x = left == null ? player.getX() : left[0], z = left == null ? player.getZ() : left[1];
		for (Place place : places(MapCamera.openingZoom(w, h), w, h, x, z)) {
			if (cache.prepare(place.step(), place.regionX(), place.regionZ())) return;
		}
	}

	/**
	 * The regions to have ready for a map this size, centered on ({@code x}, {@code z}): the ones in view at this zoom,
	 * the middle first, then those of each zoom farther out, as many as fit in {@link #MAX_REGIONS}.
	 */
	static List<Place> places(int zoom, int width, int height, double x, double z) {
		List<Place> places = new ArrayList<>();
		for (int at = zoom; at >= MapCamera.minZoom(width, height); at--) {
			int step = MapCamera.ZOOM_LEVELS[at][1];
			MapView.Regions seen = MapView.of(0, 0, width, height, x, z, MapCamera.pixelsPerBlock(at), 0, 0, 1, 1).regions(RegionPainter.REGION_TILES * step * 16, 1, 0);
			int[] order = MapArt.centerFirstOrder(seen.columns(), seen.rows());
			for (int i = 0; i < order.length; i += 2) {
				if (places.size() == MAX_REGIONS) return places;
				places.add(new Place(step, seen.minX() + order[i], seen.minZ() + order[i + 1]));
			}
		}
		return places;
	}
}
