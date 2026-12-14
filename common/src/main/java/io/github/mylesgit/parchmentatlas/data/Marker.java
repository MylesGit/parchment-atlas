package io.github.mylesgit.parchmentatlas.data;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.OptionalInt;
import java.util.UUID;

/**
 * A marker on the map.
 *
 * @param icon  marker texture id, e.g. {@code parchment_atlas:structure/plains_village}
 * @param label what the player typed; may be blank
 * @param colored use the icon's colored version, for icons that have one ({@code <path>_colored.png})
 * @param death placed automatically where the player died (replaced or kept per the death marker setting)
 * @param task  whether this marker is a to-do ("come back with silk touch"), and if so whether it's done
 * @param id    permanent identity, so edits and deletes always hit this marker even if another looks identical
 * @param note  an optional line of text ("3 diamonds left"), shown in the marker's tooltip and the list; may be blank
 * @param y     the height it marks (empty if unknown), so the atlas can say it's above or below you: where you
 *              stood for "mark where I'm standing" and death markers, the ground there for markers placed on the map
 */
public record Marker(int x, int z, Identifier icon, String label, boolean colored, boolean death, Task task, UUID id, String note, OptionalInt y) {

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

	public Marker(int x, int z, Identifier icon, String label, boolean colored, boolean death, Task task, UUID id, String note) {
		this(x, z, icon, label, colored, death, task, id, note, OptionalInt.empty());
	}

	public Marker(int x, int z, Identifier icon, String label, boolean colored, boolean death, Task task, UUID id) {
		this(x, z, icon, label, colored, death, task, id, "");
	}

	public Marker(int x, int z, Identifier icon, String label, boolean colored, boolean death) {
		this(x, z, icon, label, colored, death, Task.NONE, UUID.randomUUID());
	}

	public Marker(int x, int z, Identifier icon, String label, boolean colored) {
		this(x, z, icon, label, colored, false);
	}

	/** Same marker (same id), new contents; the note stays, and the height too unless it moved. */
	public Marker edited(int newX, int newZ, Identifier newIcon, String newLabel, boolean newColored, Task newTask) {
		return new Marker(newX, newZ, newIcon, newLabel, newColored, death, newTask, id, note, newX == x && newZ == z ? y : OptionalInt.empty());
	}

	public Marker withTask(Task newTask) {
		return new Marker(x, z, icon, label, colored, death, newTask, id, note, y);
	}

	public Marker withNote(String newNote) {
		return new Marker(x, z, icon, label, colored, death, task, id, newNote, y);
	}

	public Marker withY(OptionalInt newY) {
		return new Marker(x, z, icon, label, colored, death, task, id, note, newY);
	}

	public Marker withY(int newY) {
		return withY(OptionalInt.of(newY));
	}

	public boolean hasNote() {
		return !note.isBlank();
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
