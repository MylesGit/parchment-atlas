package io.github.mylesgit.parchmentatlas.marker;

import io.github.mylesgit.parchmentatlas.gui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

/**
 * A marker icon. Textures may hold extra mip levels to the right of the main image (Antique Atlas 4 format);
 * only the full-size image is used here.
 *
 * @param id            key, e.g. {@code parchment_atlas:structure/plains_village}
 * @param offsetX       where the image's left edge sits relative to the marker position, in texture pixels
 * @param colored       the icon's colored version ({@code <path>_colored.png}, same size), if it has one
 * @param fullWidth     width of the whole texture file including mip levels
 */
public record MarkerTexture(Identifier id, Identifier texture, @Nullable Identifier colored, int width, int height,
                            int fullWidth, int offsetX, int offsetY) {
	public Component displayName() {
		return Component.translatable("marker." + id.getNamespace() + "." + id.getPath().replace('/', '.'));
	}

	public boolean isStructure() {
		return id.getPath().startsWith("structure/");
	}

	public boolean hasColored() {
		return colored != null;
	}

	/** Draws the icon centered-ish on (x, y) at the given scale: its colored version if asked for and it has one. */
	public void draw(GuiGraphicsExtractor g, float x, float y, float scale, boolean useColored, float brightness) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		int shade = (int) (brightness * 255);
		int main = ARGB.color(255, shade, shade, shade);
		Identifier image = useColored && colored != null ? colored : texture;
		g.blit(RenderPipelines.GUI_TEXTURED, Theme.texture(image, Theme.Kind.INK), offsetX, offsetY, 0.0F, 0.0F, width, height, fullWidth, height, main);
		g.pose().popMatrix();
	}
}
