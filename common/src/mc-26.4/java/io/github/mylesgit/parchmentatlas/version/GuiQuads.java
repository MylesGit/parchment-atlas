package io.github.mylesgit.parchmentatlas.version;

import io.github.mylesgit.parchmentatlas.gui.Quads;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.TextureHandle;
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
			TextureHandle image = Minecraft.getInstance().getTextureManager().getTexture(texture);
			setup = TextureSetup.singleTexture(image.textureView(), image.sampler());
		}
		// The state every screen of this frame is drawn into, the same one g adds to.
		Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState
			.addGuiElement(new Piece(quads, texture == null ? GuiPipeline.DEFAULT : GuiPipeline.TEXTURED, setup, clip, bounds));
	}

	private record Piece(Quads quads, GuiPipeline pipeline, TextureSetup textureSetup, @Nullable ScreenRectangle scissorArea,
			ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer vertices) {
			quads.build(vertices);
		}
	}
}
