package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The atlas's right-click menu: actions for a marker (on the map or a list row), or for an empty spot on the map.
 * It knows its items, where it sits and which one is picked; {@link AtlasScreen} runs the action picked. Positions
 * are in book pixels.
 */
final class ContextMenu {
	enum Action { GO_TO, EDIT, TODO, COPY, SHARE, TELEPORT, DELETE, ADD_HERE, MEASURE, EXPORT_VIEW,
		/** One of several markers stacked on the same spot (see {@link #forStack}). */
		PICK }

	/** What picking a marker from a stack leads to: its editor (a left click) or its own menu (a right click). */
	enum Then { EDIT, MENU }

	/** What the menu is for: a marker, or (with no marker) the empty spot wx, wz; in {@code dimension}. */
	record Target(@Nullable Marker marker, Identifier dimension, int wx, int wz) {
	}

	/** The area the menu must stay inside: the map, in book pixels. */
	record Area(int left, int top, int right, int bottom) {
	}

	private static final List<Action> MARKER_ACTIONS = List.of(Action.GO_TO, Action.EDIT, Action.TODO, Action.COPY, Action.SHARE, Action.TELEPORT, Action.DELETE);
	private static final List<Action> SPOT_ACTIONS = List.of(Action.ADD_HERE, Action.MEASURE, Action.COPY, Action.EXPORT_VIEW);
	private static final int ROW_H = 12;

	private final Target target;
	private final List<Action> actions;
	/** For a stack: its markers, one per row. Empty for other menus. */
	private final List<Marker> stack;
	private final Then then;
	/** Where it was opened; it opens down and right from here when there's room. */
	private final int x, y;
	/** The item picked with the keyboard (-1: none; the mouse highlights by hovering). */
	private int selected = -1;

	private ContextMenu(Target target, List<Action> actions, double x, double y) {
		this(target, actions, List.of(), Then.EDIT, x, y);
	}

	private ContextMenu(Target target, List<Action> actions, List<Marker> stack, Then then, double x, double y) {
		this.target = target;
		this.actions = actions;
		this.stack = stack;
		this.then = then;
		this.x = (int) x;
		this.y = (int) y;
	}

	static ContextMenu forMarker(Marker marker, Identifier dimension, double x, double y) {
		// A death marker stays in this atlas, so there's nothing to share.
		List<Action> actions = marker.death() ? MARKER_ACTIONS.stream().filter(a -> a != Action.SHARE).toList() : MARKER_ACTIONS;
		return new ContextMenu(new Target(marker, dimension, marker.x(), marker.z()), actions, x, y);
	}

	static ContextMenu forSpot(Identifier dimension, int wx, int wz, double x, double y) {
		return new ContextMenu(new Target(null, dimension, wx, wz), SPOT_ACTIONS, x, y);
	}

	/**
	 * Markers on (nearly) the same spot, which no zoom can pull apart: a list of their names to pick one from. Only
	 * offered at the closest zoom; further out they are grouped under a count instead.
	 */
	static ContextMenu forStack(List<Marker> markers, Identifier dimension, Then then, double x, double y) {
		Marker first = markers.getFirst();
		return new ContextMenu(new Target(first, dimension, first.x(), first.z()),
			java.util.Collections.nCopies(markers.size(), Action.PICK), List.copyOf(markers), then, x, y);
	}

	Target target() {
		return target;
	}

	/** What picking from a stack leads to. */
	Then then() {
		return then;
	}

	/** The stack's marker under a point, or null (and always null for other menus). */
	@Nullable Marker pickAt(Font font, Area area, double bx, double by) {
		int index = indexAt(font, area, bx, by);
		return index < 0 || index >= stack.size() ? null : stack.get(index);
	}

	/** The stack's marker picked with the keyboard, or null. */
	@Nullable Marker selectedPick() {
		return selected < 0 || selected >= stack.size() ? null : stack.get(selected);
	}

