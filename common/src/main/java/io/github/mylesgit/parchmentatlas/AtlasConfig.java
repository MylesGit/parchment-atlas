package io.github.mylesgit.parchmentatlas;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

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
	private static final Path FILE = Platform.get().configDir().resolve("parchment_atlas.json");

	public enum DeathMarkers { OFF, LATEST, ALL }

	public enum MarkerSize {
		SMALL(0.75F), NORMAL(1.0F), LARGE(1.35F);

		public final float factor;

		MarkerSize(float factor) {
			this.factor = factor;
		}
	}

	public enum MinimapShape { SQUARE, CIRCLE }

	public enum MinimapCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

	/** Minimap sizes in GUI pixels, and how many blocks one GUI pixel shows at each zoom. */
	public static final int[] MINIMAP_SIZES = {64, 96, 128};
	public static final double[] MINIMAP_ZOOMS = {0.5, 1, 2, 4};

	public static final int[] BOOK_SIZES = {70, 80, 90, 95, 100};
	public static final int[] AUTOSAVE_MINUTES = {1, 2, 5, 10};

	/** Share of the screen the book fills, in percent. */
	public int bookSize = 95;
	public MarkerSize markerSize = MarkerSize.NORMAL;
	public DeathMarkers deathMarkers = DeathMarkers.LATEST;
	public int autosaveMinutes = 2;
	public boolean showScaleBar = true;
	public boolean showCursorInfo = true;
	/** Ticks with block coordinates along the map's top and left edges. */
	public boolean edgeCoordinates = true;
	/** Soft book sounds when the atlas opens and closes, turns to another dimension, and when markers are saved or deleted. */
	public boolean atlasSounds = true;
	/**
	 * Letter marker names and the scale bar onto the map in the atlas's own small capitals with a paper halo. Off
	 * draws them in Minecraft's font on a parchment backing, as before.
	 */
	public boolean mapLettering = true;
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
	/**
	 * Markers can't be dragged: a drag that starts on one moves the map instead, and a click still opens it. Switched
	 * with the padlock bookmark or K in the atlas.
	 */
	public boolean markersLocked = false;
	/** Trail lines of where you've walked: 0 off (and not recorded), 1 this session, 2 the last three sessions. */
	public int trails = 1;
	/** Trail line color: 0 the theme's ink (dark on parchment, light at night), else 1 + an index into Trails.COLORS. */
	public int trailColor = 0;
	/** How far back trails reach before fading out: 0 short, 1 medium, 2 long, 3 unlimited (see Trails.LENGTHS). */
	public int trailLength = 1;
	/** Marker names on the map: 0 off, 1 when zoomed in, 2 always. */
	public int markerLabels = 1;
	/** Icon and style combinations used most recently, newest first (see RecentMarkers). Not a setting. */
	public java.util.List<String> recentMarkers = new java.util.ArrayList<>();
	/** Set once you've right-clicked the map, so the "right-click to add a marker" hint stops showing. Not a setting. */
	public boolean seenMapMenu = false;
	/** Whether the first-open guide has been shown and closed. */
	public boolean seenGuide = false;
	/** The edge of the explored map drawn as torn paper. */
	public boolean tornEdge = true;
	/** The book's fold (the shading down the spine) drawn over the map, as if the atlas lay open. */
	public boolean bookCrease = true;
	public boolean minimap = false;
	public MinimapShape minimapShape = MinimapShape.SQUARE;
	/** Index into {@link #MINIMAP_SIZES}. */
	public int minimapSize = 1;
	/** Index into {@link #MINIMAP_ZOOMS}. */
	public int minimapZoom = 1;
	public MinimapCorner minimapCorner = MinimapCorner.TOP_LEFT;
	public boolean minimapCoordinates = true;
	/** Whether the minimap turns so the way you face is always up (otherwise north is up). */
	public boolean minimapRotate = false;
	/** Shared markers ("Name (x, z)") in chat become links that add them to the atlas. */
	public boolean chatLinks = true;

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
		java.util.List<String> recent = instance.recentMarkers;
		boolean seenMapMenu = instance.seenMapMenu, seenGuide = instance.seenGuide;
		instance = new AtlasConfig();
		instance.seenGuide = seenGuide;
		instance.recentMarkers = recent;
		instance.seenMapMenu = seenMapMenu;
	}

	/**
	 * Puts the named settings (field names) back to their defaults, leaving every other setting as it is: the
	 * settings screen's per-tab reset.
	 */
	public static void resetFields(java.util.Collection<String> names) {
		AtlasConfig defaults = new AtlasConfig();
		for (String name : names) {
			try {
				java.lang.reflect.Field field = AtlasConfig.class.getField(name);
				field.set(instance, field.get(defaults));
			} catch (ReflectiveOperationException e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't reset setting {}", name, e);
			}
		}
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
		if (recentMarkers == null) recentMarkers = new java.util.ArrayList<>();
		biomeBlend = Math.max(0, Math.min(3, biomeBlend));
		trails = Math.max(0, Math.min(2, trails));
		trailLength = Math.max(0, Math.min(3, trailLength));
		markerLabels = Math.max(0, Math.min(2, markerLabels));
		trailColor = Math.max(0, Math.min(io.github.mylesgit.parchmentatlas.data.Trails.COLORS.length, trailColor));
		if (deathMarkers == null) deathMarkers = DeathMarkers.LATEST;
		if (minimapShape == null) minimapShape = MinimapShape.SQUARE;
		if (minimapCorner == null) minimapCorner = MinimapCorner.TOP_LEFT;
		minimapSize = Math.max(0, Math.min(MINIMAP_SIZES.length - 1, minimapSize));
		minimapZoom = Math.max(0, Math.min(MINIMAP_ZOOMS.length - 1, minimapZoom));
		bookSize = Math.max(50, Math.min(100, bookSize));
		autosaveMinutes = Math.max(1, Math.min(60, autosaveMinutes));
		return this;
	}
}
