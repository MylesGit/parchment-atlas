package io.github.mylesgit.parchmentatlas.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shortcut list's texts. */
class HelpOverlayTest {
	private static final String K = "gui.parchment_atlas.help.";

	@Test
	void everyShortcutHasItsTexts() throws IOException {
		JsonObject lang;
		try (InputStream in = HelpOverlay.class.getResourceAsStream("/assets/parchment_atlas/lang/en_us.json")) {
			assertNotNull(in);
			lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
		for (String[][] section : HelpOverlay.SHORTCUTS) {
			assertHas(lang, K + "section." + section[0][0]);
			for (int i = 1; i < section.length; i++) {
				// "@" keys are read from Controls.
				if (!section[i][0].startsWith("@")) assertHas(lang, K + "key." + section[i][0]);
				assertHas(lang, K + "action." + section[i][1]);
			}
		}
	}

	private static void assertHas(JsonObject lang, String key) {
		assertTrue(lang.has(key), "en_us.json has no " + key);
	}
}
