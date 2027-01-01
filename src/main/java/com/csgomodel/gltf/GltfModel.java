package com.csgomodel.gltf;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/** Parsed, renderer-independent content of one glTF/GLB file. */
public record GltfModel(
		String sourceName,
		List<Node> nodes,
		int[] sceneRoots,
		List<Primitive> primitives,
		List<Skin> skins,
		List<Animation> animations,
		List<String> materialNames,
		/** Colour image file per material, next to the GLB file, or null. */
		List<String> materialImages
) {
	/**
	 * Scene node. Rest transform is always stored as TRS; nodes authored with a "matrix"
	 * are decomposed (hadMatrix = true).
	 */
	public record Node(
			int index,
			String name,
			int parent,
			int[] children,
			Vector3f translation,
			Quaternionf rotation,
			Vector3f scale,
			boolean hadMatrix,
			int mesh,
			int skin
	) {
		public Matrix4f localRestMatrix(Matrix4f dest) {
			return dest.translationRotateScale(translation, rotation, scale);
		}
	}

	/** One triangle-list primitive, attributes flattened. Optional attributes may be null. */
	public record Primitive(
			int mesh,
			String meshName,
			int primitiveIndex,
			int material,
			int vertexCount,
			float[] positions, // xyz
			float[] normals,   // xyz or null
			float[] uv0,       // uv or null
			int[] joints0,     // 4 per vertex, skin-local joint indices, or null
			float[] weights0,  // 4 per vertex, or null
			int[] indices,     // triangle list
			List<Morph> morphs
	) {}

	/** Another shape of a primitive: how far each vertex moves (xyz). */
	public record Morph(String name, float[] moves) {}

	/** joints[i] is a node index; inverseBind has 16 floats (column-major) per joint. */
	public record Skin(String name, int[] joints, float[] inverseBind, int skeleton) {}

	public enum Path { TRANSLATION, ROTATION, SCALE }

	public enum Interpolation { LINEAR, STEP, CUBICSPLINE }

	/**
	 * values: per keyframe 3 (T/S) or 4 (R, xyzw) floats; for CUBICSPLINE each keyframe
	 * stores in-tangent, value, out-tangent in sequence (3 * comps floats).
	 */
	public record Channel(int node, String nodeName, Path path, Interpolation interpolation, float[] times, float[] values) {}

	public record Animation(String name, List<Channel> channels, float duration) {}

	/** World rest matrix of a node (product of rest TRS from scene root). */
	public Matrix4f worldRestMatrix(int nodeIndex, Matrix4f dest) {
		dest.identity();
		Matrix4f tmp = new Matrix4f();
		int n = nodeIndex;
		// accumulate parent * ... * node by pre-multiplying while walking up
		while (n >= 0) {
			Node node = nodes.get(n);
			node.localRestMatrix(tmp);
			tmp.mul(dest, dest);
			n = node.parent();
		}
		return dest;
	}

	public int findNode(String name) {
		for (Node node : nodes) {
			if (name.equals(node.name())) return node.index();
		}
		return -1;
	}
}
