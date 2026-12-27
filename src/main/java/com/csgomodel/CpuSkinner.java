package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * CPU linear-blend skinning. Input: world matrices for every node (scene space).
 * Output: skinned positions/normals per primitive, in glTF scene space (Y up, meters).
 */
final class CpuSkinner {
	/** Skinned output for one primitive; arrays are reused between calls. */
	public static final class SkinnedPrimitive {
		public final GltfModel.Primitive source;
		public final float[] positions;
		public final float[] normals;

		SkinnedPrimitive(GltfModel.Primitive source) {
			this.source = source;
			this.positions = new float[source.vertexCount() * 3];
			this.normals = new float[source.vertexCount() * 3];
		}
	}

	private final GltfModel model;
	private final List<SkinnedPrimitive> outputs = new ArrayList<>();
	private final int[] primitiveSkin;  // skin index per output, -1 = rigid (use mesh node world)
	private final int[] primitiveNode;  // node that instantiates the mesh
	private final Matrix4f[][] jointMatrices;

	public CpuSkinner(GltfModel model) {
		this.model = model;
		List<GltfModel.Primitive> prims = model.primitives();
		this.primitiveSkin = new int[prims.size()];
		this.primitiveNode = new int[prims.size()];
		for (int i = 0; i < prims.size(); i++) {
			GltfModel.Primitive p = prims.get(i);
			outputs.add(new SkinnedPrimitive(p));
			primitiveSkin[i] = -1;
			primitiveNode[i] = -1;
			for (GltfModel.Node n : model.nodes()) {
				if (n.mesh() == p.mesh()) {
					primitiveNode[i] = n.index();
					if (n.skin() >= 0 && p.joints0() != null) primitiveSkin[i] = n.skin();
					break;
				}
			}
		}
		this.jointMatrices = new Matrix4f[model.skins().size()][];
		for (int s = 0; s < jointMatrices.length; s++) {
			int n = model.skins().get(s).joints().length;
			jointMatrices[s] = new Matrix4f[n];
			for (int k = 0; k < n; k++) jointMatrices[s][k] = new Matrix4f();
		}
	}

	public List<SkinnedPrimitive> outputs() {
		return outputs;
	}

	public void skin(Matrix4f[] nodeWorld) {
		Matrix4f ibm = new Matrix4f();
		for (int s = 0; s < jointMatrices.length; s++) {
			GltfModel.Skin skin = model.skins().get(s);
			for (int k = 0; k < skin.joints().length; k++) {
				ibm.set(skin.inverseBind(), 16 * k);
				nodeWorld[skin.joints()[k]].mul(ibm, jointMatrices[s][k]);
			}
		}

		for (int i = 0; i < outputs.size(); i++) {
			SkinnedPrimitive out = outputs.get(i);
			GltfModel.Primitive p = out.source;
			float[] pos = p.positions();
			float[] nrm = p.normals();
			int vc = p.vertexCount();
			if (primitiveSkin[i] < 0) {
				Matrix4f m = primitiveNode[i] >= 0 ? nodeWorld[primitiveNode[i]] : new Matrix4f();
				for (int v = 0; v < vc; v++) {
					transform(m, 1f, pos, nrm, v, out, true);
				}
				continue;
			}
			Matrix4f[] joints = jointMatrices[primitiveSkin[i]];
			int[] j = p.joints0();
			float[] w = p.weights0();
			for (int v = 0; v < vc; v++) {
				boolean first = true;
				float total = 0;
				for (int k = 0; k < 4; k++) total += w[v * 4 + k];
				float inv = total > 1e-6f ? 1f / total : 0f;
				for (int k = 0; k < 4; k++) {
					float weight = w[v * 4 + k] * inv;
					if (weight == 0f) continue;
					transform(joints[j[v * 4 + k]], weight, pos, nrm, v, out, first);
					first = false;
				}
				if (first) { // no influence: keep bind position
					System.arraycopy(pos, v * 3, out.positions, v * 3, 3);
					if (nrm != null) System.arraycopy(nrm, v * 3, out.normals, v * 3, 3);
				}
				normalize(out.normals, v);
			}
		}
	}

	private static void transform(Matrix4f m, float weight, float[] pos, float[] nrm, int v, SkinnedPrimitive out, boolean first) {
		float x = pos[v * 3], y = pos[v * 3 + 1], z = pos[v * 3 + 2];
		float px = m.m00() * x + m.m10() * y + m.m20() * z + m.m30();
		float py = m.m01() * x + m.m11() * y + m.m21() * z + m.m31();
		float pz = m.m02() * x + m.m12() * y + m.m22() * z + m.m32();
		float nx = 0, ny = 1, nz = 0;
		if (nrm != null) {
			float a = nrm[v * 3], b = nrm[v * 3 + 1], c = nrm[v * 3 + 2];
			// upper 3x3; scale is uniform in this asset, normals are renormalized afterwards
			nx = m.m00() * a + m.m10() * b + m.m20() * c;
			ny = m.m01() * a + m.m11() * b + m.m21() * c;
			nz = m.m02() * a + m.m12() * b + m.m22() * c;
		}
		if (first) {
			out.positions[v * 3] = px * weight;
			out.positions[v * 3 + 1] = py * weight;
			out.positions[v * 3 + 2] = pz * weight;
			out.normals[v * 3] = nx * weight;
			out.normals[v * 3 + 1] = ny * weight;
			out.normals[v * 3 + 2] = nz * weight;
		} else {
			out.positions[v * 3] += px * weight;
			out.positions[v * 3 + 1] += py * weight;
			out.positions[v * 3 + 2] += pz * weight;
			out.normals[v * 3] += nx * weight;
			out.normals[v * 3 + 1] += ny * weight;
			out.normals[v * 3 + 2] += nz * weight;
		}
		if (weight == 1f && first) normalize(out.normals, v);
	}

	private static void normalize(float[] n, int v) {
		float x = n[v * 3], y = n[v * 3 + 1], z = n[v * 3 + 2];
		float len = (float) Math.sqrt(x * x + y * y + z * z);
		if (len > 1e-8f) {
			n[v * 3] = x / len;
			n[v * 3 + 1] = y / len;
			n[v * 3 + 2] = z / len;
		} else {
			n[v * 3] = 0;
			n[v * 3 + 1] = 1;
			n[v * 3 + 2] = 0;
		}
	}
}
