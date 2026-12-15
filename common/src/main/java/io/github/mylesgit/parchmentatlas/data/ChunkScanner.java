package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Platform;
import io.github.mylesgit.parchmentatlas.render.BlockColorSampler;
import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import io.github.mylesgit.parchmentatlas.tiles.TileElevation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Decides which biome tile a freshly loaded client chunk gets. Samples a 4x4 grid of columns at the
 * surface, weights each (biome, elevation) pair the way Antique Atlas 4 does, and picks the winner.
 * Only biomes and ground height are used: no block, structure or water detection.
 */
public final class ChunkScanner {
	public static final Identifier END_VOID = ParchmentAtlas.id("feature/end_void");
	public static final Identifier EMPTY = ParchmentAtlas.id("feature/empty");

	private static final int EMPTY_PRIORITY = 16;
	private static final int BEACH_PRIORITY = 3;
	private static final TagKey<Biome> IS_BEACH = TagKey.create(Registries.BIOME, Identifier.withDefaultNamespace("is_beach"));
	private static final TagKey<Biome> IS_NETHER = TagKey.create(Registries.BIOME, Identifier.withDefaultNamespace("is_nether"));

	/** Ground height a vanilla world's terrain spans above sea level, from sea level to the build limit. */
	private static final float VANILLA_HEADROOM = 256.0F;
	/** How much taller terrain generators that stretch the land upwards make it. */
	private static final float TALL_TERRAIN = 1.5F;

	private static WeakReference<ClientLevel> scaleLevel = new WeakReference<>(null);
	private static float scale = 1.0F;

	private ChunkScanner() {
	}

	/**
	 * How much to stretch the height bands in this level, so tall worlds don't draw every hill as a peak. Grows with
	 * a raised build limit, and by half again where Tectonic is installed or Terralith's biomes are present (Terralith
	 * often runs as a server datapack, but its biomes still reach the client).
	 */
	static float heightScale(ClientLevel level) {
		if (scaleLevel.get() == level) return scale;
		float headroom = (level.getMaxY() - level.getSeaLevel()) / VANILLA_HEADROOM;
		float terrain = 1.0F;
		try {
			boolean terralith = level.registryAccess().lookupOrThrow(Registries.BIOME).keySet().stream()
				.anyMatch(id -> id.getNamespace().equals("terralith"));
			if (terralith || Platform.get().isModLoaded("tectonic")) terrain = TALL_TERRAIN;
		} catch (RuntimeException e) {
			ParchmentAtlas.LOGGER.debug("Couldn't check for tall-terrain worldgen", e);
		}
		scale = Math.clamp(Math.max(headroom, 1.0F) * terrain, 1.0F, 4.0F);
		scaleLevel = new WeakReference<>(level);
		return scale;
	}

