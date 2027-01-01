package com.csgomodel.gltf;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/** Builds a {@link GltfModel} from a GLB file. Only what the mod needs is parsed. */
public final class GltfLoader {
	private static final int MODE_TRIANGLES = 4;

	private GltfLoader() {}

	/** Only the meshes and animations whose names are accepted are read. */
	public static GltfModel load(byte[] glb, String name, Predicate<String> meshes, Predicate<String> animations) throws IOException {
		return build(GlbReader.read(glb, name), name, meshes, animations);
	}

	static GltfModel build(GlbReader.Glb glb, String name, Predicate<String> keepMesh, Predicate<String> keepAnimation) throws IOException {
		JsonObject json = glb.json();
		checkVersionAndExtensions(json, name);
		AccessorReader acc = new AccessorReader(json, glb.bin());

		List<GltfModel.Node> nodes = readNodes(json);
		int[] roots = readSceneRoots(json, nodes.size());
		List<GltfModel.Primitive> prims = readPrimitives(json, acc, name, keepMesh);
		List<GltfModel.Skin> skins = readSkins(json, acc, nodes.size());
		List<GltfModel.Animation> anims = readAnimations(json, acc, nodes, keepAnimation);
		List<String> materials = new ArrayList<>();
		List<String> images = new ArrayList<>(); // may hold null
		for (JsonElement m : arr(json, "materials")) {
			JsonObject mo = m.getAsJsonObject();
			materials.add(mo.has("name") ? mo.get("name").getAsString() : "");
			images.add(colourImage(json, mo));
		}
		return new GltfModel(name, List.copyOf(nodes), roots, List.copyOf(prims), List.copyOf(skins), List.copyOf(anims), List.copyOf(materials), Collections.unmodifiableList(images));
	}

	private static String colourImage(JsonObject json, JsonObject material) {
		JsonObject pbr = material.getAsJsonObject("pbrMetallicRoughness");
		JsonObject texture = pbr != null ? pbr.getAsJsonObject("baseColorTexture") : null;
		if (texture == null) return null;
		JsonObject source = arr(json, "textures").get(texture.get("index").getAsInt()).getAsJsonObject();
		JsonObject image = arr(json, "images").get(source.get("source").getAsInt()).getAsJsonObject();
		return image.has("uri") ? image.get("uri").getAsString() : null;
	}

	private static void checkVersionAndExtensions(JsonObject json, String name) throws IOException {
		JsonObject asset = json.getAsJsonObject("asset");
		if (asset == null || !asset.has("version") || !asset.get("version").getAsString().startsWith("2.")) {
			throw new IOException(name + ": not glTF 2.x");
		}
		// extensionsRequired must be understood; we support none.
		JsonArray required = json.getAsJsonArray("extensionsRequired");
		if (required != null && !required.isEmpty()) {
			throw new IOException(name + ": requires unsupported extensions " + required);
		}
	}

	private static JsonArray arr(JsonObject o, String key) {
		JsonArray a = o.getAsJsonArray(key);
		return a != null ? a : new JsonArray();
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[a.size()];
		for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
		return f;
	}

