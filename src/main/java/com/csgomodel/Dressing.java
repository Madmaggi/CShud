package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Puts the meshes of one of CS2's characters on the skeleton of another: the bones have the same names and, but for what dangles, the same places. */
final class Dressing {
	private Dressing() {}

	/** The nodes of the skeleton keep their numbers, so its motions and poses fit the result. */
	static GltfModel on(GltfModel skeleton, GltfModel look) throws IOException {
		List<GltfModel.Skin> skins = new ArrayList<>();
		for (GltfModel.Skin skin : look.skins()) {
			int[] joints = new int[skin.joints().length];
			float[] inverse = new float[skin.inverseBind().length];
			for (int k = 0; k < joints.length; k++) {
				int from = skin.joints()[k];
				String bone = look.nodes().get(from).name();
				joints[k] = bone == null ? -1 : skeleton.findNode(bone);
				if (joints[k] < 0) throw new IOException(look.sourceName() + ": the skeleton has no bone " + bone);
				// where a bone rests elsewhere, what hangs on it stays where it was made for
				skeleton.worldRestMatrix(joints[k], new Matrix4f()).invert().mul(look.worldRestMatrix(from, new Matrix4f()))
						.mul(new Matrix4f().set(skin.inverseBind(), 16 * k)).get(inverse, 16 * k);
			}
			skins.add(new GltfModel.Skin(skin.name(), joints, inverse, -1));
		}
		List<GltfModel.Node> nodes = new ArrayList<>();
		for (GltfModel.Node n : skeleton.nodes()) nodes.add(new GltfModel.Node(n.index(), n.name(), n.parent(), n.children(), n.translation(), n.rotation(), n.scale(), n.hadMatrix(), -1, -1));
		for (GltfModel.Primitive primitive : look.primitives()) {
			if (nodes.stream().anyMatch(n -> n.mesh() == primitive.mesh())) continue;
			GltfModel.Node n = look.nodes().stream().filter(node -> node.mesh() == primitive.mesh()).findFirst().orElseThrow();
			if (n.skin() < 0 || primitive.joints0() == null) throw new IOException(look.sourceName() + ": " + primitive.meshName() + " hangs on no bones");
			nodes.add(new GltfModel.Node(nodes.size(), n.name(), -1, new int[0], n.translation(), n.rotation(), n.scale(), n.hadMatrix(), n.mesh(), n.skin()));
		}
		return new GltfModel(look.sourceName(), List.copyOf(nodes), skeleton.sceneRoots(), look.primitives(), List.copyOf(skins), List.of(), look.materialNames(), look.materialImages());
	}
}
