package io.github.mylesgit.parchmentatlas.gui;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The portal-planning overlay: the Overworld and the Nether drawn over each other at their 8:1 scale, so you can
 * see where a portal on one side comes out on the other. Only the arithmetic lives here; {@link AtlasScreen} draws.
 */
final class PortalOverlay {
	static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");
	/** Region cache zoom steps (chunks per tile) the overlay can use. */
	private static final int MIN_STEP = 1, MAX_STEP = 16;
	/** Most regions the overlay draws at once; beyond that it uses a coarser step. */
	static final int MAX_REGIONS = 64;

	private PortalOverlay() {
	}

	/** The dimension shown faintly under this one, or null if the overlay doesn't apply here. */
	static @Nullable Identifier partner(Identifier dimension) {
		if (dimension.equals(OVERWORLD)) return NETHER;
		if (dimension.equals(NETHER)) return OVERWORLD;
		return null;
	}

	/**
	 * How many blocks of the shown dimension one block of its partner covers: 1/8 on the Nether map (8 Overworld
	 * blocks per Nether block), 8 on the Overworld map. A partner position {@code p} is drawn at {@code p * factor}.
	 */
	static double factor(Identifier dimension) {
		return dimension.equals(NETHER) ? 1.0 / 8 : 8.0;
	}

	/**
	 * The region cache step (a power of two, 1-16) whose 256-pixel region images come out closest to one image pixel
	 * per screen pixel at {@code partnerPixelsPerBlock}: coarse when the partner is shrunk, fine when it's enlarged.
	 */
	static int step(double partnerPixelsPerBlock) {
		int step = MIN_STEP;
		// A region image covers 256 * step blocks in 256 pixels: one pixel per `step` blocks.
		while (step < MAX_STEP && partnerPixelsPerBlock * step * 2 <= 1.0) step *= 2;
		return step;
	}
}
