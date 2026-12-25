package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.AtlasConfig.MinimapBorder;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.render.Pixels;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Draws the minimap's border, the N on it and the coordinates plate under it, in the chosen design
 * ({@link BorderPainter}). Each piece is a small texture, painted again only when it has to look different: it stays
 * the same from frame to frame, and drawn as fills it would take thousands of them.
 */
final class MinimapRim {
	private static final Identifier PAGE_EDGE = ParchmentAtlas.id("textures/gui/minimap_page_edge.png");
	/** The plate's texture is this wide; a plate shows its left end and its right end, as much of each as it needs. */
	private static final int PLATE_W = 240;

	/** What each texture shows now, by its name. */
	private static final Map<String, Piece> painted = new HashMap<>();
	private static @Nullable Line north, coordinates;
	private static BorderPainter.@Nullable PageEdge pageEdge;

	private MinimapRim() {
	}

	/** A texture, and what it shows. */
	private record Piece(Identifier id, Object look) {
	}

	/** Text the way the game's language reads it, which takes far longer to work out than to draw. */
	private record Line(String text, Language language, FormattedCharSequence order) {
		/** {@code last} if it's still right, or a new one. */
		static Line of(String text, @Nullable Line last) {
			Language language = Language.getInstance();
			if (last != null && last.language == language && last.text.equals(text)) return last;
			return new Line(text, language, language.getVisualOrder(FormattedText.of(text)));
		}
	}

	/** What a border looks like: its design, and whether it's on night paper. */
	private record Look(MinimapBorder border, boolean night) {
		static Look current() {
			return new Look(AtlasConfig.get().minimapBorder, Theme.dark());
		}

		BorderPainter painter() {
			return new BorderPainter(border, night, pageEdge());
		}

		BorderStyle style() {
			return BorderStyle.of(border, night);
		}
	}

	private record Frame(Look look, int size, boolean round) {
	}

	private record Badge(Look look, boolean upright) {
	}

	private record Small(Look look, int size, int guiScale, int shrink) {
	}

	/** The measures and lettering of the border in use. */
	static BorderStyle style() {
		return Look.current().style();
	}

	/** The border round the map, {@code alpha} (0-255) solid. */
	static void draw(GuiGraphicsExtractor g, Minimap.View v, int alpha) {
		if (alpha == 0) return;
		Look look = Look.current();
		int width = look.style().width(), side = v.size() + 2 * width;
		Identifier id = texture("frame", new Frame(look, v.size(), v.round()), side, side, () -> look.painter().frame(v.size(), v.round()));
		GuiTexture.blit(g, id, v.x0() - width, v.y0() - width, 0, 0, side, side, side, side, tint(alpha));
	}

	/** An N on its badge: at the top, or, on a map that turns with you, wherever north is. */
	static void drawNorth(GuiGraphicsExtractor g, Font font, Minimap.View v, int alpha) {
		Look look = Look.current();
		BorderStyle style = look.style();
		boolean upright = v.turn() == 0;
		// North (straight up the unturned map) turned with the map, out to the border.
		double[] at = MapText.rimPoint(Math.sin(v.turn()), -Math.cos(v.turn()), v.radius() + style.northOut(), v.round());
		int x = (int) Math.round(v.cx() + at[0]), y = (int) Math.round(v.cy() + at[1]);
		if (alpha > 0) {
			int w = BorderPainter.BADGE_W, h = BorderPainter.BADGE_H;
			Identifier id = texture("north", new Badge(look, upright), w, h, () -> look.painter().badge(upright));
			GuiTexture.blit(g, id, x - BorderPainter.BADGE_X, y - BorderPainter.BADGE_Y, 0, 0, w, h, w, h, tint(alpha));
		}
		north = Line.of("N", north);
		int letterX = x - font.width(north.order()) / 2, letterY = y + style.northLetter();
		if (alpha < BorderStyle.SOLID) writeOverWorld(g, font, north.order(), letterX, letterY);
		else write(g, font, north.order(), letterX, letterY, style.north(), style.northShadow());
	}

