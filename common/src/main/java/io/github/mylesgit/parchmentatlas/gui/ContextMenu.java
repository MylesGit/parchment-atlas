package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The atlas's right-click menu: actions for a marker (on the map or a list row) or for an empty spot on the map, or
 * the markers stacked on one spot to pick one from. It knows its items, where it sits and which one is picked;
 * {@link AtlasScreen} says what each does. Positions are in book pixels.
 */
final class ContextMenu {
	enum MarkerAction { GO_TO, EDIT, TODO, COPY, SHARE, TELEPORT, DELETE }

	enum SpotAction { ADD_HERE, MEASURE, COPY, EXPORT_VIEW }

	/** What picking an item does. It's told where it was picked, for a menu that opens another one there. */
	private interface Picked {
		void at(double x, double y);
	}

	/** What picking a marker from a stack leads to, and where it was picked. */
	interface PickedMarker {
		void at(Marker marker, double x, double y);
	}

	private enum Look { NORMAL, DANGER, OFF }

	private record Item(Component label, Look look, Picked picked) {
	}

	/** The area the menu must stay inside: the map, in book pixels. */
	record Area(int left, int top, int right, int bottom) {
	}

	private static final int ROW_H = 12;

	private final List<Item> items;
	/** Where it was opened; it opens down and right from here when there's room. */
	private final int x, y;
	/** The item picked with the keyboard (-1: none; the mouse highlights by hovering). */
	private int selected = -1;

	private ContextMenu(List<Item> items, double x, double y) {
		this.items = items;
		this.x = (int) x;
		this.y = (int) y;
	}

	static ContextMenu forMarker(Marker marker, Identifier dimension, double x, double y, Consumer<MarkerAction> run) {
		List<Item> items = new ArrayList<>();
		for (MarkerAction action : MarkerAction.values()) {
			// A death marker stays in this atlas, so there's nothing to share.
			if (action == MarkerAction.SHARE && marker.death()) continue;
			Look look = switch (action) {
				case DELETE -> Look.DANGER;
				// Teleporting needs cheats (or operator) and the marker in your dimension: grayed out otherwise.
				case TELEPORT -> Teleport.allowed(dimension) ? Look.NORMAL : Look.OFF;
				default -> Look.NORMAL;
			};
			items.add(new Item(label(action, marker), look, (px, py) -> run.accept(action)));
		}
		return new ContextMenu(items, x, y);
	}

	static ContextMenu forSpot(int wx, int wz, double x, double y, Consumer<SpotAction> run) {
		List<Item> items = new ArrayList<>();
		for (SpotAction action : SpotAction.values()) items.add(new Item(label(action, wx, wz), Look.NORMAL, (px, py) -> run.accept(action)));
		return new ContextMenu(items, x, y);
	}

	/**
	 * Markers on (nearly) the same spot, which no zoom can pull apart: a list of their names to pick one from. Only
	 * offered at the closest zoom; further out they are grouped under a count instead.
	 */
	static ContextMenu forStack(List<Marker> markers, double x, double y, PickedMarker picked) {
		List<Item> items = new ArrayList<>();
		for (Marker m : markers) items.add(new Item(Component.literal(AtlasScreen.displayName(m)), Look.NORMAL, (px, py) -> picked.at(m, px, py)));
		return new ContextMenu(items, x, y);
	}

	/** Picks the first item, for a menu opened from the keyboard. */
	void selectFirst() {
		selected = 0;
	}

	/** Up and Down move the pick; Enter returns what the picked item does, to run. Anything else returns null. */
	@Nullable Runnable keyPressed(int key, boolean enter) {
		int count = items.size();
		if (key == InputConstants.KEY_UP) selected = selected <= 0 ? count - 1 : selected - 1;
		else if (key == InputConstants.KEY_DOWN) selected = selected < 0 || selected >= count - 1 ? 0 : selected + 1;
		else if (enter && selected >= 0) {
			Picked picked = items.get(selected).picked();
			return () -> picked.at(x, y);
		}
		return null;
	}

	/** What the item under a point does, to run, or null. */
	@Nullable Runnable itemAt(Font font, Area area, double bx, double by) {
		int index = indexAt(font, area, bx, by);
		return index < 0 ? null : () -> items.get(index).picked().at(bx, by);
	}

	void draw(GuiGraphicsExtractor g, Font font, Area area, double bx, double by) {
		int[] box = box(font, area);
		int hovered = indexAt(font, area, bx, by);
		g.fill(box[0] - 1, box[1] - 1, box[0] + box[2] + 1, box[1] + box[3] + 1, Theme.panelBorder());
		g.fill(box[0], box[1], box[0] + box[2], box[1] + box[3], Theme.panel());
		for (int i = 0; i < items.size(); i++) {
			int ry = box[1] + 2 + i * ROW_H;
			if (i == hovered || hovered < 0 && i == selected) g.fill(box[0] + 1, ry, box[0] + box[2] - 1, ry + ROW_H, Theme.hover());
			Item item = items.get(i);
			int ink = switch (item.look()) {
				case NORMAL -> Theme.ink();
				// A deep red that stays readable (4.5:1) on the parchment even when hovered.
				case DANGER -> InkButton.dangerInk();
				case OFF -> Ink.faint(0x80);
			};
			g.text(font, item.label(), box[0] + 6, ry + 2, ink, false);
		}
	}

	private int indexAt(Font font, Area area, double bx, double by) {
		int[] box = box(font, area);
		if (bx < box[0] || bx >= box[0] + box[2] || by < box[1] + 2 || by >= box[1] + box[3] - 2) return -1;
		return (int) ((by - box[1] - 2) / ROW_H);
	}

	/** The menu's box, {x, y, w, h}: kept inside the area, opening up or left when there's no room below or to the right. */
	private int[] box(Font font, Area area) {
		int w = 0;
		for (Item item : items) w = Math.max(w, font.width(item.label()));
		w += 12;
		int h = items.size() * ROW_H + 4;
		int bx = x, by = y;
		if (bx + w > area.right()) bx = Math.max(area.left(), bx - w);
		if (by + h > area.bottom()) by = Math.max(area.top(), by - h);
		return new int[]{bx, by, w, h};
	}

	private static Component label(MarkerAction action, Marker marker) {
		return Component.translatable(switch (action) {
			case GO_TO -> "gui.parchment_atlas.menu.go_to";
			case EDIT -> "gui.parchment_atlas.menu.edit";
			case TODO -> switch (marker.task()) {
				case NONE -> "gui.parchment_atlas.menu.make_todo";
				case OPEN -> "gui.parchment_atlas.menu.check_off";
				case DONE -> "gui.parchment_atlas.menu.reopen";
			};
			case COPY -> "gui.parchment_atlas.menu.copy";
			case SHARE -> "gui.parchment_atlas.menu.share";
			case TELEPORT -> "gui.parchment_atlas.menu.teleport";
			case DELETE -> "gui.parchment_atlas.menu.delete";
		});
	}

	private static Component label(SpotAction action, int wx, int wz) {
		return switch (action) {
			case ADD_HERE -> Component.translatable("gui.parchment_atlas.menu.add_here");
			case MEASURE -> Component.translatable("gui.parchment_atlas.menu.measure");
			case COPY -> Component.translatable("gui.parchment_atlas.menu.copy_spot", wx, wz);
			case EXPORT_VIEW -> Component.translatable("gui.parchment_atlas.menu.export_view");
		};
	}
}