	/**
	 * @param colors if given, also records the color of the top block at each sample (leaves, water, snow...)
	 *               under its biome; skipped in dimensions with a roof, where the top is the roof
	 */
	public static @Nullable TileKey scan(ClientLevel level, int chunkX, int chunkZ, @Nullable SurfaceColors colors) {
		int minY = level.getMinY();
		int seaLevel = level.getSeaLevel();
		boolean ceiling = level.dimensionType().hasCeiling();
		// Islands over open void (the End, the Aether): no sea to measure height from, and empty columns are void
		// rather than unknown ground. Such dimensions set their sea level at the very bottom of the world.
		boolean end = level.dimension() == Level.END || (!ceiling && seaLevel <= minY);
		float bandScale = heightScale(level);
		// Dimensions with a roof (the Nether, cave dimensions) have no useful surface; sample at a fixed height
		// instead, kept inside the world for ones whose sea level sits near the roof.
		int ceilingSampleY = Math.clamp(seaLevel + 32, minY, level.getMaxY());

		// Per biome: weighted votes for each elevation band, plus one slot for "no elevation".
		Map<Identifier, int[]> votes = new HashMap<>();
		int noElevation = TileElevation.values().length;
		int emptyVotes = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int sx = 0; sx < 4; sx++) {
			for (int sz = 0; sz < 4; sz++) {
				int x = (chunkX << 4) + sx * 4 + 2;
				int z = (chunkZ << 4) + sz * 4 + 2;
				int y;
				TileElevation elevation = null;
				if (ceiling) {
					y = ceilingSampleY;
				} else {
					int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
					if (surface <= minY) {
						emptyVotes += EMPTY_PRIORITY;
						continue;
					}
					y = surface - 1;
					if (!end) elevation = TileElevation.fromBlocksAboveSea(y - seaLevel, bandScale);
				}
				Holder<Biome> biome = level.getBiome(pos.set(x, y, z));
				Optional<ResourceKey<Biome>> key = biome.unwrapKey();
				if (key.isEmpty()) continue;
				if (colors != null && !ceiling) {
					int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
					if (top >= minY) {
						// Snow layers don't block movement, so the height map passes under them; but snow is what you
						// see from above, so it's the snow that's measured, not the snowy grass or dirt beneath.
						pos.set(x, top + 1, z);
						BlockState surface = level.getBlockState(pos);
						if (!surface.is(Blocks.SNOW)) {
							pos.set(x, top, z);
							surface = level.getBlockState(pos);
						}
						Identifier biomeId = key.get().identifier();
						// Land biomes are colored by their land (grass, leaves, plants), not by their ponds and swamp
						// water; oceans and rivers by their water (or ice), not by the banks and beaches they reach onto.
						boolean wet = surface.is(Blocks.WATER) || surface.is(Blocks.ICE) || surface.is(Blocks.PACKED_ICE)
							|| surface.is(Blocks.BLUE_ICE) || surface.is(Blocks.FROSTED_ICE);
						if (wet == BiomeTileProviders.isWater(biomeId)) {
							int rgb = BlockColorSampler.colorAt(level, pos, surface);
							if (rgb >= 0) colors.add(biomeId, rgb);
						}
					}
				}
				int weight = biome.is(IS_BEACH) ? BEACH_PRIORITY : biome.is(IS_NETHER) ? 2 : 1;
				int[] bands = votes.computeIfAbsent(key.get().identifier(), k -> new int[noElevation + 1]);
				bands[elevation == null ? noElevation : elevation.ordinal()] += weight;
			}
		}

		Identifier bestBiome = null;
		int bestVotes = emptyVotes;
		for (Map.Entry<Identifier, int[]> e : votes.entrySet()) {
			int total = 0;
			for (int v : e.getValue()) total += v;
			if (total > bestVotes) {
				bestBiome = e.getKey();
				bestVotes = total;
			}
		}
		if (bestBiome == null) {
			return emptyVotes > 0 ? new TileKey(end ? END_VOID : EMPTY, null) : null;
		}
		int[] bands = votes.get(bestBiome);
		int bestBand = noElevation;
		for (int i = 0; i < bands.length; i++) {
			if (bands[i] > bands[bestBand]) bestBand = i;
		}
		TileKey best = new TileKey(bestBiome, bestBand == noElevation ? null : TileElevation.values()[bestBand]);
		return best;
	}

	/** Samples out of 16 that must show open lava for a chunk to count as lava sea. */
	static final int LAVA_SEA_SAMPLES = 8;

	/**
	 * Whether a chunk of a dimension with a roof lies over an open lava sea (the Nether's lava ocean): lava at the
	 * top of the sea with air right above it, in at least half of the chunk's sample columns. Lava sealed under
	 * netherrack doesn't count. Only the colored map uses this; the plain map draws the biome as before.
	 */
	public static boolean overLavaSea(ClientLevel level, int chunkX, int chunkZ) {
		if (!level.dimensionType().hasCeiling()) return false;
		int seaLevel = level.getSeaLevel();
		if (seaLevel - 1 < level.getMinY() || seaLevel >= level.getMaxY()) return false;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int lava = 0;
		for (int sx = 0; sx < 4; sx++) {
			for (int sz = 0; sz < 4; sz++) {
				int x = (chunkX << 4) + sx * 4 + 2;
				int z = (chunkZ << 4) + sz * 4 + 2;
				if (!level.getFluidState(pos.set(x, seaLevel - 1, z)).is(FluidTags.LAVA)) continue;
				if (level.getBlockState(pos.set(x, seaLevel, z)).isAir()) lava++;
			}
		}
		return lava >= LAVA_SEA_SAMPLES;
	}
}
