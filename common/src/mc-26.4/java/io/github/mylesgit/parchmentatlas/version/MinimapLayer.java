package io.github.mylesgit.parchmentatlas.version;

import io.github.mylesgit.parchmentatlas.gui.Minimap;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The minimap as a HUD layer, in the shape both loaders register on this Minecraft version. */
public final class MinimapLayer {
	private MinimapLayer() {
	}

	public static void extract(GuiGraphicsExtractor g) {
		Minimap.draw(g, g.deltaTracker().getGameTimeDeltaPartialTick(false));
	}
}
