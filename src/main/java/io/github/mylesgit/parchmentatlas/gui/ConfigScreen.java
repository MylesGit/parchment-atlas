package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Settings on a parchment page, in tabs (General, Map, Markers, Trails): each setting is a button that cycles
 * through its values, with a tooltip explaining it. Tabs keep the page short enough for any window. Saved on
 * Done/Esc. Opened from the atlas's settings bookmark, or from Mod Menu.
 */
public class ConfigScreen extends Screen {
	private static final int ROW_H = 22, TITLE_H = 12, TAB_ROW_H = 24, PAGE_W = 220, TAB_GAP = 4;

	enum Tab { GENERAL, MAP, MARKERS, TRAILS }

	private record Setting(Supplier<Component> label, Runnable advance, String tooltipKey, Tab tab) {
	}

	/** The tab last shown, so reopening the settings goes back to it. */
	private static Tab currentTab = Tab.GENERAL;

	private final @Nullable Screen parent;
	private boolean titleShown = true;
	/** Reset asks for a second click before resetting everything. */
	private boolean resetArmed;
	private int panelX, panelY, panelW, panelH;

	public ConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("gui.parchment_atlas.settings"));
		this.parent = parent;
	}

	private static Component value(String key, Enum<?> e) {
		return Component.translatable(key + "." + e.name().toLowerCase(Locale.ROOT));
	}

	private List<Setting> settings() {
		AtlasConfig c = AtlasConfig.get();
		List<Setting> list = new ArrayList<>();
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.theme",
				Component.translatable(c.darkMode ? "gui.parchment_atlas.settings.theme.dark" : "gui.parchment_atlas.settings.theme.light")),
			() -> {
				c.darkMode = !c.darkMode;
				Theme.clear(); // dark copies of the art are made again on demand; the map repaints itself
			}, "gui.parchment_atlas.settings.theme.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.map_colors",
				Component.translatable(c.biomeColors ? "gui.parchment_atlas.settings.map_colors.biomes" : "gui.parchment_atlas.settings.map_colors.parchment")),
			() -> c.biomeColors = !c.biomeColors, "gui.parchment_atlas.settings.map_colors.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.biome_blend",
				Component.translatable("gui.parchment_atlas.settings.biome_blend." + c.biomeBlend)),
			() -> c.biomeBlend = (c.biomeBlend + 1) % 4, "gui.parchment_atlas.settings.biome_blend.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.portal_overlay",
				c.portalOverlay ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF),
			() -> c.portalOverlay = !c.portalOverlay, "gui.parchment_atlas.settings.portal_overlay.tooltip", Tab.MAP));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.trails",
				Component.translatable("gui.parchment_atlas.settings.trails." + c.trails)),
			() -> c.trails = (c.trails + 1) % 3, "gui.parchment_atlas.settings.trails.tooltip", Tab.TRAILS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.trail_color",
				Component.translatable("gui.parchment_atlas.settings.trail_color." + c.trailColor)),
			() -> c.trailColor = (c.trailColor + 1) % (Marker.COLORS.length + 1), "gui.parchment_atlas.settings.trail_color.tooltip", Tab.TRAILS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.trail_length",
				Component.translatable("gui.parchment_atlas.settings.trail_length." + c.trailLength)),
			() -> c.trailLength = (c.trailLength + 1) % 4, "gui.parchment_atlas.settings.trail_length.tooltip", Tab.TRAILS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.book_size", c.bookSize + "%"),
			() -> c.bookSize = AtlasConfig.next(AtlasConfig.BOOK_SIZES, c.bookSize), "gui.parchment_atlas.settings.book_size.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.marker_size", value("gui.parchment_atlas.settings.marker_size", c.markerSize)),
			() -> c.markerSize = AtlasConfig.MarkerSize.values()[(c.markerSize.ordinal() + 1) % AtlasConfig.MarkerSize.values().length],
			"gui.parchment_atlas.settings.marker_size.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.death_markers", value("gui.parchment_atlas.settings.death_markers", c.deathMarkers)),
			() -> c.deathMarkers = AtlasConfig.DeathMarkers.values()[(c.deathMarkers.ordinal() + 1) % AtlasConfig.DeathMarkers.values().length],
			"gui.parchment_atlas.settings.death_markers.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.autosave", c.autosaveMinutes),
			() -> c.autosaveMinutes = AtlasConfig.next(AtlasConfig.AUTOSAVE_MINUTES, c.autosaveMinutes), "gui.parchment_atlas.settings.autosave.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.scale_bar", onOff(c.showScaleBar)),
			() -> c.showScaleBar = !c.showScaleBar, "gui.parchment_atlas.settings.scale_bar.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.cursor_info", onOff(c.showCursorInfo)),
			() -> c.showCursorInfo = !c.showCursorInfo, "gui.parchment_atlas.settings.cursor_info.tooltip", Tab.GENERAL));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.marker_labels",
				Component.translatable("gui.parchment_atlas.settings.marker_labels." + c.markerLabels)),
			() -> c.markerLabels = (c.markerLabels + 1) % 3, "gui.parchment_atlas.settings.marker_labels.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.player_icon",
				Component.translatable("gui.parchment_atlas.settings.player_icon." + c.playerIcon)),
			() -> c.playerIcon = (c.playerIcon + 1) % 3, "gui.parchment_atlas.settings.player_icon.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.player_color",
				c.playerColor == 0 ? Component.translatable("gui.parchment_atlas.settings.player_color.0")
					: Component.translatable("gui.parchment_atlas.settings.trail_color." + c.playerColor)),
			() -> c.playerColor = (c.playerColor + 1) % (Marker.COLORS.length + 1), "gui.parchment_atlas.settings.player_color.tooltip", Tab.MARKERS));
		list.add(new Setting(() -> Component.translatable("gui.parchment_atlas.settings.player_size",
				Component.translatable("gui.parchment_atlas.settings.player_size." + c.playerSize)),
			() -> c.playerSize = (c.playerSize + 1) % 3, "gui.parchment_atlas.settings.player_size.tooltip", Tab.MARKERS));
		return list;
	}

	/** Rows on the tallest tab, so the page keeps one size as you switch tabs. */
	private static int maxRows(List<Setting> settings) {
		int max = 0;
		for (Tab tab : Tab.values()) {
			int n = 0;
			for (Setting s : settings) if (s.tab() == tab) n++;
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
		List<Setting> settings = settings();
		int rows = maxRows(settings);
		// The title goes only if the page wouldn't fit otherwise (the smallest windows).
		titleShown = pageHeight(rows, true) <= height - 4;
		panelW = PAGE_W + 2 * BookRenderer.PAGE_INSET_X;
		panelH = pageHeight(rows, titleShown);
		panelX = (width - panelW) / 2;
		panelY = Math.max(2, (height - panelH) / 2);
		int x0 = panelX + BookRenderer.PAGE_INSET_X;
		int y = panelY + BookRenderer.PAGE_INSET_TOP + (titleShown ? TITLE_H : 0);

		// Tabs: the open one is shown pressed in (inactive).
		Tab[] tabs = Tab.values();
		int tabW = (PAGE_W - (tabs.length - 1) * TAB_GAP) / tabs.length;
		for (int i = 0; i < tabs.length; i++) {
			Tab tab = tabs[i];
			Button button = Button.builder(Component.translatable("gui.parchment_atlas.settings.tab." + tab.name().toLowerCase(Locale.ROOT)), b -> {
				currentTab = tab;
				minecraft.gui.setScreen(new ConfigScreen(parent));
			}).pos(x0 + i * (tabW + TAB_GAP), y).size(tabW, 20).build();
			button.active = tab != currentTab;
			addRenderableWidget(button);
		}
		y += TAB_ROW_H;

		for (Setting s : settings) {
			if (s.tab() != currentTab) continue;
			Button button = Button.builder(s.label().get(), b -> {
				s.advance().run();
				b.setMessage(s.label().get());
			}).pos(x0, y).size(PAGE_W, 20).tooltip(Tooltip.create(Component.translatable(s.tooltipKey()))).build();
			addRenderableWidget(button);
			y += ROW_H;
		}

		int bottomY = panelY + panelH - BookRenderer.PAGE_INSET_BOTTOM - 20;
		int half = (PAGE_W - TAB_GAP) / 2;
		addRenderableWidget(Button.builder(Component.translatable("gui.parchment_atlas.settings.reset"), b -> {
				if (!resetArmed) {
					resetArmed = true;
					// Plain button text: no color reads well on both the normal and hovered button; the words carry it.
					b.setMessage(Component.translatable("gui.parchment_atlas.settings.reset_confirm"));
					return;
				}
				AtlasConfig.resetToDefaults();
				Theme.clear();
				minecraft.gui.setScreen(new ConfigScreen(parent));
			}).pos(x0, bottomY).size(half, 20)
			.tooltip(Tooltip.create(Component.translatable("gui.parchment_atlas.settings.reset.tooltip"))).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
			.pos(x0 + PAGE_W - half, bottomY).size(half, 20).build());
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
	}
}
