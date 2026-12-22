package io.github.mylesgit.parchmentatlas.version;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Drawing textures, and textures made from an image in memory, registered under an id so they can be drawn like any
 * other. From 26.4 on the
 * texture manager only borrows such a texture (it survives a resource reload and is never freed by it), so this keeps
 * track of them and frees them itself.
 */
public final class GuiTexture {
	private static final Map<Identifier, GuiTexture> registered = new HashMap<>();

	private final TextureResources resources;
	private final NativeImage image;

	private GuiTexture(TextureResources resources, NativeImage image) {
		this.resources = resources;
		this.image = image;
	}

	/** Draws part of a texture: its corner on screen, the corner in the texture, the size drawn, and the texture's whole size. */
	public static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v, int width, int height,
		int textureWidth, int textureHeight) {
		blit(g, texture, x, y, u, v, width, height, textureWidth, textureHeight, -1);
	}

	/** The same, tinted with {@code color}. */
	public static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v, int width, int height,
		int textureWidth, int textureHeight, int color) {
		g.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight, color);
	}

	/** Puts the image on the graphics card. Registering under an id already in use replaces (and frees) the old texture and its image. */
	public static GuiTexture register(Identifier id, NativeImage image) {
		TextureResources resources = TextureResources.from2dImage(id::toString, image);
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
		GuiTexture texture = new GuiTexture(resources, image);
		GuiTexture previous = registered.put(id, texture);
		if (previous != null) previous.free();
		return texture;
	}

	/** Frees the texture registered under this id, and its image. */
	public static void release(Identifier id) {
		Minecraft.getInstance().getTextureManager().release(id);
		GuiTexture texture = registered.remove(id);
		if (texture != null) texture.free();
	}

	/** Sends the image again after its pixels changed. */
	public void upload() {
		image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture());
	}

	private void free() {
		resources.close();
		image.close();
	}
}
