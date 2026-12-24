package io.github.mylesgit.parchmentatlas;

import io.github.mylesgit.parchmentatlas.data.Trails;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/**
 * Every setting the settings screen shows, declared once: which tab it's on, the values it can take, and what else
 * has to happen when it changes. The settings screen, the setup guide, the per-tab reset and the repair of a
 * hand-edited config file all work from this table, so they can't disagree. Free of game classes, so it can be
 * tested.
 *
 * <p>Each setting is read and written as a whole number: a switch is 0 (off) or 1 (on), a choice is its position in
 * the list, a number is itself.
 */
public final class Settings {
	public enum Tab { GENERAL, MAP, MARKERS, TRAILS, MINIMAP }

	/** What has to happen besides storing the value. */
	public enum Effect {
		NONE,
		/** The night theme's copies of the art are made again (see {@code Theme.clear}). */
		THEME
	}

	/**
	 * One setting.
	 *
	 * @param name  its field in {@link AtlasConfig}, as saved in the config file
	 * @param min   the smallest value it can be set to (a hand-edited file is pulled into {@code min..max})
	 * @param max   the largest
	 * @param steps for settings with a list of usual values (book size, autosave), what stepping goes through; a
	 *              hand-edited value between them steps to its neighbor. Null: every value from min to max
	 */
	public record Setting(String name, Tab tab, int min, int max, int @org.jspecify.annotations.Nullable [] steps, Effect effect,
	                      ToIntFunction<AtlasConfig> getter, ObjIntConsumer<AtlasConfig> setter) {
		public int get(AtlasConfig config) {
			return getter.applyAsInt(config);
		}

		public boolean on(AtlasConfig config) {
			return get(config) != 0;
		}

		/** Sets the value, pulled into range, and does whatever else the change needs. */
		public void set(AtlasConfig config, int value) {
			int clamped = Math.max(min, Math.min(max, value));
			if (clamped == get(config)) return;
			setter.accept(config, clamped);
			changed(this);
		}

		/** The next value ({@code direction} 1) or the previous (-1), wrapping around: what clicking its button does. */
		public void step(AtlasConfig config, int direction) {
			set(config, next(get(config), direction));
		}

		/** A switch on becomes off; anything off becomes its first "on" value (1). */
		public void flip(AtlasConfig config) {
			set(config, on(config) ? 0 : 1);
		}

		/**
		 * Every value stepping goes through, in order: the usual values for settings that have them, otherwise
		 * min to max. For showing all the choices, not just the current one.
		 */
		public int[] values() {
			if (steps != null) return steps.clone();
			int[] all = new int[max - min + 1];
			for (int i = 0; i < all.length; i++) all[i] = min + i;
			return all;
		}

		/** Whether the value differs from a fresh config's. */
		public boolean isChanged(AtlasConfig config) {
			return get(config) != get(new AtlasConfig());
		}

		int next(int current, int direction) {
			if (steps == null) return min + Math.floorMod(current - min + direction, max - min + 1);
			if (direction > 0) {
				for (int v : steps) if (v > current) return v;
				return steps[0];
			}
			for (int i = steps.length - 1; i >= 0; i--) if (steps[i] < current) return steps[i];
			return steps[steps.length - 1];
		}

		/** Back to the default, with its change effect. */
		public void reset(AtlasConfig config) {
			set(config, get(new AtlasConfig()));
		}

		/** Pulls a value read from the file into range, without change effects (nothing is shown yet). */
		void repair(AtlasConfig config) {
			setter.accept(config, Math.max(min, Math.min(max, get(config))));
		}
	}

	private static final List<Setting> ALL = new ArrayList<>();
	private static final List<Runnable> THEME_LISTENERS = new ArrayList<>();

	// ---- general -------------------------------------------------------------------------------------------------------

	public static final Setting BOOK_SIZE = number("bookSize", Tab.GENERAL, 50, 100, AtlasConfig.BOOK_SIZES, c -> c.bookSize, (c, v) -> c.bookSize = v);
	public static final Setting AUTOSAVE = number("autosaveMinutes", Tab.GENERAL, 1, 60, AtlasConfig.AUTOSAVE_MINUTES, c -> c.autosaveMinutes, (c, v) -> c.autosaveMinutes = v);
	public static final Setting SCALE_BAR = toggle("showScaleBar", Tab.GENERAL, c -> c.showScaleBar, (c, v) -> c.showScaleBar = v);
	public static final Setting EDGE_COORDINATES = toggle("edgeCoordinates", Tab.GENERAL, c -> c.edgeCoordinates, (c, v) -> c.edgeCoordinates = v);
	public static final Setting ATLAS_SOUNDS = toggle("atlasSounds", Tab.GENERAL, c -> c.atlasSounds, (c, v) -> c.atlasSounds = v);
	public static final Setting CURSOR_INFO = toggle("showCursorInfo", Tab.GENERAL, c -> c.showCursorInfo, (c, v) -> c.showCursorInfo = v);
	public static final Setting UPDATE_NOTICE = toggle("updateNotice", Tab.GENERAL, c -> c.updateNotice, (c, v) -> c.updateNotice = v);
	/** 0 follows the game's Screen Effects, 1 on, 2 off. */
	public static final Setting REDUCE_MOTION = number("reduceMotion", Tab.GENERAL, 0, 2, null, c -> c.reduceMotion, (c, v) -> c.reduceMotion = v);

