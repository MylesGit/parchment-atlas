package io.github.mylesgit.parchmentatlas;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Settings, stored as {@code config/parchment_atlas.json}. Edited in-game from the atlas's settings bookmark, or from
 * Mod Menu if it's installed.
 */
public final class AtlasConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("parchment_atlas.json");

	public enum DeathMarkers { OFF, LATEST, ALL }

	public enum MarkerSize {
		SMALL(0.75F), NORMAL(1.0F), LARGE(1.35F);

		public final float factor;

		MarkerSize(float factor) {
			this.factor = factor;
		}
	}

	public static final int[] BOOK_SIZES = {70, 80, 90, 95, 100};
	public static final int[] AUTOSAVE_MINUTES = {1, 2, 5, 10};

	/** Share of the screen the book fills, in percent. */
	public int bookSize = 95;
	public MarkerSize markerSize = MarkerSize.NORMAL;
	public DeathMarkers deathMarkers = DeathMarkers.LATEST;
	public int autosaveMinutes = 2;
	public boolean showScaleBar = true;
	public boolean showCursorInfo = true;
	/** "Night parchment": dark pages with light ink. */
	public boolean darkMode = false;
	/** Wash each biome in its own color under the ink, instead of plain parchment. */
	public boolean biomeColors = false;
	/** How far biome colors blend into their neighbors, in tiles: 0 (off) to 3 (high). */
	public int biomeBlend = 2;
	/**
	 * Portal planning: on the Nether map, show the explored Overworld faintly at 1/8 scale, and on the Overworld map
	 * the Nether at 8x, so you can see where a portal on one side comes out on the other.
	 */
	public boolean portalOverlay = false;
	/** Trail lines of where you've walked: 0 off (and not recorded), 1 this session, 2 the last three sessions. */
	public int trails = 1;
	/** Trail line color: 0 the theme's ink (dark on parchment, light at night), else 1 + an index into Marker.COLORS. */
	public int trailColor = 0;
	/** How far back trails reach before fading out: 0 short, 1 medium, 2 long, 3 unlimited (see Trails.LENGTHS). */
	public int trailLength = 1;
	/** Marker names on the map: 0 off, 1 when zoomed in, 2 always. */
	public int markerLabels = 1;
	/** How you're shown on the map: 0 an arrow, 1 your skin's face with a pointer, 2 a dot with a pointer. */
	public int playerIcon = 0;
	/** The player icon's color: 0 its own (a white arrow, or the theme's ink), else 1 + an index into Marker.COLORS. */
	public int playerColor = 0;
	/** The player icon's size: 0 small, 1 normal, 2 large. */
	public int playerSize = 1;

	private static AtlasConfig instance = new AtlasConfig();

	public static AtlasConfig get() {
		return instance;
	}

	public static void load() {
		if (!Files.isRegularFile(FILE)) {
			save();
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
			AtlasConfig loaded = GSON.fromJson(reader, AtlasConfig.class);
			if (loaded != null) instance = loaded.sanitized();
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read {}, using defaults", FILE, e);
		}
	}

	/** Every setting back to its default (saved when the settings screen closes). */
	public static void resetToDefaults() {
		instance = new AtlasConfig();
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
				GSON.toJson(instance, writer);
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save {}", FILE, e);
		}
	}

	/** Repairs values a hand-edited file might have broken. */
	private AtlasConfig sanitized() {
		if (markerSize == null) markerSize = MarkerSize.NORMAL;
		biomeBlend = Math.max(0, Math.min(3, biomeBlend));
		trails = Math.max(0, Math.min(2, trails));
		trailLength = Math.max(0, Math.min(3, trailLength));
		markerLabels = Math.max(0, Math.min(2, markerLabels));
		playerIcon = Math.max(0, Math.min(2, playerIcon));
		playerColor = Math.max(0, Math.min(io.github.mylesgit.parchmentatlas.data.Marker.COLORS.length, playerColor));
		playerSize = Math.max(0, Math.min(2, playerSize));
		trailColor = Math.max(0, Math.min(io.github.mylesgit.parchmentatlas.data.Marker.COLORS.length, trailColor));
		if (deathMarkers == null) deathMarkers = DeathMarkers.LATEST;
		bookSize = Math.max(50, Math.min(100, bookSize));
		autosaveMinutes = Math.max(1, Math.min(60, autosaveMinutes));
		return this;
	}

	/** Next value in a list, wrapping around (for the cycle buttons in the settings screen). */
	public static int next(int[] options, int current) {
		for (int i = 0; i < options.length; i++) {
			if (options[i] > current) return options[i];
		}
		return options[0];
	}
}
