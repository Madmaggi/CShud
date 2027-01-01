package com.csgomodel.gltf;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Reads glTF accessors from the GLB BIN chunk into flat Java arrays. */
final class AccessorReader {
	static final int BYTE = 5120, UNSIGNED_BYTE = 5121, SHORT = 5122, UNSIGNED_SHORT = 5123,
			UNSIGNED_INT = 5125, FLOAT = 5126;

	private final JsonObject json;
	private final ByteBuffer bin;

	AccessorReader(JsonObject json, ByteBuffer bin) {
		this.json = json;
		this.bin = bin;
	}

	static int componentCount(String type) throws IOException {
		return switch (type) {
			case "SCALAR" -> 1;
			case "VEC2" -> 2;
			case "VEC3" -> 3;
			case "VEC4", "MAT2" -> 4;
			case "MAT3" -> 9;
			case "MAT4" -> 16;
			default -> throw new IOException("unknown accessor type " + type);
		};
	}

	static int componentSize(int componentType) throws IOException {
		return switch (componentType) {
			case BYTE, UNSIGNED_BYTE -> 1;
			case SHORT, UNSIGNED_SHORT -> 2;
			case UNSIGNED_INT, FLOAT -> 4;
			default -> throw new IOException("unknown componentType " + componentType);
		};
	}

	JsonObject accessor(int index) throws IOException {
		JsonArray accessors = json.getAsJsonArray("accessors");
		if (accessors == null || index < 0 || index >= accessors.size()) throw new IOException("accessor " + index + " out of range");
		return accessors.get(index).getAsJsonObject();
	}

	int count(int index) throws IOException {
		return accessor(index).get("count").getAsInt();
	}

	int components(int index) throws IOException {
		return componentCount(accessor(index).get("type").getAsString());
	}

	/** Reads as floats, applying normalization for normalized integer accessors. */
	float[] readFloats(int index) throws IOException {
		JsonObject acc = accessor(index);
		int componentType = acc.get("componentType").getAsInt();
		boolean normalized = acc.has("normalized") && acc.get("normalized").getAsBoolean();
		Raw raw = locate(index, acc);
		float[] out = new float[raw.count * raw.comps];
		for (int e = 0; e < raw.count; e++) {
			int base = raw.start + e * raw.stride;
			for (int c = 0; c < raw.comps; c++) {
				int p = base + c * raw.compSize;
				float v = switch (componentType) {
					case FLOAT -> bin.getFloat(p);
					case BYTE -> normalized ? Math.max(bin.get(p) / 127f, -1f) : bin.get(p);
					case UNSIGNED_BYTE -> normalized ? (bin.get(p) & 0xFF) / 255f : (bin.get(p) & 0xFF);
					case SHORT -> normalized ? Math.max(bin.getShort(p) / 32767f, -1f) : bin.getShort(p);
					case UNSIGNED_SHORT -> normalized ? (bin.getShort(p) & 0xFFFF) / 65535f : (bin.getShort(p) & 0xFFFF);
					case UNSIGNED_INT -> (float) (bin.getInt(p) & 0xFFFFFFFFL);
					default -> throw new IOException("unsupported componentType " + componentType);
				};
				out[e * raw.comps + c] = v;
			}
		}
		return out;
	}

