package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * A button drawn in ink on parchment instead of Minecraft's gray stone, for screens that sit on a book page.
 * Works like a normal button: Tab, Enter and Space reach and press it. With {@link #checkbox} it draws a box in
 * front of its text that shows {@link #checked}.
 */
public class InkButton extends Button {
	private final boolean checkbox;
	private boolean checked;
	private boolean danger;

	public InkButton(int x, int y, int width, int height, Component message, OnPress onPress, boolean checkbox) {
		super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
		this.checkbox = checkbox;
	}

	public boolean checked() {
		return checked;
	}

	public void setChecked(boolean checked) {
		this.checked = checked;
	}

	/**
	 * Draws the button as plain red ink with no box (underlined while hovered or focused), for actions like Delete
	 * that shouldn't look as important as the button next to them. Returns this button.
	 */
	public InkButton danger() {
		this.danger = true;
		return this;
	}

	/** The red of destructive actions, the same as Delete in the map's right-click menu. */
	public static int dangerInk() {
		return Theme.dark() ? 0xFFFF8A80 : 0xFF861A14;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Font font = Minecraft.getInstance().font;
		int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
		boolean lit = active && (isHovered() || isFocused());
		// Grayed out clearly when it can't be pressed, not just a shade lighter.
		int ink = active ? Theme.ink() : (Theme.inkSoft() & 0xFFFFFF) | 0x80000000;
		if (checkbox) {
			int box = 9, bx = x0 + 2, by = y0 + (getHeight() - box) / 2;
			if (lit) g.fill(x0, y0, x1, y1, Theme.hover());
			g.fill(bx, by, bx + box, by + 1, ink);
			g.fill(bx, by + box - 1, bx + box, by + box, ink);
			g.fill(bx, by, bx + 1, by + box, ink);
			g.fill(bx + box - 1, by, bx + box, by + box, ink);
			if (checked) g.fill(bx + 2, by + 2, bx + box - 2, by + box - 2, ink);
			g.text(font, getMessage(), bx + box + 4, y0 + (getHeight() - 8) / 2, ink, false);
			return;
		}
		if (danger) {
			int red = active ? dangerInk() : ink;
			Component text = getMessage();
			int w = font.width(text), tx = x0 + (getWidth() - w) / 2, ty = y0 + (getHeight() - 8) / 2;
			g.text(font, text, tx, ty, red, false);
			if (lit) g.fill(tx, ty + 9, tx + w, ty + 10, red);
			return;
		}
		g.fill(x0, y0, x1, y1, lit ? Theme.selected() : Theme.hover());
		int border = lit ? Theme.ink() : Theme.panelBorder();
		g.fill(x0, y0, x1, y0 + 1, border);
		g.fill(x0, y1 - 1, x1, y1, border);
		g.fill(x0, y0, x0 + 1, y1, border);
		g.fill(x1 - 1, y0, x1, y1, border);
		Component text = getMessage();
		int w = font.width(text);
		g.text(font, text, x0 + (getWidth() - w) / 2, y0 + (getHeight() - 8) / 2, ink, false);
	}
}
