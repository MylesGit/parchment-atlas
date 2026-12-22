package io.github.mylesgit.parchmentatlas.version;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;

/** What the mod does with Minecraft's own widgets where the calls differ between versions. */
public final class Widgets {
	private Widgets() {
	}

	public static boolean isVisible(AbstractWidget widget) {
		return widget.visible;
	}

	public static void setVisible(AbstractWidget widget, boolean visible) {
		widget.visible = visible;
	}

	/** Draws a widget that isn't added to its screen, with the mouse over it or as if it were elsewhere. */
	public static void draw(GuiGraphicsExtractor g, AbstractWidget widget, boolean withMouse, int mouseX, int mouseY) {
		// These boxes don't use the partial tick.
		widget.extractRenderState(g, withMouse ? mouseX : -1, withMouse ? mouseY : -1, 0);
	}
}
