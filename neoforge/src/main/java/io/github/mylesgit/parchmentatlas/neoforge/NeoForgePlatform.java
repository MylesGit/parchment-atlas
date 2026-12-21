package io.github.mylesgit.parchmentatlas.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.Platform;
import java.nio.file.Path;
import net.minecraft.client.KeyMapping;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

/** {@link Platform} on NeoForge. */
public class NeoForgePlatform implements Platform {
	@Override
	public Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}

	@Override
	public Path gameDir() {
		return FMLPaths.GAMEDIR.get();
	}

	@Override
	public InputConstants.Key boundKey(KeyMapping mapping) {
		return mapping.getKey();
	}

	@Override
	public boolean isModLoaded(String modId) {
		return ModList.get().isLoaded(modId);
	}

	@Override
	public String modVersion() {
		return ModList.get().getModContainerById(ParchmentAtlas.MOD_ID)
			.map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
	}
}
