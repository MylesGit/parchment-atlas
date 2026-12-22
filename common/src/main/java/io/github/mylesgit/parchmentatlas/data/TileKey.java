package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * What one chunk looks like on the map: the biome (or special feature tile, like the End void), how high the ground
 * is where that's measured, and whether the chunk is mostly lava seen from above (the Nether's lava sea and lava
 * lakes), which the map draws as lava over its biome.
 */
public record TileKey(Identifier biome, @Nullable TileElevation elevation, boolean lava) {
	private static final String LAVA = "lava";

	public TileKey(Identifier biome, @Nullable TileElevation elevation) {
		this(biome, elevation, false);
	}

	/** {@code biome}, then {@code |elevation} and {@code |lava} where they apply. */
	public String serialize() {
		String s = elevation == null ? biome.toString() : biome + "|" + elevation.getName();
		return lava ? s + "|" + LAVA : s;
	}

	public static @Nullable TileKey deserialize(String s) {
		String[] parts = s.split("\\|");
		Identifier id = Identifier.tryParse(parts[0]);
		if (id == null) return null;
		TileElevation elevation = null;
		boolean lava = false;
		for (int i = 1; i < parts.length; i++) {
			if (parts[i].equals(LAVA)) lava = true;
			for (TileElevation e : TileElevation.values()) {
				if (e.getName().equals(parts[i])) elevation = e;
			}
		}
		return new TileKey(id, elevation, lava);
	}
}
