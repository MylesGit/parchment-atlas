package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mylesgit.parchmentatlas.BackgroundWork;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class MarkerTaskTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");

	@Test
	void toDosAreSavedAndReadBack() throws Exception {
		Path folder = Files.createTempDirectory("aam-tasks");
		AtlasStorage storage = new AtlasStorage("test", folder);
		Marker chest = new Marker(10, 20, Identifier.withDefaultNamespace("point"), "Unlooted chest", true).withTask(Marker.Task.OPEN);
		Marker bridge = new Marker(30, 40, Identifier.withDefaultNamespace("point"), "Bridge", false).withTask(Marker.Task.DONE);
		Marker home = new Marker(0, 0, Identifier.withDefaultNamespace("point"), "Home", false);
		storage.markers().add(OVERWORLD, chest);
		storage.markers().add(OVERWORLD, bridge);
		storage.markers().add(OVERWORLD, home);
		storage.save();
		BackgroundWork.finishSaves();
		List<Marker> back = new AtlasStorage("test", folder).markers().in(OVERWORLD);
		assertEquals(List.of(Marker.Task.OPEN, Marker.Task.DONE, Marker.Task.NONE), back.stream().map(Marker::task).toList());
		assertEquals(chest.id(), back.getFirst().id());
		assertEquals(List.of(true, false, false), back.stream().map(Marker::colored).toList());
	}

	@Test
	void theEditorButtonCyclesAndUnknownValuesMeanNone() {
		assertEquals(Marker.Task.OPEN, Marker.Task.NONE.next());
		assertEquals(Marker.Task.DONE, Marker.Task.OPEN.next());
		assertEquals(Marker.Task.NONE, Marker.Task.DONE.next());
		assertEquals(Marker.Task.NONE, Marker.Task.byId("someday"));
	}

	@Test
	void editingKeepsIdentityAndChangesTheTask() {
		Marker m = new Marker(1, 2, Identifier.withDefaultNamespace("point"), "", false);
		Marker edited = m.edited(1, 2, m.icon(), "Spawner", false, Marker.Task.OPEN);
		assertEquals(m.id(), edited.id());
		assertEquals(Marker.Task.OPEN, edited.task());
	}
}
