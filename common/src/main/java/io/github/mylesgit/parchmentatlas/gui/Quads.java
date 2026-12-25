package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.mylesgit.parchmentatlas.version.GuiQuads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * Many rectangles that Minecraft draws as one piece. It compares every piece of a screen with all the ones before it,
 * to find out which it has to go over, so thousands of small fills (the dashes of a trail) or images (the slices of the
 * book) cost far more to sort out than to draw. Rectangles are drawn in the order they're added, and come out exactly as
 * the same fills or images drawn one by one.
 *
 * <p>All of them are plain ({@link #fill}) or all are cut from one texture ({@link #blit}, {@link #blitTurned}).
 */
public final class Quads {
	private static final int CORNERS = 4;

	private int count;
	/** x, y of every corner on screen, in GUI pixels. */
	private float[] corners = new float[16 * 2 * CORNERS];
	/** Where each corner is in the texture, from 0 to 1 across and down it; empty for plain rectangles. */
	private float[] texture = {};
	private int[] colors = new int[16];

	public int size() {
		return count;
	}

	/** A plain rectangle, like {@code GuiGraphicsExtractor.fill}. */
	public void fill(Matrix3x2fc pose, int x0, int y0, int x1, int y1, int color) {
		add(pose, Math.max(x0, x1), Math.max(y0, y1), Math.min(x0, x1), Math.min(y0, y1), color);
	}

	/**
	 * Part of a texture: its corner on screen, the corner in the texture, the size drawn, the texture's whole size and a
	 * tint, as for {@code GuiTexture.blit}.
	 */
	public void blit(Matrix3x2fc pose, int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight, int color) {
		float u0 = u / textureWidth, u1 = (u + width) / textureWidth, v0 = v / textureHeight, v1 = (v + height) / textureHeight;
		add(pose, x, y, x + width, y + height, color);
		textureCorners(u0, v0, u0, v1, u1, v1, u1, v0);
	}

	/**
	 * A rectangle showing a part of a texture that can lie at any angle in it. The corners are the rectangle's top left,
	 * bottom left, bottom right and top right, each from 0 to 1 across and down the texture.
	 */
	public void blitTurned(Matrix3x2fc pose, int x0, int y0, int x1, int y1, int color,
			float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3) {
		add(pose, x0, y0, x1, y1, color);
		textureCorners(u0, v0, u1, v1, u2, v2, u3, v3);
	}

	private void add(Matrix3x2fc pose, int x0, int y0, int x1, int y1, int color) {
		if (count == colors.length) {
			colors = Arrays.copyOf(colors, 2 * count);
			corners = Arrays.copyOf(corners, 2 * corners.length);
		}
		int at = count * 2 * CORNERS;
		corner(pose, at, x0, y0);
		corner(pose, at + 2, x0, y1);
		corner(pose, at + 4, x1, y1);
		corner(pose, at + 6, x1, y0);
		colors[count++] = color;
	}

	private void corner(Matrix3x2fc pose, int at, int x, int y) {
		corners[at] = pose.m00() * x + pose.m10() * y + pose.m20();
		corners[at + 1] = pose.m01() * x + pose.m11() * y + pose.m21();
	}

	private void textureCorners(float... at) {
		if (texture.length < corners.length) texture = Arrays.copyOf(texture, corners.length);
		System.arraycopy(at, 0, texture, (count - 1) * 2 * CORNERS, at.length);
	}

	/** Draws them as plain rectangles. */
	public void draw(GuiGraphicsExtractor g) {
		if (count > 0) GuiQuads.draw(g, this, null);
	}

	/** Draws them, cut from this texture. */
	public void draw(GuiGraphicsExtractor g, Identifier image) {
		if (count > 0) GuiQuads.draw(g, this, image);
	}

	/** The part of the screen they cover, no more than {@code within}; null if that's nothing. */
	public @Nullable ScreenRectangle bounds(@Nullable ScreenRectangle within) {
		float left = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY, right = Float.NEGATIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < count * 2 * CORNERS; i += 2) {
			left = Math.min(left, corners[i]);
			right = Math.max(right, corners[i]);
			top = Math.min(top, corners[i + 1]);
			bottom = Math.max(bottom, corners[i + 1]);
		}
		if (count == 0) return null;
		int x = Mth.floor(left), y = Mth.floor(top);
		ScreenRectangle covered = new ScreenRectangle(x, y, Mth.ceil(right) - x, Mth.ceil(bottom) - y);
		return within == null ? covered : within.intersection(covered);
	}

	/** Hands the corners to Minecraft. */
	public void build(VertexConsumer vertices) {
		boolean textured = texture.length > 0;
		for (int i = 0, at = 0; i < count; i++) {
			int color = colors[i];
			for (int k = 0; k < CORNERS; k++, at += 2) {
				VertexConsumer vertex = vertices.addVertex(corners[at], corners[at + 1], 0);
				if (textured) vertex.setUv(texture[at], texture[at + 1]);
				vertex.setColor(color);
			}
		}
	}
}
