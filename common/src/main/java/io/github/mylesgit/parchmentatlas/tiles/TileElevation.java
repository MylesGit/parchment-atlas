package io.github.mylesgit.parchmentatlas.tiles;

/**
 * Height bands a biome tile can be drawn at. Ported from Antique Atlas 4.
 */
public enum TileElevation {
	VALLEY("valley"),
	LOW("low"),
	MID("mid"),
	HIGH("high"),
	PEAK("peak");

	private final String name;

	TileElevation(String name) {
		this.name = name;
	}

	public String getName() {
		return name;
	}

	@Override
	public String toString() {
		return name;
	}

	/**
	 * Like {@link #fromBlocksAboveSea(int)}, with the bands stretched by {@code scale}: worlds with taller terrain
	 * (a raised build limit, Tectonic, Terralith) would otherwise draw every hill as a peak.
	 */
	public static TileElevation fromBlocksAboveSea(int elevation, float scale) {
		return fromBlocksAboveSea(scale <= 1.0F ? elevation : (int) Math.floor(elevation / scale));
	}

	public static TileElevation fromBlocksAboveSea(int elevation) {
		if (elevation < 10) return VALLEY;
		if (elevation < 20) return LOW;
		if (elevation < 35) return MID;
		if (elevation < 50) return HIGH;
		return PEAK;
	}
}
