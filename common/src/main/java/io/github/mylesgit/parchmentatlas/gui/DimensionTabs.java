package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.Dimensions;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The dimension tabs along the atlas's bottom edge: the bookmark ribbon turned on its side, one per dimension with a
 * map. Positions are in book pixels.
 */
final class DimensionTabs {
	/** Tab width, the gap between tabs, and how far they hang below the book. */
	static final int W = AtlasScreen.BOOKMARK_H, GAP = 2, OUT = 14;

	private DimensionTabs() {
	}

	/** One tab per dimension with a map or markers, plus the one you're in and the one shown, as many as fit. */
	static List<Identifier> of(@Nullable AtlasStorage storage, @Nullable Identifier own, @Nullable Identifier viewed, int bookW) {
		List<Identifier> tabs = new ArrayList<>(storage == null ? List.of() : storage.mappedDimensions());
		if (own != null && !tabs.contains(own)) tabs.add(own);
		if (viewed != null && !tabs.contains(viewed)) tabs.add(viewed);
		int fit = Math.max(1, (bookW - 2 * AtlasScreen.MAP_X - 10) / (W + GAP));
		return tabs.size() > fit ? tabs.subList(0, fit) : tabs;
	}

	/** The left edge of the tab at {@code index}. */
	static int x(int index) {
		return AtlasScreen.MAP_X + 10 + index * (W + GAP);
	}

	/** The index of the tab at a spot, or -1. */
	static int at(List<Identifier> tabs, int bookH, double bx, double by) {
		if (by < bookH - 4 || by >= bookH + OUT) return -1;
		for (int i = 0; i < tabs.size(); i++) if (bx >= x(i) && bx < x(i) + W) return i;
		return -1;
	}

	/** "Overworld", "The Nether", or a modded dimension's own name (or its id made readable). */
	static Component name(Identifier dimension) {
		String key = "gui.parchment_atlas.dimension_tab." + dimension.getNamespace() + "." + dimension.getPath().replace('/', '.');
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(AtlasScreen.readableName(dimension.getPath()));
	}

	/** Vanilla's own block texture for each vanilla dimension (so resource packs restyle it), a map for others. */
	private static Identifier icon(Identifier dimension) {
		String texture = dimension.equals(Dimensions.OVERWORLD) ? "block/grass_block_side"
			: dimension.equals(Dimensions.NETHER) ? "block/netherrack"
			: dimension.equals(Dimensions.END) ? "block/end_stone"
			: "item/map";
		return Identifier.withDefaultNamespace("textures/" + texture + ".png");
	}

	private static int tint(Identifier dimension) {
		if (dimension.equals(Dimensions.OVERWORLD)) return 0x5D8A3A;
		if (dimension.equals(Dimensions.NETHER)) return 0x8E2B2B;
		if (dimension.equals(Dimensions.END)) return 0xC9C38A;
		return 0x6F7F86;
	}

	/** Draws the tabs in book space; {@code hovered} is an index, or -1. */
	static void draw(GuiGraphicsExtractor g, List<Identifier> tabs, @Nullable Identifier viewed, int hovered, int bookH) {
		for (int i = 0; i < tabs.size(); i++) {
			Identifier dimension = tabs.get(i);
			boolean extended = dimension.equals(viewed);
			int x = x(i);
			// Tabs not in use are tucked further under the book, so the open one clearly hangs lower; hovering one
			// only nudges it down, like the bookmarks.
			int drop = extended ? 0 : i == hovered ? -3 + AtlasScreen.HOVER_NUDGE : -3;
			// The right-hand bookmark ribbon, turned a quarter clockwise so it hangs below the book.
			g.pose().pushMatrix();
			g.pose().translate(x + W, bookH - 10 + drop);
			g.pose().rotate((float) (Math.PI / 2));
			g.blit(RenderPipelines.GUI_TEXTURED, AtlasScreen.BOOKMARK_RIGHT, 0, 0, 0.0F, extended ? 0.0F : AtlasScreen.BOOKMARK_H,
				AtlasScreen.BOOKMARK_W, AtlasScreen.BOOKMARK_H, AtlasScreen.BOOKMARK_W, AtlasScreen.BOOKMARK_H * 2, ARGB.opaque(tint(dimension)));
			g.pose().popMatrix();
			g.pose().pushMatrix();
			g.pose().translate(x + 3, bookH - 5 + drop + (extended ? 1 : 0));
			g.pose().scale(0.75F, 0.75F);
			g.blit(RenderPipelines.GUI_TEXTURED, icon(dimension), 0, 0, 0.0F, 0.0F, 16, 16, 16, 16);
			g.pose().popMatrix();
		}
	}

	/** The tab's name, "You're here" on your own dimension's, and the keys that switch tabs. */
	static List<FormattedCharSequence> tooltip(Identifier dimension, boolean here) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(name(dimension).getVisualOrderText());
		if (here) {
			lines.add(Component.translatable("gui.parchment_atlas.dimension_tab.here").withColor(Theme.tooltipSoft()).getVisualOrderText());
		}
		lines.add(Component.translatable("gui.parchment_atlas.dimension_tab.keys").withColor(Theme.tooltipSoft()).getVisualOrderText());
		return lines;
	}
}
