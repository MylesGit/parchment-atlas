package io.github.mylesgit.parchmentatlas.neoforge;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.gui.ConfigScreen;
import io.github.mylesgit.parchmentatlas.gui.Minimap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppingEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * NeoForge entry point: registers the keys, the minimap HUD layer, the resource reload listener and the settings screen (the "Config" button
 * in the mod list), and forwards NeoForge's events. Client only: NeoForge never loads this on a server.
 */
@Mod(value = ParchmentAtlas.MOD_ID, dist = Dist.CLIENT)
public final class ParchmentAtlasNeoForge {
	public ParchmentAtlasNeoForge(IEventBus modBus, ModContainer container) {
		ParchmentAtlas.init();
		modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
			event.register(ParchmentAtlas.openKey);
			event.register(ParchmentAtlas.minimapKey);
			event.register(ParchmentAtlas.minimapZoomInKey);
			event.register(ParchmentAtlas.minimapZoomOutKey);
		});
		modBus.addListener(RegisterGuiLayersEvent.class,
			event -> event.registerBelow(VanillaGuiLayers.CHAT, ParchmentAtlas.id("minimap"), Minimap::extract));
		modBus.addListener(AddClientReloadListenersEvent.class,
			event -> event.addListener(ParchmentAtlas.id("atlas_textures"), ParchmentAtlas.reloadListener()));
		container.registerExtensionPoint(IConfigScreenFactory.class, (IConfigScreenFactory) (mod, parent) -> new ConfigScreen(parent));

		IEventBus game = NeoForge.EVENT_BUS;
		game.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> ParchmentAtlas.onJoin(Minecraft.getInstance()));
		game.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> ParchmentAtlas.onDisconnect(Minecraft.getInstance()));
		game.addListener(ClientStoppingEvent.class, event -> ParchmentAtlas.onStopping());
		// Chunk loads fire for the built-in singleplayer server too: only the client's own chunks are mapped.
		game.addListener(ChunkEvent.Load.class, event -> {
			if (event.getLevel() instanceof ClientLevel level) ParchmentAtlas.onChunkLoad(level, event.getChunk());
		});
		game.addListener(ClientTickEvent.Post.class, event -> ParchmentAtlas.onEndTick(Minecraft.getInstance()));
	}
}
