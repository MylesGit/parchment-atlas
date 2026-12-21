package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Soft book sounds for the atlas, all Minecraft's own: a page turn when it opens or you change dimension, the book
 * set down when it closes, a cartography scribble when a marker is saved. Off with the Atlas Sounds setting.
 * They play on the game's Interface volume, so the sound options control them, and each one is a game sound that
 * already has a subtitle. None of them is the only way to learn something: each comes with something you can see
 * (the page changes, the marker appears or goes, a notice).
 */
public final class AtlasSounds {
	private AtlasSounds() {
	}

	public static void open() {
		play(SoundEvents.BOOK_PAGE_TURN, 1.0F, 0.8F);
	}

	public static void close() {
		play(SoundEvents.BOOK_PUT, 1.0F, 0.6F);
	}

	/** Switching to another dimension's map. */
	public static void turnPage() {
		play(SoundEvents.BOOK_PAGE_TURN, 1.15F, 0.7F);
	}

	/** Undo and redo: a page turned back. */
	public static void turnBack() {
		play(SoundEvents.BOOK_PAGE_TURN, 0.85F, 0.6F);
	}

	/** A marker added or saved. */
	public static void mark() {
		play(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.0F, 0.5F);
	}

	/** A marker deleted. */
	public static void erase() {
		play(SoundEvents.INK_SAC_USE, 1.0F, 0.6F);
	}

	private static void play(SoundEvent sound, float pitch, float volume) {
		if (!AtlasConfig.get().atlasSounds) return;
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
	}
}
