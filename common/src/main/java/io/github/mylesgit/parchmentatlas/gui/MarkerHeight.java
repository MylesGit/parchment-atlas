package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.OptionalInt;

/**
 * Marker heights: where the ground is for a marker placed on the map, and "40 blocks below you" for the tooltip and
 * the list, so a cave entrance or a mountain base can be told apart from the surface above or below it.
 */
public final class MarkerHeight {
	/** Closer than this in height doesn't count as above or below: it's about the same level. */
	public static final int SAME_LEVEL = 6;

	private MarkerHeight() {
	}

	/**
	 * The ground at x, z in {@code dimension} (the first free block above the top solid block or water), or
	 * empty when it can't be known or there is none: another dimension than yours, a chunk the game
	 * hasn't loaded, a dimension with a roof like the Nether (where the top block is the roof and not the floor), or a
	 * column with no blocks at all, like the End's void.
	 */
	public static OptionalInt ground(Identifier dimension, int x, int z) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || !ParchmentAtlas.dimensionId(level).equals(dimension) || level.dimensionType().hasCeiling()) return OptionalInt.empty();
		if (!level.hasChunk(x >> 4, z >> 4)) return OptionalInt.empty();
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		// An empty column (the End's void) reads as the bottom of the world: there's no ground to keep.
		return ground <= level.getMinY() ? OptionalInt.empty() : OptionalInt.of(ground);
	}

	/**
	 * "40 blocks below you" / "12 blocks above you" for a marker in your own dimension with a known height, or null
	 * when it's about level with you (or its height or yours isn't known).
	 */
	public static @Nullable Component relative(Marker marker, @Nullable Identifier markerDimension) {
		LocalPlayer player = Minecraft.getInstance().player;
		ClientLevel level = Minecraft.getInstance().level;
		if (marker.y().isEmpty() || player == null || level == null || markerDimension == null
			|| !ParchmentAtlas.dimensionId(level).equals(markerDimension)) {
			return null;
		}
		int dy = marker.y().getAsInt() - (int) Math.floor(player.getY());
		if (Math.abs(dy) < SAME_LEVEL) return null;
		return Component.translatable(dy > 0 ? "gui.parchment_atlas.height.above" : "gui.parchment_atlas.height.below", Math.abs(dy));
	}

	/** "↑" or "↓" after a list row's distance, or "" when it's about level with you. */
	public static String arrow(Marker marker, @Nullable Identifier markerDimension) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (relative(marker, markerDimension) == null || player == null) return "";
		return marker.y().getAsInt() > player.getY() ? " ↑" : " ↓";
	}
}
