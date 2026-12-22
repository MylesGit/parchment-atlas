package io.github.mylesgit.parchmentatlas.neoforge;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.version.MinimapLayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;

/** Puts the minimap on the HUD, just under the chat. NeoForge renamed the event for this in 26.4. */
final class MinimapHud {
	private MinimapHud() {
	}

	static void register(IEventBus modBus) {
		modBus.addListener(RegisterHudLayersEvent.class,
			event -> event.registerBelow(VanillaHudLayers.CHAT, ParchmentAtlas.id("minimap"), MinimapLayer::extract));
	}
}
