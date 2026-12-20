package io.github.mylesgit.parchmentatlas.tiles;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Loads biome tile providers from {@code assets/<ns>/atlas/biome/<path>.json} (same format as Antique Atlas 4)
 * and picks a fallback provider for biomes that have none, using vanilla and conventional biome tags.
 */
public final class BiomeTileProviders {
	private static final FileToIdConverter PROVIDERS = FileToIdConverter.json("atlas/biome");
	public static final Identifier PLAINS = Identifier.withDefaultNamespace("plains");
	/** The lava art (a molten crater with a rim), drawn on the colored map where a chunk is mostly lava from above. */
	public static final Identifier LAVA = Identifier.fromNamespaceAndPath("parchment_atlas", "feature/lava");

	private static Map<Identifier, TerrainTileProvider> providers = Map.of();
	private static final Map<Identifier, Optional<TerrainTileProvider>> fallbackCache = new HashMap<>();
	/** Bumped whenever the biome -> provider mapping may have changed, so render caches can reset. */
	private static int generation;

	private BiomeTileProviders() {
	}

	/** The provider for a biome id, falling back by biome tags, then plains. */
	public static @Nullable TerrainTileProvider get(Identifier biomeId) {
		TerrainTileProvider exact = providers.get(biomeId);
		if (exact != null) return exact;
		return fallbackCache.computeIfAbsent(biomeId, BiomeTileProviders::computeFallback).orElse(providers.get(PLAINS));
	}

	/** The lava art for a chunk, or null if no resource pack provides it. */
	public static @Nullable TileTexture lavaTexture(int chunkX, int chunkZ) {
		TerrainTileProvider lava = providers.get(LAVA);
		return lava == null ? null : lava.getTexture(chunkX, chunkZ, null);
	}

	/** Whether a tile texture is the lava art. */
	public static boolean isLava(TileTexture texture) {
		TerrainTileProvider lava = providers.get(LAVA);
		if (lava == null) return false;
		for (List<TileTexture> options : lava.textures().values()) if (options.contains(texture)) return true;
		return false;
	}

	public static void clearFallbacks() {
		fallbackCache.clear();
		lookalikes.clear();
		waterBiomes.clear();
		generation++;
	}

	public static int generation() {
		return generation;
	}

	private static Optional<TerrainTileProvider> computeFallback(Identifier biomeId) {
		Identifier lookalike = lookalikeFor(biomeId);
		return Optional.ofNullable(lookalike == null ? null : providers.get(lookalike));
	}

	private static final Map<Identifier, Optional<Identifier>> lookalikes = new HashMap<>();

