package io.github.mylesgit.parchmentatlas.fabric;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.gui.Minimap;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.server.packs.PackType;

/** Fabric entry point: registers the keys, the minimap HUD layer and the resource reload listener, and forwards Fabric API's events. */
public class ParchmentAtlasFabric implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ParchmentAtlas.init();
		KeyMappingHelper.registerKeyMapping(ParchmentAtlas.openKey);
		KeyMappingHelper.registerKeyMapping(ParchmentAtlas.minimapKey);
		KeyMappingHelper.registerKeyMapping(ParchmentAtlas.minimapZoomInKey);
		KeyMappingHelper.registerKeyMapping(ParchmentAtlas.minimapZoomOutKey);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ParchmentAtlas.id("minimap"), Minimap::extract);
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(ParchmentAtlas.id("atlas_textures"), ParchmentAtlas.reloadListener());

		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> ParchmentAtlas.onJoin(client));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> ParchmentAtlas.onDisconnect(client));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ParchmentAtlas.onStopping());
		ClientChunkEvents.CHUNK_LOAD.register(ParchmentAtlas::onChunkLoad);
		ClientTickEvents.END_CLIENT_TICK.register(ParchmentAtlas::onEndTick);
	}
}
