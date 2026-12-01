package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * What one chunk looks like on the map: the biome (or special feature tile, like the End void)
 * and, for the overworld, how high the ground is.
 */
public record TileKey(Identifier biome, @Nullable TileElevation elevation) {
	public String serialize() {
		return elevation == null ? biome.toString() : biome + "|" + elevation.getName();
	}

	public static @Nullable TileKey deserialize(String s) {
		int bar = s.indexOf('|');
		Identifier id = Identifier.tryParse(bar < 0 ? s : s.substring(0, bar));
		if (id == null) return null;
		TileElevation elevation = null;
		if (bar >= 0) {
			String name = s.substring(bar + 1);
			for (TileElevation e : TileElevation.values()) {
				if (e.getName().equals(name)) elevation = e;
			}
		}
		return new TileKey(id, elevation);
	}
}
