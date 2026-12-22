package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.Trails;
import io.github.mylesgit.parchmentatlas.marker.MarkerTexture;
import io.github.mylesgit.parchmentatlas.render.PngEncoder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Light (parchment) and dark ("night parchment") themes.
 * <p>
 * Dark mode doesn't need a second set of art: textures are converted when first drawn. Map content (tiles, marker
 * icons, bookmark icons) uses {@link #ink}: a gradient map from near-black paper to cream ink, so the hand-drawn
 * linework turns light on dark paper. Real colors (red pins, teal eyes, green arrows) keep their hue and are
 * lightened enough to read. Book pages use {@link #paper}: light paper turns dark but the leather cover stays
 * leather.
 * <p>
 * Every text color here has a contrast ratio of at least 4.5:1 (WCAG AA) against the surface it is drawn on.
 */
public final class Theme {
	// Dark palette endpoints for the gradient map.
	private static final int DARK_R = 34, DARK_G = 30, DARK_B = 27;
	private static final int CREAM_R = 232, CREAM_G = 218, CREAM_B = 192;
	/** Lightness of parchment and of ink in the original art; everything between is mapped proportionally. */
	private static final float L_PAPER = 0.80F, L_INK = 0.10F;

	private static final Map<Identifier, Identifier> darkTextures = new HashMap<>();
	private static int nextId;

	private Theme() {
	}

	public static boolean dark() {
		return AtlasConfig.get().darkMode;
	}

	// ---- colors ----------------------------------------------------------------------------------------------------

	/** Main text on pages and panels. */
	public static int ink() {
		return dark() ? 0xFFE8DAC0 : 0xFF3B2412;
	}

	/** Trail lines, per the Trail Color setting: the ink, or one of {@link Trails#COLORS}. Opaque. */
	public static int trail() {
		int setting = AtlasConfig.get().trailColor;
		return setting == 0 ? ink() : 0xFF000000 | Trails.COLORS[setting - 1];
	}

	/**
	 * Secondary text (distances, coordinates, hints) on pages and panels. Full ink when the game's High Contrast
	 * setting is on.
	 */
	public static int inkSoft() {
		if (VanillaOptions.highContrast()) return ink();
		return dark() ? 0xFFCBBBA0 : 0xFF553A22;
	}

	/** The marker list panel. */
	public static int panel() {
		return dark() ? 0xF2282320 : 0xF2E7CC99;
	}

	/** Outlines of panels and buttons: at least 3:1 against the paper, and full ink with High Contrast on. */
	public static int panelBorder() {
		if (VanillaOptions.highContrast()) return ink();
		return dark() ? 0xFF85715A : 0xFF7A5A3A;
	}

	/** Behind small labels drawn over the map (scale bar, ruler distance). */
	public static int labelBacking() {
		return dark() ? 0xE0282320 : 0xE0E7CC99;
	}

	/** A hovered or selected row/cell. */
	public static int hover() {
		return dark() ? 0x24FFFFFF : 0x405A3A1A;
	}

	public static int selected() {
		return dark() ? 0x30FFFFFF : 0x605A3A1A;
	}

	/**
	 * Outline drawn around the ruler and the list highlight so they read over any map color (even blue water or
	 * dark forest): the accent always sits on this, not directly on the map.
	 */
	public static int halo() {
		return dark() ? 0xFF282320 : 0xFFE7CC99;
	}

	/** Ruler line and the ring around a marker picked in the list. */
	public static int accent() {
		return dark() ? 0xFFFF7A66 : 0xFFB02E26;
	}

	/** Tooltip paper: a slip a shade lighter than the page, so it stands off the map. */
	public static int tooltipPaper() {
		return dark() ? 0xFF2E2824 : 0xFFEBD3A3;
	}

	/** The slip's top edge, catching the light. */
	public static int tooltipEdgeLight() {
		return dark() ? 0xFF3A332D : 0xFFF4E2BC;
	}

	/** The slip's bottom edge. */
	public static int tooltipEdgeDark() {
		return dark() ? 0xFF231F1C : 0xFFD9BC86;
	}

	/** The ink line around a tooltip. */
	public static int tooltipBorder() {
		return dark() ? 0xFF6B5A44 : 0xFF5A3A1E;
	}

	/**
	 * Secondary tooltip lines (coordinates, hints), as an RGB value for {@code Component.withColor}. Same as
	 * {@link #inkSoft}, which is readable on the tooltip paper in both themes.
	 */
	public static int tooltipSoft() {
		return inkSoft() & 0xFFFFFF;
	}

	// ---- pixel conversion (pure functions; safe on any thread) ------------------------------------------------------

	/** Map content: light paper becomes dark, dark ink becomes cream, real colors stay colorful. */
	/**
	 * Whether a map pixel is a real color (red pins, blue water, pink blossom) rather than ink or parchment.
	 * Those keep their color in every style.
	 */
	public static boolean isColorDetail(int argb) {
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		float l = (max + min) / 510.0F;
		float hsvSaturation = max == 0 ? 0 : (max - min) / (float) max;
		float hue = hue(r, g, b, max, min);
		boolean brownFamily = hue < 50 || hue > 340;
		return l > 0.22F && (hsvSaturation > 0.6F || (hsvSaturation > 0.45F && !brownFamily));
	}

	/** How much of a map pixel is ink: 0 for bare parchment, 1 for full ink. */
	public static float inkAmount(int argb) {
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		float l = (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 510.0F;
		return Math.min(1, Math.max(0, (L_PAPER - l) / (L_PAPER - L_INK)));
	}

	public static int ink(int argb) {
		int a = argb >>> 24;
		if (a == 0) return argb;
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		float l = (max + min) / 510.0F;
		float hsvSaturation = max == 0 ? 0 : (max - min) / (float) max;
		float hue = hue(r, g, b, max, min);
		boolean brownFamily = hue < 50 || hue > 340;
		if (l > 0.22F && (hsvSaturation > 0.6F || (hsvSaturation > 0.45F && !brownFamily))) {
			return a << 24 | withLightness(r, g, b, Math.max(l, 0.55F));
		}
		float t = Math.min(1, Math.max(0, (L_PAPER - l) / (L_PAPER - L_INK)));
		return a << 24 | mix(DARK_R, CREAM_R, t) << 16 | mix(DARK_G, CREAM_G, t) << 8 | mix(DARK_B, CREAM_B, t);
	}

	/** Book pages: light paper becomes dark paper; the leather cover and other dark parts stay dark. */
	public static int paper(int argb) {
		int a = argb >>> 24;
		if (a == 0) return argb;
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		float l = (max + min) / 510.0F;
		if (l > 0.45F) return ink(argb);
		return a << 24 | withLightness(r, g, b, l * 0.85F);
	}

	private static int mix(int from, int to, float t) {
		return Math.round(from + (to - from) * t);
	}

	private static float hue(int r, int g, int b, int max, int min) {
		if (max == min) return 0;
		float d = max - min, h;
		if (max == r) h = ((g - b) / d) % 6;
		else if (max == g) h = (b - r) / d + 2;
		else h = (r - g) / d + 4;
		h *= 60;
		return h < 0 ? h + 360 : h;
	}

	/** The same hue and saturation (HSL) at a different lightness. */
	private static int withLightness(int r, int g, int b, float lightness) {
		float[] hsl = new float[3];
		float rf = r / 255f, gf = g / 255f, bf = b / 255f;
		float max = Math.max(rf, Math.max(gf, bf)), min = Math.min(rf, Math.min(gf, bf));
		float l = (max + min) / 2, s = 0, h = 0;
		if (max != min) {
			float d = max - min;
			s = l > 0.5f ? d / (2 - max - min) : d / (max + min);
			h = hue(r, g, b, Math.max(r, Math.max(g, b)), Math.min(r, Math.min(g, b))) / 360f;
		}
		hsl[0] = h;
		hsl[1] = s;
		hsl[2] = lightness;
		float q = hsl[2] < 0.5f ? hsl[2] * (1 + hsl[1]) : hsl[2] + hsl[1] - hsl[2] * hsl[1];
		float p = 2 * hsl[2] - q;
		int ro = Math.round(255 * hueToRgb(p, q, hsl[0] + 1f / 3));
		int go = Math.round(255 * hueToRgb(p, q, hsl[0]));
		int bo = Math.round(255 * hueToRgb(p, q, hsl[0] - 1f / 3));
		return ro << 16 | go << 8 | bo;
	}

	private static float hueToRgb(float p, float q, float t) {
		if (t < 0) t += 1;
		if (t > 1) t -= 1;
		if (t < 1f / 6) return p + (q - p) * 6 * t;
		if (t < 1f / 2) return q;
		if (t < 2f / 3) return p + (q - p) * (2f / 3 - t) * 6;
		return p;
	}

	// ---- themed textures --------------------------------------------------------------------------------------------

	/** What kind of conversion a texture needs in dark mode. */
	public enum Kind { PAPER, INK }

	/** The texture to draw: the original in light mode, a converted copy (made once, then cached) in dark mode. */
	public static Identifier texture(Identifier texture, Kind kind) {
		if (!dark()) return texture;
		Identifier cached = darkTextures.get(texture);
		if (cached != null) return cached;
		Identifier result = texture;
		try {
			Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
			if (resource.isPresent()) {
				BufferedImage image;
				try (InputStream in = resource.get().open()) {
					image = ImageIO.read(in);
				}
				if (image != null) {
					int w = image.getWidth(), h = image.getHeight();
					int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
					for (int i = 0; i < pixels.length; i++) pixels[i] = kind == Kind.PAPER ? paper(pixels[i]) : ink(pixels[i]);
					Identifier id = ParchmentAtlas.id("themed/" + nextId++);
					try (InputStream png = new ByteArrayInputStream(PngEncoder.encode(pixels, w, h))) {
						Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, NativeImage.read(png)));
					}
					result = id;
				}
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't make a dark version of {}", texture, e);
		}
		darkTextures.put(texture, result);
		return result;
	}

	private static final Map<Identifier, @Nullable Identifier> outlines = new HashMap<>();

	/**
	 * A marker icon's halo (see {@link IconOutline}), made once from the texture's main {@code w} x {@code h} image
	 * and cached. Null if the texture can't be read; the icon is then drawn without one.
	 */
	public static @Nullable Identifier outline(Identifier texture, int w, int h) {
		if (outlines.containsKey(texture)) return outlines.get(texture);
		Identifier result = null;
		try {
			BufferedImage image = readImage(texture);
			if (image != null) {
				int iw = Math.min(w, image.getWidth()), ih = Math.min(h, image.getHeight());
				int[] pixels = image.getRGB(0, 0, iw, ih, null, 0, iw);
				int[] halo = IconOutline.grow(pixels, iw, iw, ih);
				Identifier id = ParchmentAtlas.id("outline/" + nextId++);
				try (InputStream png = new ByteArrayInputStream(PngEncoder.encode(halo, iw + 2 * IconOutline.GROW, ih + 2 * IconOutline.GROW))) {
					Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, NativeImage.read(png)));
				}
				result = id;
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't make the halo of {}", texture, e);
		}
		outlines.put(texture, result);
		return result;
	}

	private static @Nullable BufferedImage readImage(Identifier texture) throws IOException {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isEmpty()) return null;
		try (InputStream in = resource.get().open()) {
			return ImageIO.read(in);
		}
	}

	private static final Map<Identifier, IconOutline.Bounds> artBounds = new HashMap<>();

	/**
	 * How much of its image a marker icon's drawing fills, in its default and colored versions together, so switching
	 * between them doesn't move or resize it. Read once and cached; the whole image if a texture can't be read.
	 */
	public static IconOutline.Bounds artBounds(MarkerTexture icon) {
		return artBounds.computeIfAbsent(icon.id(), id -> {
			IconOutline.Bounds art = artBounds(icon.texture(), icon.width(), icon.height());
			return icon.colored() == null ? art : art.and(artBounds(icon.colored(), icon.width(), icon.height()));
		});
	}

	private static IconOutline.Bounds artBounds(Identifier texture, int w, int h) {
		try {
			BufferedImage image = readImage(texture);
			if (image != null) {
				int iw = Math.min(w, image.getWidth()), ih = Math.min(h, image.getHeight());
				return IconOutline.bounds(image.getRGB(0, 0, iw, ih, null, 0, iw), iw, iw, ih);
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't measure the icon {}", texture, e);
		}
		return new IconOutline.Bounds(0, 0, w, h);
	}

	/** Frees the converted textures (after switching theme or reloading resource packs). */
	public static void clear() {
		for (Map.Entry<Identifier, Identifier> e : darkTextures.entrySet()) {
			if (!e.getKey().equals(e.getValue())) Minecraft.getInstance().getTextureManager().release(e.getValue());
		}
		darkTextures.clear();
		for (Identifier outline : outlines.values()) {
			if (outline != null) Minecraft.getInstance().getTextureManager().release(outline);
		}
		outlines.clear();
		artBounds.clear();
		for (Shade shade : shades.values()) {
			if (shade != null) Minecraft.getInstance().getTextureManager().release(shade.texture());
		}
		shades.clear();
		MapLabels.clear();
	}

	/**
	 * A page's shading on its own: the spine fold and darker page edges as a black overlay, plus the plain paper
	 * color it darkens. Drawing the plain color, then the map, then this overlay puts the binder over the map
	 * too, where the solid colored map would otherwise hide the page beneath it.
	 */
	public record Shade(Identifier texture, int paper) {
	}

	private static final Map<Identifier, Shade> shades = new HashMap<>();

	/** The shading of a page texture (made once, then cached), or null if it can't be read. */
	public static Shade shade(Identifier texture) {
		if (shades.containsKey(texture)) return shades.get(texture);
		Shade result = null;
		try {
			Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
			if (resource.isPresent()) {
				BufferedImage image;
				try (InputStream in = resource.get().open()) {
					image = ImageIO.read(in);
				}
				if (image != null) {
					int w = image.getWidth(), h = image.getHeight();
					int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
					int paper = shadePixels(pixels);
					Identifier id = ParchmentAtlas.id("shade/" + nextId++);
					try (InputStream png = new ByteArrayInputStream(PngEncoder.encode(pixels, w, h))) {
						Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, NativeImage.read(png)));
					}
					result = new Shade(id, 0xFF000000 | paper);
				}
			}
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't make the page shading for {}", texture, e);
		}
		shades.put(texture, result);
		return result;
	}

	/**
	 * Turns page pixels (ARGB, in place) into their shading: black, as opaque as the pixel is darker than plain
	 * paper. Plain paper is the page's most common color. Returns that color (RGB).
	 */
	static int shadePixels(int[] pixels) {
		Map<Integer, Integer> counts = new HashMap<>();
		for (int p : pixels) if ((p >>> 24) == 255) counts.merge(p & 0xFFFFFF, 1, Integer::sum);
		int paper = 0, best = -1;
		for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
			if (e.getValue() > best) {
				best = e.getValue();
				paper = e.getKey();
			}
		}
		float ref = brightness(paper);
		for (int i = 0; i < pixels.length; i++) {
			int a = pixels[i] >>> 24;
			float darker = ref <= 0 ? 0 : Math.max(0, Math.min(1, (ref - brightness(pixels[i])) / ref));
			pixels[i] = Math.round(darker * a) << 24;
		}
		return paper;
	}

	private static float brightness(int rgb) {
		return (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 765F;
	}
}