	/** The coordinates on a plate hanging under the border. */
	static void drawCoordinates(GuiGraphicsExtractor g, Font font, Minimap.View v, String text, int alpha) {
		Look look = Look.current();
		BorderStyle style = look.style();
		coordinates = Line.of(text, coordinates);
		int textW = font.width(coordinates.order()), w = Math.min(PLATE_W, textW + 13), h = style.plateHeight();
		int textX = v.x0() + (v.size() - textW) / 2, x = textX - 7, y = v.y0() + v.size() + style.width() - style.plateOverlap();
		if (alpha > 0) {
			Identifier id = texture("plate", look, PLATE_W, h, () -> look.painter().plate(PLATE_W));
			int left = w / 2, right = w - left;
			GuiTexture.blit(g, id, x, y, 0, 0, left, h, PLATE_W, h, tint(alpha));
			GuiTexture.blit(g, id, x + left, y, PLATE_W - right, 0, right, h, PLATE_W, h, tint(alpha));
		}
		if (alpha < BorderStyle.SOLID) writeOverWorld(g, font, coordinates.order(), textX, y + style.plateText());
		else write(g, font, coordinates.order(), textX, y + style.plateText(), style.text(), style.textShadow());
	}

	private static void write(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y, int color, int shadow) {
		if (shadow != 0) g.text(font, text, x + 1, y + 1, shadow, false);
		g.text(font, text, x, y, color, false);
	}

	/** Gold with a dark outline all round, which reads over anything, for when the border is too see-through to carry ink. */
	private static void writeOverWorld(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y) {
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				if (dx != 0 || dy != 0) g.text(font, text, x + dx, y + dy, BorderStyle.GOLD_SHADOW, false);
			}
		}
		g.text(font, text, x, y, BorderStyle.GOLD, false);
	}

	/** The top left corner of the border in use, {@code w} x {@code h} pixels of it, as a sample beside its setting. */
	static void drawSample(GuiGraphicsExtractor g, int x, int y, int w, int h, int alpha) {
		Look look = Look.current();
		int size = AtlasConfig.MINIMAP_SIZES[0], side = size + 2 * look.style().width();
		Identifier id = texture("sample", look, side, side, () -> look.painter().frame(size, false));
		GuiTexture.blit(g, id, x, y, 0, 0, w, h, side, side, tint(alpha));
	}

	/**
	 * The border round the setup guide's tiny minimap, drawn with screen pixels instead of GUI pixels.
	 *
	 * @param shrink how many times smaller than the real one it is
	 */
	static void drawSmall(GuiGraphicsExtractor g, Minimap.View v, int shrink) {
		Look look = Look.current();
		int gs = v.gs(), out = BorderPainter.smallWidth(look.style().width(), gs, shrink), side = v.size() * gs + 2 * out;
		Identifier id = texture(smallName(v.round()), new Small(look, v.size(), gs, shrink), side, side,
			() -> look.painter().small(v.size(), v.round(), gs, shrink));
		g.pose().pushMatrix();
		g.pose().translate(v.x0(), v.y0());
		g.pose().scale(1.0F / gs, 1.0F / gs);
		GuiTexture.blit(g, id, -out, -out, 0, 0, side, side, side, side);
		g.pose().popMatrix();
	}

	private static String smallName(boolean round) {
		return round ? "small_round" : "small_square";
	}

	/** Frees the setup guide's borders. */
	static void releaseSmall() {
		for (boolean round : new boolean[] {false, true}) {
			Piece small = painted.remove(smallName(round));
			if (small != null) GuiTexture.release(small.id());
		}
	}

	/** Paints everything again when next drawn, e.g. after another resource pack was loaded. */
	static void clear() {
		painted.clear();
		pageEdge = null;
	}

	private static int tint(int alpha) {
		return alpha << 24 | 0xFFFFFF;
	}

	/** The texture of this name, painted first if it doesn't show {@code look} yet. */
	private static Identifier texture(String name, Object look, int width, int height, Supplier<int[]> paint) {
		Piece piece = painted.get(name);
		if (piece == null || !piece.look().equals(look)) {
			piece = new Piece(ParchmentAtlas.id("minimap_rim/" + name), look);
			GuiTexture.register(piece.id(), Pixels.image(paint.get(), width, height));
			painted.put(name, piece);
		}
		return piece.id();
	}

	/** The worn edges of the book's pages, from a texture so that resource packs can change them with the book. */
	private static BorderPainter.PageEdge pageEdge() {
		if (pageEdge != null) return pageEdge;
		BorderPainter.PageEdge edge = BorderPainter.PageEdge.BARE;
		try {
			BufferedImage image = Theme.readImage(PAGE_EDGE);
			if (image != null) edge = BorderPainter.PageEdge.of(image);
		} catch (Exception e) {
			ParchmentAtlas.LOGGER.error("[Parchment Atlas] Couldn't read {}", PAGE_EDGE, e);
		}
		return pageEdge = edge;
	}
}
