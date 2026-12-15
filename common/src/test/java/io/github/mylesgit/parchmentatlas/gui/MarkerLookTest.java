package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One look for a marker on the atlas, the minimap and an exported map. */
class MarkerLookTest {
	private static Marker marker() {
		return new Marker(0, 0, Identifier.withDefaultNamespace("point"), "Chest", false);
	}

	@Test
	void aPlainMarkerIsFullStrengthWithNoBadge() {
		MarkerLook look = MarkerLook.of(marker(), false);
		assertEquals(1.0F, look.brightness());
		assertNull(look.badge());
		assertFalse(look.faintName());
	}

	@Test
	void anOpenToDoHasAnEmptyBox() {
		MarkerLook look = MarkerLook.of(marker().withTask(Marker.Task.OPEN), false);
		assertEquals(Marker.Task.OPEN, look.badge());
		assertEquals(1.0F, look.brightness());
	}

	@Test
	void aCheckedOffToDoIsDimmedTickedAndFaintlyNamed() {
		MarkerLook look = MarkerLook.of(marker().withTask(Marker.Task.DONE), false);
		assertEquals(Marker.Task.DONE, look.badge());
		assertEquals(MarkerLook.DONE, look.brightness(), 1e-6);
		assertTrue(look.faintName());
	}

	@Test
	void hoveringDarkensOnTopOfDimming() {
		MarkerLook look = MarkerLook.of(marker().withTask(Marker.Task.DONE), true);
		assertEquals(MarkerLook.DONE * MarkerLook.HOVERED, look.brightness(), 1e-6);
	}

	@Test
	void theTickFitsInsideTheBox() {
		for (int[] p : MarkerLook.CHECK_PIXELS) {
			assertTrue(p[0] >= 1 && p[0] < MarkerLook.BADGE_SIZE - 3 && p[1] >= 1 && p[1] < MarkerLook.BADGE_SIZE - 3);
		}
	}
}
