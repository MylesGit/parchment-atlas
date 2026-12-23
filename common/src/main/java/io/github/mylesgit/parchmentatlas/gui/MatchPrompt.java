package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.WorldAtlases;
import io.github.mylesgit.parchmentatlas.version.Widgets;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * "This looks like a world you've mapped before": an atlas offered for this world while its own is new (see
 * {@link io.github.mylesgit.parchmentatlas.ParchmentAtlas#suggestion}), asked in a panel where the notice strip goes
 * until the player answers. The screen owns what each answer does; this owns the panel, its buttons and their tooltips.
 */
final class MatchPrompt {
	enum Choice { USE, FRESH, ALL }

	private record Option(Choice choice, InkButton button) {}

	private static final int H = 52, BUTTON_H = 18, GAP = 6;

	private final WorldAtlases.Entry entry;
	private final List<Option> options;
	/** The panel in screen space ({x, y, w, h}; 0 width when hidden). */
	private int[] box = new int[4];

	/**
	 * @param add registers a button with the screen and returns it
	 * @param answer runs when a button is pressed
	 */
	MatchPrompt(WorldAtlases.Entry entry, UnaryOperator<InkButton> add, Consumer<Choice> answer) {
		this.entry = entry;
		this.options = List.of(
			option(Choice.USE, "use", add, answer),
			option(Choice.FRESH, "fresh", add, answer),
			option(Choice.ALL, "all", add, answer));
	}

	private static Option option(Choice choice, String key, UnaryOperator<InkButton> add, Consumer<Choice> answer) {
		InkButton button = add.apply(new InkButton(0, 0, 10, BUTTON_H,
			Component.translatable("gui.parchment_atlas.match." + key), b -> answer.accept(choice), false));
		Widgets.setVisible(button, false);
		return new Option(choice, button);
	}

	WorldAtlases.Entry entry() {
		return entry;
	}

	List<InkButton> buttons() {
		return options.stream().map(Option::button).toList();
	}

	/**
	 * Shows or hides the panel, and when shown draws it centred on {@code centerX} with its bottom at {@code bottom},
	 * two lines of text over the three buttons. Drawn in screen space so its text matches the buttons'.
	 */
	void draw(GuiGraphicsExtractor g, Font font, boolean shown, int centerX, int bottom) {
		for (Option o : options) Widgets.setVisible(o.button(), shown);
		box = new int[4];
		if (!shown) return;
		Component question = Component.translatable("gui.parchment_atlas.match.question");
		Component which = Component.translatable("gui.parchment_atlas.match.atlas", entry.displayName(), entry.place(), entry.markers());
		int buttonW = 0;
		for (Option o : options) buttonW = Math.max(buttonW, font.width(o.button().getMessage()) + 14);
		int rowW = options.size() * buttonW + (options.size() - 1) * GAP;
		int w = Math.max(Math.max(font.width(question), font.width(which)), rowW) + 16;
		int x = centerX - w / 2;
		int y = bottom - H;
		g.fill(x + 1, y + 1, x + w + 2, y + H + 2, 0x40000000);
		g.fill(x - 1, y - 1, x + w + 1, y + H + 1, Theme.panelBorder());
		g.fill(x, y, x + w, y + H, Theme.panel());
		g.text(font, question, x + (w - font.width(question)) / 2, y + 6, Theme.inkSoft(), false);
		g.text(font, which, x + (w - font.width(which)) / 2, y + 17, Theme.ink(), false);
		int bx = x + (w - rowW) / 2;
		for (Option o : options) {
			o.button().setX(bx);
			o.button().setY(y + H - 6 - BUTTON_H);
			o.button().setWidth(buttonW);
			bx += buttonW + GAP;
		}
		box = new int[]{x, y, w, H};
	}

	/** Whether a screen point is on the panel (only while it's drawn). */
	boolean contains(double sx, double sy) {
		return box[2] > 0 && sx >= box[0] && sx < box[0] + box[2] && sy >= box[1] && sy < box[1] + box[3];
	}

	/** The tooltip of the button under the mouse, or of the focused one when {@code keyboard} is set. */
	@Nullable Component tooltip(int mouseX, int mouseY, boolean keyboard) {
		for (Option o : options) {
			InkButton b = o.button();
			boolean over = mouseX >= b.getX() && mouseX < b.getX() + b.getWidth() && mouseY >= b.getY() && mouseY < b.getY() + b.getHeight();
			if (!over && !(b.isFocused() && keyboard)) continue;
			return switch (o.choice()) {
				case USE -> Component.translatable("gui.parchment_atlas.match.use.tooltip", entry.markers());
				case FRESH -> Component.translatable("gui.parchment_atlas.match.fresh.tooltip");
				case ALL -> Component.translatable("gui.parchment_atlas.match.all.tooltip");
			};
		}
		return null;
	}

	/** The button Tab moves to from {@code focused} (the first one when none of them has focus). */
	InkButton next(@Nullable Object focused, boolean backwards) {
		int at = buttons().indexOf(focused);
		int n = options.size();
		return options.get(at < 0 ? 0 : (at + (backwards ? n - 1 : 1)) % n).button();
	}

	/** The answer of the focused button, or null when none of them has focus. */
	@Nullable Choice choiceOf(@Nullable Object focused) {
		for (Option o : options) if (o.button() == focused) return o.choice();
		return null;
	}
}
