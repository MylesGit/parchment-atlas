package io.github.mylesgit.parchmentatlas.version;

import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** The commands the server lets you run, which it sends when you join. */
public final class ServerCommands {
	private ServerCommands() {
	}

	/** The root of the command tree: each command you may use is one of its children. */
	public static CommandNode<?> root(ClientPacketListener connection) {
		// The tree itself isn't public any more; parsing nothing hands back its root.
		return connection.commandSuggestions().parse("", connection.getSuggestionsProvider()).parseResults().getContext().getRootNode();
	}
}