	// ---- map -----------------------------------------------------------------------------------------------------------

	public static final Setting DARK_MODE = add(new Setting("darkMode", Tab.MAP, 0, 1, null, Effect.THEME,
		c -> c.darkMode ? 1 : 0, (c, v) -> c.darkMode = v != 0));
	public static final Setting BIOME_COLORS = toggle("biomeColors", Tab.MAP, c -> c.biomeColors, (c, v) -> c.biomeColors = v);
	public static final Setting BIOME_BLEND = number("biomeBlend", Tab.MAP, 0, 3, null, c -> c.biomeBlend, (c, v) -> c.biomeBlend = v);
	public static final Setting PORTAL_OVERLAY = toggle("portalOverlay", Tab.MAP, c -> c.portalOverlay, (c, v) -> c.portalOverlay = v);
	public static final Setting MAP_LETTERING = toggle("mapLettering", Tab.MAP, c -> c.mapLettering, (c, v) -> c.mapLettering = v);
	public static final Setting TORN_EDGE = toggle("tornEdge", Tab.MAP, c -> c.tornEdge, (c, v) -> c.tornEdge = v);
	public static final Setting BOOK_CREASE = toggle("bookCrease", Tab.MAP, c -> c.bookCrease, (c, v) -> c.bookCrease = v);
	public static final Setting SHOW_PLAYER = toggle("showPlayer", Tab.MAP, c -> c.showPlayer, (c, v) -> c.showPlayer = v);

	// ---- markers -------------------------------------------------------------------------------------------------------

	public static final Setting MARKER_SIZE = choice("markerSize", Tab.MARKERS, AtlasConfig.MarkerSize.values(), AtlasConfig.MarkerSize.NORMAL,
		c -> c.markerSize, (c, v) -> c.markerSize = v);
	public static final Setting DEATH_MARKERS = choice("deathMarkers", Tab.MARKERS, AtlasConfig.DeathMarkers.values(), AtlasConfig.DeathMarkers.LATEST,
		c -> c.deathMarkers, (c, v) -> c.deathMarkers = v);
	/** Marker names on the map: 0 off, 1 when zoomed in, 2 always. */
	public static final Setting MARKER_LABELS = number("markerLabels", Tab.MARKERS, 0, 2, null, c -> c.markerLabels, (c, v) -> c.markerLabels = v);
	public static final Setting CHAT_LINKS = toggle("chatLinks", Tab.MARKERS, c -> c.chatLinks, (c, v) -> c.chatLinks = v);
	/** An index into {@link AtlasConfig#LABEL_SIZES}. */
	public static final Setting LABEL_SIZE = number("labelSize", Tab.MARKERS, 0, AtlasConfig.LABEL_SIZES.length - 1, null, c -> c.labelSize, (c, v) -> c.labelSize = v);
	public static final Setting CROSSHAIR_SNAP = toggle("crosshairSnap", Tab.MARKERS, c -> c.crosshairSnap, (c, v) -> c.crosshairSnap = v);

	// ---- trails --------------------------------------------------------------------------------------------------------

	/** 0 off (and not recorded), 1 this session, 2 the last three sessions. */
	public static final Setting TRAILS = number("trails", Tab.TRAILS, 0, 2, null, c -> c.trails, (c, v) -> c.trails = v);
	/** 0 the theme's ink, else 1 + an index into {@link Trails#COLORS}. */
	public static final Setting TRAIL_COLOR = number("trailColor", Tab.TRAILS, 0, Trails.COLORS.length, null, c -> c.trailColor, (c, v) -> c.trailColor = v);
	/** 0 short, 1 medium, 2 long, 3 unlimited (see {@link Trails#LENGTHS}). */
	public static final Setting TRAIL_LENGTH = number("trailLength", Tab.TRAILS, 0, 3, null, c -> c.trailLength, (c, v) -> c.trailLength = v);

	// ---- minimap -------------------------------------------------------------------------------------------------------

