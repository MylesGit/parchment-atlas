package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/**
 * Teleporting to a marker. It runs a command for you, so it works only where you could type that command yourself:
 * in singleplayer with cheats on, or as an operator.
 * <p>
 * A marker that kept its height takes you straight there with /tp: where you stood when you marked it, where you
 * died, or the ground (or water) it was placed on. One without a height (made before markers kept one, or placed over
 * a chunk the game hadn't loaded) puts you on the top block that has air above it, which the server works out, so out
 * at sea that's the water's surface. That used to be /spreadplayers everywhere, but it refuses water and lava, so
 * markers on the ocean, a lake or a river failed with a "couldn't spread" error.
 * <p>
 * Without a height, the Nether and the End keep /spreadplayers: in the Nether the top block is the roof and
 * /spreadplayers can look for the floor below a given height, and in the End a spot over the void has nothing to
 * stand on, which /spreadplayers refuses rather than dropping you into it.
 */
final class Teleport {
	private static final String NETHER = "minecraft:the_nether";
	private static final String END = "minecraft:the_end";
	private static final String SPREAD = "spreadplayers";

	private Teleport() {
	}

	/** Whether the marker is in the dimension you're in. */
	static boolean ownDimension(Identifier dimension) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && dimension.equals(ParchmentAtlas.dimensionId(minecraft.level));
	}

	/**
	 * Whether you can teleport to a marker in this dimension: it's the one you're in, and the server lets you run the
	 * commands (it only sends you the commands you're allowed to use).
	 */
	static boolean allowed(Identifier dimension) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null || !ownDimension(dimension)) return false;
		var root = connection.getCommands().getRoot();
		if (root.getChild("tp") == null) return false;
		return spreads(dimension.toString()) ? root.getChild(SPREAD) != null : root.getChild("execute") != null;
	}

	static void to(Marker marker, Identifier dimension) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) return;
		// A height outside the world (a death in the void) would only drop you into it: use the top block instead.
		ClientLevel level = Minecraft.getInstance().level;
		int y = marker.y();
		if (marker.hasY() && level != null && (y < level.getMinY() || y > level.getMaxY())) y = Marker.NO_Y;
		connection.sendCommand(command(marker.x(), y, marker.z(), dimension.toString()));
	}

	/**
	 * The command that takes you to x, z in {@code dimension} (an id like {@code minecraft:overworld}): to height
	 * {@code y}, or when that's {@link Marker#NO_Y}, onto the top block there that has air above it (the
	 * world_surface heightmap, which counts water).
	 */
	static String command(int x, int y, int z, String dimension) {
		double cx = x + 0.5, cz = z + 0.5;
		if (y != Marker.NO_Y) return String.format(Locale.ROOT, "tp @s %.1f %d %.1f", cx, y, cz);
		if (dimension.equals(NETHER)) return String.format(Locale.ROOT, "%s %.1f %.1f 0 1 under 120 false @s", SPREAD, cx, cz);
		if (dimension.equals(END)) return String.format(Locale.ROOT, "%s %.1f %.1f 0 1 false @s", SPREAD, cx, cz);
		return String.format(Locale.ROOT, "execute positioned %.1f 0 %.1f positioned over world_surface run tp @s ~ ~ ~", cx, cz);
	}

	private static boolean spreads(String dimension) {
		return dimension.equals(NETHER) || dimension.equals(END);
	}
}
