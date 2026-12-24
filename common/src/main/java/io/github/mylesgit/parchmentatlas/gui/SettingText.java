package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.Settings;
import io.github.mylesgit.parchmentatlas.Settings.Tab;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

/**
 * How a setting reads and when it applies, for the settings screen and the setup guide: its name's translation key
 * (which takes the value as its argument), how each value reads, the setting (see {@link Settings}: its tab, values and
 * what changes with it), its tooltip, and when it applies (with the tooltip that says why not, otherwise).
 */
record SettingText(String labelKey, IntFunction<Component> valueText, Settings.Setting value, String tooltipKey,
		BooleanSupplier applies, @Nullable String notApplicableKey) {
	SettingText(String labelKey, IntFunction<Component> valueText, Settings.Setting value, String tooltipKey) {
		this(labelKey, valueText, value, tooltipKey, () -> true, null);
	}

	Tab tab() {
		return value.tab();
	}

	/** "Theme: Night", as the row's button reads. */
	Component label() {
		return Component.translatable(labelKey, current());
	}

	/** The value it has now, on its own: "Night". */
	Component current() {
		return valueText.apply(value.get(AtlasConfig.get()));
	}

	/** Whether it does anything right now. */
	boolean applicable() {
		return applies.getAsBoolean();
	}

	/** The row of one setting. */
	static SettingText of(Settings.Setting setting) {
		for (SettingText text : all()) if (text.value() == setting) return text;
		throw new IllegalArgumentException(setting.name());
	}

	/** Values read from a translation key per value: {@code key.0}, {@code key.1}... */
	private static IntFunction<Component> numbered(String key) {
		return v -> Component.translatable(key + "." + v);
	}

	/** Values read from an enum's names: {@code key.small}, {@code key.normal}... */
	private static IntFunction<Component> named(String key, Enum<?>[] values) {
		return v -> Component.translatable(key + "." + values[v].name().toLowerCase(Locale.ROOT));
	}

	/** A switch whose two values have names of their own. */
	private static IntFunction<Component> either(String offKey, String onKey) {
		return v -> Component.translatable(v != 0 ? onKey : offKey);
	}

	private static final IntFunction<Component> ON_OFF = v -> onOff(v != 0);

	private static IntFunction<Component> percent() {
		return v -> Component.literal(v + "%");
	}

	/** Every row of the settings screen, in the order its tabs list them. */
	static List<SettingText> all() {
		AtlasConfig c = AtlasConfig.get();
		String k = "gui.parchment_atlas.settings.";
		List<SettingText> list = new ArrayList<>();
		BooleanSupplier biomes = () -> c.biomeColors;
		BooleanSupplier trailsOn = () -> c.trails != 0;
		list.add(new SettingText(k + "theme", either(k + "theme.light", k + "theme.dark"), Settings.DARK_MODE, k + "theme.tooltip"));
		list.add(new SettingText(k + "map_colors", either(k + "map_colors.parchment", k + "map_colors.biomes"), Settings.BIOME_COLORS, k + "map_colors.tooltip"));
		list.add(new SettingText(k + "biome_blend", numbered(k + "biome_blend"), Settings.BIOME_BLEND, k + "biome_blend.tooltip",
			biomes, k + "biome_blend.needs_biomes"));
		list.add(new SettingText(k + "portal_overlay", ON_OFF, Settings.PORTAL_OVERLAY, k + "portal_overlay.tooltip"));
		list.add(new SettingText(k + "map_lettering", either(k + "map_lettering.minecraft", k + "map_lettering.atlas"), Settings.MAP_LETTERING, k + "map_lettering.tooltip",
			() -> !MapLabels.plainLanguage(), k + "map_lettering.plain_language"));
		list.add(new SettingText(k + "torn_edge", ON_OFF, Settings.TORN_EDGE, k + "torn_edge.tooltip"));
		list.add(new SettingText(k + "book_crease", ON_OFF, Settings.BOOK_CREASE, k + "book_crease.tooltip"));
		list.add(new SettingText(k + "show_player", either(k + "show_player.hidden", k + "show_player.shown"), Settings.SHOW_PLAYER, k + "show_player.tooltip"));
		BooleanSupplier minimapOn = () -> c.minimap;
		String needsMinimap = k + "minimap.needs_minimap";
		list.add(new SettingText(k + "minimap", ON_OFF, Settings.MINIMAP, k + "minimap.tooltip"));
		list.add(new SettingText(k + "minimap_shape", named(k + "minimap_shape", AtlasConfig.MinimapShape.values()), Settings.MINIMAP_SHAPE,
			k + "minimap_shape.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_size", numbered(k + "minimap_size"), Settings.MINIMAP_SIZE, k + "minimap_size.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_border", named(k + "minimap_border", AtlasConfig.MinimapBorder.values()), Settings.MINIMAP_BORDER,
			k + "minimap_border.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_zoom", numbered(k + "minimap_zoom"), Settings.MINIMAP_ZOOM, k + "minimap_zoom.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_corner", named(k + "minimap_corner", AtlasConfig.MinimapCorner.values()), Settings.MINIMAP_CORNER,
			k + "minimap_corner.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_coordinates", ON_OFF, Settings.MINIMAP_COORDINATES, k + "minimap_coordinates.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_rotation", either(k + "minimap_rotation.north", k + "minimap_rotation.with_you"), Settings.MINIMAP_ROTATE,
			k + "minimap_rotation.tooltip", () -> c.minimap && !VanillaOptions.reduceMotion(), k + "minimap_rotation.needs"));
		list.add(new SettingText(k + "minimap_map_opacity", percent(), Settings.MINIMAP_MAP_OPACITY, k + "minimap_map_opacity.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "minimap_rim_opacity", percent(), Settings.MINIMAP_RIM_OPACITY, k + "minimap_rim_opacity.tooltip", minimapOn, needsMinimap));
		list.add(new SettingText(k + "trails", numbered(k + "trails"), Settings.TRAILS, k + "trails.tooltip"));
		list.add(new SettingText(k + "trail_color", numbered(k + "trail_color"), Settings.TRAIL_COLOR, k + "trail_color.tooltip",
			trailsOn, k + "trails.needs_trails"));
		list.add(new SettingText(k + "trail_length", numbered(k + "trail_length"), Settings.TRAIL_LENGTH, k + "trail_length.tooltip",
			trailsOn, k + "trails.needs_trails"));
		list.add(new SettingText(k + "book_size", percent(), Settings.BOOK_SIZE, k + "book_size.tooltip"));
		list.add(new SettingText(k + "marker_size", named(k + "marker_size", AtlasConfig.MarkerSize.values()), Settings.MARKER_SIZE, k + "marker_size.tooltip"));
		list.add(new SettingText(k + "death_markers", named(k + "death_markers", AtlasConfig.DeathMarkers.values()), Settings.DEATH_MARKERS, k + "death_markers.tooltip"));
		list.add(new SettingText(k + "autosave", v -> Component.literal(Integer.toString(v)), Settings.AUTOSAVE, k + "autosave.tooltip"));
		list.add(new SettingText(k + "scale_bar", ON_OFF, Settings.SCALE_BAR, k + "scale_bar.tooltip"));
		list.add(new SettingText(k + "edge_coordinates", ON_OFF, Settings.EDGE_COORDINATES, k + "edge_coordinates.tooltip"));
		list.add(new SettingText(k + "atlas_sounds", ON_OFF, Settings.ATLAS_SOUNDS, k + "atlas_sounds.tooltip"));
		list.add(new SettingText(k + "cursor_info", ON_OFF, Settings.CURSOR_INFO, k + "cursor_info.tooltip"));
		list.add(new SettingText(k + "update_notice", ON_OFF, Settings.UPDATE_NOTICE, k + "update_notice.tooltip"));
		list.add(new SettingText(k + "reduce_motion", numbered(k + "reduce_motion"), Settings.REDUCE_MOTION, k + "reduce_motion.tooltip"));
		list.add(new SettingText(k + "marker_labels", numbered(k + "marker_labels"), Settings.MARKER_LABELS, k + "marker_labels.tooltip"));
		list.add(new SettingText(k + "label_size", v -> Component.literal(AtlasConfig.LABEL_SIZES[v] + "%"), Settings.LABEL_SIZE, k + "label_size.tooltip",
			() -> c.markerLabels != 0, k + "label_size.needs_labels"));
		list.add(new SettingText(k + "chat_links", ON_OFF, Settings.CHAT_LINKS, k + "chat_links.tooltip"));
		list.add(new SettingText(k + "crosshair_snap", ON_OFF, Settings.CROSSHAIR_SNAP, k + "crosshair_snap.tooltip"));
		return list;
	}

	private static Component onOff(boolean value) {
		return value ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
	}
}
