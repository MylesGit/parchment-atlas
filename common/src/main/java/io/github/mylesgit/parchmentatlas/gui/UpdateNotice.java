package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.Platform;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.net.URI;

/**
 * "Parchment Atlas was updated": one line in the notice strip the first time the atlas opens after the mod was
 * updated, which opens the changelog when clicked and has an X to close it. Never on a fresh install (the setup
 * shows then), and never more than once a version. The Update Notice setting turns it off.
 */
final class UpdateNotice {
	/** Where "what's new" is: the changelog, which says what each version changed for players. */
	private static final URI CHANGELOG = URI.create("https://github.com/MylesGit/parchment-atlas/blob/main/CHANGELOG.md");
	private static final long MILLIS = 12_000;

	private UpdateNotice() {
	}

	/** The notice to show as the atlas opens, or null when there's nothing to say. Asking uses it up for this version. */
	static @Nullable Notice take(boolean setupOpen) {
		String version = Platform.get().modVersion();
		AtlasConfig config = AtlasConfig.get();
		if (!isNew(config, version)) return null;
		boolean tell = tells(config) && !setupOpen;
		config.lastVersion = version;
		AtlasConfig.save();
		if (!tell) return null;
		return Notice.timed(Component.translatable("gui.parchment_atlas.updated", version), () -> OpenInSystem.open(CHANGELOG), MILLIS).withClose();
	}

	/** Whether the atlas hasn't been opened with this version yet. */
	static boolean isNew(AtlasConfig config, String version) {
		return !version.isEmpty() && !version.equals(config.lastVersion);
	}

	/** Whether to mention a new version: not with the setting off, nor to someone who only just installed the mod. */
	static boolean tells(AtlasConfig config) {
		return config.updateNotice && config.seenGuide;
	}
}
