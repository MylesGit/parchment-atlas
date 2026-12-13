package io.github.mylesgit.parchmentatlas;

import net.minecraft.resources.Identifier;

import java.util.List;

/** The vanilla dimensions' ids. Compare a dimension against these, not against its id as text. */
public final class Dimensions {
	public static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	public static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");
	public static final Identifier END = Identifier.withDefaultNamespace("the_end");
	/** All three, in the order the atlas lists them. */
	public static final List<Identifier> VANILLA = List.of(OVERWORLD, NETHER, END);

	private Dimensions() {
	}
}
