package io.github.mylesgit.parchmentatlas.tiles;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The tile textures a biome is drawn with, per elevation band, with random-looking but stable
 * variation per chunk. Ported from Antique Atlas 4.
 */
public record TerrainTileProvider(Identifier id, Map<TileElevation, List<TileTexture>> textures) {
	public static TerrainTileProvider uniform(Identifier id, List<TileTexture> textures) {
		Map<TileElevation, List<TileTexture>> map = new EnumMap<>(TileElevation.class);
		for (TileElevation elevation : TileElevation.values()) map.put(elevation, textures);
		return new TerrainTileProvider(id, map);
	}

	public @Nullable TileTexture getTexture(int chunkX, int chunkZ, @Nullable TileElevation elevation) {
		List<TileTexture> options = textures.get(elevation == null ? TileElevation.VALLEY : elevation);
		if (options == null || options.isEmpty()) return null;
		int variation = hash(chunkX, chunkZ) & 0x7FFFFFFF;
		return options.get(variation % options.size());
	}

	private static int hash(int x, int z) {
		long h = (long) x * 3129871L ^ (long) z * 116129781L ^ (long) x * z;
		h = h * h * 42317861L + h * 11L;
		return (int) (h >> 16);
	}
}
