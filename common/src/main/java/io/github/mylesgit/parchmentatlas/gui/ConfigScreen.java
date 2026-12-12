package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Settings on a parchment page, in tabs (General, Map, Markers, Trails): each setting is a button that cycles
 * through its values (right-click or Shift-click goes back), with a tooltip explaining it. Settings that don't
 * apply right now (Biome Blend on an ink-only map, trail options with trails off) are grayed out and say why.
 * Everything is drawn in ink on parchment, like the atlas. Tabs keep the page short enough for any window. Saved
 * on Done/Esc. Opened from the atlas's settings bookmark, or from Mod Menu.
 */
public class ConfigScreen extends Screen {
	private static final int ROW_H = 22, TITLE_H = 12, TAB_ROW_H = 20, TAB_H = 14, PAGE_W = 220, TAB_GAP = 4;

	enum Tab { GENERAL, MAP, MARKERS, TRAILS, MINIMAP }

	/** The settings (AtlasConfig field names) on each tab, for its Reset button. Keep in step with {@link #settings}. */
	private static final Map<Tab, List<String>> TAB_FIELDS = Map.of(
		Tab.GENERAL, List.of("bookSize", "autosaveMinutes", "showScaleBar", "edgeCoordinates", "atlasSounds", "showCursorInfo"),
		Tab.MAP, List.of("darkMode", "biomeColors", "biomeBlend", "portalOverlay", "mapLettering", "tornEdge", "bookCrease"),
		Tab.MARKERS, List.of("markerSize", "deathMarkers", "markerLabels", "chatLinks"),
		Tab.TRAILS, List.of("trails", "trailColor", "trailLength"),
		Tab.MINIMAP, List.of("minimap", "minimapShape", "minimapSize", "minimapZoom", "minimapCorner", "minimapCoordinates", "minimapRotate"));

	/**
	 * One setting: its label, how to step it (by +1 or -1), its tooltip, its tab, and when it applies (with the
	 * tooltip that says why not, otherwise).
	 */
	private record Setting(Supplier<Component> label, IntConsumer step, String tooltipKey, Tab tab,
			BooleanSupplier applies, @Nullable String notApplicableKey) {
		Setting(Supplier<Component> label, IntConsumer step, String tooltipKey, Tab tab) {
			this(label, step, tooltipKey, tab, () -> true, null);
		}
	}

	/** A setting's button, kept so its text and grayed-out state can follow other settings. */
	private record Row(Setting setting, InkButton button) {
	}

	private final List<Row> rows = new ArrayList<>();
	/** Whether the click being handled had Shift held (the Reset button then resets every tab). */
	private boolean shiftClick;
	private @Nullable InkButton trailColorButton;

	/** The tab last shown, so reopening the settings goes back to it. */
	private static Tab currentTab = Tab.GENERAL;

	private final @Nullable Screen parent;
	private boolean titleShown = true;
	/** Reset asks for a second click before resetting everything. */
	private boolean resetArmed;
	/** Clear Trails asks for a second click too. */
	private boolean clearTrailsArmed;
	/** The trails Clear Trails just erased, so the same button can put them back. */
	private io.github.mylesgit.parchmentatlas.data.@Nullable Trails clearedTrails;
	/** Where Export Markers wrote its file: clicking it again opens the folder. */
	private java.nio.file.@Nullable Path exportedFolder;
	private java.nio.file.@Nullable Path sharedMapFolder;
	private int panelX, panelY, panelW, panelH;
	/** Each button's tooltip, drawn on parchment (see {@link ParchmentTooltip}) instead of Minecraft's purple box. */
	private final java.util.Map<Button, Component> tips = new java.util.IdentityHashMap<>();

