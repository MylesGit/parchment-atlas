package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.render.RegionArt;
import io.github.mylesgit.parchmentatlas.render.RegionPainter;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * A made-up stretch of country for the setup guide's previews: woods, grassland, a desert, a few hills and a river. It's mapped
 * and painted by the same code as the atlas's own map ({@link RegionArt}), so a preview shows exactly what a setting
 * does, also with a resource pack's tiles. The country repeats, so there's a spot for every preview.
 *
 * <p>Each style is painted once, when it's first asked for. A region takes a few milliseconds at most, so that happens
 * on the spot and a preview never shows blank paper first. Close it when its screen goes.
 */
final class SampleMap implements AutoCloseable {
	/** Tiles before the country repeats, both ways. */
	private static final int PERIOD = 16;
	/** One letter a chunk: F woods, P grassland, D desert, H hills, W river. */
	private static final String[] COUNTRY = {
		"PFPPPHHPPFPPPFPP",
		"FPPFPHHPPPPFPPPP",
		"PPFPDDHPPFPPPPFP",
		"PPPPDDDPPWWWWWPP",
		"WWWWDDDWWWWWWWWW",
		"FFWWWWWWWWFWWWFF",
		"FFFFWWWFFFFFFFFF",
		"PFFFFFFFFPFFFFPF",
		"PPFFPPFPPPPFFPPP",
		"PPPPPPPPPHHPPPPP",
		"PPFPPPPPHHHPPPFP",
		"FPPPPFPPPHHPPPPP",
		"PPPFPPPPPPPPFPPP",
		"PPPPPPFPPPPPPPPF",
		"FPPHHPPPPFPPPPPP",
		"PPPHHPFPPPPFPPPP",
	};
	/** Chunks mapped each way: enough for the minimap's preview zoomed all the way out. */
	private static final int FROM = -8, TO = 80;

	/** What's explored, by chunk. */
	@FunctionalInterface
	interface Explored {
		boolean at(int chunkX, int chunkZ);
	}

	/** Which region, how it's painted and with which tiles (a resource reload brings new ones). */
	private record Key(int step, int regionX, int regionZ, RegionArt.Style style, int tiles) {
	}

	/** A painted region: its texture and its pixels, both null if nothing in it is explored. */
	private record Region(@Nullable Identifier texture, int @Nullable [] pixels) {
	}

	private static int nextId;

	private final DimensionAtlas atlas = new DimensionAtlas();
	private final Map<Key, Region> regions = new HashMap<>();

	SampleMap(Explored explored) {
		for (int z = FROM; z < TO; z++) {
			for (int x = FROM; x < TO; x++) if (explored.at(x, z)) atlas.put(x, z, key(x, z));
		}
	}

	/** All of it explored. */
	static SampleMap whole() {
		return new SampleMap((x, z) -> true);
	}

	static char letter(int chunkX, int chunkZ) {
		return COUNTRY[Math.floorMod(chunkZ, PERIOD)].charAt(Math.floorMod(chunkX, PERIOD));
	}

	private static TileKey key(int chunkX, int chunkZ) {
		return switch (letter(chunkX, chunkZ)) {
			case 'F' -> new TileKey(Identifier.withDefaultNamespace("forest"), TileElevation.VALLEY);
			case 'D' -> new TileKey(Identifier.withDefaultNamespace("desert"), TileElevation.VALLEY);
			case 'H' -> new TileKey(BiomeTileProviders.PLAINS, TileElevation.HIGH);
			case 'W' -> new TileKey(Identifier.withDefaultNamespace("river"), TileElevation.VALLEY);
			default -> new TileKey(BiomeTileProviders.PLAINS, TileElevation.VALLEY);
		};
	}

	/** Draws the paper of a style's theme and the map over it, at one chunk per tile. Clip it to the view first. */
	void draw(GuiGraphicsExtractor g, MapView view, RegionArt.Style style) {
		g.fill(view.left(), view.top(), view.right(), view.bottom(), BookRenderer.plainPaper(style.dark()));
		MapView.Regions shown = view.regions(RegionPainter.REGION_PX, 1, 0);
		int size = RegionPainter.REGION_PX;
		for (int rz = shown.minZ(); rz <= shown.maxZ(); rz++) {
			for (int rx = shown.minX(); rx <= shown.maxX(); rx++) {
				Identifier texture = region(1, rx, rz, style).texture();
				if (texture == null) continue;
				g.pose().pushMatrix();
				g.pose().translate((float) view.worldToBookX((double) rx * size), (float) view.worldToBookY((double) rz * size));
				g.pose().scale((float) view.pixelsPerBlock(), (float) view.pixelsPerBlock());
				GuiTexture.blit(g, texture, 0, 0, 0.0F, 0.0F, size, size, size, size);
				g.pose().popMatrix();
			}
		}
	}

	/** A region's pixels (see {@link RegionPainter#REGION_PX}) at {@code step} chunks per tile, or null if none of it is explored. */
	int @Nullable [] pixels(int step, int regionX, int regionZ, RegionArt.Style style) {
		return region(step, regionX, regionZ, style).pixels();
	}

	private Region region(int step, int regionX, int regionZ, RegionArt.Style style) {
		Key key = new Key(step, regionX, regionZ, style, BiomeTileProviders.generation());
		Region region = regions.get(key);
		if (region == null) regions.put(key, region = paint(key));
		return region;
	}

	private Region paint(Key key) {
		RegionArt.Job job = RegionArt.capture(atlas, key.regionX(), key.regionZ(), key.step(), key.style());
		int[] pixels = job == null ? null : job.paint();
		if (pixels == null) return new Region(null, null);
		Identifier id = ParchmentAtlas.id("sample/" + nextId++);
		GuiTexture.register(id, Pixels.image(pixels, RegionPainter.REGION_PX, RegionPainter.REGION_PX));
		return new Region(id, pixels);
	}

	/** Frees its textures. */
	@Override
	public void close() {
		for (Region region : regions.values()) if (region.texture() != null) GuiTexture.release(region.texture());
		regions.clear();
	}
}
