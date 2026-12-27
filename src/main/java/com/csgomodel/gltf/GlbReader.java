package com.csgomodel.gltf;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** GLB (binary glTF 2.0) container reader: header + JSON chunk + optional BIN chunk. */
public final class GlbReader {
	private static final int MAGIC_GLTF = 0x46546C67; // "glTF"
	private static final int CHUNK_JSON = 0x4E4F534A; // "JSON"
	private static final int CHUNK_BIN = 0x004E4942;  // "BIN\0"

	public record Glb(JsonObject json, ByteBuffer bin) {}

	private GlbReader() {}

	public static Glb read(byte[] bytes, String name) throws IOException {
		ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
		if (bytes.length < 20) throw new IOException(name + ": too small for GLB (" + bytes.length + " bytes)");
		int magic = buf.getInt(0);
		int version = buf.getInt(4);
		int totalLength = buf.getInt(8);
		if (magic != MAGIC_GLTF) throw new IOException(name + ": not a GLB file (bad magic)");
		if (version != 2) throw new IOException(name + ": unsupported GLB version " + version);
		if (totalLength > bytes.length) throw new IOException(name + ": header length " + totalLength + " > file size " + bytes.length);

		JsonObject json = null;
		ByteBuffer bin = null;
		int offset = 12;
		while (offset + 8 <= totalLength) {
			int chunkLength = buf.getInt(offset);
			int chunkType = buf.getInt(offset + 4);
			int dataStart = offset + 8;
			if (chunkLength < 0 || dataStart + chunkLength > totalLength) {
				throw new IOException(name + ": chunk at " + offset + " overruns file");
			}
			if (chunkType == CHUNK_JSON && json == null) {
				String text = new String(bytes, dataStart, chunkLength, StandardCharsets.UTF_8);
				json = JsonParser.parseString(text).getAsJsonObject();
			} else if (chunkType == CHUNK_BIN && bin == null) {
				bin = ByteBuffer.wrap(bytes, dataStart, chunkLength).slice().order(ByteOrder.LITTLE_ENDIAN);
			}
			// unknown chunks are skipped per spec
			offset = dataStart + chunkLength;
		}
		if (json == null) throw new IOException(name + ": missing JSON chunk");
		return new Glb(json, bin);
	}
}
