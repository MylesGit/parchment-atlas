package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Moving around the atlas with keys: what the crosshair is on after stepping, panning and zooming. */
class KeyboardAimTest {
	private static final Identifier HOUSE = Identifier.fromNamespaceAndPath("parchment_atlas", "custom/house");
	private static final int LEFT = 17;
	/** What one press of an arrow key moves the map by. */
	private static final int STEP = 24;

	private final MapCamera camera = new MapCamera();
	private int visibleLeft = LEFT;
	private final KeyboardAim aim = new KeyboardAim(camera, () -> visibleLeft);
	private List<Marker> markers = List.of();

	KeyboardAimTest() {
		camera.setMap(LEFT, 11, 400, 300);
		camera.zoomBy(-100);
		camera.zoomBy(MapCamera.DEFAULT_ZOOM); // 1 book pixel a block
	}

	private static Marker marker(String name, int x, int z) {
		return new Marker(x, z, HOUSE, name, false);
	}

	/** The markers as the atlas lays them out for where the map is now. */
	private MarkerLayout layout() {
		MapView view = camera.view(0, 0, 1, 1);
		List<MarkerLayout.Placed> placed = markers.stream()
			.map(m -> new MarkerLayout.Placed(m, view.worldToBookX(m.x() + 0.5), view.worldToBookY(m.z() + 0.5))).toList();
		return MarkerLayout.of(placed, !camera.closest(), aim::isOn, 9, 8, 6, count -> new double[]{-6, -6, 6, 6});
	}

	private Marker step(int direction) {
		return aim.step(MarkerFlip.readingOrder(markers), direction);
	}

	private void pan(double dx) {
		camera.pan(dx, 0);
		aim.moved(layout(), 1000);
	}

	private static MarkerLayout.Under one(Marker... stack) {
		return new MarkerLayout.Under.One(stack[0], List.of(stack));
	}

	@Test
	void aMarkerSteppedToInAGroupIsWhatsUnderTheCrosshair() {
		Marker a = marker("a", 0, 0), b = marker("b", 6, 0), c = marker("c", 0, 6);
		markers = List.of(a, b, c);
		camera.setCenter(3, 3);
		assertInstanceOf(MarkerLayout.Under.Many.class, aim.under(layout()));
		camera.setCenter(-200, -200);
		for (Marker m : List.of(a, b, c, a)) {
			assertEquals(m, step(1));
			assertEquals(one(m), aim.under(layout()));
		}
		assertEquals(c, step(-1));
	}

	@Test
	void aMarkerLeftBehindJoinsItsGroupAgain() {
		Marker a = marker("a", 0, 0), b = marker("b", 6, 0), c = marker("c", 0, 6);
		markers = List.of(a, b, c);
		step(1);
		assertTrue(layout().singles().stream().anyMatch(p -> p.marker() == a));
		pan(-60);
		assertEquals(3, layout().groups().getFirst().members().size());
		assertNull(aim.under(layout()));
		step(1);
		aim.stop();
		assertEquals(3, layout().groups().getFirst().members().size(), "the mouse took over");
	}

	@Test
	void aMarkerSteppedToInAStackIsTheOneMeant() {
		Marker a = marker("a", 5, 5), b = marker("b", 5, 5);
		markers = List.of(a, b);
		camera.zoomBy(100);
		Marker first = step(1), second = step(1);
		assertEquals(List.of(second), ((MarkerLayout.Under.One) aim.under(layout())).stack());
		assertFalse(first.id().equals(second.id()));
		// Come upon with the arrow keys, it's a stack like under the mouse.
		aim.stop();
		camera.setCenter(5.5, 5.5);
		pan(STEP);
		pan(-STEP + 2);
		assertEquals(2, ((MarkerLayout.Under.One) aim.under(layout())).stack().size());
	}

	@Test
	void theCrosshairSettlesOnAMarkerItPassesAndLetsItGoAgain() {
		Marker a = marker("a", 30, 0);
		markers = List.of(a);
		camera.setCenter(0, 0.5);
		pan(-STEP);
		assertEquals(30.5, camera.centerX(), 1e-9, "24 blocks on is close enough to the marker at 30");
		assertEquals(one(a), aim.under(layout()));
		pan(-5);
		assertEquals(35.5, camera.centerX(), 1e-9, "not pulled back");
		// With Crosshair Snapping off it stays where the keys put it.
		camera.setCenter(24, 0.5);
		aim.moved(null, 1000);
		assertEquals(24, camera.centerX(), 1e-9);
		assertEquals(one(a), aim.under(layout()), "still within reach");
	}

	@Test
	void steppingGoesOnFromWhereTheMapWasMovedTo() {
		Marker a = marker("a", 0, 0), b = marker("b", 0, 100), c = marker("c", 0, 200);
		markers = List.of(a, b, c);
		camera.setCenter(-50, -50);
		assertEquals(a, step(1));
		camera.setCenter(0, 150);
		assertEquals(c, step(1));
		assertEquals(b, step(-1));
	}

	@Test
	void steppingGoesOnFromTheSameMarkerAfterTheMouseMoved() {
		Marker a = marker("a", 5, 5), b = marker("b", 5, 5), c = marker("c", 5, 5);
		markers = List.of(a, b, c);
		Marker first = step(1);
		aim.stop();
		Marker second = step(1);
		aim.stop();
		Marker third = step(1);
		assertEquals(3, List.of(first, second, third).stream().map(Marker::id).distinct().count(), "none is skipped on a shared block");
	}

	@Test
	void theCrosshairIsInTheMiddleOfThePartYouCanSee() {
		Marker a = marker("a", 0, 0);
		markers = List.of(a);
		visibleLeft = LEFT + 120;
		step(1);
		assertEquals(LEFT + 120 + (400 - 120) / 2.0, aim.x(), 1e-9);
		assertEquals(one(a), aim.under(layout()));
		assertEquals(aim.x(), layout().singles().getFirst().x(), 0.5);
	}

	@Test
	void whatsUnderItIsReadOnceItRests() {
		assertFalse(aim.rested(5000));
		aim.moved(null, 1000);
		assertTrue(aim.active());
		assertFalse(aim.rested(1200));
		aim.moved(null, 1400);
		assertFalse(aim.rested(1600));
		assertTrue(aim.rested(1900));
		assertFalse(aim.rested(5000), "once");
		aim.moved(null, 6000);
		aim.stop();
		assertFalse(aim.rested(9000), "the mouse took over");
		markers = List.of(marker("a", 0, 0));
		aim.moved(null, 10_000);
		step(1);
		assertFalse(aim.rested(20_000), "a step reads its marker's name right away");
	}
}
