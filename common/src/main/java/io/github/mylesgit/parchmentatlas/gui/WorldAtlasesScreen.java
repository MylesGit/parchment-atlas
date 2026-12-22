package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.MapShare;
import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.version.PageScreen;
import io.github.mylesgit.parchmentatlas.version.Widgets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every atlas saved on this computer, one per world or server, newest first: its name, address, markers and when it
 * was last played. From here an atlas can be used for the world you're in ("Use for this world", for a world that
 * turned up under a new address), merged into it (its markers and explored map are added; it stays as it was), or
 * renamed. Nothing here deletes an atlas. Opened from Settings > General, or from the atlas's "Use that atlas?"
 * question.
 */
public class WorldAtlasesScreen extends PageScreen {
	private static final int PAGE_W = 260, ROW_H = 30, BUTTON_H = 20, GAP = 4;

	private final @Nullable Screen parent;
	private List<WorldAtlases.Entry> entries = List.of();
	private int selected = -1, scroll;
	private int panelX, panelY, panelW, panelH, listX, listY, listRows;
	private @Nullable InkButton use, merge, rename;
	/** Merge asks for a second click, like Reset. */
	private boolean mergeArmed;
	/** The name being typed after Rename, over the selected row; null when not renaming. */
	private @Nullable EditBox nameBox;
	/** Keeps the space that pressed Rename out of the name. */
	private OpeningKey openingKey = new OpeningKey();
	/** What the last action did, shown under the title. */
	private @Nullable Component status;
	/** The last thing done was a key press: show the focused button's tooltip. */
	private boolean keyboardFocus;
	private final Map<Button, Component> tips = new IdentityHashMap<>();

	public WorldAtlasesScreen(@Nullable Screen parent) {
		super(Component.translatable("gui.parchment_atlas.atlases.title"));
		this.parent = parent;
	}

	private @Nullable String current() {
		AtlasStorage storage = ParchmentAtlas.storage();
		return storage == null || minecraft.level == null ? null : storage.key();
	}

	@Override
	protected void init() {
		tips.clear();
		String keep = selected >= 0 && selected < entries.size() ? entries.get(selected).folder() : null;
		entries = WorldAtlases.list(AtlasStorage.root());
		selected = -1;
		for (int i = 0; i < entries.size(); i++) if (entries.get(i).folder().equals(keep)) selected = i;
		if (selected < 0) {
			// Start on the first atlas that isn't the one you're in: that's the one you came to pick.
			for (int i = 0; i < entries.size() && selected < 0; i++) if (!entries.get(i).folder().equals(current())) selected = i;
			if (selected < 0 && !entries.isEmpty()) selected = 0;
		}

		panelW = PAGE_W + 2 * BookRenderer.PAGE_INSET_X;
		int fixed = BookRenderer.PAGE_INSET_TOP + 26 + 2 * (BUTTON_H + GAP) + 6 + BookRenderer.PAGE_INSET_BOTTOM;
		listRows = Math.max(2, Math.min(Math.max(1, entries.size()), (height - 8 - fixed) / ROW_H));
		panelH = fixed + listRows * ROW_H;
		panelX = (width - panelW) / 2;
		panelY = Math.max(2, (height - panelH) / 2);
		listX = panelX + BookRenderer.PAGE_INSET_X;
		listY = panelY + BookRenderer.PAGE_INSET_TOP + 26;
		scroll = Math.max(0, Math.min(scroll, entries.size() - listRows));
		ensureVisible();

		int half = (PAGE_W - GAP) / 2;
		int by = panelY + panelH - BookRenderer.PAGE_INSET_BOTTOM - 2 * BUTTON_H - GAP;
		use = addRenderableWidget(new InkButton(listX, by, half, BUTTON_H, Component.translatable("gui.parchment_atlas.atlases.use"), b -> useSelected(), false));
		merge = addRenderableWidget(new InkButton(listX + PAGE_W - half, by, half, BUTTON_H, Component.translatable("gui.parchment_atlas.atlases.merge"), b -> mergeSelected(), false));
		rename = addRenderableWidget(new InkButton(listX, by + BUTTON_H + GAP, half, BUTTON_H, Component.translatable("gui.parchment_atlas.atlases.rename"), b -> startRename(), false));
		addRenderableWidget(new InkButton(listX + PAGE_W - half, by + BUTTON_H + GAP, half, BUTTON_H, CommonComponents.GUI_DONE, b -> onClose(), false));
		nameBox = null;
		mergeArmed = false;
		refreshButtons();
	}

	private WorldAtlases.@Nullable Entry selectedEntry() {
		return selected >= 0 && selected < entries.size() ? entries.get(selected) : null;
	}

