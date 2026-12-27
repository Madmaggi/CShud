package com.csgomodel.mixin;

import com.csgomodel.AvatarModel;
import com.csgomodel.FallenBody;
import com.csgomodel.Safety;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * submit only draws. For the own player in a dungeon, for the team if the user wants it, and for the body the server lays down for it, the body and its layers are drawn as the model; leashes and the name tag stay vanilla.
 * Priority below the default: applied before the Speaki mod's injection at the same place, so that in a dungeon this one draws.
 */
@Mixin(value = LivingEntityRenderer.class, priority = 900)
public abstract class LivingEntityRendererMixin {
	@Inject(method = "submit", at = @At("HEAD"), cancellable = true)
	private void cshud$replaceOwnPlayer(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState avatar)) return;
		boolean body = FallenBody.shouldReplace(avatar);
		boolean mate = !body && AvatarModel.shouldReplaceMate(avatar);
		if (!body && !mate && !AvatarModel.shouldReplace(avatar)) return;
		PoseStack.Pose base = poseStack.last();
		try {
			if (body) FallenBody.submit(avatar, poseStack, collector);
			else if (mate) AvatarModel.submitMate(avatar, poseStack, collector);
			else AvatarModel.submit(avatar, poseStack, collector);
		} catch (Exception e) {
			while (poseStack.last() != base && !poseStack.isEmpty()) poseStack.popPose();
			Safety.fail(body ? Safety.Feature.DEATH : mate ? Safety.Feature.TEAM : Safety.Feature.THIRD_PERSON, e);
			return; // vanilla draws the player
		}
		if (state.leashStates != null) {
			for (var leash : state.leashStates) collector.submitLeash(poseStack, leash);
		}
		((EntityRendererInvoker) this).cshud$submitNameDisplay(state, poseStack, collector, camera);
		ci.cancel();
	}
}
