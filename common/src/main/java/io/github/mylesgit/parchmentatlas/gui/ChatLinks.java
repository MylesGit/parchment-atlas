package io.github.mylesgit.parchmentatlas.gui;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import io.github.mylesgit.parchmentatlas.AtlasConfig;
import io.github.mylesgit.parchmentatlas.ParchmentAtlas;
import io.github.mylesgit.parchmentatlas.data.AtlasStorage;
import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.data.MarkerShare;
import io.github.mylesgit.parchmentatlas.version.StyledText;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared markers in chat ("Iron Mine (412, -88)", as Copy to share makes them) become links: clicking one adds the
 * marker to your atlas, with links to show it on the atlas or remove it again. Only how chat looks to you changes;
 * nothing is sent. The links run a client-side command ({@link #command}), which never reaches the server.
 */
public final class ChatLinks {
	public static final String COMMAND = "parchment_atlas";
	private static final String NUMBER = "-?\\d+(?:\\.\\d+)?";
	/**
	 * A name (up to 32 characters, starting at a word, not crossing punctuation that ends a phrase or a
	 * chat name like "<Steve>") followed by coordinates in brackets.
	 */
	private static final Pattern IN_TEXT = Pattern.compile("(?<![^\\s:<>\\[\\]{}()\"!?.,;])[^\\s:<>\\[\\]{}()\"!?.,;][^:<>\\[\\]{}()\"!?.,;]{0,31}?\\s*\\(\\s*" + NUMBER
		+ "\\s*,\\s*" + NUMBER + "\\s*(?:,\\s*" + NUMBER + "\\s*)?\\)");
	private static final int LINK_COLOR = 0x7FD3FF, ACTION_COLOR = 0xFFE07F;

	private ChatLinks() {
	}

	private record Found(int start, int end, String text) {
	}

	/** Where shared markers are in a line of plain text. */
	static List<Found> find(String text) {
		List<Found> found = new ArrayList<>();
		Matcher m = IN_TEXT.matcher(text);
		while (m.find()) {
			if (MarkerShare.parseShared(m.group()) != null) found.add(new Found(m.start(), m.end(), m.group().strip()));
		}
		return found;
	}

	/**
	 * The message with each shared marker in it made a link, keeping the rest of its formatting, or null if it has
	 * none, the setting is off, or the message is too long to read whole.
	 */
	public static @Nullable Component linkify(Component message) {
		if (!AtlasConfig.get().chatLinks) return null;
		List<Found> found = find(message.getString());
		if (found.isEmpty()) return null;
		MutableComponent out = Component.empty();
		int[] at = {0};
		boolean whole = StyledText.forEach(message, (style, text) -> {
			int start = at[0], end = start + text.length();
			at[0] = end;
			int pos = start;
			while (pos < end) {
				Found link = null;
				int next = end;
				for (Found f : found) {
					if (f.start() <= pos && pos < f.end()) {
						link = f;
						next = Math.min(end, f.end());
						break;
					}
					if (f.start() > pos) next = Math.min(next, f.start());
				}
				String piece = text.substring(pos - start, next - start);
				out.append(Component.literal(piece).setStyle(link == null ? style : linkStyle(style, link.text())));
				pos = next;
			}
		});
		return whole ? out : null;
	}

	private static Style linkStyle(Style style, String shared) {
		return style.withColor(LINK_COLOR).withUnderlined(true)
			.withClickEvent(new ClickEvent.RunCommand("/" + COMMAND + " add " + shared))
			.withHoverEvent(new HoverEvent.ShowText(Component.literal(shared).append("\n")
				.append(Component.translatable("gui.parchment_atlas.chat.add_hint").withStyle(ChatFormatting.GRAY))));
	}

	/** The client-side command the links run: add, show or remove a shared marker. */
	public static <S> LiteralArgumentBuilder<S> command() {
		return LiteralArgumentBuilder.<S>literal(COMMAND)
			.then(LiteralArgumentBuilder.<S>literal("add").then(RequiredArgumentBuilder.<S, String>argument("marker", StringArgumentType.greedyString())
				.executes(c -> add(StringArgumentType.getString(c, "marker")))))
			.then(LiteralArgumentBuilder.<S>literal("show").then(RequiredArgumentBuilder.<S, String>argument("marker", StringArgumentType.greedyString())
				.executes(c -> show(StringArgumentType.getString(c, "marker")))))
			.then(LiteralArgumentBuilder.<S>literal("remove").then(RequiredArgumentBuilder.<S, String>argument("id", StringArgumentType.word())
				.executes(c -> remove(StringArgumentType.getString(c, "id")))));
	}

	private static int add(String text) {
		MarkerShare.Shared shared = MarkerShare.parseShared(text);
		AtlasStorage storage = ParchmentAtlas.storage();
		Minecraft minecraft = Minecraft.getInstance();
		if (shared == null || storage == null || minecraft.level == null) return 0;
		Identifier dimension = ParchmentAtlas.dimensionId(minecraft.level);
		for (Marker m : storage.markers().in(dimension)) {
			if (m.x() == shared.x() && m.z() == shared.z() && m.label().equals(shared.name())) {
				say(Component.translatable("gui.parchment_atlas.chat.already", shared.name()).append(" ").append(action("show", text)));
				return 1;
			}
		}
		Marker marker = new Marker(shared.x(), shared.z(), ParchmentAtlas.id("custom/point"), shared.name(), false);
		storage.markers().add(dimension, marker);
		say(Component.translatable("gui.parchment_atlas.chat.added", shared.name())
			.append(" ").append(action("show", text)).append(" ").append(action("remove", marker.id().toString())));
		return 1;
	}

	private static int show(String text) {
		MarkerShare.Shared shared = MarkerShare.parseShared(text);
		if (shared == null || ParchmentAtlas.storage() == null) return 0;
		// Opened at the end of the tick, once the chat screen that ran this has finished with the click.
		AtlasScreen.openAt(shared.x(), shared.z());
		return 1;
	}

	private static int remove(String id) {
		AtlasStorage storage = ParchmentAtlas.storage();
		Minecraft minecraft = Minecraft.getInstance();
		if (storage == null || minecraft.level == null) return 0;
		Identifier dimension = ParchmentAtlas.dimensionId(minecraft.level);
		for (Marker m : storage.markers().in(dimension)) {
			if (m.id().toString().equals(id)) {
				storage.markers().delete(dimension, m);
				say(Component.translatable("gui.parchment_atlas.chat.removed", m.label()));
				return 1;
			}
		}
		return 0;
	}

	/** "[Show]" or "[Remove]", running the command with this argument. */
	private static Component action(String verb, String argument) {
		return Component.literal("[").append(Component.translatable("gui.parchment_atlas.chat." + verb)).append("]")
			.withStyle(style -> style.withColor(ACTION_COLOR)
				.withClickEvent(new ClickEvent.RunCommand("/" + COMMAND + " " + verb + " " + argument)));
	}

	/** A line in chat from the atlas, only on your screen. */
	private static void say(Component message) {
		Component line = Component.literal("[").append(Component.translatable("gui.parchment_atlas.title")).append("] ")
			.withStyle(ChatFormatting.GOLD).append(message.copy().withStyle(ChatFormatting.WHITE));
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(line);
	}
}