	public ConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("gui.parchment_atlas.settings"));
		this.parent = parent;
	}

	private static Component value(String key, Enum<?> e) {
		return Component.translatable(key + "." + e.name().toLowerCase(Locale.ROOT));
	}

	/** The next or previous of {@code count} values, wrapping around. */
	private static int cycle(int value, int direction, int count) {
		return Math.floorMod(value + direction, count);
	}

	/**
	 * The next larger (or, going back, smaller) entry of a sorted list of allowed values, wrapping around. A value
	 * edited by hand into the config file that isn't in the list steps to its nearest neighbor.
	 */
	private static int cycle(int[] values, int current, int direction) {
		if (direction > 0) {
			for (int v : values) if (v > current) return v;
			return values[0];
		}
		for (int i = values.length - 1; i >= 0; i--) if (values[i] < current) return values[i];
		return values[values.length - 1];
	}

	private List<Setting> settings() {
		AtlasConfig c = AtlasConfig.get();
		List<Setting> list = new ArrayList<>();
		BooleanSupplier biomes = () -> c.biomeColors;
		BooleanSupplier trailsOn = () -> c.trails != 0;
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.theme",
				Component.translatable(c.darkMode ? "gui.parchment_atlas.settings.theme.dark" : "gui.parchment_atlas.settings.theme.light")),
			d -> {
				c.darkMode = !c.darkMode;
				Theme.clear(); // dark copies of the art are made again on demand; the map repaints itself
			}, "gui.parchment_atlas.settings.theme.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.map_colors",
				Component.translatable(c.biomeColors ? "gui.parchment_atlas.settings.map_colors.biomes" : "gui.parchment_atlas.settings.map_colors.parchment")),
			d -> c.biomeColors = !c.biomeColors, "gui.parchment_atlas.settings.map_colors.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.biome_blend",
				Component.translatable("gui.parchment_atlas.settings.biome_blend." + c.biomeBlend)),
			d -> c.biomeBlend = cycle(c.biomeBlend, d, 4), "gui.parchment_atlas.settings.biome_blend.tooltip", Tab.MAP,
			biomes, "gui.parchment_atlas.settings.biome_blend.needs_biomes"));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.portal_overlay",
				c.portalOverlay ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF),
			d -> c.portalOverlay = !c.portalOverlay, "gui.parchment_atlas.settings.portal_overlay.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.map_lettering",
				Component.translatable(c.mapLettering ? "gui.parchment_atlas.settings.map_lettering.atlas" : "gui.parchment_atlas.settings.map_lettering.minecraft")),
			d -> c.mapLettering = !c.mapLettering, "gui.parchment_atlas.settings.map_lettering.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.torn_edge", onOff(c.tornEdge)),
			d -> c.tornEdge = !c.tornEdge, "gui.parchment_atlas.settings.torn_edge.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.book_crease", onOff(c.bookCrease)),
			d -> c.bookCrease = !c.bookCrease, "gui.parchment_atlas.settings.book_crease.tooltip", Tab.MAP));
		BooleanSupplier minimapOn = () -> c.minimap;
		String needsMinimap = "gui.parchment_atlas.settings.minimap.needs_minimap";
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap", onOff(c.minimap)),
			d -> c.minimap = !c.minimap, "gui.parchment_atlas.settings.minimap.tooltip", Tab.MINIMAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap_shape", value("gui.parchment_atlas.settings.minimap_shape", c.minimapShape)),
			d -> c.minimapShape = AtlasConfig.MinimapShape.values()[cycle(c.minimapShape.ordinal(), d, AtlasConfig.MinimapShape.values().length)],
			"gui.parchment_atlas.settings.minimap_shape.tooltip", Tab.MINIMAP, minimapOn, needsMinimap));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap_size",
				Component.translatable("gui.parchment_atlas.settings.minimap_size." + c.minimapSize)),
			d -> c.minimapSize = cycle(c.minimapSize, d, AtlasConfig.MINIMAP_SIZES.length),
			"gui.parchment_atlas.settings.minimap_size.tooltip", Tab.MINIMAP, minimapOn, needsMinimap));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap_zoom",
				Component.translatable("gui.parchment_atlas.settings.minimap_zoom." + c.minimapZoom)),
			d -> c.minimapZoom = cycle(c.minimapZoom, d, AtlasConfig.MINIMAP_ZOOMS.length),
			"gui.parchment_atlas.settings.minimap_zoom.tooltip", Tab.MINIMAP, minimapOn, needsMinimap));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap_corner", value("gui.parchment_atlas.settings.minimap_corner", c.minimapCorner)),
			d -> c.minimapCorner = AtlasConfig.MinimapCorner.values()[cycle(c.minimapCorner.ordinal(), d, AtlasConfig.MinimapCorner.values().length)],
			"gui.parchment_atlas.settings.minimap_corner.tooltip", Tab.MINIMAP, minimapOn, needsMinimap));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap_coordinates", onOff(c.minimapCoordinates)),
			d -> c.minimapCoordinates = !c.minimapCoordinates, "gui.parchment_atlas.settings.minimap_coordinates.tooltip", Tab.MINIMAP, minimapOn, needsMinimap));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.minimap_rotation",
				Component.translatable(c.minimapRotate ? "gui.parchment_atlas.settings.minimap_rotation.with_you" : "gui.parchment_atlas.settings.minimap_rotation.north")),
			d -> c.minimapRotate = !c.minimapRotate, "gui.parchment_atlas.settings.minimap_rotation.tooltip", Tab.MINIMAP, minimapOn, needsMinimap));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.trails",
				Component.translatable("gui.parchment_atlas.settings.trails." + c.trails)),
			d -> c.trails = cycle(c.trails, d, 3), "gui.parchment_atlas.settings.trails.tooltip", Tab.TRAILS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.trail_color",
				Component.translatable("gui.parchment_atlas.settings.trail_color." + c.trailColor)),
			d -> c.trailColor = cycle(c.trailColor, d, Marker.COLORS.length + 1), "gui.parchment_atlas.settings.trail_color.tooltip", Tab.TRAILS,
			trailsOn, "gui.parchment_atlas.settings.trails.needs_trails"));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.trail_length",
				Component.translatable("gui.parchment_atlas.settings.trail_length." + c.trailLength)),
			d -> c.trailLength = cycle(c.trailLength, d, 4), "gui.parchment_atlas.settings.trail_length.tooltip", Tab.TRAILS,
			trailsOn, "gui.parchment_atlas.settings.trails.needs_trails"));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.book_size", c.bookSize + "%"),
			d -> c.bookSize = cycle(AtlasConfig.BOOK_SIZES, c.bookSize, d), "gui.parchment_atlas.settings.book_size.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.marker_size", value("gui.parchment_atlas.settings.marker_size", c.markerSize)),
			d -> c.markerSize = AtlasConfig.MarkerSize.values()[cycle(c.markerSize.ordinal(), d, AtlasConfig.MarkerSize.values().length)],
			"gui.parchment_atlas.settings.marker_size.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.death_markers", value("gui.parchment_atlas.settings.death_markers", c.deathMarkers)),
			d -> c.deathMarkers = AtlasConfig.DeathMarkers.values()[cycle(c.deathMarkers.ordinal(), d, AtlasConfig.DeathMarkers.values().length)],
			"gui.parchment_atlas.settings.death_markers.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.autosave", c.autosaveMinutes),
			d -> c.autosaveMinutes = cycle(AtlasConfig.AUTOSAVE_MINUTES, c.autosaveMinutes, d), "gui.parchment_atlas.settings.autosave.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.scale_bar", onOff(c.showScaleBar)),
			d -> c.showScaleBar = !c.showScaleBar, "gui.parchment_atlas.settings.scale_bar.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.edge_coordinates", onOff(c.edgeCoordinates)),
			d -> c.edgeCoordinates = !c.edgeCoordinates, "gui.parchment_atlas.settings.edge_coordinates.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.atlas_sounds", onOff(c.atlasSounds)),
			d -> c.atlasSounds = !c.atlasSounds, "gui.parchment_atlas.settings.atlas_sounds.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.cursor_info", onOff(c.showCursorInfo)),
			d -> c.showCursorInfo = !c.showCursorInfo, "gui.parchment_atlas.settings.cursor_info.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.marker_labels",
				Component.translatable("gui.parchment_atlas.settings.marker_labels." + c.markerLabels)),
			d -> c.markerLabels = cycle(c.markerLabels, d, 3), "gui.parchment_atlas.settings.marker_labels.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.chat_links", onOff(c.chatLinks)),
			d -> c.chatLinks = !c.chatLinks, "gui.parchment_atlas.settings.chat_links.tooltip", Tab.MARKERS));
		return list;
	}

	/** Rows on the tallest tab, so the page keeps one size as you switch tabs. */
	private static int maxRows(List<Setting> settings) {
		int max = 0;
		for (Tab tab : Tab.values()) {
			int n = 0;
			for (Setting s : settings) if (s.tab() == tab) n++;
			if (tab == Tab.TRAILS || tab == Tab.MARKERS || tab == Tab.GENERAL) n++; // Clear Trails, Export Markers, Run Setup Again
			if (tab == Tab.MARKERS) n++; // Share Map
			if (tab == Tab.GENERAL) n++; // World Atlases
			max = Math.max(max, n);
		}
		return max;
	}

	/** Page height for a number of setting rows, with or without the title. */
	static int pageHeight(int rows, boolean title) {
		return BookRenderer.PAGE_INSET_TOP + (title ? TITLE_H : 0) + TAB_ROW_H + rows * ROW_H + 6 + 20 + BookRenderer.PAGE_INSET_BOTTOM;
	}

	@Override
	protected void init() {
		super.init();
		tips.clear();
		List<Setting> settings = settings();
		int rowCount = maxRows(settings);
		// The title goes only if the page wouldn't fit otherwise (the smallest windows).
		titleShown = pageHeight(rowCount, true) <= height - 4;
		panelW = PAGE_W + 2 * BookRenderer.PAGE_INSET_X;
		panelH = pageHeight(rowCount, titleShown);
		panelX = (width - panelW) / 2;
		panelY = Math.max(2, (height - panelH) / 2);
		int x0 = panelX + BookRenderer.PAGE_INSET_X;
		int y = panelY + BookRenderer.PAGE_INSET_TOP + (titleShown ? TITLE_H : 0);

		// Tabs: text in ink, the open one underlined, like the marker editor's Symbols / Structures.
		Tab[] tabs = Tab.values();
		int tabW = (PAGE_W - (tabs.length - 1) * TAB_GAP) / tabs.length;
		for (int i = 0; i < tabs.length; i++) {
			Tab tab = tabs[i];
			addRenderableWidget(new TabButton(x0 + i * (tabW + TAB_GAP), y, tabW, TAB_H,
				Component.translatable("gui.parchment_atlas.settings.tab." + tab.name().toLowerCase(Locale.ROOT)), tab == currentTab, b -> {
					if (tab == currentTab) return;
					currentTab = tab;
					minecraft.gui.setScreen(new ConfigScreen(parent));
				}));
		}
		y += TAB_ROW_H;

		rows.clear();
		trailColorButton = null;
		for (Setting s : settings) {
			if (s.tab() != currentTab) continue;
			InkButton button = new InkButton(x0, y, PAGE_W, 20, s.label().get(), b -> step(s, 1), false);
			addRenderableWidget(button);
			rows.add(new Row(s, button));
			if (s.tooltipKey().equals("gui.parchment_atlas.settings.trail_color.tooltip")) trailColorButton = button;
			y += ROW_H;
		}
		refreshRows();
		if (currentTab == Tab.TRAILS) addClearTrails(x0, y);
		if (currentTab == Tab.MARKERS) {
			addExportMarkers(x0, y);
			addShareMap(x0, y + ROW_H);
		}
		if (currentTab == Tab.GENERAL) {
			addRunSetup(x0, y);
			addWorldAtlases(x0, y + ROW_H);
		}

		int bottomY = panelY + panelH - BookRenderer.PAGE_INSET_BOTTOM - 20;
		int half = (PAGE_W - TAB_GAP) / 2;
		InkButton reset = new InkButton(x0, bottomY, half, 20, Component.translatable("gui.parchment_atlas.settings.reset"), b -> {
			if (!resetArmed) {
				resetArmed = true;
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.reset_confirm"));
				return;
			}
			// Shift resets every tab; otherwise just the one open.
			if (shiftClick) AtlasConfig.resetToDefaults();
			else AtlasConfig.resetFields(TAB_FIELDS.get(currentTab));
			shiftClick = false;
			Theme.clear();
			minecraft.gui.setScreen(new ConfigScreen(parent));
		}, false);
		tips.put(reset, (Component.translatable("gui.parchment_atlas.settings.reset.tooltip")));
		addRenderableWidget(reset);
		addRenderableWidget(new InkButton(x0 + PAGE_W - half, bottomY, half, 20, CommonComponents.GUI_DONE, b -> onClose(), false));
	}

	/**
	 * Clear Trails: erases the trails of the world you're in, after a second click (like Reset). Then the button
	 * offers to put them back until the settings close. Grayed out with no world open, e.g. from the mod list on the
	 * title screen.
	 */
	private void addClearTrails(int x, int y) {
		AtlasStorage storage = ParchmentAtlas.storage();
		boolean inWorld = storage != null && minecraft.level != null;
		InkButton clear = new InkButton(x, y, PAGE_W, 20, Component.translatable("gui.parchment_atlas.settings.clear_trails"), b -> {
			AtlasStorage s = ParchmentAtlas.storage();
			if (s == null) return;
			if (clearedTrails != null) {
				s.restoreTrails(clearedTrails);
				clearedTrails = null;
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.clear_trails_restored"));
				b.active = false;
				return;
			}
			if (!clearTrailsArmed) {
				clearTrailsArmed = true;
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.clear_trails_confirm"));
				return;
			}
			clearedTrails = s.trails().copy();
			s.trails().clear();
			b.setMessage(Component.translatable("gui.parchment_atlas.settings.clear_trails_undo"));
			tips.put(b, Component.translatable("gui.parchment_atlas.settings.clear_trails_undo.tooltip"));
		}, false);
		clear.active = inWorld;
		tips.put(clear, (Component.translatable(inWorld
			? "gui.parchment_atlas.settings.clear_trails.tooltip" : "gui.parchment_atlas.settings.clear_trails.no_world")));
		addRenderableWidget(clear);
	}

	/** World Atlases: every atlas saved on this computer, to switch, merge or rename. */
	private void addWorldAtlases(int x, int y) {
		InkButton atlases = new InkButton(x, y, PAGE_W, 20, Component.translatable("gui.parchment_atlas.settings.world_atlases"),
			b -> minecraft.gui.setScreen(new WorldAtlasesScreen(this)), false);
		tips.put(atlases, Component.translatable("gui.parchment_atlas.settings.world_atlases.tooltip"));
		addRenderableWidget(atlases);
	}

	/**
	 * Export Markers: writes this world's markers (not death markers) to a file in the exports folder, to send to a
	 * friend, who drops it onto their atlas. A second click opens the folder.
	 */
	/** Run Setup Again: back to the atlas with the first-open setup showing. Needs a world open. */
	private void addRunSetup(int x, int y) {
		boolean inWorld = ParchmentAtlas.storage() != null && minecraft.level != null;
		InkButton run = new InkButton(x, y, PAGE_W, 20, Component.translatable("gui.parchment_atlas.settings.run_setup"), b -> {
			AtlasConfig.save();
			AtlasScreen.requestSetup();
			minecraft.gui.setScreen(parent instanceof AtlasScreen ? parent : new AtlasScreen());
		}, false);
		run.active = inWorld;
		tips.put(run, Component.translatable(inWorld
			? "gui.parchment_atlas.settings.run_setup.tooltip" : "gui.parchment_atlas.settings.run_setup.no_world"));
		addRenderableWidget(run);
	}

	private void addExportMarkers(int x, int y) {
		boolean inWorld = ParchmentAtlas.storage() != null && minecraft.level != null;
		InkButton export = new InkButton(x, y, PAGE_W, 20, Component.translatable("gui.parchment_atlas.settings.export_markers"), b -> {
			if (exportedFolder != null) {
				OpenInSystem.open(exportedFolder.toUri());
				return;
			}
			AtlasStorage storage = ParchmentAtlas.storage();
			if (storage == null) return;
			java.nio.file.Path folder = io.github.mylesgit.parchmentatlas.Platform.get().gameDir().resolve(ParchmentAtlas.MOD_ID).resolve("exports");
			String name = "markers_" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".json";
			try {
				java.nio.file.Files.createDirectories(folder);
				java.nio.file.Files.writeString(folder.resolve(name),
					new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(MarkerShare.toJson(storage.markersSnapshot())));
				exportedFolder = folder;
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.export_markers_done", name));
			} catch (java.io.IOException e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't export markers", e);
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.export_markers_failed"));
			}
		}, false);
		export.active = inWorld;
		tips.put(export, (Component.translatable(inWorld
			? "gui.parchment_atlas.settings.export_markers.tooltip" : "gui.parchment_atlas.settings.export_markers.no_world")));
		addRenderableWidget(export);
	}

	/**
	 * Share Map: writes this world's explored map of every dimension, with its markers, to one file in the exports
	 * folder. A friend drops it onto their open atlas to add what they haven't explored. A second click opens the
	 * folder.
	 */
	private void addShareMap(int x, int y) {
		boolean inWorld = ParchmentAtlas.storage() != null && minecraft.level != null;
		InkButton share = new InkButton(x, y, PAGE_W, 20, Component.translatable("gui.parchment_atlas.settings.share_map"), b -> {
			if (sharedMapFolder != null) {
				OpenInSystem.open(sharedMapFolder.toUri());
				return;
			}
			AtlasStorage storage = ParchmentAtlas.storage();
			if (storage == null) return;
			java.nio.file.Path folder = io.github.mylesgit.parchmentatlas.Platform.get().gameDir().resolve(ParchmentAtlas.MOD_ID).resolve("exports");
			String name = "map_" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
				+ io.github.mylesgit.parchmentatlas.data.MapShare.EXTENSION;
			try {
				java.nio.file.Files.createDirectories(folder);
				io.github.mylesgit.parchmentatlas.data.MapShare.write(storage, folder.resolve(name));
				sharedMapFolder = folder;
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.export_markers_done", name));
			} catch (java.io.IOException e) {
				ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't save the shared map", e);
				b.setMessage(Component.translatable("gui.parchment_atlas.settings.share_map_failed"));
			}
		}, false);
		share.active = inWorld;
		tips.put(share, Component.translatable(inWorld
			? "gui.parchment_atlas.settings.share_map.tooltip" : "gui.parchment_atlas.settings.export_markers.no_world"));
		addRenderableWidget(share);
	}

	/** Steps a setting forward (+1) or back (-1), then updates every row: one setting can switch others on or off. */
	private void step(Setting s, int direction) {
		if (!s.applies().getAsBoolean()) return;
		s.step().accept(direction);
		refreshRows();
	}

	private void refreshRows() {
		for (Row row : rows) {
			Setting s = row.setting();
			boolean applies = s.applies().getAsBoolean();
			row.button().active = applies;
			row.button().setMessage(s.label().get());
			Component tip = Component.translatable(s.tooltipKey());
			if (!applies && s.notApplicableKey() != null) {
				tip = Component.translatable(s.notApplicableKey()).append("\n\n").append(tip);
			}
			tips.put(row.button(), (tip));
		}
	}

	/** The last thing done was a key press, not a mouse move: the focused button shows its tooltip. */
	private boolean keyboardFocus;

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		keyboardFocus = true;
		return super.keyPressed(event);
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		keyboardFocus = false;
		super.mouseMoved(mouseX, mouseY);
	}

	/** Right-click, or Shift-click, on a setting steps it back. */
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		shiftClick = event.hasShiftDown();
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		boolean shiftLeft = event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.hasShiftDown();
		if (right || shiftLeft) {
			for (Row row : rows) {
				if (row.button().active && row.button().isMouseOver(event.x(), event.y())) {
					step(row.setting(), -1);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** A settings tab: its name in ink, underlined while open, like the tabs in the marker editor. */
	private static final class TabButton extends Button {
		private final boolean open;

		TabButton(int x, int y, int width, int height, Component message, boolean open, OnPress onPress) {
			super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
			this.open = open;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			Font font = Minecraft.getInstance().font;
			Component text = getMessage();
			int w = font.width(text), tx = getX() + (getWidth() - w) / 2, ty = getY() + (getHeight() - 8) / 2;
			boolean lit = isHovered() || isFocused();
			g.text(font, text, tx, ty, open || lit ? Theme.ink() : Theme.inkSoft(), false);
			if (open) g.fill(tx, ty + 10, tx + w, ty + 11, Theme.ink());
			else if (lit) g.fill(tx, ty + 10, tx + w, ty + 11, Theme.hover());
		}
	}

	private static Component onOff(boolean value) {
		return value ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
	}

	@Override
	public void onClose() {
		AtlasConfig.save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, width, height, 0xA0000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		BookRenderer.drawPage(BookRenderer.of(g), panelX, panelY, panelW, panelH);
		// No drop shadow: centeredText always adds one, and a near-black shadow under dark ink smudges it on parchment.
		if (titleShown) g.text(font, title, panelX + (panelW - font.width(title)) / 2, panelY + BookRenderer.PAGE_INSET_TOP, Theme.ink(), false);
		super.extractRenderState(g, mouseX, mouseY, delta);
		// A swatch of the trail color at the right end of its button, so you see the color without opening the map.
		InkButton colorButton = trailColorButton;
		if (colorButton != null) {
			int color = AtlasConfig.get().trailColor == 0 ? Theme.ink() : ARGB.opaque(Marker.COLORS[AtlasConfig.get().trailColor - 1]);
			if (!colorButton.active) color = (color & 0xFFFFFF) | 0x60000000;
			int sx = colorButton.getX() + colorButton.getWidth() - 14, sy = colorButton.getY() + 6;
			g.fill(sx - 1, sy - 1, sx + 9, sy + 9, Theme.panelBorder());
			g.fill(sx, sy, sx + 8, sy + 8, color);
		}
		// The hovered button's tooltip, wrapped like Minecraft's. Bounds are checked by hand so a grayed-out setting
		// still says why it doesn't apply.
		// With the keyboard (Tab, arrows) or a controller, the focused button's tooltip shows below it instead.
		for (java.util.Map.Entry<Button, Component> tip : tips.entrySet()) {
			Button b = tip.getKey();
			boolean over = b.visible && mouseX >= b.getX() && mouseX < b.getX() + b.getWidth() && mouseY >= b.getY() && mouseY < b.getY() + b.getHeight();
			if (over || keyboardFocus && b.visible && b.isFocused()) {
				int tx = over ? mouseX : b.getX() + b.getWidth() / 2, ty = over ? mouseY : b.getY() + b.getHeight();
				ParchmentTooltip.draw(g, font, font.split(tip.getValue(), 170), tx, ty, width, height);
				break;
			}
		}
	}
}
