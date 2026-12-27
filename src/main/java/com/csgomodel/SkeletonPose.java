package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Local TRS for every node of a model, plus world-matrix evaluation. The weapon is kept relative to the right hand
 * (in the clips it is relative to the feet), so it stays in the hand when poses are mixed.
 */
final class SkeletonPose {
	private final GltfModel model;
	final Vector3f[] translation;
	final Quaternionf[] rotation;
	final Vector3f[] scale;
	final Vector3f gripPosition = new Vector3f();
	final Quaternionf gripRotation = new Quaternionf();
	private final int[] order; // parents before children
	private final Matrix4f local = new Matrix4f();

	SkeletonPose(GltfModel model) {
		this.model = model;
		int n = model.nodes().size();
		translation = new Vector3f[n];
		rotation = new Quaternionf[n];
		scale = new Vector3f[n];
		for (int i = 0; i < n; i++) {
			GltfModel.Node node = model.nodes().get(i);
			translation[i] = new Vector3f(node.translation());
			rotation[i] = new Quaternionf(node.rotation());
			scale[i] = new Vector3f(node.scale());
		}
		order = parentsFirst(model);
	}

	GltfModel model() {
		return model;
	}

	/** One node from a pose of another model. */
	void copyNode(int node, SkeletonPose other, int otherNode) {
		translation[node].set(other.translation[otherNode]);
		rotation[node].set(other.rotation[otherNode]);
		scale[node].set(other.scale[otherNode]);
	}

	void copyFrom(SkeletonPose other) {
		for (int i = 0; i < translation.length; i++) {
			translation[i].set(other.translation[i]);
			rotation[i].set(other.rotation[i]);
			scale[i].set(other.scale[i]);
		}
		gripPosition.set(other.gripPosition);
		gripRotation.set(other.gripRotation);
	}

	/** Moves towards the other pose: w = 0 changes nothing, 1 gives the other pose. With a mask, only its nodes (and the weapon). */
	void mix(SkeletonPose other, float w, boolean[] mask) {
		for (int i = 0; i < translation.length; i++) {
			if (mask != null && !mask[i]) continue;
			translation[i].lerp(other.translation[i], w);
			rotation[i].slerp(other.rotation[i], w);
			scale[i].lerp(other.scale[i], w);
		}
		gripPosition.lerp(other.gripPosition, w);
		gripRotation.slerp(other.gripRotation, w);
	}

	/** world[i] = world[parent] * local(i). */
	void computeWorld(Matrix4f[] world) {
		for (int i : order) {
			local.translationRotateScale(translation[i], rotation[i], scale[i]);
			int parent = model.nodes().get(i).parent();
			if (parent >= 0) world[parent].mul(local, world[i]);
			else world[i].set(local);
		}
	}

	private static int[] parentsFirst(GltfModel model) {
		List<Integer> out = new ArrayList<>();
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		for (GltfModel.Node n : model.nodes()) if (n.parent() < 0) queue.add(n.index());
		while (!queue.isEmpty()) {
			int i = queue.poll();
			out.add(i);
			for (int c : model.nodes().get(i).children()) queue.add(c);
		}
		return out.stream().mapToInt(Integer::intValue).toArray();
	}
}
