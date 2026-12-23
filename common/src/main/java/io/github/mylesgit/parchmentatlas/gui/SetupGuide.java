package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.Settings;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.version.GuiTexture;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * The first-open setup: three short steps. Pick the paper, pick the map colors, then a page of tips. Everything
 * else (lettering, the minimap, trails and the rest) waits in Settings: a map is a familiar tool, and a long setup
 * teaches less than tips at the moment they're needed. Every choice is the same setting as on the Settings screen
 * and takes effect at once, so the map behind the card shows it. Each step is a pick-one choice with one option
 * always chosen, like radio buttons. The card stays in one place and at one size on the left page for every step,
 * says which step it's on, and can be skipped from any of them. Mouse, or keys: Up/Down pick, Left/Right step Biome
 * Blend, Enter goes on, Backspace goes back, Esc skips the rest.
 */
final class SetupGuide {
	enum Step { PAPER, COLORS, TIPS }

	private static final Identifier DAY = ParchmentAtlas.id("textures/gui/guide/day.png");
	private static final Identifier NIGHT = ParchmentAtlas.id("textures/gui/guide/night.png");
	private static final Identifier BIOMES = ParchmentAtlas.id("textures/gui/guide/biomes.png");
	/** Thumbnails are drawn at a third of their size: 192x66 pixels become 64x22 GUI pixels. */
	private static final int THUMB_TEX_W = 192, THUMB_TEX_H = 66, THUMB_SCALE = 3, THUMB_W = 48, THUMB_H = 22;
	private static final int CARD_W = 246;
	private static final int ROW_H = 26, ROW_GAP = 4, BLEND_H = 20, FOOTER_H = 17;
	private static final String[] TIPS = {"open", "markers", "left", "right", "keys", "more"};
	private static final String K = "gui.parchment_atlas.setup.";

	private final Font font;
	private final Runnable onFinish;
	private Step step = Step.PAPER;
	/** The keyboard's place in the current step's list (option or toggle); -1 until a key is used. */
	private int focus = -1;
	private final List<Hit> hits = new ArrayList<>();

	private record Hit(int x0, int y0, int x1, int y1, Runnable action) {
		boolean contains(double x, double y) {
			return x >= x0 && x < x1 && y >= y0 && y < y1;
		}
	}

	SetupGuide(Font font, Runnable onFinish) {
		this.font = font;
		this.onFinish = onFinish;
	}

	// ---- steps' contents ----------------------------------------------------------------------------------------------

	/** A choice on a radio step: its key (name and description in the lang file), preview, and whether it's on. */
	private record Choice(String key, Identifier thumb, boolean chosen, Runnable pick) {}

	private List<Choice> choices() {
		return choices(step);
	}

	private static List<Choice> choices(Step step) {
		AtlasConfig c = AtlasConfig.get();
		return switch (step) {
			case PAPER -> List.of(
				new Choice("paper.day", DAY, !c.darkMode, () -> setDark(false)),
				new Choice("paper.night", NIGHT, c.darkMode, () -> setDark(true)));
			case COLORS -> List.of(
				new Choice("colors.ink", DAY, !c.biomeColors, () -> Settings.BIOME_COLORS.set(c, 0)),
				new Choice("colors.biomes", BIOMES, c.biomeColors, () -> Settings.BIOME_COLORS.set(c, 1)));
			default -> List.of();
		};
	}

	private static void setDark(boolean dark) {
		Settings.DARK_MODE.set(AtlasConfig.get(), dark ? 1 : 0);
	}

