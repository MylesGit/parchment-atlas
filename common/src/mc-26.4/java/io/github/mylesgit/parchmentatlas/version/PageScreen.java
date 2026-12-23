package io.github.mylesgit.parchmentatlas.version;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A screen of the mod's own. Minecraft passes the mouse position to a screen's drawing methods up to 26.3, and has the
 * graphics object hold it from 26.4 on; this takes it from wherever it is, so the screens themselves are the same on
 * every version.
 */
public abstract class PageScreen extends Screen {
	protected PageScreen(Component title) {
		super(title);
	}

	/** Draws what's behind the screen: a dimmed world, or the book. */
	protected abstract void drawBackdrop(GuiGraphicsExtractor g);

	/** Draws the screen, calling {@link #drawWidgets} where its buttons and text boxes go. */
	protected abstract void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY);

	/** Draws the buttons and text boxes added to the screen. */
	protected final void drawWidgets(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	/** Draws the screen as if the mouse were elsewhere, for one that's behind another. */
	protected final void extractWithoutMouse(GuiGraphicsExtractor g) {
		g.extractWithoutMouse(() -> extractRenderState(g));
	}

	@Override
	public final void extractBackground(GuiGraphicsExtractor g) {
		drawBackdrop(g);
	}

	@Override
	public final void extractRenderState(GuiGraphicsExtractor g) {
		drawScreen(g, g.mouseX(), g.mouseY());
	}
}
