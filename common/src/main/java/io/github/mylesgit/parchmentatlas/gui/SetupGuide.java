package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * The first-open setup: a few short steps that let a new player pick how the atlas looks (paper, map colors,
 * lettering, what's drawn on the map, the minimap), then a page of tips. Every choice is the same setting as on the
 * Settings screen and takes effect at once, so the map behind the card shows it. The card stays in one place and
 * at one size on the left page for every step. A quick pick on the welcome card sets a whole look and carries on to
 * the next step with it chosen. Mouse, or keys: Up/Down pick, Left/Right step Biome Blend or a quick pick,
 * Space toggles, Enter goes on, Backspace goes back, Esc skips the rest.
 */
final class SetupGuide {
	enum Step { WELCOME, PAPER, COLORS, LETTERING, ON_MAP, MINIMAP, TIPS }

	private static final Identifier DAY = ParchmentAtlas.id("textures/gui/guide/day.png");
	private static final Identifier NIGHT = ParchmentAtlas.id("textures/gui/guide/night.png");
	private static final Identifier BIOMES = ParchmentAtlas.id("textures/gui/guide/biomes.png");
	/** Thumbnails are drawn at a third of their size: 192x66 pixels become 64x22 GUI pixels. */
	private static final int THUMB_TEX_W = 192, THUMB_TEX_H = 66, THUMB_SCALE = 3, THUMB_W = 48, THUMB_H = 22, PRESET_THUMB_W = 64;
	private static final int CARD_W = 246;
	private static final int ROW_H = 26, ROW_GAP = 4, TOGGLE_H = 24, BLEND_H = 20, PRESET_H = 66, FOOTER_H = 17;
	private static final String[] TIPS = {"markers", "left", "right", "keys"};
	private static final String K = "gui.parchment_atlas.setup.";

	private final Font font;
	private final Runnable onFinish;
	private Step step = Step.WELCOME;
	/** The quick pick used, if any (shown as chosen if you come back to the welcome card). */
	private int preset = -1;
	/** The keyboard's place in the current step's list (option, toggle or quick pick); -1 until a key is used. */
	private int focus = -1;
	private final List<Hit> hits = new ArrayList<>();

	private record Hit(int x0, int y0, int x1, int y1, Runnable action) {
		boolean contains(double x, double y) {
			return x >= x0 && x < x1 && y >= y0 && y < y1;
		}
	}

	private record Preset(String key, Identifier thumb, Runnable apply) {}

	private static final Preset[] PRESETS = {
		new Preset("classic", DAY, () -> {
			AtlasConfig c = AtlasConfig.get();
			setDark(false);
			c.biomeColors = false;
			c.mapLettering = true;
		}),
		new Preset("night", NIGHT, () -> {
			AtlasConfig c = AtlasConfig.get();
			setDark(true);
			c.biomeColors = false;
			c.mapLettering = true;
			c.minimap = true;
		}),
		new Preset("colorful", BIOMES, () -> {
			AtlasConfig c = AtlasConfig.get();
			setDark(false);
			c.biomeColors = true;
			c.biomeBlend = 2;
		}),
	};

	SetupGuide(Font font, Runnable onFinish) {
		this.font = font;
		this.onFinish = onFinish;
	}

	// ---- steps' contents ----------------------------------------------------------------------------------------------

	/** A choice on a radio step: its key (name and description in the lang file), preview, and whether it's on. */
	private record Choice(String key, Identifier thumb, boolean lettering, boolean chosen, Runnable pick) {}

	private List<Choice> choices() {
		return choices(step);
	}

	private static List<Choice> choices(Step step) {
		AtlasConfig c = AtlasConfig.get();
		return switch (step) {
			case PAPER -> List.of(
				new Choice("paper.day", DAY, false, !c.darkMode, () -> setDark(false)),
				new Choice("paper.night", NIGHT, false, c.darkMode, () -> setDark(true)));
			case COLORS -> List.of(
				new Choice("colors.ink", DAY, false, !c.biomeColors, () -> c.biomeColors = false),
				new Choice("colors.biomes", BIOMES, false, c.biomeColors, () -> c.biomeColors = true));
			case LETTERING -> List.of(
				new Choice("lettering.atlas", DAY, true, c.mapLettering, () -> c.mapLettering = true),
				new Choice("lettering.minecraft", DAY, false, !c.mapLettering, () -> c.mapLettering = false));
			case MINIMAP -> List.of(
				new Choice("minimap.off", null, false, !c.minimap, () -> c.minimap = false),
				new Choice("minimap.square", null, false, c.minimap && c.minimapShape == AtlasConfig.MinimapShape.SQUARE, () -> {
					c.minimap = true;
					c.minimapShape = AtlasConfig.MinimapShape.SQUARE;
				}),
				new Choice("minimap.round", null, false, c.minimap && c.minimapShape == AtlasConfig.MinimapShape.CIRCLE, () -> {
					c.minimap = true;
					c.minimapShape = AtlasConfig.MinimapShape.CIRCLE;
				}));
			default -> List.of();
		};
	}

	/** A switch on the On the Map step. Trails and labels keep a stronger setting (Last 3 Sessions, Always) if on. */
	private record Toggle(String key, boolean on, Runnable flip) {}

	private static List<Toggle> toggles() {
		AtlasConfig c = AtlasConfig.get();
		return List.of(
			new Toggle("on_map.torn_edge", c.tornEdge, () -> c.tornEdge = !c.tornEdge),
			new Toggle("on_map.edge_coordinates", c.edgeCoordinates, () -> c.edgeCoordinates = !c.edgeCoordinates),
			new Toggle("on_map.trails", c.trails != 0, () -> c.trails = c.trails != 0 ? 0 : 1),
			new Toggle("on_map.marker_labels", c.markerLabels != 0, () -> c.markerLabels = c.markerLabels != 0 ? 0 : 1));
	}

	private static void setDark(boolean dark) {
		if (AtlasConfig.get().darkMode == dark) return;
		AtlasConfig.get().darkMode = dark;
		Theme.clear(); // dark copies of the art are made again on demand; the map repaints itself
		MapLabels.clear();
	}

	private int itemCount() {
		return switch (step) {
			case WELCOME -> PRESETS.length;
			case ON_MAP -> toggles().size();
			case PAPER, COLORS, LETTERING, MINIMAP -> choices().size();
			case TIPS -> 0;
		};
	}

	// ---- navigation --------------------------------------------------------------------------------------------------

	private void go(int delta) {
		int next = step.ordinal() + delta;
		if (next < 0) return;
		if (next >= Step.values().length) {
			finish();
			return;
		}
		step = Step.values()[next];
		focus = -1;
		AtlasSounds.turnPage();
	}

	private void finish() {
		AtlasConfig.save();
		onFinish.run();
	}

	private void changed() {
		AtlasConfig.save();
	}

	boolean mouseClicked(double x, double y) {
		for (Hit hit : hits) {
			if (hit.contains(x, y)) {
				hit.action().run();
				return true;
			}
		}
		return true; // the card is modal: clicks elsewhere do nothing until it's done or skipped
	}

	boolean keyPressed(int key) {
		int count = itemCount();
		boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
		if (key == InputConstants.KEY_ESCAPE) finish();
		else if (enter) go(1);
		else if (key == InputConstants.KEY_BACKSPACE) go(-1);
		else if (count > 0 && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN
				|| (step == Step.WELCOME && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)))) {
			int d = key == InputConstants.KEY_UP || key == InputConstants.KEY_LEFT ? -1 : 1;
			focus = focus < 0 ? (d > 0 ? 0 : count - 1) : Math.floorMod(focus + d, count);
			// Radio steps pick as you move, so the map behind follows along.
			if (step != Step.ON_MAP && step != Step.WELCOME) {
				choices().get(focus).pick().run();
				changed();
			}
		} else if (step == Step.COLORS && AtlasConfig.get().biomeColors
				&& (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
			AtlasConfig c = AtlasConfig.get();
			c.biomeBlend = Math.max(0, Math.min(3, c.biomeBlend + (key == InputConstants.KEY_LEFT ? -1 : 1)));
			changed();
		} else if (key == InputConstants.KEY_SPACE && focus >= 0 && focus < count) {
			if (step == Step.ON_MAP) {
				toggles().get(focus).flip().run();
				changed();
			} else if (step == Step.WELCOME) {
				usePreset(focus);
			}
		}
		return true; // every other key waits until the setup is done
	}

	/** A quick pick sets its look at once, then the setup carries on with it already chosen in each step. */
	private void usePreset(int index) {
		PRESETS[index].apply().run();
		preset = index;
		changed();
		go(1);
	}

	// ---- drawing -----------------------------------------------------------------------------------------------------

	/**
	 * Draws the card with its page's top-left at (dockX, dockY), on the left page of the book.
	 */
	void draw(GuiGraphicsExtractor g, int screenW, int screenH, int dockX, int dockY, int dockMaxW, int mouseX, int mouseY) {
		hits.clear();
		int inset = BookRenderer.PAGE_INSET_X;
		// One size and one place for every step, so the card doesn't jump around as you go: as wide as the welcome
		// card's quick picks need, as tall as the tallest step, on the left page so the map stays in view.
		int w = Math.min(CARD_W, dockMaxW - 2 * inset);
		List<FormattedCharSequence> body = bodyText(step, w);
		int h = 0;
		for (Step s : Step.values()) h = Math.max(h, height(s, w, bodyText(s, w)));
		int x0 = dockX + inset;
		int y0 = dockY + BookRenderer.PAGE_INSET_TOP;
		BookRenderer.drawPage(BookRenderer.of(g), x0 - inset, y0 - BookRenderer.PAGE_INSET_TOP, w + 2 * inset,
			h + BookRenderer.PAGE_INSET_TOP + BookRenderer.PAGE_INSET_BOTTOM);
		int ink = Theme.ink(), soft = Theme.inkSoft();

		Component title = Component.translatable(K + step.name().toLowerCase(java.util.Locale.ROOT) + ".title");
		int tw = font.width(title);
		g.text(font, title, x0 + (w - tw) / 2, y0, ink, false);
		g.fill(x0 + (w - tw) / 2, y0 + 9, x0 + (w + tw) / 2, y0 + 10, ink);
		int y = y0 + 16;
		for (FormattedCharSequence line : body) {
			g.text(font, line, x0, y, ink, false);
			y += 10;
		}
		if (!body.isEmpty()) y += 6;

		y += switch (step) {
			case WELCOME -> drawPresets(g, x0, y, w, mouseX, mouseY);
			case ON_MAP -> drawToggles(g, x0, y, w, mouseX, mouseY);
			case TIPS -> drawTips(g, x0, y, w);
			default -> drawChoices(g, x0, y, w, mouseX, mouseY);
		};
		y = y0 + h - (FOOTER_H + 8 + 4);

		// Footer: Back (or Skip setup on the first card) on the left, Next on the right, then the step dots.
		Component left = Component.translatable(step == Step.WELCOME ? K + "skip" : K + "back");
		int lw = font.width(left);
		int lx = step == Step.WELCOME ? x0 + (w - lw) / 2 : x0;
		boolean leftHovered = mouseX >= lx - 2 && mouseX < lx + lw + 2 && mouseY >= y && mouseY < y + FOOTER_H;
		g.text(font, left, lx, y + 5, leftHovered ? ink : soft, false);
		if (leftHovered) g.fill(lx, y + 14, lx + lw, y + 15, ink);
		hits.add(new Hit(lx - 2, y, lx + lw + 2, y + FOOTER_H, step == Step.WELCOME ? this::finish : () -> go(-1)));

		Component next = Component.translatable(step == Step.TIPS ? K + "done" : K + "next");
		int nw = font.width(next) + 16;
		int nx = x0 + w - nw;
		boolean nextHovered = mouseX >= nx && mouseX < nx + nw && mouseY >= y && mouseY < y + FOOTER_H;
		g.fill(nx, y, nx + nw, y + FOOTER_H, nextHovered ? Theme.selected() : Theme.hover());
		outline(g, nx, y, nx + nw, y + FOOTER_H, ink);
		g.text(font, next, nx + 8, y + 5, ink, false);
		hits.add(new Hit(nx, y, nx + nw, y + FOOTER_H, () -> go(1)));
		y += FOOTER_H + 8;

		int steps = Step.values().length;
		int dx = x0 + (w - (steps * 8 - 4)) / 2;
		for (int i = 0; i < steps; i++) {
			int x = dx + i * 8;
			if (i == step.ordinal()) g.fill(x, y, x + 4, y + 4, ink);
			else outline(g, x, y, x + 4, y + 4, soft);
		}
	}

	private List<FormattedCharSequence> bodyText(Step step, int w) {
		String key = K + step.name().toLowerCase(java.util.Locale.ROOT) + ".body";
		if (step == Step.COLORS || step == Step.ON_MAP || step == Step.TIPS) return List.of();
		return font.split(Component.translatable(key), w);
	}

	/** A step's height, measured with Biome Blend showing so the Map Colors card never grows. */
	private int height(Step step, int w, List<FormattedCharSequence> body) {
		int h = 16 + body.size() * 10 + (body.isEmpty() ? 0 : 6);
		h += switch (step) {
			case WELCOME -> PRESET_H + 18;
			case ON_MAP -> toggles().size() * TOGGLE_H - 4;
			case TIPS -> tipsHeight(w);
			default -> choices(step).size() * (ROW_H + ROW_GAP) - ROW_GAP + (step == Step.COLORS ? BLEND_H : 0);
		};
		return h + 8 + FOOTER_H + 8 + 4;
	}

	private int drawChoices(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
		int ink = Theme.ink(), soft = Theme.inkSoft();
		List<Choice> list = choices();
		boolean thumbs = w >= 200; // narrow cards (tiny windows) drop the previews
		int y0 = y;
		for (int i = 0; i < list.size(); i++) {
			Choice choice = list.get(i);
			boolean lit = choice.chosen() || i == focus;
			boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW_H;
			g.fill(x, y, x + w, y + ROW_H, lit || hovered ? Theme.selected() : Theme.hover());
			outline(g, x, y, x + w, y + ROW_H, lit ? ink : Theme.panelBorder());
			outline(g, x + 6, y + 8, x + 15, y + 17, ink);
			if (choice.chosen()) g.fill(x + 8, y + 10, x + 13, y + 15, ink);
			int textRoom = w - 21 - (thumbs ? THUMB_W + 8 : 4);
			g.text(font, Component.translatable(K + choice.key()), x + 21, y + 4, ink, false);
			g.text(font, Component.literal(fit(Component.translatable(K + choice.key() + ".desc").getString(), textRoom)), x + 21, y + 14, soft, false);
			if (thumbs) {
				int tx = x + w - 3 - THUMB_W, ty = y + 2;
				if (choice.thumb() != null) {
					drawThumb(g, choice.thumb(), tx, ty, THUMB_W, lit);
					if (step == Step.LETTERING) drawSampleLabel(g, tx, ty, choice.lettering());
				} else if (step == Step.MINIMAP && i > 0) {
					drawShape(g, x + w - 22, y + 5, i == 2);
				}
			}
			Runnable pick = choice.pick();
			hits.add(new Hit(x, y, x + w, y + ROW_H, () -> {
				pick.run();
				changed();
			}));
			y += ROW_H + ROW_GAP;
			if (step == Step.COLORS && i == 1 && choice.chosen()) {
				drawBlend(g, x, y - 2, w, mouseX, mouseY);
				y += BLEND_H;
			}
		}
		return y - y0 - ROW_GAP;
	}

	/** Biome Blend, as four segments under the Biomes option. */
	private void drawBlend(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
		int ink = Theme.ink();
		Component label = Component.translatable(K + "colors.blend");
		g.text(font, label, x + 21, y + 5, Theme.inkSoft(), false);
		int bx = x + 21 + font.width(label) + 6;
		int seg = (x + w - bx) / 4;
		AtlasConfig c = AtlasConfig.get();
		for (int i = 0; i < 4; i++) {
			int a = bx + i * seg;
			boolean lit = c.biomeBlend == i;
			boolean hovered = mouseX >= a && mouseX < a + seg - 1 && mouseY >= y + 1 && mouseY < y + 16;
			g.fill(a, y + 1, a + seg - 1, y + 16, lit || hovered ? Theme.selected() : Theme.hover());
			outline(g, a, y + 1, a + seg - 1, y + 16, lit ? ink : Theme.panelBorder());
			Component name = Component.translatable("gui.parchment_atlas.settings.biome_blend." + i);
			g.text(font, Component.literal(fit(name.getString(), seg - 3)), a + (seg - 1 - Math.min(font.width(name), seg - 3)) / 2, y + 5, ink, false);
			int level = i;
			hits.add(new Hit(a, y + 1, a + seg - 1, y + 16, () -> {
				c.biomeBlend = level;
				changed();
			}));
		}
	}

	private int drawToggles(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
		int ink = Theme.ink(), soft = Theme.inkSoft();
		List<Toggle> list = toggles();
		for (int i = 0; i < list.size(); i++) {
			Toggle t = list.get(i);
			int yy = y + i * TOGGLE_H;
			boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= yy - 2 && mouseY < yy + TOGGLE_H - 2;
			if (hovered || i == focus) g.fill(x - 2, yy - 2, x + w + 2, yy + TOGGLE_H - 2, Theme.hover());
			outline(g, x + 2, yy + 1, x + 11, yy + 10, ink);
			if (t.on()) g.fill(x + 4, yy + 3, x + 9, yy + 8, ink);
			g.text(font, Component.translatable(K + t.key()), x + 16, yy + 2, ink, false);
			g.text(font, Component.literal(fit(Component.translatable(K + t.key() + ".desc").getString(), w - 16)), x + 16, yy + 12, soft, false);
			Runnable flip = t.flip();
			hits.add(new Hit(x - 2, yy - 2, x + w + 2, yy + TOGGLE_H - 2, () -> {
				flip.run();
				changed();
			}));
		}
		return list.size() * TOGGLE_H - 4;
	}

	/** The welcome card's quick picks: three looks side by side, each with a preview. */
	private int drawPresets(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
		int ink = Theme.ink(), soft = Theme.inkSoft();
		int tw = (w - 8) / 3;
		for (int i = 0; i < PRESETS.length; i++) {
			Preset p = PRESETS[i];
			int a = x + i * (tw + 4);
			boolean hovered = mouseX >= a && mouseX < a + tw && mouseY >= y && mouseY < y + PRESET_H;
			boolean lit = hovered || i == focus || i == preset;
			g.fill(a, y, a + tw, y + PRESET_H, lit ? Theme.selected() : Theme.hover());
			outline(g, a, y, a + tw, y + PRESET_H, lit ? ink : Theme.panelBorder());
			drawThumb(g, p.thumb(), a + 4, y + 4, Math.min(PRESET_THUMB_W, tw - 8), lit);
			Component name = Component.translatable(K + "preset." + p.key());
			String shown = fit(name.getString(), tw - 4);
			g.text(font, Component.literal(shown), a + (tw - font.width(shown)) / 2, y + THUMB_H + 10, ink, false);
			List<FormattedCharSequence> desc = font.split(Component.translatable(K + "preset." + p.key() + ".desc"), tw - 6);
			for (int k = 0; k < Math.min(2, desc.size()); k++) {
				g.text(font, desc.get(k), a + (tw - font.width(desc.get(k))) / 2, y + THUMB_H + 21 + k * 10, soft, false);
			}
			int index = i;
			hits.add(new Hit(a, y, a + tw, y + PRESET_H, () -> usePreset(index)));
		}
		Component or = Component.translatable(K + "welcome.or");
		g.text(font, or, x + (w - font.width(or)) / 2, y + PRESET_H + 8, soft, false);
		return PRESET_H + 18;
	}

	private int tipsHeight(int w) {
		int h = 0;
		for (String tip : TIPS) h += font.split(Component.translatable(K + "tips." + tip), w - 10).size() * 10 + 4;
		return h - 4;
	}

	private int drawTips(GuiGraphicsExtractor g, int x, int y, int w) {
		int ink = Theme.ink();
		int y0 = y;
		for (String tip : TIPS) {
			g.fill(x + 1, y + 3, x + 4, y + 6, ink);
			for (FormattedCharSequence line : font.split(Component.translatable(K + "tips." + tip), w - 10)) {
				g.text(font, line, x + 10, y, ink, false);
				y += 10;
			}
			y += 4;
		}
		return y - y0 - 4;
	}

	/** A preview, drawn as it is in every theme (so Day still looks like day while Night is on), framed in ink. */
	private static void drawThumb(GuiGraphicsExtractor g, Identifier texture, int x, int y, int w, boolean lit) {
		g.fill(x - 1, y - 1, x + w + 1, y + THUMB_H + 1, lit ? Theme.ink() : Theme.panelBorder());
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(1.0F / THUMB_SCALE, 1.0F / THUMB_SCALE);
		g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, w * THUMB_SCALE, THUMB_TEX_H, THUMB_TEX_W, THUMB_TEX_H);
		g.pose().popMatrix();
	}

	/** "Village" on the lettering previews: in the atlas lettering, or in the game's font on a paper label. */
	private void drawSampleLabel(GuiGraphicsExtractor g, int x, int y, boolean lettering) {
		String text = Component.translatable(K + "lettering.sample").getString();
		int dayInk = 0xFF3B2412, dayPaper = 0xFFE7CC99;
		if (lettering && MapLettering.canLetter(text)) {
			MapLabels.drawAlways(g, text, x + (THUMB_W - MapLettering.width(text)) / 2.0, y + 8, dayInk, dayPaper);
		} else {
			int tw = font.width(text), lx = x + (THUMB_W - tw) / 2;
			g.fill(lx - 2, y + 6, lx + tw + 2, y + 16, 0xE0E7CC99);
			g.text(font, Component.literal(text), lx, y + 7, dayInk, false);
		}
	}

	/** A tiny minimap: a square or a circle with a red dot for you. */
	private static void drawShape(GuiGraphicsExtractor g, int x, int y, boolean round) {
		int ink = Theme.ink(), paper = 0xFFD9BC86;
		for (int j = 0; j < 17; j++) {
			for (int i = 0; i < 17; i++) {
				double d = Math.hypot(i - 8, j - 8);
				boolean edge = round ? d > 6.9 && d <= 8.4 : i == 0 || j == 0 || i == 16 || j == 16;
				boolean inside = round ? d <= 6.9 : !edge;
				if (edge) g.fill(x + i, y + j, x + i + 1, y + j + 1, ink);
				else if (inside) g.fill(x + i, y + j, x + i + 1, y + j + 1, paper);
			}
		}
		g.fill(x + 7, y + 7, x + 9, y + 9, 0xFFB02E26);
	}

	private static void outline(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
		g.fill(x0, y0, x1, y0 + 1, color);
		g.fill(x0, y1 - 1, x1, y1, color);
		g.fill(x0, y0, x0 + 1, y1, color);
		g.fill(x1 - 1, y0, x1, y1, color);
	}

	private String fit(String text, int maxW) {
		if (font.width(text) <= maxW) return text;
		while (text.length() > 1 && font.width(text + "…") > maxW) text = text.substring(0, text.length() - 1);
		return text + "…";
	}
}