	private int itemCount() {
		return choices().size();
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
		else if (count > 0 && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
			int d = key == InputConstants.KEY_UP ? -1 : 1;
			focus = focus < 0 ? (d > 0 ? 0 : count - 1) : Math.floorMod(focus + d, count);
			// Picking follows the keys, as radio buttons do, so the map behind follows along.
			choices().get(focus).pick().run();
			changed();
		} else if (step == Step.COLORS && AtlasConfig.get().biomeColors
				&& (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
			AtlasConfig c = AtlasConfig.get();
			Settings.BIOME_BLEND.set(c, c.biomeBlend + (key == InputConstants.KEY_LEFT ? -1 : 1));
			changed();
		}
		return true; // every other key waits until the setup is done
	}

	// ---- drawing -----------------------------------------------------------------------------------------------------

	/**
	 * Draws the card with its page's top-left at (dockX, dockY), on the left page of the book, or as near to that as
	 * the screen has room for (see {@link CardPlace}).
	 */
	void draw(GuiGraphicsExtractor g, int screenW, int screenH, int dockX, int dockY, int dockMaxW, int mouseX, int mouseY) {
		hits.clear();
		int inset = BookRenderer.PAGE_INSET_X;
		// One size and one place for every step, so the card doesn't jump around as you go: as tall as the tallest
		// step, on the left page so the map stays in view. On a small screen it moves up, then gets wider, to fit.
		int insetY = BookRenderer.PAGE_INSET_TOP + BookRenderer.PAGE_INSET_BOTTOM;
		CardPlace card = CardPlace.fit(screenW, screenH, dockX, dockY, Math.min(CARD_W + 2 * inset, dockMaxW),
			pageW -> tallestStep(pageW - 2 * inset) + insetY);
		int w = card.w() - 2 * inset, h = card.h() - insetY;
		List<FormattedCharSequence> body = bodyText(step, w);
		int x0 = card.x() + inset;
		int y0 = card.y() + BookRenderer.PAGE_INSET_TOP;
		BookRenderer.drawPage(BookRenderer.of(g), card.x(), card.y(), card.w(), card.h());
		int ink = Theme.ink(), soft = Theme.inkSoft();

		Component title = Component.translatable(K + step.name().toLowerCase(java.util.Locale.ROOT) + ".title");
		int tw = font.width(title);
		g.text(font, title, x0 + (w - tw) / 2, y0, ink, false);
		g.fill(x0 + (w - tw) / 2, y0 + 9, x0 + (w + tw) / 2, y0 + 10, ink);
		// Skip, from any step but the last: top right, out of the way of the choices.
		if (step != Step.TIPS) {
			Component skip = Component.translatable(K + "skip");
			int sw = font.width(skip), sx = x0 + w - sw;
			boolean skipHovered = mouseX >= sx - 2 && mouseX < sx + sw + 2 && mouseY >= y0 - 2 && mouseY < y0 + 11;
			g.text(font, skip, sx, y0, skipHovered ? ink : soft, false);
			if (skipHovered) g.fill(sx, y0 + 9, sx + sw, y0 + 10, ink);
			hits.add(new Hit(sx - 2, y0 - 2, sx + sw + 2, y0 + 11, this::finish));
		}
		int y = y0 + 16;
		for (FormattedCharSequence line : body) {
			g.text(font, line, x0, y, ink, false);
			y += 10;
		}
		if (!body.isEmpty()) y += 6;

		y += step == Step.TIPS ? drawTips(g, x0, y, w) : drawChoices(g, x0, y, w, mouseX, mouseY);
		y = y0 + h - (FOOTER_H + 8 + 4);

		// Footer: Back on the left (not on the first step), where you are in the middle, Next on the right.
		if (step.ordinal() > 0) {
			Component left = Component.translatable(K + "back");
			int lw = font.width(left), lx = x0;
			boolean leftHovered = mouseX >= lx - 2 && mouseX < lx + lw + 2 && mouseY >= y && mouseY < y + FOOTER_H;
			g.text(font, left, lx, y + 5, leftHovered ? ink : soft, false);
			if (leftHovered) g.fill(lx, y + 14, lx + lw, y + 15, ink);
			hits.add(new Hit(lx - 2, y, lx + lw + 2, y + FOOTER_H, () -> go(-1)));
		}
		Component where = Component.translatable(K + "step_of", step.ordinal() + 1, Step.values().length);
		// Centered in the room between Back and the widest button, so it's clear of both and in one place on every step.
		int whereX0 = x0 + font.width(Component.translatable(K + "back"));
		int whereX1 = x0 + w - Math.max(buttonWidth("next"), buttonWidth("done"));
		g.text(font, where, (whereX0 + whereX1 - font.width(where)) / 2, y + 5, soft, false);

		String nextKey = step == Step.TIPS ? "done" : "next";
		Component next = Component.translatable(K + nextKey);
		int nw = buttonWidth(nextKey);
		int nx = x0 + w - nw;
		boolean nextHovered = mouseX >= nx && mouseX < nx + nw && mouseY >= y && mouseY < y + FOOTER_H;
		g.fill(nx, y, nx + nw, y + FOOTER_H, nextHovered ? Theme.selected() : Theme.hover());
		outline(g, nx, y, nx + nw, y + FOOTER_H, ink);
		g.text(font, next, nx + 8, y + 5, ink, false);
		hits.add(new Hit(nx, y, nx + nw, y + FOOTER_H, () -> go(1)));
	}

	private int buttonWidth(String key) {
		return font.width(Component.translatable(K + key)) + 16;
	}

	/** Whether the previews fit beside every description: on a narrow card the words matter more. */
	private boolean roomForThumbs(int w) {
		for (Step s : Step.values()) {
			for (Choice choice : choices(s)) if (font.width(description(choice)) > descriptionRoom(w, true)) return false;
		}
		return true;
	}

	private static Component description(Choice choice) {
		return Component.translatable(K + choice.key() + ".desc");
	}

	private static int descriptionRoom(int w, boolean thumbs) {
		return w - 21 - (thumbs ? THUMB_W + 8 : 4);
	}

	private List<FormattedCharSequence> bodyText(Step step, int w) {
		String key = K + step.name().toLowerCase(java.util.Locale.ROOT) + ".body";
		if (step != Step.PAPER) return List.of();
		return font.split(Component.translatable(key), w);
	}

	private int tallestStep(int w) {
		int h = 0;
		for (Step s : Step.values()) h = Math.max(h, height(s, w, bodyText(s, w)));
		return h;
	}

	/** A step's height, measured with Biome Blend showing so the Map Colors card never grows. */
	private int height(Step step, int w, List<FormattedCharSequence> body) {
		int h = 16 + body.size() * 10 + (body.isEmpty() ? 0 : 6);
		h += step == Step.TIPS ? tipsHeight(w) : choices(step).size() * (ROW_H + ROW_GAP) - ROW_GAP + (step == Step.COLORS ? BLEND_H : 0);
		return h + 8 + FOOTER_H + 4;
	}

	private int drawChoices(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
		int ink = Theme.ink(), soft = Theme.inkSoft();
		List<Choice> list = choices();
		boolean thumbs = roomForThumbs(w);
		int y0 = y;
		for (int i = 0; i < list.size(); i++) {
			Choice choice = list.get(i);
			boolean lit = choice.chosen() || i == focus;
			boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW_H;
			g.fill(x, y, x + w, y + ROW_H, lit || hovered ? Theme.selected() : Theme.hover());
			outline(g, x, y, x + w, y + ROW_H, lit ? ink : Theme.panelBorder());
			drawRadio(g, x + 6, y + 8, choice.chosen(), ink);
			g.text(font, Component.translatable(K + choice.key()), x + 21, y + 4, ink, false);
			// Full ink on a lit row: the softer ink is too faint on its darker shading.
			g.text(font, Component.literal(fit(description(choice).getString(), descriptionRoom(w, thumbs))), x + 21, y + 14,
				lit || hovered ? ink : soft, false);
			if (thumbs) {
				int tx = x + w - 3 - THUMB_W, ty = y + 2;
				if (choice.thumb() != null) drawThumb(g, choice.thumb(), tx, ty, THUMB_W, lit);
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
				Settings.BIOME_BLEND.set(c, level);
				changed();
			}));
		}
	}

	/** A tip's text; the keys tip names the player's own bindings from Options > Controls. */
	private static Component tipText(String tip) {
		if (tip.equals("open")) {
			return Component.translatable(K + "tips.open", HelpOverlay.boundKeyName(io.github.mylesgit.parchmentatlas.ParchmentAtlas.openKey),
				HelpOverlay.boundKeyName(io.github.mylesgit.parchmentatlas.ParchmentAtlas.minimapKey));
		}
		return Component.translatable(K + "tips." + tip);
	}

	private int tipsHeight(int w) {
		int h = 0;
		for (String tip : TIPS) h += font.split(tipText(tip), w - 10).size() * 10 + 4;
		return h - 4;
	}

	private int drawTips(GuiGraphicsExtractor g, int x, int y, int w) {
		int ink = Theme.ink();
		int y0 = y;
		for (String tip : TIPS) {
			g.fill(x + 1, y + 3, x + 4, y + 6, ink);
			for (FormattedCharSequence line : font.split(tipText(tip), w - 10)) {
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
		GuiTexture.blit(g, texture, 0, 0, 0.0F, 0.0F, w * THUMB_SCALE, THUMB_TEX_H, THUMB_TEX_W, THUMB_TEX_H);
		g.pose().popMatrix();
	}

	/** A round radio button, 9 pixels across: a ring, with a dot in it while it's the one chosen. */
	private static void drawRadio(GuiGraphicsExtractor g, int x, int y, boolean on, int color) {
		String[] ring = {"  ###  ", " #   # ", "#     #", "#     #", "#     #", " #   # ", "  ###  "};
		Ink.shape(g, ring, x + 1, y + 1, color);
		if (on) {
			g.fill(x + 4, y + 3, x + 7, y + 8, color);
			g.fill(x + 3, y + 4, x + 8, y + 7, color);
		}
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
