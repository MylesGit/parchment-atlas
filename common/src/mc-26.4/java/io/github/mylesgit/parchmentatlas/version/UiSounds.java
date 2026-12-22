package io.github.mylesgit.parchmentatlas.version;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/** Plays one of the game's sounds on the Interface volume. 26.4 lists some of them as holders and some as plain sounds. */
public final class UiSounds {
	private UiSounds() {
	}

	public static void play(SoundEvent sound, float pitch, float volume) {
		play(Holder.direct(sound), pitch, volume);
	}

	public static void play(Holder<SoundEvent> sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
	}
}
