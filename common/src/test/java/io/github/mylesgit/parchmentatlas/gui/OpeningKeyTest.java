package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OpeningKeyTest {
	private static final int N = 78, A = 65, SHIFT = 340, ENTER = 257;

	private static OpeningKey openedBy(int key) {
		OpeningKey[] made = new OpeningKey[1];
		assertTrue(OpeningKey.handle(key, () -> {
			made[0] = new OpeningKey();
			return true;
		}));
		return made[0];
	}

	@Test
	void theOpeningKeysLetterIsLeftOutUntilItsLetGo() {
		OpeningKey k = openedBy(N);
		assertTrue(k.repeats());
		k.pressed(N);
		assertTrue(k.repeats(), "held: it repeats");
		k.released(N);
		k.pressed(N);
		assertFalse(k.repeats(), "pressed again: a name may start with n");
	}

	@Test
	void anotherKeyTypesWhileTheOpeningKeyIsStillDown() {
		OpeningKey k = openedBy(N);
		k.pressed(A);
		assertFalse(k.repeats());
		k.released(N);
		assertFalse(k.repeats());
	}

	@Test
	void theOpeningKeyStaysOutWhenItRepeatsAfterAnotherKey() {
		OpeningKey k = openedBy(N);
		k.pressed(SHIFT);
		k.released(SHIFT);
		k.pressed(N);
		assertTrue(k.repeats());
	}

	@Test
	void aKeyHeldThroughTwoScreensActsInNeither() {
		OpeningKey prompt = openedBy(ENTER);
		prompt.pressed(ENTER);
		assertTrue(prompt.repeats());
		prompt.released(ENTER);
		prompt.pressed(ENTER);
		assertFalse(prompt.repeats(), "pressed anew: this one answers");
		OpeningKey map = openedBy(ENTER);
		map.pressed(ENTER);
		assertTrue(map.repeats(), "and stays out of the map while it's held");
		map.released(ENTER);
		map.pressed(ENTER);
		assertFalse(map.repeats());
	}

	@Test
	void aBoxOpenedWithTheMouseTakesEveryLetter() {
		openedBy(N);
		OpeningKey k = new OpeningKey();
		assertFalse(k.repeats(), "also letters with no key press, such as from an input method");
		k.pressed(N);
		assertFalse(k.repeats());
	}
}