	private static List<GltfModel.Node> readNodes(JsonObject json) throws IOException {
		JsonArray arr = arr(json, "nodes");
		int n = arr.size();
		int[] parent = new int[n];
		Arrays.fill(parent, -1);
		int[][] children = new int[n][];
		for (int i = 0; i < n; i++) {
			JsonObject o = arr.get(i).getAsJsonObject();
			JsonArray ch = o.getAsJsonArray("children");
			children[i] = new int[ch == null ? 0 : ch.size()];
			for (int k = 0; k < children[i].length; k++) {
				int c = ch.get(k).getAsInt();
				if (c < 0 || c >= n) throw new IOException("node " + i + ": child " + c + " out of range");
				if (parent[c] != -1) throw new IOException("node " + c + " has multiple parents");
				parent[c] = i;
				children[i][k] = c;
			}
		}
		List<GltfModel.Node> out = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			JsonObject o = arr.get(i).getAsJsonObject();
			Vector3f t = new Vector3f();
			Quaternionf r = new Quaternionf();
			Vector3f s = new Vector3f(1, 1, 1);
			boolean hadMatrix = o.has("matrix");
			if (hadMatrix) {
				float[] m = floats(o.getAsJsonArray("matrix"));
				if (m.length != 16) throw new IOException("node " + i + ": matrix must have 16 values");
				Matrix4f mat = new Matrix4f().set(m); // column-major, same as glTF
				mat.getTranslation(t);
				mat.getScale(s);
				mat.getUnnormalizedRotation(r);
				r.normalize();
			} else {
				if (o.has("translation")) { float[] v = floats(o.getAsJsonArray("translation")); t.set(v[0], v[1], v[2]); }
				if (o.has("rotation")) { float[] v = floats(o.getAsJsonArray("rotation")); r.set(v[0], v[1], v[2], v[3]).normalize(); }
				if (o.has("scale")) { float[] v = floats(o.getAsJsonArray("scale")); s.set(v[0], v[1], v[2]); }
			}
			String name = o.has("name") ? o.get("name").getAsString() : ("node" + i);
			int mesh = o.has("mesh") ? o.get("mesh").getAsInt() : -1;
			int skin = o.has("skin") ? o.get("skin").getAsInt() : -1;
			out.add(new GltfModel.Node(i, name, parent[i], children[i], t, r, s, hadMatrix, mesh, skin));
		}
		return out;
	}

	private static int[] readSceneRoots(JsonObject json, int nodeCount) throws IOException {
		JsonArray scenes = arr(json, "scenes");
		if (scenes.isEmpty()) return new int[0];
		int sceneIndex = json.has("scene") ? json.get("scene").getAsInt() : 0;
		JsonArray roots = scenes.get(sceneIndex).getAsJsonObject().getAsJsonArray("nodes");
		int[] r = new int[roots == null ? 0 : roots.size()];
		for (int i = 0; i < r.length; i++) {
			r[i] = roots.get(i).getAsInt();
			if (r[i] < 0 || r[i] >= nodeCount) throw new IOException("scene root " + r[i] + " out of range");
		}
		return r;
	}

	private static List<GltfModel.Primitive> readPrimitives(JsonObject json, AccessorReader acc, String name, Predicate<String> keep) throws IOException {
		List<GltfModel.Primitive> out = new ArrayList<>();
		JsonArray meshes = arr(json, "meshes");
		for (int mi = 0; mi < meshes.size(); mi++) {
			JsonObject mesh = meshes.get(mi).getAsJsonObject();
			String meshName = mesh.has("name") ? mesh.get("name").getAsString() : ("mesh" + mi);
			if (!keep.test(meshName)) continue;
			JsonArray prims = mesh.getAsJsonArray("primitives");
			for (int pi = 0; pi < prims.size(); pi++) {
				JsonObject p = prims.get(pi).getAsJsonObject();
				int mode = p.has("mode") ? p.get("mode").getAsInt() : MODE_TRIANGLES;
				if (mode != MODE_TRIANGLES) throw new IOException(name + ": mesh " + meshName + " primitive " + pi + " mode " + mode + " unsupported (triangles only)");
				JsonObject attrs = p.getAsJsonObject("attributes");
				if (!attrs.has("POSITION")) throw new IOException(name + ": mesh " + meshName + " has no POSITION");

				int posAcc = attrs.get("POSITION").getAsInt();
				float[] pos = acc.readFloats(posAcc);
				int vc = acc.count(posAcc);
				float[] nrm = optionalFloats(acc, attrs, "NORMAL", vc, 3);
				float[] uv = optionalFloats(acc, attrs, "TEXCOORD_0", vc, 2);
				int[] joints = null;
				float[] weights = null;
				if (attrs.has("JOINTS_0")) {
					int a = attrs.get("JOINTS_0").getAsInt();
					checkCount(acc, a, vc, 4, "JOINTS_0");
					joints = acc.readInts(a);
				}
				if (attrs.has("WEIGHTS_0")) weights = optionalFloats(acc, attrs, "WEIGHTS_0", vc, 4);
				if ((joints == null) != (weights == null)) throw new IOException(name + ": JOINTS_0/WEIGHTS_0 must appear together");

				int[] indices;
				if (p.has("indices")) {
					indices = acc.readInts(p.get("indices").getAsInt());
				} else {
					indices = new int[vc];
					for (int i = 0; i < vc; i++) indices[i] = i;
				}
				if (indices.length % 3 != 0) throw new IOException(name + ": index count " + indices.length + " not a multiple of 3");
				for (int idx : indices) {
					if (idx < 0 || idx >= vc) throw new IOException(name + ": index " + idx + " out of range (" + vc + " vertices)");
				}
				int material = p.has("material") ? p.get("material").getAsInt() : -1;
				out.add(new GltfModel.Primitive(mi, meshName, pi, material, vc, pos, nrm, uv, joints, weights, indices, readMorphs(acc, mesh, p, vc)));
			}
		}
		return out;
	}

	/** The other shapes of a primitive that have a name and move something. */
	private static List<GltfModel.Morph> readMorphs(AccessorReader acc, JsonObject mesh, JsonObject primitive, int vc) throws IOException {
		JsonObject extras = mesh.has("extras") && mesh.get("extras").isJsonObject() ? mesh.getAsJsonObject("extras") : new JsonObject();
		JsonArray names = arr(extras, "targetNames"), targets = arr(primitive, "targets");
		List<GltfModel.Morph> out = new ArrayList<>();
		for (int i = 0; i < Math.min(names.size(), targets.size()); i++) {
			JsonObject target = targets.get(i).getAsJsonObject();
			if (!target.has("POSITION")) continue;
			float[] moves = acc.readMoves(target.get("POSITION").getAsInt());
			if (moves.length != vc * 3) throw new IOException("shape " + names.get(i) + ": " + moves.length / 3 + " moves for " + vc + " vertices");
			boolean any = false;
			for (float move : moves) any |= move != 0F;
			if (any) out.add(new GltfModel.Morph(names.get(i).getAsString(), moves));
		}
		return List.copyOf(out);
	}

	private static void checkCount(AccessorReader acc, int a, int vc, int comps, String what) throws IOException {
		if (acc.count(a) != vc) throw new IOException(what + ": count " + acc.count(a) + " != vertex count " + vc);
		if (acc.components(a) != comps) throw new IOException(what + ": expected " + comps + " components");
	}

	private static float[] optionalFloats(AccessorReader acc, JsonObject attrs, String key, int vc, int comps) throws IOException {
		if (!attrs.has(key)) return null;
		int a = attrs.get(key).getAsInt();
		checkCount(acc, a, vc, comps, key);
		return acc.readFloats(a);
	}

	private static List<GltfModel.Skin> readSkins(JsonObject json, AccessorReader acc, int nodeCount) throws IOException {
		List<GltfModel.Skin> out = new ArrayList<>();
		JsonArray skins = arr(json, "skins");
		for (int si = 0; si < skins.size(); si++) {
			JsonObject s = skins.get(si).getAsJsonObject();
			JsonArray j = s.getAsJsonArray("joints");
			int[] joints = new int[j.size()];
			for (int k = 0; k < joints.length; k++) {
				joints[k] = j.get(k).getAsInt();
				if (joints[k] < 0 || joints[k] >= nodeCount) throw new IOException("skin " + si + ": joint " + joints[k] + " out of range");
			}
			float[] ibm;
			if (s.has("inverseBindMatrices")) {
				int a = s.get("inverseBindMatrices").getAsInt();
				if (acc.count(a) != joints.length || acc.components(a) != 16) throw new IOException("skin " + si + ": inverseBindMatrices count/type mismatch");
				ibm = acc.readFloats(a);
			} else {
				ibm = new float[16 * joints.length];
				for (int k = 0; k < joints.length; k++) new Matrix4f().get(ibm, 16 * k);
			}
			String name = s.has("name") ? s.get("name").getAsString() : ("skin" + si);
			int skeleton = s.has("skeleton") ? s.get("skeleton").getAsInt() : -1;
			out.add(new GltfModel.Skin(name, joints, ibm, skeleton));
		}
		return out;
	}

	private static List<GltfModel.Animation> readAnimations(JsonObject json, AccessorReader acc, List<GltfModel.Node> nodes, Predicate<String> keep) throws IOException {
		List<GltfModel.Animation> out = new ArrayList<>();
		JsonArray anims = arr(json, "animations");
		for (int ai = 0; ai < anims.size(); ai++) {
			JsonObject a = anims.get(ai).getAsJsonObject();
			String name = a.has("name") ? a.get("name").getAsString() : ("animation" + ai);
			if (!keep.test(name)) continue;
			JsonArray samplers = a.getAsJsonArray("samplers");
			List<GltfModel.Channel> channels = new ArrayList<>();
			float duration = 0;
			for (JsonElement ce : a.getAsJsonArray("channels")) {
				JsonObject c = ce.getAsJsonObject();
				JsonObject target = c.getAsJsonObject("target");
				if (!target.has("node")) continue; // targets without node are ignored per spec
				String pathStr = target.get("path").getAsString();
				GltfModel.Path path = switch (pathStr) {
					case "translation" -> GltfModel.Path.TRANSLATION;
					case "rotation" -> GltfModel.Path.ROTATION;
					case "scale" -> GltfModel.Path.SCALE;
					default -> null; // "weights" (morph targets) not supported
				};
				if (path == null) continue;
				int node = target.get("node").getAsInt();
				if (node < 0 || node >= nodes.size()) throw new IOException(name + ": channel node " + node + " out of range");

				JsonObject sampler = samplers.get(c.get("sampler").getAsInt()).getAsJsonObject();
				String interpStr = sampler.has("interpolation") ? sampler.get("interpolation").getAsString() : "LINEAR";
				GltfModel.Interpolation interp = GltfModel.Interpolation.valueOf(interpStr);
				float[] times = acc.readFloats(sampler.get("input").getAsInt());
				float[] values = acc.readFloats(sampler.get("output").getAsInt());
				int comps = path == GltfModel.Path.ROTATION ? 4 : 3;
				int expected = times.length * comps * (interp == GltfModel.Interpolation.CUBICSPLINE ? 3 : 1);
				if (values.length != expected) {
					throw new IOException(name + ": channel on node " + nodes.get(node).name() + " has " + values.length + " values, expected " + expected);
				}
				for (int i = 1; i < times.length; i++) {
					if (times[i] < times[i - 1]) throw new IOException(name + ": keyframe times not increasing");
				}
				if (times.length > 0) duration = Math.max(duration, times[times.length - 1]);
				channels.add(new GltfModel.Channel(node, nodes.get(node).name(), path, interp, times, values));
			}
			out.add(new GltfModel.Animation(name, List.copyOf(channels), duration));
		}
		return out;
	}
}
