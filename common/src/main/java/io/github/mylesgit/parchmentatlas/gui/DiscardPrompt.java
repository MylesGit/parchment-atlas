package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.marker.MarkerTextures;
import io.github.mylesgit.parchmentatlas.version.PageScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * "Discard changes?": a card over the marker editor, asked when Cancel or Esc would lose what was written. Esc, or
 * Enter on the button it starts on, goes on editing, so nothing is lost by pressing a key too often.
 */
final class DiscardPrompt extends PageScreen {
	private static final int CARD_W = 190, GAP = 8;

	private final MarkerEditScreen editor;
	private final Runnable discard;
	private final Component message;
	/** The Esc, Enter or Space that asked: while it's held it doesn't answer too. */
	private final OpeningKey openingKey = new OpeningKey();

	private List<FormattedCharSequence> lines = List.of();
	/** Where the card's writing goes, on the parchment. */
	private int x, y, w, h;

	/** @param discard leaves the editor without saving */
	DiscardPrompt(MarkerEditScreen editor, MarkerDraft draft, Runnable discard) {
		super(Component.translatable(draft.existing() == null ? "gui.parchment_atlas.marker.discard_new" : "gui.parchment_atlas.marker.discard_edit"));
		this.editor = editor;
		this.discard = discard;
		Marker existing = draft.existing();
		this.message = existing != null
			? Component.translatable("gui.parchment_atlas.marker.discard_edit.message", AtlasScreen.displayName(existing))
			: Component.translatable("gui.parchment_atlas.marker.discard_new.message",
				draft.name().isBlank() ? MarkerTextures.get(draft.icon()).displayName() : draft.name().strip());
	}

	@Override
	protected void init() {
		super.init();
		w = Math.min(CARD_W, width - 2 * BookRenderer.PAGE_INSET_X - 8);
		lines = font.split(message, w);
		h = 14 + lines.size() * 10 + GAP + BoxButton.HEIGHT;
		x = (width - w) / 2;
		y = (height - h) / 2;
		// As on the page behind: the red one on the left, the one that's safe to press on the right.
		int by = y + h - BoxButton.HEIGHT;
		Component drop = Component.translatable("gui.parchment_atlas.marker.discard");
		Component keep = Component.translatable("gui.parchment_atlas.marker.keep_editing");
		int keepW = BoxButton.width(font, keep);
		addRenderableWidget(new BoxButton(x, by, BoxButton.width(font, drop), drop, InkButton::dangerInk, b -> discard.run()));
		setInitialFocus(addRenderableWidget(new BoxButton(x + w - keepW, by, keepW, keep, Theme::ink, b -> onClose())));
	}

	/** Keeps the focus given in {@link #init}: the game's own version moves it on when the last key was Tab or an arrow. */
	@Override
	protected void setInitialFocus() {
	}

	@Override
	public Component getNarrationMessage() {
		return CommonComponents.joinForNarration(super.getNarrationMessage(), message);
	}

	/** Esc and Keep editing. */
	@Override
	public void onClose() {
		editor.resume();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		openingKey.pressed(event.key());
		if (openingKey.typesLetter()) return true;
		// Enter or Space on Keep editing leads back to a text box.
		return OpeningKey.handle(event.key(), () -> super.keyPressed(event));
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		openingKey.released(event.key());
		return super.keyReleased(event);
	}

	@Override
	protected void drawBackdrop(GuiGraphicsExtractor g) {
		editor.extractBehind(g, width, height);
		g.fill(0, 0, width, height, 0x70000000);
	}

	@Override
	protected void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int insetX = BookRenderer.PAGE_INSET_X, insetTop = BookRenderer.PAGE_INSET_TOP;
		BookRenderer.drawPage(BookRenderer.of(g), x - insetX, y - insetTop, w + 2 * insetX, h + insetTop + BookRenderer.PAGE_INSET_BOTTOM);
		String question = getTitle().getString();
		Ink.write(g, font, question, x + (w - Ink.width(font, question)) / 2, y, Theme.ink());
		int ly = y + 14;
		for (FormattedCharSequence line : lines) {
			g.text(font, line, x + (w - font.width(line)) / 2, ly, Theme.ink(), false);
			ly += 10;
		}
		drawWidgets(g);
	}
}
