package io.github.mylesgit.parchmentatlas.version;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Drawing textures, and textures made from an image in memory, registered under an id so they can be drawn like any other. */
public final class GuiTexture {
	private final DynamicTexture texture;

	private GuiTexture(DynamicTexture texture) {
		this.texture = texture;
	}

	/** Draws part of a texture: its corner on screen, the corner in the texture, the size drawn, and the texture's whole size. */
	public static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v, int width, int height,
		int textureWidth, int textureHeight) {
		blit(g, texture, x, y, u, v, width, height, textureWidth, textureHeight, -1);
	}

	/** The same, tinted with {@code color}. */
	public static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v, int width, int height,
		int textureWidth, int textureHeight, int color) {
		g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight, color);
	}

	/** Puts the image on the graphics card. Registering under an id already in use replaces (and frees) the old texture and its image. */
	public static GuiTexture register(Identifier id, NativeImage image) {
		DynamicTexture texture = new DynamicTexture(id::toString, image);
		Minecraft.getInstance().getTextureManager().register(id, texture);
		return new GuiTexture(texture);
	}

	/** Frees the texture registered under this id, and its image. */
	public static void release(Identifier id) {
		Minecraft.getInstance().getTextureManager().release(id);
	}

	/** Sends the image again after its pixels changed. */
	public void upload() {
		texture.upload();
	}
}
