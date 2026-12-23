package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Settings;
import io.github.mylesgit.parchmentatlas.Settings.Tab;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.data.Trails;
import io.github.mylesgit.parchmentatlas.version.PageButton;
import io.github.mylesgit.parchmentatlas.version.PageScreen;
import io.github.mylesgit.parchmentatlas.version.Widgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.ChatFormatting;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

/**
 * Settings on a parchment page, in tabs (General, Map, Markers, Trails): each setting is a button that cycles
 * through its values (right-click or Shift-click goes back), with a tooltip explaining it. Settings that don't
 * apply right now (Biome Blend on an ink-only map, trail options with trails off) are grayed out and say why.
 * Everything is drawn in ink on parchment, like the atlas. Tabs keep the page short enough for any window. Saved
 * on Done/Esc. Opened from the atlas's settings bookmark, or from Mod Menu.
 */
public class ConfigScreen extends PageScreen {
	private static final int ROW_H = 22, TITLE_H = 12, TAB_ROW_H = 20, TAB_H = 14, PAGE_W = 220, TAB_GAP = 4;
	/** The ↺ at the end of a changed setting's row. */
	private static final int RESET_W = 16;

	/**
	 * One setting's row: its name's translation key (which takes the value as its argument), how each value reads,
	 * the setting (see {@link Settings}: its tab, values and what changes with it), its tooltip, and when it applies
	 * (with the tooltip that says why not, otherwise).
	 */
	private record Setting(String labelKey, IntFunction<Component> valueText, Settings.Setting value, String tooltipKey,
			BooleanSupplier applies, @Nullable String notApplicableKey) {
		Setting(String labelKey, IntFunction<Component> valueText, Settings.Setting value, String tooltipKey) {
			this(labelKey, valueText, value, tooltipKey, () -> true, null);
		}

		Tab tab() {
			return value.tab();
		}

		/** "Theme: Night", as the row's button reads. */
		Component label() {
			return Component.translatable(labelKey, valueText.apply(value.get(AtlasConfig.get())));
		}
	}

	/** A setting's button, kept so its text and grayed-out state can follow other settings. */
	private record Row(Setting setting, SettingButton button, InkButton reset) {
	}

	private final List<Row> rows = new ArrayList<>();
	/** Whether the click being handled had Shift held (the Reset button then resets every tab). */
	private boolean shiftClick;
	private @Nullable SettingButton trailColorButton;

	/** The tab last shown, so reopening the settings goes back to it. */
	private static Tab currentTab = Tab.GENERAL;

	private final @Nullable Screen parent;
	private boolean titleShown = true;
	/** Reset asks for a second click before resetting everything. */
	private boolean resetArmed;
	/** Clear Trails asks for a second click too. */
	private boolean clearTrailsArmed;
	/** The trails Clear Trails just erased, so the same button can put them back. */
	private @Nullable Trails clearedTrails;
	/** Where Share Markers wrote its file: clicking it again opens the folder. */
	private java.nio.file.@Nullable Path exportedFolder;
	private java.nio.file.@Nullable Path sharedMapFolder;
	private int panelX, panelY, panelW, panelH;
	/** Each button's tooltip, drawn on parchment (see {@link ParchmentTooltip}) instead of Minecraft's purple box. */
	private final java.util.Map<Button, Component> tips = new java.util.IdentityHashMap<>();

