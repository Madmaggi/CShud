package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The body the server lays down where the own player became a ghost, drawn as the model: it falls, and lies there until
 * the server takes it away. Place, hitbox and name tags stay the server's. Used by LivingEntityRendererMixin.
 */
public final class FallenBody {
	private static Assets.@Nullable All preparedFor;
	private static SkeletonPose pose;
	private static Matrix4f[] world;
	private static final List<ClipSampler> motions = new ArrayList<>();
	private static int motion, head;
	private static final float EYES_CLOSE = 0.6F;

	private FallenBody() {}

	/** Another death: another way to fall. */
	static void fall() {
		motion = ThreadLocalRandom.current().nextInt(1 << 16);
	}

	public static boolean shouldReplace(AvatarRenderState state) {
		if (!Death.isBody(state.id) || !CsgoModelClient.areModelsActive() || Assets.get() == null || Safety.disabled(Safety.Feature.DEATH)) return false;
		try {
			if (preparedFor != Assets.get()) prepare(Assets.get());
			return !motions.isEmpty(); // a folder from an older version
		} catch (Exception e) {
			Safety.fail(Safety.Feature.DEATH, e);
			return false;
		}
	}

	public static void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (state.isInvisible && state.isInvisibleToPlayer) return;
		ClipSampler falls = motions.get(motion % motions.size());
		falls.apply(Math.min(Death.sinceDeath(), falls.duration()), false, pose);
		pose.computeWorld(world);
		Skins.Worn look = Skins.body(Skins.own(Assets.get()));
		if (look.eyes() != null) look.eyes().apply(look.skinner(), world, head, null, state.id, Death.sinceDeath(), Death.sinceDeath() > EYES_CLOSE ? 1F : 0F);
		look.skinner().skin(world);
		poseStack.pushPose();
		poseStack.scale(state.scale, state.scale, state.scale);
		poseStack.mulPose(Axis.YP.rotationDegrees(-state.bodyRot));
		Parts.drawSkinned(look.skinner(), look.textures(), null, poseStack, collector, state.lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0F), state.isInvisible ? 0x26 : 0xFF, state.outlineColor);
		poseStack.popPose();
	}

	private static void prepare(Assets.All assets) {
		GltfModel model = assets.body().model();
		world = Parts.matrices(model);
		pose = new SkeletonPose(model);
		motions.clear();
		head = Parts.bone(model, "head_0");
		int hand = Parts.bone(model, "hand_R"), weapon = Parts.bone(model, "wpn");
		for (GltfModel.Animation animation : model.animations()) {
			String name = animation.name().substring(animation.name().lastIndexOf('/') + 1);
			if (PlayerAnimator.DEATHS.contains(name)) motions.add(new ClipSampler(model, animation, hand, weapon, Parts.matrices(model)));
			// falling says nothing about the root, which is not as at rest in any motion: it goes on from standing
			if (name.equals("idle_knife")) new ClipSampler(model, animation, hand, weapon, Parts.matrices(model)).apply(0F, false, pose);
		}
		preparedFor = assets;
	}
}
