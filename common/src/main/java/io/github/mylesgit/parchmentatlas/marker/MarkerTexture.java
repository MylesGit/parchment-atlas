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
 * @param fullWidth     width of the whole texture file including mip levels
 */
public record MarkerTexture(Identifier id, Identifier texture, @Nullable Identifier accent, int width, int height,
                            int fullWidth, int offsetX, int offsetY) {
	public Component displayName() {
		return Component.translatable("marker." + id.getNamespace() + "." + id.getPath().replace('/', '.'));
	}

	public boolean isStructure() {
		return id.getPath().startsWith("structure/");
	}

	/** Draws the icon centered-ish on (x, y) at the given scale, with the accent layer tinted. */
	public void draw(GuiGraphicsExtractor g, float x, float y, float scale, int accentRgb, float brightness) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		int shade = (int) (brightness * 255);
		int main = ARGB.color(255, shade, shade, shade);
		g.blit(RenderPipelines.GUI_TEXTURED, Theme.texture(texture, Theme.Kind.INK), offsetX, offsetY, 0.0F, 0.0F, width, height, fullWidth, height, main);
		if (accent != null) {
			int r = (int) (((accentRgb >> 16) & 0xFF) * brightness);
			int gr = (int) (((accentRgb >> 8) & 0xFF) * brightness);
			int b = (int) ((accentRgb & 0xFF) * brightness);
			g.blit(RenderPipelines.GUI_TEXTURED, accent, offsetX, offsetY, 0.0F, 0.0F, width, height, fullWidth, height, ARGB.color(255, r, gr, b));
		}
		g.pose().popMatrix();
	}
}
