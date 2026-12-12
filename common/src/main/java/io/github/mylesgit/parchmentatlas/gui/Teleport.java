package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/**
 * Teleporting to a marker. It runs a command for you, so it works only where you could type that command yourself:
 * in singleplayer with cheats on, or as an operator. Markers keep no height, so it uses /spreadplayers, which puts
 * you on the ground at the marker (under the roof in the Nether).
 */
final class Teleport {
	private static final String COMMAND = "spreadplayers";
	private static final String NETHER = "minecraft:the_nether";

	private Teleport() {
	}

	/** Whether the marker is in the dimension you're in. */
	static boolean ownDimension(Identifier dimension) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && dimension.equals(ParchmentAtlas.dimensionId(minecraft.level));
	}

	/**
	 * Whether you can teleport to a marker in this dimension: it's the one you're in, and the server lets you run the
	 * command (it only sends you the commands you're allowed to use).
	 */
	static boolean allowed(Identifier dimension) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		return connection != null && ownDimension(dimension) && connection.getCommands().getRoot().getChild(COMMAND) != null;
	}

	static void to(int x, int z, Identifier dimension) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) return;
		String center = String.format(Locale.ROOT, "%.1f %.1f", x + 0.5, z + 0.5);
		String under = dimension.toString().equals(NETHER) ? "under 120 " : "";
		connection.sendCommand(COMMAND + " " + center + " 0 1 " + under + "false @s");
	}
}
