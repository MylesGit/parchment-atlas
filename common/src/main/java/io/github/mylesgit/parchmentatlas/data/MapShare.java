package io.github.mylesgit.parchmentatlas.data;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Sharing your explored map with a friend: one file with the map of every dimension and your markers, which they
 * drop onto their open atlas. Their atlas takes only the chunks they haven't explored and the markers they don't
 * have (see {@link DimensionAtlas#addMissing} and {@link MarkerShare#newOnes}).
 * <p>
 * The file is gzipped: a magic string and a format number, the markers as a marker file (JSON), then each
 * dimension's id followed by its map in the save format ({@link DimensionAtlas#write}).
 */
public final class MapShare {
	public static final String EXTENSION = ".atlasmap";
	private static final String MAGIC = "parchment_atlas:map";
	private static final int FORMAT = 1;
	/** Bigger than any real file: a marker list this long is a broken or hostile file. */
	private static final int MAX_MARKER_BYTES = 64 << 20;

	/** What a shared map file holds. */
	public record Shared(Map<Identifier, DimensionAtlas> maps, Map<Identifier, List<Marker>> markers) {
	}

	private MapShare() {
	}

	/** Writes every mapped dimension of this world and its markers (not death markers) to {@code out}. */
	public static void write(AtlasStorage storage, OutputStream out) throws IOException {
		Map<Identifier, DimensionAtlas.Snapshot> maps = new LinkedHashMap<>();
		for (Identifier dimension : storage.mappedDimensions()) {
			DimensionAtlas atlas = storage.getDimension(dimension);
			if (atlas.size() > 0) maps.put(dimension, atlas.snapshot());
		}
		write(maps, storage.markersSnapshot(), out);
	}

	static void write(Map<Identifier, DimensionAtlas.Snapshot> maps, Map<Identifier, List<Marker>> markers, OutputStream out) throws IOException {
		GZIPOutputStream gzip = new GZIPOutputStream(out);
		DataOutputStream data = new DataOutputStream(new BufferedOutputStream(gzip));
		data.writeUTF(MAGIC);
		data.writeInt(FORMAT);
		byte[] json = new Gson().toJson(MarkerShare.toJson(markers)).getBytes(StandardCharsets.UTF_8);
		data.writeInt(json.length);
		data.write(json);
		data.writeInt(maps.size());
		for (Map.Entry<Identifier, DimensionAtlas.Snapshot> e : maps.entrySet()) {
			data.writeUTF(e.getKey().toString());
			DimensionAtlas.write(e.getValue(), data);
		}
		data.flush();
		gzip.finish();
	}

	public static void write(AtlasStorage storage, Path file) throws IOException {
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (OutputStream out = Files.newOutputStream(tmp)) {
			write(storage, out);
		}
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	/** Reads a shared map file; throws if it isn't one. */
	public static Shared read(InputStream in) throws IOException {
		DataInputStream data = new DataInputStream(new BufferedInputStream(new GZIPInputStream(in)));
		if (!MAGIC.equals(data.readUTF())) throw new IOException("Not a Parchment Atlas map file");
		int format = data.readInt();
		if (format != FORMAT) throw new IOException("Unknown map file format " + format);
		int jsonLength = data.readInt();
		if (jsonLength < 0 || jsonLength > MAX_MARKER_BYTES) throw new IOException("Broken map file");
		byte[] json = data.readNBytes(jsonLength);
		Map<Identifier, List<Marker>> markers = MarkerShare.fromJson(JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject());
		int count = data.readInt();
		Map<Identifier, DimensionAtlas> maps = new LinkedHashMap<>();
		for (int i = 0; i < count; i++) {
			Identifier dimension = Identifier.tryParse(data.readUTF());
			DimensionAtlas atlas = DimensionAtlas.read(data);
			if (dimension != null) maps.put(dimension, atlas);
		}
		return new Shared(maps, markers);
	}

	public static Shared read(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			return read(in);
		}
	}

	/** What adding a shared map changed, so it can be taken back out. */
	public record Added(Map<Identifier, long[]> chunks, Map<Identifier, List<Marker>> markers) {
		public int chunkCount() {
			int n = 0;
			for (long[] c : chunks.values()) n += c.length;
			return n;
		}

		public int markerCount() {
			int n = 0;
			for (List<Marker> m : markers.values()) n += m.size();
			return n;
		}

		/** Removes what was added. */
		public void undo(AtlasStorage storage) {
			chunks.forEach((dimension, positions) -> storage.getDimension(dimension).remove(positions));
			markers.forEach((dimension, list) -> list.forEach(m -> storage.removeMarker(dimension, m)));
		}
	}

	/** Adds the chunks and markers of a shared map that this world doesn't have yet. */
	public static Added merge(AtlasStorage storage, Shared shared) {
		Map<Identifier, long[]> chunks = new LinkedHashMap<>();
		shared.maps().forEach((dimension, atlas) -> {
			long[] added = storage.getDimension(dimension).addMissing(atlas);
			if (added.length > 0) chunks.put(dimension, added);
		});
		return new Added(chunks, storage.addMarkers(shared.markers()));
	}
}
