package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * The game's own accessibility settings that the atlas follows: High Contrast, Notification Time, Screen Effects
 * (for Reduce Motion) and Force Unicode Font. Read by name, like {@code WorldIdentity}: 26.x runs with Mojang's names, and if one is ever
 * renamed the atlas just uses the default instead of failing.
 */
public final class VanillaOptions {
	private static final Map<String, Method> METHODS = new HashMap<>();
	private static final Map<String, Boolean> MISSING = new HashMap<>();
	/** High Contrast is asked for by every ink color, many times a frame: it's read at most twice a second. */
	private static volatile boolean highContrast;
	private static volatile long highContrastReadAt;

	private VanillaOptions() {
	}

	/** Options > Accessibility > High Contrast: the atlas then draws secondary text and outlines in full ink. */
	public static boolean highContrast() {
		long now = System.currentTimeMillis();
		if (now - highContrastReadAt > 500) {
			highContrastReadAt = now;
			highContrast = value("highContrast") instanceof Boolean b && b;
		}
		return highContrast;
	}

	/**
	 * Options > Accessibility > Notification Time, as a factor of the normal time (1 by default; the game allows
	 * 0.5 to 10). The atlas's notices stay up this much longer or shorter.
	 */
	public static double notificationTime() {
		return value("notificationDisplayTime") instanceof Number n ? Math.max(0.5, Math.min(10, n.doubleValue())) : 1;
	}

	/**
	 * Whether to keep the atlas still: the minimap stays north-up instead of turning with you, and nothing added
	 * later should move on its own either. The Reduce Motion setting decides, and by default it follows the game: on
	 * when Options > Accessibility > Screen Effects is at 0%.
	 */
	public static boolean reduceMotion() {
		return switch (io.github.mylesgit.parchmentatlas.AtlasConfig.get().reduceMotion) {
			case 1 -> true;
			case 2 -> false;
			default -> value("screenEffectScale") instanceof Number n && n.doubleValue() <= 0;
		};
	}

	/** Options > Language > Force Unicode Font: the game's smooth font instead of the pixel one. */
	public static boolean forceUnicodeFont() {
		return value("forceUnicodeFont") instanceof Boolean b && b;
	}

	/** The value of {@code Options.<name>()}, an OptionInstance, or null if it can't be read. */
	private static synchronized @Nullable Object value(String name) {
		if (MISSING.containsKey(name)) return null;
		try {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft == null || minecraft.options == null) return null;
			Object options = minecraft.options;
			Method option = METHODS.get(name);
			if (option == null) {
				option = options.getClass().getMethod(name);
				METHODS.put(name, option);
			}
			Object instance = option.invoke(options);
			if (instance == null) return null;
			return instance.getClass().getMethod("get").invoke(instance);
		} catch (Exception e) {
			MISSING.put(name, true);
			ParchmentAtlas.LOGGER.debug("[Parchment Atlas] Couldn't read the game's {} setting", name, e);
			return null;
		}
	}
}
