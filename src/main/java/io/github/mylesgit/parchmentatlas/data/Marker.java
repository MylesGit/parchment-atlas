package io.github.mylesgit.parchmentatlas.data;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * A marker on the map.
 *
 * @param icon  marker texture id, e.g. {@code parchment_atlas:structure/plains_village}
 * @param label what the player typed; may be blank
 * @param color accent color (RGB) used by icons that have an {@code _accent} layer
 * @param death placed automatically where the player died (replaced or kept per the death marker setting)
 * @param task  whether this marker is a to-do ("come back with silk touch"), and if so whether it's done
 * @param id    permanent identity, so edits and deletes always hit this marker even if another looks identical
 */
public record Marker(int x, int z, Identifier icon, String label, int color, boolean death, Task task, UUID id) {
	/** To-do state. Saved by name in markers.json ({@code "task": "open"}); absent means {@link #NONE}. */
	public enum Task {
		NONE, OPEN, DONE;

		public String id() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		public static Task byId(String id) {
			for (Task t : values()) if (t.id().equals(id)) return t;
			return NONE;
		}

		/** None, then open, then done, then back: the editor's button. */
		public Task next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	public static final int[] COLORS = {
		0xB02E26, 0xF9801D, 0xFED83D, 0x5E7C16, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xF9FFFE, 0x474F52, 0x835432
	};

	public Marker(int x, int z, Identifier icon, String label, int color, boolean death) {
		this(x, z, icon, label, color, death, Task.NONE, UUID.randomUUID());
	}

	public Marker(int x, int z, Identifier icon, String label, int color) {
		this(x, z, icon, label, color, false);
	}

	/** Same marker (same id), new contents. */
	public Marker edited(int newX, int newZ, Identifier newIcon, String newLabel, int newColor, Task newTask) {
		return new Marker(newX, newZ, newIcon, newLabel, newColor, death, newTask, id);
	}

	public Marker withTask(Task newTask) {
		return new Marker(x, z, icon, label, color, death, newTask, id);
	}

	public boolean isTodo() {
		return task != Task.NONE;
	}

	/**
	 * The label to show, or null to fall back to the icon's name. A death marker without a typed label says
	 * "Died here" in whatever language the game is in now (not the one it was in when you died).
	 */
	public @Nullable Component labelComponent() {
		if (!label.isBlank()) return Component.literal(label);
		if (death) return Component.translatable("gui.parchment_atlas.death_marker");
		return null;
	}
}
