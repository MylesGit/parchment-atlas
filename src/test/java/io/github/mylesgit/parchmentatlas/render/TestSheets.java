package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/** The mod's real tile art, read straight from its resources. */
final class TestSheets {
	private static final Map<TileTexture, int[]> PIXELS = new HashMap<>();
	private static final Map<String, TileTexture> TEXTURES = new HashMap<>();

	private TestSheets() {
	}

	/** A tile texture by its path under textures/atlas/tile, e.g. "feature/water/water_1". */
	static TileTexture texture(String path) {
		return TEXTURES.computeIfAbsent(path, p -> TileTexture.empty(ParchmentAtlas.id(p), false));
	}

	static int[] pixels(TileTexture texture) {
		return PIXELS.computeIfAbsent(texture, t -> load(t.texture().getPath()));
	}

	static int[] sheet(String path) {
		return pixels(texture(path));
	}

	private static int[] load(String path) {
		String resource = "/assets/" + ParchmentAtlas.MOD_ID + "/" + path;
		try (InputStream in = TestSheets.class.getResourceAsStream(resource)) {
			if (in == null) throw new IllegalStateException("Missing test resource " + resource);
			BufferedImage image = ImageIO.read(in);
			return image.getRGB(0, 0, TileTexture.SHEET_WIDTH, TileTexture.SHEET_HEIGHT, null, 0, TileTexture.SHEET_WIDTH);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
