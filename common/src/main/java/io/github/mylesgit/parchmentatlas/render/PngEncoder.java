package io.github.mylesgit.parchmentatlas.render;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Minimal, fast RGBA PNG writer. Region images are handed to the game as PNG bytes so they can be loaded with
 * {@code NativeImage.read}, keeping this mod on the image APIs it already relies on.
 */
public final class PngEncoder {
	private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	private PngEncoder() {
	}

	public static byte[] encode(int[] argb, int width, int height) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream(width * height + 1024);
			out.write(SIGNATURE);
			ByteBuffer ihdr = ByteBuffer.allocate(13);
			ihdr.putInt(width).putInt(height);
			ihdr.put((byte) 8);  // bit depth
			ihdr.put((byte) 6);  // color type: RGBA
			ihdr.put((byte) 0);  // compression
			ihdr.put((byte) 0);  // filter
			ihdr.put((byte) 0);  // interlace
			writeChunk(out, "IHDR", ihdr.array());

			ByteArrayOutputStream compressed = new ByteArrayOutputStream(width * height);
			Deflater deflater = new Deflater(Deflater.BEST_SPEED);
			try (DeflaterOutputStream z = new DeflaterOutputStream(compressed, deflater, 8192)) {
				byte[] row = new byte[1 + width * 4];
				for (int y = 0; y < height; y++) {
					row[0] = 0; // no filter
					int base = y * width;
					for (int x = 0; x < width; x++) {
						int p = argb[base + x];
						int i = 1 + x * 4;
						row[i] = (byte) (p >> 16);
						row[i + 1] = (byte) (p >> 8);
						row[i + 2] = (byte) p;
						row[i + 3] = (byte) (p >>> 24);
					}
					z.write(row);
				}
			} finally {
				deflater.end();
			}
			writeChunk(out, "IDAT", compressed.toByteArray());
			writeChunk(out, "IEND", new byte[0]);
			return out.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException("PNG encoding failed", e); // in-memory streams don't throw
		}
	}

	private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
		byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
		DataOutputStream d = new DataOutputStream(out);
		d.writeInt(data.length);
		d.write(typeBytes);
		d.write(data);
		CRC32 crc = new CRC32();
		crc.update(typeBytes);
		crc.update(data);
		d.writeInt((int) crc.getValue());
	}
}
