package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.Settings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the atlas mentions that the mod was updated. */
class UpdateNoticeTest {
	private final AtlasConfig config = new AtlasConfig();

	@Test
	void eachVersionIsNewOnce() {
		assertTrue(UpdateNotice.isNew(config, "1.5.0"), "a config from before versions were kept");
		config.lastVersion = "1.5.0";
		assertFalse(UpdateNotice.isNew(config, "1.5.0"));
		assertTrue(UpdateNotice.isNew(config, "1.6.0"));
		assertFalse(UpdateNotice.isNew(config, ""), "the version isn't known");
	}

	@Test
	void aFreshInstallIsNotAnUpdate() {
		assertFalse(UpdateNotice.tells(config));
		config.seenGuide = true;
		assertTrue(UpdateNotice.tells(config));
	}

	@Test
	void theSettingTurnsItOff() {
		config.seenGuide = true;
		Settings.UPDATE_NOTICE.flip(config);
		assertFalse(UpdateNotice.tells(config));
	}
}