	/** Grays out what can't be done for the selected atlas, with a tooltip that says why. */
	private void refreshButtons() {
		WorldAtlases.Entry e = selectedEntry();
		String here = current();
		boolean inWorld = here != null;
		boolean other = e != null && !e.folder().equals(here);
		if (use != null) {
			use.active = inWorld && other;
			tips.put(use, Component.translatable(!inWorld ? "gui.parchment_atlas.atlases.no_world"
				: !other ? "gui.parchment_atlas.atlases.is_current" : "gui.parchment_atlas.atlases.use.tooltip"));
		}
		if (merge != null) {
			merge.active = inWorld && other;
			merge.setMessage(Component.translatable(mergeArmed ? "gui.parchment_atlas.atlases.merge_confirm" : "gui.parchment_atlas.atlases.merge"));
			tips.put(merge, !inWorld ? Component.translatable("gui.parchment_atlas.atlases.no_world")
				: !other ? Component.translatable("gui.parchment_atlas.atlases.is_current")
				: Component.translatable("gui.parchment_atlas.atlases.merge.tooltip", e.markers()));
		}
		if (rename != null) {
			rename.active = e != null;
			tips.put(rename, Component.translatable("gui.parchment_atlas.atlases.rename.tooltip"));
		}
	}

	private void select(int index) {
		if (index < 0 || index >= entries.size()) return;
		finishRename(true);
		selected = index;
		mergeArmed = false;
		ensureVisible();
		refreshButtons();
	}

