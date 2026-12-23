package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The ribbon bookmarks sticking out of the atlas's edges. Right edge: how the map is shown. Left edge: tools.
 * Adding and deleting markers is done on the map itself (right-click), and undo/redo live on Ctrl+Z/Ctrl+Y and the
 * notice strip. Where they sit and how they're drawn lives here, in book pixels; what each does is the screen's.
 */
enum Bookmark {
	// Leather in two shades, light tan for these view toggles and darker brown for the tools on the left, so the
	// ribbons sit with the book's cover. Only the portal one keeps a color of its own: purple means the Nether.
	PLAYER(true, 0, 0xA08868, ParchmentAtlas.id("textures/gui/player.png"), 7, 8),
	VISIBILITY(true, 1, 0xA08868, icon("hide_markers"), 16, 16),
	PORTALS(true, 2, 0x7A4A8E, ParchmentAtlas.id("textures/atlas/marker/structure/nether_portal.png"), 16, 16),
	// The padlock shows the state: open while markers can be dragged, shut while they're locked.
	LOCK(true, 3, 0xA08868, icon("unlock_markers"), 16, 16),
	LIST(false, 0, 0x7A5A40, icon("marker_list"), 16, 16),
	RULER(false, 1, 0x7A5A40, icon("ruler"), 16, 16),
	EXPORT(false, 2, 0x7A5A40, icon("export"), 16, 16),
	SETTINGS(false, 3, 0x7A5A40, icon("settings"), 16, 16);

	static final Identifier RIGHT_TEXTURE = ParchmentAtlas.id("textures/gui/bookmark_right.png");
	private static final Identifier LEFT_TEXTURE = ParchmentAtlas.id("textures/gui/bookmark_left.png");
	/** Ribbon size, where the first one sits and the gap between them, and how far they stick out past the book. */
	static final int W = 24, H = 18, OUT = 14;
	private static final int TOP = 18, GAP = 2;
	/** How far a hovered bookmark slides out (a switched-on one is pulled out fully). */
	static final int HOVER_NUDGE = 2;
	/** The icon's tint while switched off, and while switched off and hovered: the same ink, partly see-through. */
	private static final int OFF = 0x8CFFFFFF, OFF_HOVERED = 0xBFFFFFFF;

	final boolean right;
	private final int index, tint, iconW, iconH;
	/** The icon while it's off; the screen picks another for some while they're on. */
	final Identifier icon;

	Bookmark(boolean right, int index, int tint, Identifier icon, int iconW, int iconH) {
		this.right = right;
		this.index = index;
		this.tint = tint;
		this.icon = icon;
		this.iconW = iconW;
		this.iconH = iconH;
	}

	static Identifier icon(String name) {
		return ParchmentAtlas.id("textures/gui/icons/" + name + ".png");
	}

	private int y() {
		return TOP + index * (H + GAP);
	}

	/** The middle of the ribbon, up and down, in book pixels. */
	int middle() {
		return y() + H / 2;
	}

	private int x(int bookW) {
		return right ? bookW - 10 : -OUT;
	}

	/** Whether it switches something on and off (Export and Settings just open something, so they're never "off"). */
	boolean isSwitch() {
		return this != EXPORT && this != SETTINGS;
	}

	/** The bookmark at a spot on a book {@code bookW} wide, among the ones that apply here. */
	static @Nullable Bookmark at(double bx, double by, int bookW, Predicate<Bookmark> available) {
		for (Bookmark b : values()) {
			if (!available.test(b)) continue;
			int y = b.y();
			if (by < y || by >= y + H) continue;
			if (b.right ? bx >= bookW - 4 && bx < bookW + OUT : bx >= -OUT && bx < 4) return b;
		}
		return null;
	}

	/**
	 * Draws it in book space: pulled all the way out while it's switched on ({@code extended}); hovering only nudges
	 * it, so "on" never looks like "hovered".
	 */
	void draw(GuiGraphicsExtractor g, int bookW, boolean extended, boolean hovered, Identifier shownIcon) {
		int nudge = hovered && !extended ? HOVER_NUDGE : 0;
		int x = x(bookW) + (right ? nudge : -nudge), y = y();
		GuiTexture.blit(g, right ? RIGHT_TEXTURE : LEFT_TEXTURE, x, y, 0.0F, extended ? 0.0F : H,
			W, H, W, H * 2, ARGB.opaque(tint));
		int iconX = x + 10 - iconW / 2 + (right ? (extended ? 1 : 0) : (extended ? 3 : 4));
		int iconY = y + 9 - iconH / 2;
		Identifier inked = this == PLAYER ? shownIcon : Theme.texture(shownIcon, Theme.Kind.INK);
		// On is full ink; off fades toward the leather, so the state reads from the icon alone (hovering an off one
		// darkens it a little, never to full, so hovered and on still differ).
		int fade = extended || !isSwitch() ? 0xFFFFFFFF : hovered ? OFF_HOVERED : OFF;
		GuiTexture.blit(g, inked, iconX, iconY, 0.0F, 0.0F, iconW, iconH, iconW, iconH, fade);
	}
}
