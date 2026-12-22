package io.github.mylesgit.parchmentatlas.version;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;

/** What the mod does with Minecraft's own widgets where the calls differ between versions. */
public final class Widgets {
	private Widgets() {
	}

	public static boolean isVisible(AbstractWidget widget) {
		return widget.isVisible();
	}

	public static void setVisible(AbstractWidget widget, boolean visible) {
		widget.setVisible(visible);
	}

	/** Draws a widget that isn't added to its screen, with the mouse over it or as if it were elsewhere. */
	public static void draw(GuiGraphicsExtractor g, AbstractWidget widget, boolean withMouse, int mouseX, int mouseY) {
		// The mouse position comes from g itself on this version.
		if (withMouse) widget.extractRenderState(g);
		else g.extractWithoutMouse(() -> widget.extractRenderState(g));
	}
}
