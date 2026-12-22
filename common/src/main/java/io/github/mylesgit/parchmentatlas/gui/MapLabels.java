package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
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
	 * Whether text should be lettered: the Map Lettering setting is on, every character has a glyph, and the game
	 * isn't set to read in its smooth font (Force Unicode Font, or a Chinese, Japanese or Korean language, where the
	 * rest of the game's text wouldn't match small pixel capitals).
	 */
	public static boolean letters(String text) {
		return AtlasConfig.get().mapLettering && MapLettering.canLetter(text) && !plainLanguage();
	}

	/** The game reads in its smooth font: Force Unicode Font is on, or the language is Chinese, Japanese or Korean. */
	static boolean plainLanguage() {
		if (VanillaOptions.forceUnicodeFont()) return true;
		Minecraft minecraft = Minecraft.getInstance();
		String language = minecraft == null || minecraft.options == null ? "" : minecraft.options.languageCode;
		return isCjk(language);
	}

	/** Whether a game language code (zh_cn, ja_jp, ko_kr, lzh...) is Chinese, Japanese or Korean. */
	static boolean isCjk(@Nullable String code) {
		if (code == null) return false;
		return code.startsWith("zh_") || code.startsWith("ja_") || code.startsWith("ko_") || code.equals("lzh");
	}

	/**
	 * Draws a lettered name with the top of its letters at {@code top}, centered on {@code cx}. Returns false (and
	 * draws nothing) if it isn't lettered (see {@link #letters}), so the caller can draw it in the game's font.
	 */
	public static boolean draw(GuiGraphicsExtractor g, String text, double cx, double top, int ink) {
		return drawAt(g, text, cx - MapLettering.width(text) / 2.0, top, ink);
	}

	/** Like {@link #draw}, with the text's left edge at {@code left}. */
	public static boolean drawAt(GuiGraphicsExtractor g, String text, double left, double top, int ink) {
		if (!letters(text)) return false;
		int halo = Theme.halo();
		Label label = get(text, ink, halo);
		if (label == null) return false;
		int x = (int) Math.round(left) - MapLettering.HALO;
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
