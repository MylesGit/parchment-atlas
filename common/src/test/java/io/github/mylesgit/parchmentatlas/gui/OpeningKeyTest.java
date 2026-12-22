package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OpeningKeyTest {
	private static final int N = 78, A = 65, SHIFT = 340;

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
		assertTrue(k.typesLetter());
		k.pressed(N);
		assertTrue(k.typesLetter(), "held: it repeats");
		k.released(N);
		k.pressed(N);
		assertFalse(k.typesLetter(), "pressed again: a name may start with n");
	}

	@Test
	void anotherKeyTypesWhileTheOpeningKeyIsStillDown() {
		OpeningKey k = openedBy(N);
		k.pressed(A);
		assertFalse(k.typesLetter());
		k.released(N);
		assertFalse(k.typesLetter());
	}

	@Test
	void theOpeningKeyStaysOutWhenItRepeatsAfterAnotherKey() {
		OpeningKey k = openedBy(N);
		k.pressed(SHIFT);
		k.released(SHIFT);
		k.pressed(N);
		assertTrue(k.typesLetter());
	}

	@Test
	void aBoxOpenedWithTheMouseTakesEveryLetter() {
		openedBy(N);
		OpeningKey k = new OpeningKey();
		assertFalse(k.typesLetter(), "also letters with no key press, such as from an input method");
		k.pressed(N);
		assertFalse(k.typesLetter());
	}
}
