package io.github.mylesgit.parchmentatlas.version;

import io.github.mylesgit.parchmentatlas.gui.Quads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** Hands {@link Quads} to Minecraft as one piece of the screen. */
public final class GuiQuads {
	private GuiQuads() {
	}

	/** Draws the rectangles, plain or cut from {@code texture}, inside whatever {@code g} is clipped to. */
	public static void draw(GuiGraphicsExtractor g, Quads quads, @Nullable Identifier texture) {
		// Text drawn on its own terms is told the clip rectangle, which is otherwise private to the game.
		ScreenRectangle clip = g.textRenderer().defaultParameters().scissor();
		ScreenRectangle bounds = quads.bounds(clip);
		if (bounds == null) return;
		TextureSetup setup = TextureSetup.noTexture();
		if (texture != null) {
			AbstractTexture image = Minecraft.getInstance().getTextureManager().getTexture(texture);
			setup = TextureSetup.singleTexture(image.getTextureView(), image.getSampler());
		}
		// The state every screen of this frame is drawn into, the same one g adds to.
		Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState
			.addGuiElement(new QuadsPiece(quads, texture == null ? RenderPipelines.GUI : RenderPipelines.GUI_TEXTURED, setup, clip, bounds));
	}
}
