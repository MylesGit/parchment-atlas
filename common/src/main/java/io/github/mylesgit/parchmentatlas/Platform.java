package io.github.mylesgit.parchmentatlas;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.ServiceLoader;
import net.minecraft.client.KeyMapping;

/**
 * The few things that work differently on each mod loader. Each loader's module provides one implementation, named in
 * its {@code META-INF/services/io.github.mylesgit.parchmentatlas.Platform} file.
 */
public interface Platform {
	/** The folder for settings files ({@code .minecraft/config}). */
	Path configDir();

	/** The game folder ({@code .minecraft}). */
	Path gameDir();

	/** The key a key mapping is currently bound to (vanilla keeps it private). */
	InputConstants.Key boundKey(KeyMapping mapping);

	/** True if a mod with this id is installed. */
	boolean isModLoaded(String modId);

	/** This mod's version as its jar declares it ("1.5.0"), or an empty string if the loader can't say. */
	String modVersion();

	/** The current loader's implementation. */
	static Platform get() {
		return Holder.INSTANCE;
	}

	final class Holder {
		private static final Platform INSTANCE = ServiceLoader.load(Platform.class, Platform.class.getClassLoader()).findFirst()
			.orElseThrow(() -> new IllegalStateException("No Platform implementation: the loader module's META-INF/services file is missing"));

		private Holder() {
		}
	}
}
