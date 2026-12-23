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
import net.minecraft.world.level.chunk.LevelChunk;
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
 * <p>
 * Dimensions with a roof (the Nether) are mapped the same way from their highest cavern floor: the roof is looked
 * through, so the map shows the ground you walk on under it, at its height.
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

	/** Samples out of 16 whose floor must be lava for a chunk to count as lava ({@link TileKey#lava}). */
	static final int LAVA_SAMPLES = 8;

	/**
	 * @param chunk  the chunk, already in the level; blocks are read from it rather than looked up in the level, as a
	 *               roofed dimension's columns are searched a block at a time
	 * @param colors if given, also records the color of the top block at each sample (leaves, water, snow...)
	 *               under its biome; in dimensions with a roof, the cavern floor's
	 */
	public static @Nullable TileKey scan(ClientLevel level, LevelChunk chunk, @Nullable SurfaceColors colors) {
		int minY = level.getMinY();
		int seaLevel = level.getSeaLevel();
		boolean ceiling = level.dimensionType().hasCeiling();
		// Islands over open void (the End, the Aether): no sea to measure height from, and empty columns are void
		// rather than unknown ground. Such dimensions set their sea level at the very bottom of the world.
		boolean end = level.dimension() == Level.END || (!ceiling && seaLevel <= minY);
		// Tall-terrain mods stretch the Overworld, not the caverns under a roof.
		float bandScale = ceiling ? 1.0F : heightScale(level);
		// Dimensions with a roof (the Nether, cave dimensions): columns with no cavern at all fall back to a fixed
		// height, kept inside the world for ones whose sea level sits near the roof.
		int ceilingSampleY = Math.clamp(seaLevel + 32, minY, level.getMaxY());
		// The roof's top: above it the Nether is empty void up to the build limit.
		int roofTop = Math.min(level.getMaxY(), minY + level.dimensionType().logicalHeight() - 1);
		int lavaSamples = 0;

		// Per biome: weighted votes for each elevation band, plus one slot for "no elevation".
		Map<Identifier, int[]> votes = new HashMap<>();
		int noElevation = TileElevation.values().length;
		int emptyVotes = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int sx = 0; sx < 4; sx++) {
			for (int sz = 0; sz < 4; sz++) {
				int x = chunk.getPos().getMinBlockX() + sx * 4 + 2;
				int z = chunk.getPos().getMinBlockZ() + sz * 4 + 2;
				int y;
				TileElevation elevation = null;
				boolean onFloor = false;
				if (ceiling) {
					int floor = cavernFloor(level, chunk, pos, x, z, roofTop, minY);
					onFloor = floor >= minY;
					if (!onFloor) {
						y = ceilingSampleY; // solid all the way down: no floor to draw
					} else {
						y = floor;
						elevation = TileElevation.fromBlocksAboveSea(y - seaLevel, bandScale);
						if (chunk.getFluidState(pos.set(x, y, z)).is(FluidTags.LAVA) || openLavaSea(level, chunk, pos, x, z, seaLevel, y)) lavaSamples++;
					}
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
				if (colors != null && onFloor) {
					// The cavern floor, as the Overworld's top block below. Lava isn't the biome's ground.
					BlockState floor = chunk.getBlockState(pos.set(x, y, z));
					if (floor.getFluidState().isEmpty()) {
						int rgb = BlockColorSampler.colorAt(level, pos, floor);
						if (rgb >= 0) colors.add(key.get().identifier(), rgb);
					}
				}
				if (colors != null && !ceiling) {
					int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
					if (top >= minY) {
						// Snow layers don't block movement, so the height map passes under them; but snow is what you
						// see from above, so it's the snow that's measured, not the snowy grass or dirt beneath.
						pos.set(x, top + 1, z);
						BlockState surface = chunk.getBlockState(pos);
						if (!surface.is(Blocks.SNOW)) {
							pos.set(x, top, z);
							surface = chunk.getBlockState(pos);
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
		return new TileKey(bestBiome, bestBand == noElevation ? null : TileElevation.values()[bestBand], lavaSamples >= LAVA_SAMPLES);
	}

	/**
	 * The highest cavern floor in a column of a dimension with a roof: down from the roof's top through the roof
	 * itself, then through the open cavern, to the first block you could stand on or a liquid. Returns its y, or a
	 * y below the world ({@code minY - 1}) if the column has no cavern.
	 */
	static int cavernFloor(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos, int x, int z, int roofTop, int minY) {
		int y = roofTop;
		while (y >= minY && !isGround(level, chunk, pos.set(x, y, z))) y--; // void above a roof that ends lower
		while (y >= minY && isGround(level, chunk, pos.set(x, y, z))) y--; // the roof
		while (y >= minY && !isGround(level, chunk, pos.set(x, y, z))) y--; // the cavern
		return y; // minY - 1 if the loops ran out of world
	}

	/** Open air above the lava sea, in blocks, for it to count: more than a crack under a ledge. */
	static final int LAVA_SEA_HEADROOM = 4;

	/** The thickest shelf over the lava sea that still lets the sea show: thicker ground is land seen from above. */
	static final int LAVA_SHELF_MAX = 4;

	/**
	 * Whether the column has open lava sea below its floor: lava at the top of the sea with clear air above it, under
	 * a shelf no thicker than {@link #LAVA_SHELF_MAX}. The Nether's caverns are stacked, so the highest floor is often
	 * a thin ledge or bridge over the sea; the lava is still what you see there, so the colored map shows it. Thick
	 * ground over the sea (a cliff, a soul sand valley's terraces, a delta's basalt) is drawn as that ground.
	 */
	static boolean openLavaSea(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos, int x, int z, int seaLevel,
		int floor) {
		if (floor < seaLevel || seaLevel - 1 < level.getMinY()) return false;
		if (!chunk.getFluidState(pos.set(x, seaLevel - 1, z)).is(FluidTags.LAVA)) return false;
		for (int y = seaLevel; y < seaLevel + LAVA_SEA_HEADROOM; y++) {
			if (isGround(level, chunk, pos.set(x, y, z))) return false;
		}
		int shelf = 0;
		for (int y = floor; y >= seaLevel && isGround(level, chunk, pos.set(x, y, z)); y--) {
			if (++shelf > LAVA_SHELF_MAX) return false;
		}
		return true;
	}

	/** Ground as the Overworld's height map sees it: blocks you can't walk through, and liquids. */
	private static boolean isGround(ClientLevel level, LevelChunk chunk, BlockPos pos) {
		BlockState state = chunk.getBlockState(pos);
		return !state.isAir() && (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty());
	}
}
