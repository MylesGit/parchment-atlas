package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

/** Rectangles gathered into one piece keep their places, colors and order. */
class QuadsTest {
	/** Every corner handed over, as "x y [u v] color". */
	private static List<String> built(Quads quads) {
		List<String> corners = new ArrayList<>();
		InvocationHandler record = (proxy, method, args) -> {
			switch (method.getName()) {
				case "addVertex" -> corners.add(args[0] + " " + args[1]);
				case "setUv" -> corners.add(corners.removeLast() + " " + args[0] + " " + args[1]);
				case "setColor" -> corners.add(corners.removeLast() + " " + Integer.toHexString((int) args[0]));
				default -> throw new AssertionError(method);
			}
			return proxy;
		};
		quads.build((VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(), new Class<?>[] {VertexConsumer.class}, record));
		return corners;
	}

	@Test
	void aFillCoversItsRectangleHoweverItsCornersAreGiven() {
		for (int[] r : new int[][] {{1, 2, 4, 8}, {4, 8, 1, 2}}) {
			Quads quads = new Quads();
			quads.fill(new Matrix3x2f(), r[0], r[1], r[2], r[3], 0xFF123456);
			assertEquals(new ScreenRectangle(1, 2, 3, 6), quads.bounds(null));
		}
	}

	@Test
	void eachRectangleKeepsThePoseItWasAddedUnder() {
		Matrix3x2f pose = new Matrix3x2f().translate(10, 20).scale(2, 2);
		Quads quads = new Quads();
		quads.blit(pose, 1, 2, 4, 8, 4, 8, 16, 32, 0xFFABCDEF);
		pose.translate(100, 100);
		assertEquals(List.of("12.0 24.0 0.25 0.25 ffabcdef", "12.0 40.0 0.25 0.5 ffabcdef", "20.0 40.0 0.5 0.5 ffabcdef", "20.0 24.0 0.5 0.25 ffabcdef"),
			built(quads));
	}

	@Test
	void manyComeOutInTheOrderTheyWentIn() {
		Quads fills = new Quads(), images = new Quads();
		for (int i = 0; i < 1000; i++) {
			fills.fill(new Matrix3x2f(), i, 0, i + 1, 1, i);
			images.blit(new Matrix3x2f(), i, 0, i, 0, 1, 1, 1024, 1, i);
		}
		assertEquals(1000, fills.size());
		List<String> plain = built(fills), cut = built(images);
		for (int i = 0; i < 1000; i++) {
			assertEquals((i + 1.0F) + " 1.0 " + Integer.toHexString(i), plain.get(4 * i));
			assertEquals((float) i + " 0.0 " + i / 1024.0F + " 0.0 " + Integer.toHexString(i), cut.get(4 * i));
		}
	}

	@Test
	void theyCoverNoMoreThanTheClip() {
		Quads quads = new Quads();
		assertNull(quads.bounds(null), "nothing to draw");
		quads.fill(new Matrix3x2f().translate(0.5F, 0), 0, 0, 10, 10, -1);
		assertEquals(new ScreenRectangle(0, 0, 11, 10), quads.bounds(null));
		assertEquals(new ScreenRectangle(5, 5, 6, 5), quads.bounds(new ScreenRectangle(5, 5, 50, 50)));
		assertNull(quads.bounds(new ScreenRectangle(50, 50, 5, 5)));
	}
}