	/** Picks the first item, for a menu opened from the keyboard. */
	void selectFirst() {
		selected = 0;
	}

	/** Up and Down move the pick; Enter returns the picked action. Anything else returns null. */
	@Nullable Action keyPressed(int key, boolean enter) {
		int count = actions.size();
		if (key == InputConstants.KEY_UP) selected = selected <= 0 ? count - 1 : selected - 1;
		else if (key == InputConstants.KEY_DOWN) selected = selected < 0 || selected >= count - 1 ? 0 : selected + 1;
		else if (enter && selected >= 0) return actions.get(selected);
		return null;
	}

	/** The action under a point, or null. */
	@Nullable Action actionAt(Font font, Area area, double bx, double by) {
		int index = indexAt(font, area, bx, by);
		return index < 0 ? null : actions.get(index);
	}

	void draw(GuiGraphicsExtractor g, Font font, Area area, double bx, double by) {
		int[] box = box(font, area);
		int hovered = indexAt(font, area, bx, by);
		g.fill(box[0] - 1, box[1] - 1, box[0] + box[2] + 1, box[1] + box[3] + 1, Theme.panelBorder());
		g.fill(box[0], box[1], box[0] + box[2], box[1] + box[3], Theme.panel());
		for (int i = 0; i < actions.size(); i++) {
			int ry = box[1] + 2 + i * ROW_H;
			if (i == hovered || hovered < 0 && i == selected) g.fill(box[0] + 1, ry, box[0] + box[2] - 1, ry + ROW_H, Theme.hover());
			Action a = actions.get(i);
			// A deep red that stays readable (4.5:1) on the parchment even when hovered.
			int color = a == Action.DELETE ? InkButton.dangerInk() : Theme.ink();
			// Teleporting needs cheats (or operator) and the marker in your dimension: grayed out otherwise.
			if (a == Action.TELEPORT && !Teleport.allowed(target.dimension())) color = (Theme.inkSoft() & 0x00FFFFFF) | 0x80000000;
			g.text(font, label(i), box[0] + 6, ry + 2, color, false);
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
		for (int i = 0; i < actions.size(); i++) w = Math.max(w, font.width(label(i)));
		w += 12;
		int h = actions.size() * ROW_H + 4;
		int bx = x, by = y;
		if (bx + w > area.right()) bx = Math.max(area.left(), bx - w);
		if (by + h > area.bottom()) by = Math.max(area.top(), by - h);
		return new int[]{bx, by, w, h};
	}

	private Component label(int index) {
		Action action = actions.get(index);
		if (action == Action.PICK) return Component.literal(AtlasScreen.displayName(stack.get(index)));
		return label(action);
	}

	private Component label(Action action) {
		Marker marker = target.marker();
		if (action == Action.COPY && marker == null) {
			return Component.translatable("gui.parchment_atlas.menu.copy_spot", target.wx(), target.wz());
		}
		return Component.translatable(switch (action) {
			case GO_TO -> "gui.parchment_atlas.menu.go_to";
			case EDIT -> "gui.parchment_atlas.menu.edit";
			case TODO -> marker == null ? "gui.parchment_atlas.menu.make_todo" : switch (marker.task()) {
				case NONE -> "gui.parchment_atlas.menu.make_todo";
				case OPEN -> "gui.parchment_atlas.menu.check_off";
				case DONE -> "gui.parchment_atlas.menu.reopen";
			};
			case COPY -> "gui.parchment_atlas.menu.copy";
			case SHARE -> "gui.parchment_atlas.menu.share";
			case TELEPORT -> "gui.parchment_atlas.menu.teleport";
			case DELETE -> "gui.parchment_atlas.menu.delete";
			case ADD_HERE -> "gui.parchment_atlas.menu.add_here";
			case MEASURE -> "gui.parchment_atlas.menu.measure";
			case EXPORT_VIEW -> "gui.parchment_atlas.menu.export_view";
			case PICK -> "gui.parchment_atlas.menu.edit";
		});
	}
}