	public static final Setting MINIMAP = toggle("minimap", Tab.MINIMAP, c -> c.minimap, (c, v) -> c.minimap = v);
	public static final Setting MINIMAP_SHAPE = choice("minimapShape", Tab.MINIMAP, AtlasConfig.MinimapShape.values(), AtlasConfig.MinimapShape.SQUARE,
		c -> c.minimapShape, (c, v) -> c.minimapShape = v);
	public static final Setting MINIMAP_SIZE = number("minimapSize", Tab.MINIMAP, 0, AtlasConfig.MINIMAP_SIZES.length - 1, null, c -> c.minimapSize, (c, v) -> c.minimapSize = v);
	public static final Setting MINIMAP_BORDER = choice("minimapBorder", Tab.MINIMAP, AtlasConfig.MinimapBorder.values(), AtlasConfig.MinimapBorder.OPEN_PAGE,
		c -> c.minimapBorder, (c, v) -> c.minimapBorder = v);
	public static final Setting MINIMAP_ZOOM = number("minimapZoom", Tab.MINIMAP, 0, AtlasConfig.MINIMAP_ZOOMS.length - 1, null, c -> c.minimapZoom, (c, v) -> c.minimapZoom = v);
	public static final Setting MINIMAP_CORNER = choice("minimapCorner", Tab.MINIMAP, AtlasConfig.MinimapCorner.values(), AtlasConfig.MinimapCorner.TOP_LEFT,
		c -> c.minimapCorner, (c, v) -> c.minimapCorner = v);
	public static final Setting MINIMAP_COORDINATES = toggle("minimapCoordinates", Tab.MINIMAP, c -> c.minimapCoordinates, (c, v) -> c.minimapCoordinates = v);
	public static final Setting MINIMAP_ROTATE = toggle("minimapRotate", Tab.MINIMAP, c -> c.minimapRotate, (c, v) -> c.minimapRotate = v);
	/** Percent; one of {@link AtlasConfig#MINIMAP_OPACITIES}. */
	public static final Setting MINIMAP_MAP_OPACITY = number("minimapMapOpacity", Tab.MINIMAP, 10, 100, AtlasConfig.MINIMAP_OPACITIES,
		c -> c.minimapMapOpacity, (c, v) -> c.minimapMapOpacity = v);
	public static final Setting MINIMAP_RIM_OPACITY = number("minimapRimOpacity", Tab.MINIMAP, 0, 100, AtlasConfig.MINIMAP_RIM_OPACITIES,
		c -> c.minimapRimOpacity, (c, v) -> c.minimapRimOpacity = v);

	private Settings() {
	}

	/** Every setting, in the order above. */
	public static List<Setting> all() {
		return List.copyOf(ALL);
	}

	/** The settings on one tab, in the order above. */
	public static List<Setting> on(Tab tab) {
		List<Setting> list = new ArrayList<>();
		for (Setting s : ALL) if (s.tab() == tab) list.add(s);
		return list;
	}

	/** Puts every setting on {@code tab} back to its default. */
	public static void reset(AtlasConfig config, Tab tab) {
		for (Setting s : on(tab)) s.reset(config);
	}

	/** Pulls every setting read from a file into range: what a hand-edited file might have broken. */
	static void repair(AtlasConfig config) {
		for (Setting s : ALL) s.repair(config);
	}

	/** Runs {@code listener} whenever a setting with {@link Effect#THEME} changes. */
	public static void onThemeChange(Runnable listener) {
		THEME_LISTENERS.add(listener);
	}

	/** Tells listeners about a change made outside {@link Setting#set}, e.g. resetting every setting at once. */
	public static void themeChanged() {
		for (Runnable r : THEME_LISTENERS) r.run();
	}

	private static void changed(Setting setting) {
		if (setting.effect() == Effect.THEME) themeChanged();
	}

	private static Setting add(Setting setting) {
		ALL.add(setting);
		return setting;
	}

	private static Setting toggle(String name, Tab tab, java.util.function.Predicate<AtlasConfig> get, BiConsumer<AtlasConfig, Boolean> set) {
		return add(new Setting(name, tab, 0, 1, null, Effect.NONE, c -> get.test(c) ? 1 : 0, (c, v) -> set.accept(c, v != 0)));
	}

	private static Setting number(String name, Tab tab, int min, int max, int @org.jspecify.annotations.Nullable [] steps,
	                              ToIntFunction<AtlasConfig> get, ObjIntConsumer<AtlasConfig> set) {
		return add(new Setting(name, tab, min, max, steps, Effect.NONE, get, set));
	}

	/** A choice from an enum; a missing value (a hand-edited file) reads as {@code fallback}. */
	private static <E extends Enum<E>> Setting choice(String name, Tab tab, E[] values, E fallback,
	                                                  Function<AtlasConfig, E> get, BiConsumer<AtlasConfig, E> set) {
		return add(new Setting(name, tab, 0, values.length - 1, null, Effect.NONE, c -> {
			E e = get.apply(c);
			return (e != null ? e : fallback).ordinal();
		}, (c, v) -> set.accept(c, values[v])));
	}
}
