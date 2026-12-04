package com.terraformersmc.modmenu.api;

/**
 * Compile-time copy of the one Mod Menu method Parchment Atlas uses. NOT packaged in the jar: when Mod Menu is installed,
 * its real interface is used at runtime; when it isn't, the integration class is never loaded.
 * Copied from Mod Menu's 26.2 branch (MIT, TerraformersMC).
 */
public interface ModMenuApi {
	default ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> null;
	}
}
