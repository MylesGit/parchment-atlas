package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;

/**
 * Opens a file, folder or link with the system (file browser, web browser). Minecraft moved this between versions:
 * {@code Blaze3D.openUri(URI)} from 26.3 on, {@code Util.getPlatform().openUri(URI)} on 26.2. It's looked up at runtime
 * so one source tree compiles for all of them.
 */
final class OpenInSystem {
	private OpenInSystem() {
	}

	static void open(URI uri) {
		try {
			// 26.3 and later
			Method open = Class.forName("com.mojang.blaze3d.Blaze3D").getMethod("openUri", URI.class);
			open.invoke(null, uri);
			return;
		} catch (ClassNotFoundException | NoSuchMethodException e) {
			// not this version: try the older home below
		} catch (IllegalAccessException | InvocationTargetException e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't open {}", uri, e);
			return;
		}
		try {
			// 26.2
			Method getPlatform = Class.forName("net.minecraft.util.Util").getMethod("getPlatform");
			Method open = getPlatform.getReturnType().getMethod("openUri", URI.class);
			open.invoke(getPlatform.invoke(null), uri);
		} catch (ReflectiveOperationException e) {
			ParchmentAtlas.LOGGER.warn("[Parchment Atlas] Couldn't open {}; open it yourself", uri, e);
		}
	}
}