	private void ensureVisible() {
		if (selected < scroll) scroll = selected;
		if (selected >= scroll + listRows) scroll = selected - listRows + 1;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, entries.size() - listRows)));
	}

	private void useSelected() {
		WorldAtlases.Entry e = selectedEntry();
		if (e == null || !ParchmentAtlas.useAtlas(e.folder())) return;
		AtlasSounds.turnPage();
		status = Component.translatable("gui.parchment_atlas.atlases.used", e.displayName());
		rebuildWidgets();
	}

	private void mergeSelected() {
		WorldAtlases.Entry e = selectedEntry();
		if (e == null) return;
		if (!mergeArmed) {
			mergeArmed = true;
			refreshButtons();
			return;
		}
		MapShare.Added added = ParchmentAtlas.mergeIntoCurrent(e.folder());
		mergeArmed = false;
		if (added != null) {
			AtlasSounds.turnPage();
			status = Component.translatable("gui.parchment_atlas.atlases.merged", added.markerCount(), added.chunkCount(), e.displayName());
		}
		rebuildWidgets();
	}

	private void startRename() {
		WorldAtlases.Entry e = selectedEntry();
		if (e == null) return;
		int row = selected - scroll;
		EditBox box = new EditBox(font, listX + 6, listY + row * ROW_H + 4, PAGE_W - 12 - 70, 10, Component.translatable("gui.parchment_atlas.atlases.rename"));
		box.setBordered(false);
		box.setTextColor(Theme.ink());
		box.setMaxLength(40);
		box.setValue(e.displayName());
		nameBox = addRenderableWidget(box);
		openingKey = new OpeningKey();
		setFocused(box);
	}

	/** Ends Rename: saves the typed name ({@code save}) or drops it. */
	private void finishRename(boolean save) {
		EditBox box = nameBox;
		if (box == null) return;
		nameBox = null;
		removeWidget(box);
		WorldAtlases.Entry e = selectedEntry();
		if (save && e != null) {
			WorldAtlases.rename(AtlasStorage.root(), e.folder(), box.getValue());
			rebuildWidgets();
		}
	}

	private Component lastPlayed(long millis) {
		long minutes = (System.currentTimeMillis() - millis) / 60_000;
		if (millis <= 0) return Component.translatable("gui.parchment_atlas.atlases.played.unknown");
		if (minutes < 2) return Component.translatable("gui.parchment_atlas.atlases.played.now");
		if (minutes < 60) return Component.translatable("gui.parchment_atlas.atlases.played.minutes", minutes);
		if (minutes < 24 * 60) return Component.translatable("gui.parchment_atlas.atlases.played.hours", minutes / 60);
		if (minutes < 7 * 24 * 60) return Component.translatable("gui.parchment_atlas.atlases.played.days", minutes / (24 * 60));
		return Component.literal(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
			.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())));
	}

	@Override
	protected void drawBackdrop(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xA0000000);
	}

	@Override
	protected void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		BookRenderer.drawPage(BookRenderer.of(g), panelX, panelY, panelW, panelH);
		int top = panelY + BookRenderer.PAGE_INSET_TOP;
		g.text(font, title, panelX + (panelW - font.width(title)) / 2, top, Theme.ink(), false);
		Component sub = status != null ? status : Component.translatable("gui.parchment_atlas.atlases.subtitle");
		String subText = font.plainSubstrByWidth(sub.getString(), PAGE_W);
		g.text(font, subText, panelX + (panelW - font.width(subText)) / 2, top + 11, Theme.inkSoft(), false);

		String here = current();
		int hovered = rowAt(mouseX, mouseY);
		if (entries.isEmpty()) {
			Component none = Component.translatable("gui.parchment_atlas.atlases.none");
			g.text(font, none, panelX + (panelW - font.width(none)) / 2, listY + 10, Theme.inkSoft(), false);
		}
		for (int r = 0; r < listRows && scroll + r < entries.size(); r++) {
			int i = scroll + r;
			WorldAtlases.Entry e = entries.get(i);
			int x0 = listX, y0 = listY + r * ROW_H, x1 = listX + PAGE_W, y1 = y0 + ROW_H - 3;
			if (i == selected) {
				g.fill(x0, y0, x1, y1, Theme.selected());
				g.fill(x0, y0, x1, y0 + 1, Theme.ink());
				g.fill(x0, y1 - 1, x1, y1, Theme.ink());
				g.fill(x0, y0, x0 + 1, y1, Theme.ink());
				g.fill(x1 - 1, y0, x1, y1, Theme.ink());
			} else if (i == hovered) {
				g.fill(x0, y0, x1, y1, Theme.hover());
			}
			boolean isHere = e.folder().equals(here);
			Component tag = isHere ? Component.translatable("gui.parchment_atlas.atlases.here") : null;
			int tagW = tag == null ? 0 : font.width(tag) + 8;
			if (!(nameBox != null && i == selected)) {
				g.text(font, font.plainSubstrByWidth(e.displayName(), PAGE_W - 12 - tagW), x0 + 6, y0 + 4, Theme.ink(), false);
			}
			// Red ink, except on the selected row's darker shading, where it wouldn't stand out enough.
			if (tag != null) g.text(font, tag, x1 - 6 - font.width(tag), y0 + 4, i == selected ? Theme.ink() : InkButton.dangerInk(), false);
			Component place = e.singleplayer() ? Component.translatable("gui.parchment_atlas.atlases.singleplayer") : Component.literal(e.place());
			Component detail = Component.translatable("gui.parchment_atlas.atlases.detail", place, e.markers(), lastPlayed(e.lastPlayed()));
			// Secondary ink is too faint on the selected row's shading (under 4.5:1), so that row is all in full ink.
			g.text(font, font.plainSubstrByWidth(detail.getString(), PAGE_W - 12), x0 + 6, y0 + 15, i == selected ? Theme.ink() : Theme.inkSoft(), false);
		}
		// A scroll mark on the right edge when there are more atlases than fit.
		if (entries.size() > listRows) {
			int trackH = listRows * ROW_H - 3;
			int thumbH = Math.max(8, trackH * listRows / entries.size());
			int thumbY = listY + (trackH - thumbH) * scroll / Math.max(1, entries.size() - listRows);
			g.fill(listX + PAGE_W + 3, thumbY, listX + PAGE_W + 5, thumbY + thumbH, Theme.inkSoft());
		}

		drawWidgets(g);

		// The tooltip of the button under the mouse, or of the one focused from the keyboard (Tab).
		for (Map.Entry<Button, Component> tip : tips.entrySet()) {
			Button b = tip.getKey();
			boolean over = Widgets.isVisible(b) && mouseX >= b.getX() && mouseX < b.getX() + b.getWidth() && mouseY >= b.getY() && mouseY < b.getY() + b.getHeight();
			if (over || keyboardFocus && b.isFocused()) {
				int tx = over ? mouseX : b.getX() + b.getWidth() / 2, ty = over ? mouseY : b.getY() + b.getHeight();
				ParchmentTooltip.draw(g, font, font.split(tip.getValue(), 200), tx, ty, width, height);
				break;
			}
		}
	}

	private int rowAt(double mx, double my) {
		if (mx < listX || mx >= listX + PAGE_W || my < listY || my >= listY + listRows * ROW_H) return -1;
		int i = scroll + (int) ((my - listY) / ROW_H);
		return i < entries.size() ? i : -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		keyboardFocus = false;
		if (nameBox != null && nameBox.isMouseOver(event.x(), event.y())) return super.mouseClicked(event, doubleClick);
		int row = rowAt(event.x(), event.y());
		if (row >= 0 && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (row != selected) select(row);
			else finishRename(true);
			return true;
		}
		if (nameBox != null) finishRename(true);
		if (super.mouseClicked(event, doubleClick)) return true;
		if (mergeArmed) {
			mergeArmed = false;
			refreshButtons();
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY == 0 || entries.size() <= listRows) return false;
		finishRename(true);
		scroll = Math.max(0, Math.min(entries.size() - listRows, scroll - (int) Math.signum(scrollY)));
		return true;
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		keyboardFocus = false;
		super.mouseMoved(mouseX, mouseY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		openingKey.pressed(key);
		boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
		if (nameBox != null) {
			if (enter) {
				finishRename(true);
				return true;
			}
			if (event.isEscape()) {
				finishRename(false);
				return true;
			}
			return super.keyPressed(event);
		}
		keyboardFocus = true;
		// Up/Down pick an atlas (unless a button has the focus: then they move between buttons as usual).
		if ((key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) && getFocused() == null) {
			select(selected + (key == InputConstants.KEY_UP ? -1 : 1));
			return true;
		}
		// Space on Rename opens the name's text box.
		return OpeningKey.handle(key, () -> super.keyPressed(event));
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		openingKey.released(event.key());
		return super.keyReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return openingKey.typesLetter() || super.charTyped(event);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
