package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.render.PngEncoder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Marker names lettered onto the map (see {@link MapLettering}). Each name is painted once into a small texture,
 * halo included, and drawn as one quad after that. The most recently used names are kept; the rest are freed.
 */
public final class MapLabels {
	private static final int MAX_CACHED = 256;

	private record Label(Identifier texture, int width, int height) {
	}

	private static final Map<String, @Nullable Label> cache = new LinkedHashMap<>(64, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, @Nullable Label> eldest) {
			if (size() <= MAX_CACHED) return false;
			if (eldest.getValue() != null) Minecraft.getInstance().getTextureManager().release(eldest.getValue().texture());
			return true;
		}
	};
	private static int nextId;

	private MapLabels() {
	}

	/** Width of a lettered name, without its halo. */
	public static int width(String text) {
		return MapLettering.width(text);
	}

	/**
	 * Draws a lettered name with the top of its letters at {@code top}, centered on {@code cx}. Returns false (and
	 * draws nothing) if the name can't be lettered, so the caller can draw it in the game's font instead.
	 */
	public static boolean draw(GuiGraphicsExtractor g, String text, double cx, double top, int ink) {
		if (!MapLettering.canLetter(text)) return false;
		int halo = Theme.halo();
		Label label = get(text, ink, halo);
		if (label == null) return false;
		int x = (int) Math.round(cx - MapLettering.width(text) / 2.0) - MapLettering.HALO;
		int y = (int) Math.round(top) - MapLettering.HALO;
		g.blit(RenderPipelines.GUI_TEXTURED, label.texture(), x, y, 0.0F, 0.0F, label.width(), label.height(), label.width(), label.height());
		return true;
	}

	private static @Nullable Label get(String text, int ink, int halo) {
		String key = Integer.toHexString(ink) + "/" + Integer.toHexString(halo) + "/" + text;
		if (cache.containsKey(key)) return cache.get(key);
		Label label = null;
		try {
			int[] pixels = MapLettering.paint(text, ink, halo);
			int w = MapLettering.width(text) + 2 * MapLettering.HALO, h = MapLettering.LINE_H + 2 * MapLettering.HALO;
			Identifier id = ParchmentAtlas.id("label/" + nextId++);
			try (InputStream png = new ByteArrayInputStream(PngEncoder.encode(pixels, w, h))) {
				Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, NativeImage.read(png)));
			}
			label = new Label(id, w, h);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't letter the map label {}", text, e);
		}
		cache.put(key, label);
		return label;
	}

	/** Frees every label texture (after switching theme or reloading resource packs). */
	public static void clear() {
		for (Label label : cache.values()) {
			if (label != null) Minecraft.getInstance().getTextureManager().release(label.texture());
		}
		cache.clear();
	}
}
