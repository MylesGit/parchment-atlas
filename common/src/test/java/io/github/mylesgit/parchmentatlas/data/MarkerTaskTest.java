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
		Marker chest = new Marker(10, 20, Identifier.withDefaultNamespace("point"), "Unlooted chest", 0xFFFFFF).withTask(Marker.Task.OPEN);
		Marker bridge = new Marker(30, 40, Identifier.withDefaultNamespace("point"), "Bridge", 0xFFFFFF).withTask(Marker.Task.DONE);
		Marker home = new Marker(0, 0, Identifier.withDefaultNamespace("point"), "Home", 0xFFFFFF);
		storage.addMarker(OVERWORLD, chest);
		storage.addMarker(OVERWORLD, bridge);
		storage.addMarker(OVERWORLD, home);
		storage.save();
		BackgroundWork.finishSaves();
		List<Marker> back = new AtlasStorage("test", folder).getMarkers(OVERWORLD);
		assertEquals(List.of(Marker.Task.OPEN, Marker.Task.DONE, Marker.Task.NONE), back.stream().map(Marker::task).toList());
		assertEquals(chest.id(), back.getFirst().id());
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
		Marker m = new Marker(1, 2, Identifier.withDefaultNamespace("point"), "", 0);
		Marker edited = m.edited(1, 2, m.icon(), "Spawner", 0, Marker.Task.OPEN);
		assertEquals(m.id(), edited.id());
		assertEquals(Marker.Task.OPEN, edited.task());
	}
}
