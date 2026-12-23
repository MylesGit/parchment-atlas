package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.Dimensions;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.version.ServerCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.OptionalInt;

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
		var root = ServerCommands.root(connection);
		if (root.getChild("tp") == null) return false;
		return spreads(dimension) ? root.getChild(SPREAD) != null : root.getChild("execute") != null;
	}

	static void to(Marker marker, Identifier dimension) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) return;
		ClientLevel level = Minecraft.getInstance().level;
		OptionalInt y = level == null ? marker.y() : usableHeight(marker.y(), level.getMinY(), level.getMaxY());
		connection.sendCommand(command(marker.x(), y, marker.z(), dimension));
	}

	/**
	 * The marker's height if it's somewhere you can stand, else none. A height at or below the world's floor (a death
	 * in the void, or a marker placed on the map over the End's empty void before such markers stopped getting one)
	 * or above its top would only drop you, so those use the top block instead.
	 */
	static OptionalInt usableHeight(OptionalInt y, int minY, int maxY) {
		return y.isPresent() && y.getAsInt() > minY && y.getAsInt() <= maxY ? y : OptionalInt.empty();
	}

	/**
	 * The command that takes you to x, z in {@code dimension}: to height {@code y}, or without one, onto the top
	 * block there that has air above it (the world_surface heightmap, which counts water).
	 */
	static String command(int x, OptionalInt y, int z, Identifier dimension) {
		double cx = x + 0.5, cz = z + 0.5;
		if (y.isPresent()) return String.format(Locale.ROOT, "tp @s %.1f %d %.1f", cx, y.getAsInt(), cz);
		if (dimension.equals(Dimensions.NETHER)) return String.format(Locale.ROOT, "%s %.1f %.1f 0 1 under 120 false @s", SPREAD, cx, cz);
		if (dimension.equals(Dimensions.END)) return String.format(Locale.ROOT, "%s %.1f %.1f 0 1 false @s", SPREAD, cx, cz);
		return String.format(Locale.ROOT, "execute positioned %.1f 0 %.1f positioned over world_surface run tp @s ~ ~ ~", cx, cz);
	}

	/** The Nether and the End use /spreadplayers when there's no height (see the class comment). */
	private static boolean spreads(Identifier dimension) {
		return dimension.equals(Dimensions.NETHER) || dimension.equals(Dimensions.END);
	}
}