	/** Three floats each, of which a sparse accessor names only those that are not zero. */
	float[] readMoves(int index) throws IOException {
		JsonObject acc = accessor(index);
		if (acc.get("componentType").getAsInt() != FLOAT || components(index) != 3) throw new IOException("accessor " + index + ": three floats expected");
		JsonObject plain = acc.deepCopy();
		plain.remove("sparse");
		float[] out = new float[count(index) * 3];
		if (acc.has("bufferView")) {
			Raw raw = locate(index, plain);
			for (int i = 0; i < out.length; i++) out[i] = bin.getFloat(raw.start + i / 3 * raw.stride + i % 3 * 4);
		}
		if (!acc.has("sparse")) return out;
		JsonObject sparse = acc.getAsJsonObject("sparse"), which = sparse.getAsJsonObject("indices").deepCopy(), values = sparse.getAsJsonObject("values").deepCopy();
		for (JsonObject part : new JsonObject[]{which, values}) part.add("count", sparse.get("count"));
		which.addProperty("type", "SCALAR");
		values.addProperty("type", "VEC3");
		values.addProperty("componentType", FLOAT);
		Raw at = locate(index, which), moves = locate(index, values);
		int size = which.get("componentType").getAsInt();
		for (int i = 0; i < at.count; i++) {
			int p = at.start + i * at.stride, v = size == UNSIGNED_BYTE ? bin.get(p) & 0xFF : size == UNSIGNED_SHORT ? bin.getShort(p) & 0xFFFF : bin.getInt(p);
			if (v < 0 || v * 3 + 2 >= out.length) throw new IOException("accessor " + index + ": sparse index " + v + " out of range");
			for (int k = 0; k < 3; k++) out[v * 3 + k] = bin.getFloat(moves.start + i * moves.stride + 4 * k);
		}
		return out;
	}

	/** Reads integer accessors (indices, JOINTS_n) without normalization. */
	int[] readInts(int index) throws IOException {
		JsonObject acc = accessor(index);
		int componentType = acc.get("componentType").getAsInt();
		Raw raw = locate(index, acc);
		int[] out = new int[raw.count * raw.comps];
		for (int e = 0; e < raw.count; e++) {
			int base = raw.start + e * raw.stride;
			for (int c = 0; c < raw.comps; c++) {
				int p = base + c * raw.compSize;
				long v = switch (componentType) {
					case UNSIGNED_BYTE -> bin.get(p) & 0xFF;
					case UNSIGNED_SHORT -> bin.getShort(p) & 0xFFFF;
					case UNSIGNED_INT -> bin.getInt(p) & 0xFFFFFFFFL;
					case BYTE -> bin.get(p);
					case SHORT -> bin.getShort(p);
					default -> throw new IOException("accessor " + index + ": componentType " + componentType + " is not an integer type");
				};
				if (v > Integer.MAX_VALUE) throw new IOException("accessor " + index + ": value too large");
				out[e * raw.comps + c] = (int) v;
			}
		}
		return out;
	}

	private record Raw(int start, int stride, int count, int comps, int compSize) {}

	private Raw locate(int index, JsonObject acc) throws IOException {
		if (acc.has("sparse")) throw new IOException("accessor " + index + ": sparse accessors are not supported");
		if (!acc.has("bufferView")) throw new IOException("accessor " + index + ": no bufferView (zero-filled accessors not supported)");
		if (bin == null) throw new IOException("accessor " + index + ": GLB has no BIN chunk");
		int count = acc.get("count").getAsInt();
		int comps = componentCount(acc.get("type").getAsString());
		int compSize = componentSize(acc.get("componentType").getAsInt());
		int accOffset = acc.has("byteOffset") ? acc.get("byteOffset").getAsInt() : 0;

		JsonObject bv = json.getAsJsonArray("bufferViews").get(acc.get("bufferView").getAsInt()).getAsJsonObject();
		int buffer = bv.has("buffer") ? bv.get("buffer").getAsInt() : 0;
		if (buffer != 0) throw new IOException("accessor " + index + ": only buffer 0 (GLB BIN) is supported");
		int bvOffset = bv.has("byteOffset") ? bv.get("byteOffset").getAsInt() : 0;
		int bvLength = bv.get("byteLength").getAsInt();
		int elementSize = comps * compSize;
		int stride = bv.has("byteStride") ? bv.get("byteStride").getAsInt() : elementSize;

		int start = bvOffset + accOffset;
		long end = count == 0 ? start : (long) start + (long) (count - 1) * stride + elementSize;
		if (end > bvOffset + (long) bvLength || end > bin.capacity()) {
			throw new IOException("accessor " + index + ": data overruns bufferView/BIN");
		}
		return new Raw(start, stride, count, comps, compSize);
	}
}
