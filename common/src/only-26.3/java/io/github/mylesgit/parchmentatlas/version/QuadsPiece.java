package io.github.mylesgit.parchmentatlas.version;

import io.github.mylesgit.parchmentatlas.gui.Quads;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;

/** {@link Quads} as a piece of the screen. Minecraft 26.2 and 26.3 have {@link RenderPipeline} in different packages. */
record QuadsPiece(Quads quads, RenderPipeline pipeline, TextureSetup textureSetup, @Nullable ScreenRectangle scissorArea,
		ScreenRectangle bounds) implements GuiElementRenderState {
	@Override
	public void buildVertices(VertexConsumer vertices) {
		quads.build(vertices);
	}
}