	/**
	 * The vanilla biome a biome without its own tiles is drawn like (see {@link BiomeLookalike}), or null if it has
	 * its own tiles or the client doesn't know the biome.
	 */
	public static @Nullable Identifier lookalikeFor(Identifier biomeId) {
		if (providers.containsKey(biomeId)) return null;
		return lookalikes.computeIfAbsent(biomeId, id -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) return Optional.empty();
			Optional<? extends Holder<Biome>> holder = level.registryAccess().lookupOrThrow(Registries.BIOME)
				.get(ResourceKey.create(Registries.BIOME, id));
			if (holder.isEmpty()) return Optional.empty();
			List<String> tags = holder.get().tags().map(tag -> tag.location().toString()).toList();
			String vanilla = BiomeLookalike.choose(id.toString(), tags, climate(holder.get().value()));
			Identifier result = vanilla.indexOf(':') >= 0 ? Identifier.tryParse(vanilla) : Identifier.withDefaultNamespace(vanilla);
			if (result == null || !providers.containsKey(result)) result = PLAINS;
			ParchmentAtlas.LOGGER.info("[Parchment Atlas] Drawing biome {} like {}. A resource pack can give it its own tiles with atlas/biome/{}.json", id, result, id.getPath());
			return Optional.of(result);
		}).orElse(null);
	}

	/**
	 * The biome's climate. Temperature and rainfall live in Biome.climateSettings, which isn't public, so they're
	 * read by name (26.x runs with Mojang's names); if that ever fails, matching uses names and tags only.
	 */
	private static BiomeLookalike.Climate climate(Biome biome) {
		try {
			java.lang.reflect.Field field = Biome.class.getDeclaredField("climateSettings");
			field.setAccessible(true);
			Object settings = field.get(biome);
			Class<?> type = settings.getClass();
			float temperature = ((Number) type.getMethod("temperature").invoke(settings)).floatValue();
			float downfall = ((Number) type.getMethod("downfall").invoke(settings)).floatValue();
			boolean precipitation = (Boolean) type.getMethod("hasPrecipitation").invoke(settings);
			return new BiomeLookalike.Climate(temperature, downfall, precipitation, true);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.debug("[Parchment Atlas] Couldn't read biome climate", e);
			return BiomeLookalike.Climate.UNKNOWN;
		}
	}

	private static Map<Identifier, Integer> colors = Map.of();
	/** Biomes whose map color is always their own "color", not the color measured from their ground. */
	private static java.util.Set<Identifier> fixedColors = java.util.Set.of();
	/** Biomes that meet their neighbors at a crisp line instead of blending ("crisp_border"). */
	private static java.util.Set<Identifier> crispBorders = java.util.Set.of();

	/** "#7FAE62" or "7FAE62" -> opaque ARGB. */
	static int parseColor(String s) {
		String hex = s.startsWith("#") ? s.substring(1) : s;
		if (hex.length() != 6) throw new IllegalArgumentException("Color must be #RRGGBB, got " + s);
		return 0xFF000000 | Integer.parseInt(hex, 16);
	}

	/**
	 * The color a biome is washed with in the colored map style (ARGB), or 0 for none. Biomes without tiles of
	 * their own use the color of the vanilla biome they're drawn like; special tiles (the void) have none.
	 */
	private static final Map<Identifier, Boolean> waterBiomes = new HashMap<>();

	/** Ocean or river (or a modded biome drawn like one): kept apart from land when blending colors. */
	public static boolean isWater(Identifier biomeId) {
		return waterBiomes.computeIfAbsent(biomeId, id -> {
			Identifier drawnAs = providers.containsKey(id) ? id : lookalikeFor(id);
			String path = (drawnAs != null ? drawnAs : PLAINS).getPath();
			return path.contains("ocean") || path.contains("river");
		});
	}

	public static int colorFor(Identifier biomeId) {
		if (providers.containsKey(biomeId)) return colors.getOrDefault(biomeId, 0);
		Identifier lookalike = lookalikeFor(biomeId);
		return colors.getOrDefault(lookalike != null ? lookalike : PLAINS, 0);
	}

	/**
	 * Whether the biome's map color is its own "color" even where its ground was measured ("fixed_color"). The
	 * Nether's measured floors are all dull reds and grays, so its biomes keep a palette that tells them apart.
	 * Only the biome itself counts, not biomes drawn like it: a modded biome still shows its own ground's color.
	 */
	public static boolean hasFixedColor(Identifier biomeId) {
		return fixedColors.contains(biomeId);
	}

	/**
	 * Whether the biome meets other biomes at a crisp line when Biome Blend is off ("crisp_border"), as Nether biomes
	 * do in the game, rather than fading over a tile. Biomes drawn like one (modded Nether biomes) do too.
	 */
	public static boolean hasCrispBorder(Identifier biomeId) {
		if (providers.containsKey(biomeId)) return crispBorders.contains(biomeId);
		Identifier lookalike = lookalikeFor(biomeId);
		return lookalike != null && crispBorders.contains(lookalike);
	}

	public static void reload(ResourceManager manager) {
		Map<Identifier, TileTexture> textures = TileTextures.getTextures();
		Map<Identifier, TerrainTileProvider> loaded = new HashMap<>();
		Map<Identifier, Identifier> parents = new HashMap<>();
		Map<Identifier, Integer> loadedColors = new HashMap<>();
		java.util.Set<Identifier> loadedFixed = new java.util.HashSet<>(), loadedCrisp = new java.util.HashSet<>();
		for (Map.Entry<Identifier, Resource> e : PROVIDERS.listMatchingResources(manager).entrySet()) {
			Identifier id = PROVIDERS.fileToId(e.getKey());
			try (Reader reader = e.getValue().openAsReader()) {
				JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
				if (json.has("color")) loadedColors.put(id, parseColor(json.get("color").getAsString()));
				if (json.has("fixed_color") && json.get("fixed_color").getAsBoolean()) loadedFixed.add(id);
				if (json.has("crisp_border") && json.get("crisp_border").getAsBoolean()) loadedCrisp.add(id);
				if (json.has("parent")) {
					Identifier parent = Identifier.tryParse(json.get("parent").getAsString());
					if (parent != null) parents.put(id, parent);
					continue;
				}
				JsonElement texturesJson = json.get("textures");
				List<TileTexture> flat = resolveTextureList(textures, texturesJson);
				if (flat != null) {
					loaded.put(id, TerrainTileProvider.uniform(id, flat));
					continue;
				}
				JsonObject byElevation = texturesJson.getAsJsonObject();
				Map<TileElevation, List<TileTexture>> map = new EnumMap<>(TileElevation.class);
				List<TileElevation> skipped = new ArrayList<>();
				List<TileTexture> last = null;
				for (TileElevation elevation : TileElevation.values()) {
					if (byElevation.has(elevation.getName())) {
						last = resolveTextureList(textures, byElevation.get(elevation.getName()));
						if (last == null) throw new IllegalStateException("Malformed '" + elevation.getName() + "' in textures");
						map.put(elevation, last);
						for (TileElevation s : skipped) map.put(s, last);
						skipped.clear();
					} else {
						skipped.add(elevation);
					}
				}
				if (last == null) throw new IllegalStateException("No elevation keys in textures object");
				for (TileElevation s : skipped) map.put(s, last);
				loaded.put(id, new TerrainTileProvider(id, map));
			} catch (Exception ex) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Error reading biome tile provider {}", id, ex);
			}
		}
		parents.forEach((id, parent) -> {
			TerrainTileProvider p = loaded.get(parent);
			if (p != null) loaded.put(id, p);
			else ParchmentAtlas.LOGGER.error("[Parchment Atlas] Biome tile provider {} has missing parent {}", id, parent);
			if (!loadedColors.containsKey(id) && loadedColors.containsKey(parent)) loadedColors.put(id, loadedColors.get(parent));
			if (loadedCrisp.contains(parent)) loadedCrisp.add(id);
		});
		providers = Map.copyOf(loaded);
		colors = Map.copyOf(loadedColors);
		fixedColors = java.util.Set.copyOf(loadedFixed);
		crispBorders = java.util.Set.copyOf(loadedCrisp);
		clearFallbacks();
		ParchmentAtlas.LOGGER.info("[Parchment Atlas] Loaded {} biome tile providers", providers.size());
	}

	/** A string, an array of strings, or a {"texture": weight} object. Returns null for an elevation object. */
	private static @Nullable List<TileTexture> resolveTextureList(Map<Identifier, TileTexture> textures, JsonElement json) {
		List<TileTexture> out = new ArrayList<>();
		if (json instanceof JsonPrimitive p && p.isString()) {
			out.add(texture(textures, p.getAsString()));
		} else if (json instanceof JsonArray array) {
			for (JsonElement e : array) out.add(texture(textures, e.getAsString()));
		} else if (json instanceof JsonObject object && object.size() > 0
			&& object.entrySet().stream().allMatch(e -> e.getValue() instanceof JsonPrimitive jp && jp.isNumber())) {
			for (Map.Entry<String, JsonElement> e : object.entrySet()) {
				TileTexture t = texture(textures, e.getKey());
				for (int i = 0; i < e.getValue().getAsInt(); i++) out.add(t);
			}
		} else {
			return null;
		}
		return out;
	}

	private static TileTexture texture(Map<Identifier, TileTexture> textures, String id) {
		Identifier parsed = Identifier.tryParse(id);
		TileTexture t = parsed == null ? null : textures.get(parsed);
		if (t == null) throw new IllegalStateException("Tile texture " + id + " does not exist");
		return t;
	}
}
