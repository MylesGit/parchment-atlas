package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Your position on the atlas and the minimap: an ink arrowhead with a red heart on a paper halo, pointing the way
 * you face. The halo is a white silhouette tinted with the theme's halo color, so it suits the Night theme too.
 */
public final class PlayerArrow {
	private static final Identifier ARROW = ParchmentAtlas.id("textures/gui/player_ink.png");
	private static final Identifier HALO = ParchmentAtlas.id("textures/gui/player_halo.png");
	private static final int SIZE = 9, HALO_SIZE = 11;

	private PlayerArrow() {
	}

	/**
	 * Draws the arrow centered on (x, y), turned to {@code yaw} (the player's yaw: 0 faces south, 180 north).
	 * {@code alpha} is 0-255; the atlas fades the arrow while you're past the map's edge.
	 */
	public static void draw(GuiGraphicsExtractor g, float x, float y, float yaw, float scale, int alpha) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.pose().rotate((float) Math.toRadians(180 + yaw));
		int halo = Theme.halo() & 0xFFFFFF | (alpha * 0xE0 / 255) << 24;
		g.pose().translate(-HALO_SIZE / 2.0F, -HALO_SIZE / 2.0F);
		g.blit(RenderPipelines.GUI_TEXTURED, HALO, 0, 0, 0.0F, 0.0F, HALO_SIZE, HALO_SIZE, HALO_SIZE, HALO_SIZE, halo);
		g.blit(RenderPipelines.GUI_TEXTURED, Theme.texture(ARROW, Theme.Kind.INK), 1, 1, 0.0F, 0.0F, SIZE, SIZE, SIZE, SIZE,
			alpha << 24 | 0xFFFFFF);
		g.pose().popMatrix();
	}
}
