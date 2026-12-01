package io.github.mylesgit.parchmentatlas.render;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The color a block shows from above, the way Color Accurate Maps works it out: the average of the texture on its
 * top face, multiplied by the game's tint for that spot (biome grass, foliage and water colors). Follows resource
 * packs. Main thread only; results are cached per block state and texture.
 */
public final class BlockColorSampler {
	/** Tinted colors come out a little dark from multiplying; this lifts them back (as Color Accurate Maps does). */
	private static final float TINT_LIFT = 1.2F;
	private static final int WATER_FALLBACK = 0x3F76E4;
	private static final int NONE = -1;

	private static final Map<BlockState, Integer> baseColors = new IdentityHashMap<>();
	private static final Map<Identifier, Integer> textureColors = new HashMap<>();
	private static boolean failed;

	private BlockColorSampler() {
	}

	/** Forget everything (resource packs changed). */
	public static void clear() {
		baseColors.clear();
		textureColors.clear();
		failed = false;
	}

	/** The block's color from above at this spot (RGB), or -1 for none (air, invisible blocks, or an error). */
	public static int colorAt(ClientLevel level, BlockPos pos, BlockState state) {
		if (failed || state.isAir()) return NONE;
		Integer base = baseColors.get(state);
		if (base == null) {
			base = baseColor(state);
			baseColors.put(state, base);
		}
		if (base == NONE) return NONE;
		int tint = 0xFFFFFF;
		try {
			var sources = Minecraft.getInstance().getBlockColors().getTintSources(state);
			if (!sources.isEmpty()) tint = sources.get(0).colorInWorld(state, level, pos) & 0xFFFFFF;
			if (state.is(Blocks.WATER)) {
				if (tint == 0xFFFFFF && !sources.isEmpty()) tint = sources.get(0).color(state) & 0xFFFFFF;
				if (tint == 0xFFFFFF) tint = WATER_FALLBACK;
			}
		} catch (RuntimeException e) {
			tint = 0xFFFFFF;
		}
		return tint == 0xFFFFFF ? base : multiply(base, tint);
	}

	private static int baseColor(BlockState state) {
		try {
			Minecraft client = Minecraft.getInstance();
			var model = client.getModelManager().getBlockStateModelSet().get(state);
			List<BlockStateModelPart> parts = new ArrayList<>();
			model.collectParts(RandomSource.create(42L), parts);
			var sprite = model.particleMaterial().sprite();
			for (BlockStateModelPart part : parts) {
				var quads = part.getQuads(Direction.UP);
				if (!quads.isEmpty()) {
					sprite = quads.get(0).materialInfo().sprite();
					break;
				}
			}
			var contents = sprite.contents();
			Identifier texture = contents.name().withPath(p -> "textures/" + p + ".png");
			Integer color = textureColors.get(texture);
			if (color == null) {
				color = averageTexture(client, texture, contents.width(), contents.height());
				textureColors.put(texture, color);
			}
			return color;
		} catch (RuntimeException | LinkageError e) {
			// Unexpected model API on this version: stop trying, the map falls back to built-in colors.
			if (!failed) ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't read block colors; using built-in biome colors", e);
			failed = true;
			return NONE;
		}
	}

	/** Average of the texture's visible pixels (first frame of animated ones). */
	private static int averageTexture(Minecraft client, Identifier texture, int frameWidth, int frameHeight) {
		try (InputStream in = client.getResourceManager().getResourceOrThrow(texture).open(); NativeImage image = NativeImage.read(in)) {
			int w = Math.min(frameWidth, image.getWidth()), h = Math.min(frameHeight, image.getHeight());
			long r = 0, g = 0, b = 0, n = 0;
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int px = image.getPixel(x, y); // ARGB
					if ((px >>> 24) == 0) continue;
					r += (px >> 16) & 0xFF;
					g += (px >> 8) & 0xFF;
					b += px & 0xFF;
					n++;
				}
			}
			return n == 0 ? NONE : (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
		} catch (Exception e) {
			return NONE;
		}
	}

	static int multiply(int base, int tint) {
		int r = Math.min(255, Math.round(((base >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255F * TINT_LIFT));
		int g = Math.min(255, Math.round(((base >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255F * TINT_LIFT));
		int b = Math.min(255, Math.round((base & 0xFF) * (tint & 0xFF) / 255F * TINT_LIFT));
		return r << 16 | g << 8 | b;
	}
}
