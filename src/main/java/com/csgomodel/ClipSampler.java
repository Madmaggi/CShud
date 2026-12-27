package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import net.minecraft.util.Mth;
import org.joml.AxisAngle4f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Plays one animation that came with the model (its channels name the model's own nodes). Linear and step keys only, as exported. */
final class ClipSampler {
	private final GltfModel.Animation animation;
	private final int hand;
	private final int weapon;
	private final Matrix4f[] world;
	private final Matrix4f grip = new Matrix4f();
	private final Quaternionf next = new Quaternionf();
	private final Quaternionf difference = new Quaternionf();
	private final AxisAngle4f turn = new AxisAngle4f();

	ClipSampler(GltfModel model, GltfModel.Animation animation, int hand, int weapon, Matrix4f[] scratch) {
		this.animation = animation;
		this.hand = hand;
		this.weapon = weapon;
		this.world = scratch;
		for (GltfModel.Channel ch : animation.channels()) {
			if (ch.interpolation() == GltfModel.Interpolation.CUBICSPLINE) throw new IllegalArgumentException(animation.name() + ": cubic keys are not supported");
		}
	}

	float duration() {
		return animation.duration();
	}

	/** Writes the pose at the given time (seconds) of the clip. */
	void apply(float time, boolean loop, SkeletonPose pose) {
		float d = animation.duration();
		float t = d <= 0F ? 0F : loop ? time - d * (float) Math.floor(time / d) : Math.clamp(time, 0F, d);
		for (GltfModel.Channel ch : animation.channels()) {
			if (ch.times().length == 0) continue;
			switch (ch.path()) {
				case TRANSLATION -> vector(ch, t, pose.translation[ch.node()]);
				case SCALE -> vector(ch, t, pose.scale[ch.node()]);
				case ROTATION -> quaternion(ch, t, pose.rotation[ch.node()]);
			}
		}
		pose.computeWorld(world);
		world[hand].invert(grip).mul(world[weapon]);
		grip.getTranslation(pose.gripPosition);
		grip.getUnnormalizedRotation(pose.gripRotation).normalize();
	}

	/** Turns the nodes of a pose further, by what an additive clip says (its rotations are differences, on the right of the pose's own). */
	void add(float time, float strength, boolean[] mask, SkeletonPose pose) {
		for (GltfModel.Channel ch : animation.channels()) {
			if (ch.path() != GltfModel.Path.ROTATION || ch.times().length == 0 || !mask[ch.node()]) continue;
			quaternion(ch, Math.clamp(time, 0F, animation.duration()), difference);
			if (difference.w < 0F) difference.set(-difference.x, -difference.y, -difference.z, -difference.w);
			turn.set(difference);
			pose.rotation[ch.node()].mul(new Quaternionf().rotationAxis(turn.angle * strength, turn.x, turn.y, turn.z));
		}
	}

	/** How far the clip has turned a node of the root around the vertical since its start: degrees, to the left. */
	float turned(int node, float time) {
		for (GltfModel.Channel ch : animation.channels()) {
			if (ch.node() != node || ch.path() != GltfModel.Path.ROTATION || ch.times().length == 0) continue;
			Quaternionf start = new Quaternionf(), then = new Quaternionf();
			quaternion(ch, 0F, start);
			quaternion(ch, Math.clamp(time, 0F, animation.duration()), then);
			then.mul(start.conjugate());
			return Mth.wrapDegrees((float) Math.toDegrees(2D * Math.atan2(then.y, then.w)));
		}
		return 0F;
	}

	/** Index of the last key at or before t. */
	private static int key(float[] times, float t) {
		int lo = 0, hi = times.length;
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (times[mid] <= t) lo = mid;
			else hi = mid;
		}
		return lo;
	}

	/** How far t is between key k and the next one; 0 at the last key and for step keys. */
	private static float between(GltfModel.Channel ch, int k, float t) {
		float[] times = ch.times();
		if (k + 1 >= times.length || ch.interpolation() == GltfModel.Interpolation.STEP) return 0F;
		float dt = times[k + 1] - times[k];
		return dt <= 0F ? 0F : Math.clamp((t - times[k]) / dt, 0F, 1F);
	}

	private static void vector(GltfModel.Channel ch, float t, Vector3f out) {
		int k = key(ch.times(), t);
		float s = between(ch, k, t);
		float[] v = ch.values();
		int a = k * 3, b = s > 0F ? a + 3 : a;
		out.set(v[a] + (v[b] - v[a]) * s, v[a + 1] + (v[b + 1] - v[a + 1]) * s, v[a + 2] + (v[b + 2] - v[a + 2]) * s);
	}

	private void quaternion(GltfModel.Channel ch, float t, Quaternionf out) {
		int k = key(ch.times(), t);
		float s = between(ch, k, t);
		float[] v = ch.values();
		int a = k * 4;
		out.set(v[a], v[a + 1], v[a + 2], v[a + 3]).normalize();
		if (s > 0F) out.slerp(next.set(v[a + 4], v[a + 5], v[a + 6], v[a + 7]).normalize(), s);
	}
}
