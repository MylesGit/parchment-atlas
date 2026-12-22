package io.github.mylesgit.parchmentatlas.version;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A button that draws itself in ink. Its drawing method's parameters differ between Minecraft versions (see {@link PageScreen}). */
public abstract class PageButton extends Button {
	protected PageButton(int x, int y, int width, int height, Component message, OnPress onPress) {
		super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
	}

	/** Draws the button. */
	protected abstract void draw(GuiGraphicsExtractor g);

	@Override
	protected final void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		draw(g);
	}
}
