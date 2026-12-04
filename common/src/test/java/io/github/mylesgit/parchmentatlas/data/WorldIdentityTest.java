package io.github.mylesgit.parchmentatlas.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Folder names for each world's map. */
class WorldIdentityTest {
	@Test
	void folderNamesAreSafeOnEverySystem() {
		assertEquals("singleplayer_new_world_1_", WorldIdentity.sanitize("singleplayer_New World (1)"));
		assertEquals("server_play.example.net_w1f", WorldIdentity.sanitize("server_play.example.net_w1f"));
		assertEquals("server__2001_db8_1_", WorldIdentity.sanitize("server_[2001:db8::1]"));
	}

	@Test
	void longNamesAreCut() {
		assertTrue(WorldIdentity.sanitize("x".repeat(200)).length() <= 80);
	}
}
