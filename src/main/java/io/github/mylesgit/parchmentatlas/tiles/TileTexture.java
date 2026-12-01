package io.github.mylesgit.parchmentatlas.tiles;

import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * One autotile sheet (32x48: 4x6 subtiles of 8px) and the textures it blends into.
 * Ported from Antique Atlas 4.
 *
 * @param id      key, e.g. {@code parchment_atlas:base/grass}
 * @param texture full texture path, e.g. {@code parchment_atlas:textures/atlas/tile/base/grass.png}
 */
public record TileTexture(Identifier id, Identifier texture, boolean innerBorder, Set<TileTexture> tilesTo,
                          Set<TileTexture> tilesToHorizontal, Set<TileTexture> tilesToVertical) {
	public static final int SHEET_WIDTH = 32;
	public static final int SHEET_HEIGHT = 48;
	public static final int SUBTILE_SIZE = 8;

	public static TileTexture empty(Identifier id, boolean innerBorder) {
		Identifier texture = Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/atlas/tile/" + id.getPath() + ".png");
		return new TileTexture(id, texture, innerBorder, newIdentitySet(), newIdentitySet(), newIdentitySet());
	}

	private static Set<TileTexture> newIdentitySet() {
		return Collections.newSetFromMap(new IdentityHashMap<>());
	}

	public boolean tiles(TileTexture other) {
		return this == other || (innerBorder ^ (tilesTo.contains(other) || tilesToHorizontal.contains(other) || tilesToVertical.contains(other)));
	}

	public boolean tilesHorizontally(TileTexture other) {
		return this == other || (innerBorder ^ (tilesTo.contains(other) || tilesToHorizontal.contains(other)));
	}

	public boolean tilesVertically(TileTexture other) {
		return this == other || (innerBorder ^ (tilesTo.contains(other) || tilesToVertical.contains(other)));
	}

	// Records generate equals/hashCode from components, which would recurse through the
	// tilesTo sets. Tile textures are unique per id, so compare by identity.
	@Override
	public boolean equals(Object o) {
		return this == o;
	}

	@Override
	public int hashCode() {
		return System.identityHashCode(this);
	}

	@Override
	public String toString() {
		return "TileTexture[" + id + "]";
	}
}