	public ConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("gui.parchment_atlas.settings"));
		this.parent = parent;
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

	private List<Setting> settings() {
		AtlasConfig c = AtlasConfig.get();
		String k = "gui.parchment_atlas.settings.";
		List<Setting> list = new ArrayList<>();
		BooleanSupplier biomes = () -> c.biomeColors;
		BooleanSupplier trailsOn = () -> c.trails != 0;
		list.add(new Setting(k + "theme", either(k + "theme.light", k + "theme.dark"), Settings.DARK_MODE, k + "theme.tooltip"));
		list.add(new Setting(k + "map_colors", either(k + "map_colors.parchment", k + "map_colors.biomes"), Settings.BIOME_COLORS, k + "map_colors.tooltip"));
		list.add(new Setting(k + "biome_blend", numbered(k + "biome_blend"), Settings.BIOME_BLEND, k + "biome_blend.tooltip",
			biomes, k + "biome_blend.needs_biomes"));
		list.add(new Setting(k + "portal_overlay", ON_OFF, Settings.PORTAL_OVERLAY, k + "portal_overlay.tooltip"));
		list.add(new Setting(k + "map_lettering", either(k + "map_lettering.minecraft", k + "map_lettering.atlas"), Settings.MAP_LETTERING, k + "map_lettering.tooltip",
			() -> !MapLabels.plainLanguage(), k + "map_lettering.plain_language"));
		list.add(new Setting(k + "torn_edge", ON_OFF, Settings.TORN_EDGE, k + "torn_edge.tooltip"));
		list.add(new Setting(k + "book_crease", ON_OFF, Settings.BOOK_CREASE, k + "book_crease.tooltip"));
		list.add(new Setting(k + "show_player", either(k + "show_player.hidden", k + "show_player.shown"), Settings.SHOW_PLAYER, k + "show_player.tooltip"));
		BooleanSupplier minimapOn = () -> c.minimap;
		String needsMinimap = k + "minimap.needs_minimap";
		list.add(new Setting(k + "minimap", ON_OFF, Settings.MINIMAP, k + "minimap.tooltip"));
		list.add(new Setting(k + "minimap_shape", named(k + "minimap_shape", AtlasConfig.MinimapShape.values()), Settings.MINIMAP_SHAPE,
			k + "minimap_shape.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "minimap_size", numbered(k + "minimap_size"), Settings.MINIMAP_SIZE, k + "minimap_size.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "minimap_zoom", numbered(k + "minimap_zoom"), Settings.MINIMAP_ZOOM, k + "minimap_zoom.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "minimap_corner", named(k + "minimap_corner", AtlasConfig.MinimapCorner.values()), Settings.MINIMAP_CORNER,
			k + "minimap_corner.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "minimap_coordinates", ON_OFF, Settings.MINIMAP_COORDINATES, k + "minimap_coordinates.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "minimap_rotation", either(k + "minimap_rotation.north", k + "minimap_rotation.with_you"), Settings.MINIMAP_ROTATE,
			k + "minimap_rotation.tooltip", () -> c.minimap && !VanillaOptions.reduceMotion(), k + "minimap_rotation.needs"));
		list.add(new Setting(k + "minimap_map_opacity", percent(), Settings.MINIMAP_MAP_OPACITY, k + "minimap_map_opacity.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "minimap_rim_opacity", percent(), Settings.MINIMAP_RIM_OPACITY, k + "minimap_rim_opacity.tooltip", minimapOn, needsMinimap));
		list.add(new Setting(k + "trails", numbered(k + "trails"), Settings.TRAILS, k + "trails.tooltip"));
		list.add(new Setting(k + "trail_color", numbered(k + "trail_color"), Settings.TRAIL_COLOR, k + "trail_color.tooltip",
			trailsOn, k + "trails.needs_trails"));
		list.add(new Setting(k + "trail_length", numbered(k + "trail_length"), Settings.TRAIL_LENGTH, k + "trail_length.tooltip",
			trailsOn, k + "trails.needs_trails"));
		list.add(new Setting(k + "book_size", percent(), Settings.BOOK_SIZE, k + "book_size.tooltip"));
		list.add(new Setting(k + "marker_size", named(k + "marker_size", AtlasConfig.MarkerSize.values()), Settings.MARKER_SIZE, k + "marker_size.tooltip"));
		list.add(new Setting(k + "death_markers", named(k + "death_markers", AtlasConfig.DeathMarkers.values()), Settings.DEATH_MARKERS, k + "death_markers.tooltip"));
		list.add(new Setting(k + "autosave", v -> Component.literal(Integer.toString(v)), Settings.AUTOSAVE, k + "autosave.tooltip"));
		list.add(new Setting(k + "scale_bar", ON_OFF, Settings.SCALE_BAR, k + "scale_bar.tooltip"));
		list.add(new Setting(k + "edge_coordinates", ON_OFF, Settings.EDGE_COORDINATES, k + "edge_coordinates.tooltip"));
		list.add(new Setting(k + "atlas_sounds", ON_OFF, Settings.ATLAS_SOUNDS, k + "atlas_sounds.tooltip"));
		list.add(new Setting(k + "cursor_info", ON_OFF, Settings.CURSOR_INFO, k + "cursor_info.tooltip"));
		list.add(new Setting(k + "update_notice", ON_OFF, Settings.UPDATE_NOTICE, k + "update_notice.tooltip"));
		list.add(new Setting(k + "reduce_motion", numbered(k + "reduce_motion"), Settings.REDUCE_MOTION, k + "reduce_motion.tooltip"));
		list.add(new Setting(k + "marker_labels", numbered(k + "marker_labels"), Settings.MARKER_LABELS, k + "marker_labels.tooltip"));
		list.add(new Setting(k + "label_size", v -> Component.literal(AtlasConfig.LABEL_SIZES[v] + "%"), Settings.LABEL_SIZE, k + "label_size.tooltip",
			() -> c.markerLabels != 0, k + "label_size.needs_labels"));
		list.add(new Setting(k + "chat_links", ON_OFF, Settings.CHAT_LINKS, k + "chat_links.tooltip"));
		list.add(new Setting(k + "crosshair_snap", ON_OFF, Settings.CROSSHAIR_SNAP, k + "crosshair_snap.tooltip"));
		return list;
	}

	/** Rows on the tallest tab, so the page keeps one size as you switch tabs. */
	private static int maxRows(List<Setting> settings) {
		int max = 0;
		for (Tab tab : Tab.values()) {
			int n = 0;
			for (Setting s : settings) if (s.tab() == tab) n++;
			if (tab == Tab.TRAILS || tab == Tab.MARKERS || tab == Tab.GENERAL) n++; // Clear Trails, Share Markers, Run Setup Again with World Atlases
			if (tab == Tab.MARKERS) n++; // Share Map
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
			SettingButton button = new SettingButton(x0, y, PAGE_W - RESET_W - 2, 20, s, b -> step(s, 1));
			addRenderableWidget(button);
			// Back to the default for just this setting; only there while it's been changed.
			InkButton reset = new InkButton(x0 + PAGE_W - RESET_W, y, RESET_W, 20, Component.literal("↺"), b -> {
				s.value().reset(AtlasConfig.get());
				refreshRows();
			}, false) {
				// The narrator reads what it does, not the "↺" sign.
				@Override
				protected MutableComponent createNarrationMessage() {
					return wrapDefaultNarrationMessage(Component.translatable("gui.parchment_atlas.narrate.reset_one", s.label()));
				}
			};
			addRenderableWidget(reset);
			rows.add(new Row(s, button, reset));
			if (s.value() == Settings.TRAIL_COLOR) trailColorButton = button;
			y += ROW_H;
		}
		refreshRows();
		if (currentTab == Tab.TRAILS) addClearTrails(x0, y);
		if (currentTab == Tab.MARKERS) {
			addExportMarkers(x0, y);
			addShareMap(x0, y + ROW_H);
		}
		if (currentTab == Tab.GENERAL) {
			int w = (PAGE_W - TAB_GAP) / 2;
			addRunSetup(x0, y, w);
			addWorldAtlases(x0 + PAGE_W - w, y, w);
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
			else Settings.reset(AtlasConfig.get(), currentTab);
			shiftClick = false;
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
	private void addWorldAtlases(int x, int y, int w) {
		InkButton atlases = new InkButton(x, y, w, 20, Component.translatable("gui.parchment_atlas.settings.world_atlases"),
			b -> minecraft.gui.setScreen(new WorldAtlasesScreen(this)), false);
		tips.put(atlases, Component.translatable("gui.parchment_atlas.settings.world_atlases.tooltip"));
		addRenderableWidget(atlases);
	}

	/**
	 * Share Markers: writes this world's markers (not death markers) to a file in the exports folder, to send to a
	 * friend, who drops it onto their atlas. A second click opens the folder.
	 */
	/** Run Setup Again: back to the atlas with the first-open setup showing. Needs a world open. */
	private void addRunSetup(int x, int y, int w) {
		boolean inWorld = ParchmentAtlas.storage() != null && minecraft.level != null;
		InkButton run = new InkButton(x, y, w, 20, Component.translatable("gui.parchment_atlas.settings.run_setup"), b -> {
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
					new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(MarkerShare.toJson(storage.markers().snapshot())));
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
		s.value().step(AtlasConfig.get(), direction);
		refreshRows();
	}

	private void refreshRows() {
		AtlasConfig config = AtlasConfig.get();
		for (Row row : rows) {
			Setting s = row.setting();
			boolean applies = s.applies().getAsBoolean();
			row.button().active = applies;
			row.button().setMessage(s.label());
			MutableComponent tip = Component.translatable(s.tooltipKey());
			if (!applies && s.notApplicableKey() != null) {
				tip = Component.translatable(s.notApplicableKey()).append("\n\n").append(tip);
			}
			// Every choice, the current one in bold: a button that cycles shows only one at a time.
			int[] values = s.value().values();
			if (values.length > 2) {
				MutableComponent choices = Component.translatable("gui.parchment_atlas.settings.choices");
				int current = s.value().get(config);
				for (int i = 0; i < values.length; i++) {
					choices.append(i == 0 ? " " : ", ");
					Component name = s.valueText().apply(values[i]);
					choices.append(values[i] == current ? name.copy().withStyle(ChatFormatting.BOLD) : name);
				}
				tip.append("\n\n").append(choices);
			}
			tips.put(row.button(), tip);
			boolean changed = s.value().isChanged(config);
			Widgets.setVisible(row.reset(), changed);
			row.reset().active = changed;
			// A changed setting makes room for its reset button; otherwise it runs the page's full width, so every
			// row's right edge lines up with the buttons under the list.
			row.button().setWidth(changed ? PAGE_W - RESET_W - 2 : PAGE_W);
			tips.put(row.reset(), Component.translatable("gui.parchment_atlas.settings.reset_one",
				s.valueText().apply(s.value().get(new AtlasConfig()))));
		}
	}

	/** The last thing done was a key press, not a mouse move: the focused button shows its tooltip. */
	private boolean keyboardFocus;

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		keyboardFocus = true;
		// Enter on Done leads back to the atlas.
		return OpeningKey.handle(event.key(), () -> super.keyPressed(event));
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		keyboardFocus = false;
		super.mouseMoved(mouseX, mouseY);
	}

	/** The scroll wheel over a setting steps through its values: down for the next, up for the one before. */
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0) {
			for (Row row : rows) {
				if (row.button().active && row.button().isMouseOver(mouseX, mouseY)) {
					step(row.setting(), scrollY > 0 ? -1 : 1);
					return true;
				}
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/**
	 * A setting's button. Settings with more than two values show it: small arrows at both ends (click steps
	 * forward, right-click back) and a dot for each value under the text, the current one filled, so the player can
	 * see how many choices there are and where this one sits among them.
	 */
	private static final class SettingButton extends InkButton {
		private final Setting setting;

		SettingButton(int x, int y, int width, int height, Setting setting, OnPress onPress) {
			super(x, y, width, height, setting.label(), onPress, false);
			this.setting = setting;
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
			super.draw(g);
			int[] values = setting.value().values();
			if (values.length <= 2) return;
			int ink = active ? Theme.inkSoft() : (Theme.inkSoft() & 0xFFFFFF) | 0x60000000;
			int x0 = getX(), x1 = getX() + getWidth(), my = getY() + getHeight() / 2;
			for (int i = 0; i < 3; i++) {
				g.fill(x0 + 4 + i, my - 2 + i, x0 + 5 + i, my + 3 - i, ink); // ◂
				g.fill(x1 - 5 - i, my - 2 + i, x1 - 4 - i, my + 3 - i, ink); // ▸
			}
			if (values.length > 12) return;
			int current = setting.value().get(AtlasConfig.get());
			int dotsW = values.length * 3 - 1, dx = x0 + (getWidth() - dotsW) / 2, dy = getY() + getHeight() - 4;
			for (int i = 0; i < values.length; i++) {
				int c = values[i] == current ? (active ? Theme.ink() : ink) : (ink & 0xFFFFFF) | 0x50000000;
				g.fill(dx + i * 3, dy, dx + i * 3 + 2, dy + 2, c);
			}
		}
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
	private static final class TabButton extends PageButton {
		private final boolean open;

		TabButton(int x, int y, int width, int height, Component message, boolean open, OnPress onPress) {
			super(x, y, width, height, message, onPress);
			this.open = open;
		}

		@Override
		protected void draw(GuiGraphicsExtractor g) {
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
	protected void drawBackdrop(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xA0000000);
	}

	@Override
	protected void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		BookRenderer.drawPage(BookRenderer.of(g), panelX, panelY, panelW, panelH);
		// No drop shadow: centeredText always adds one, and a near-black shadow under dark ink smudges it on parchment.
		if (titleShown) g.text(font, title, panelX + (panelW - font.width(title)) / 2, panelY + BookRenderer.PAGE_INSET_TOP, Theme.ink(), false);
		drawWidgets(g);
		// A swatch of the trail color at the right end of its button, so you see the color without opening the map.
		SettingButton colorButton = trailColorButton;
		if (colorButton != null) {
			int color = Theme.trail();
			if (!colorButton.active) color = (color & 0xFFFFFF) | 0x60000000;
			int sx = colorButton.getX() + colorButton.getWidth() - 22, sy = colorButton.getY() + 5;
			g.fill(sx - 1, sy - 1, sx + 9, sy + 9, Theme.panelBorder());
			g.fill(sx, sy, sx + 8, sy + 8, color);
		}
		// The hovered button's tooltip, wrapped like Minecraft's. Bounds are checked by hand so a grayed-out setting
		// still says why it doesn't apply.
		// With the keyboard (Tab, arrows) or a controller, the focused button's tooltip shows below it instead.
		for (java.util.Map.Entry<Button, Component> tip : tips.entrySet()) {
			Button b = tip.getKey();
			boolean over = Widgets.isVisible(b) && mouseX >= b.getX() && mouseX < b.getX() + b.getWidth() && mouseY >= b.getY() && mouseY < b.getY() + b.getHeight();
			if (over || keyboardFocus && Widgets.isVisible(b) && b.isFocused()) {
				int tx = over ? mouseX : b.getX() + b.getWidth() / 2, ty = over ? mouseY : b.getY() + b.getHeight();
				ParchmentTooltip.draw(g, font, font.split(tip.getValue(), 170), tx, ty, width, height);
				break;
			}
		}
	}
}
