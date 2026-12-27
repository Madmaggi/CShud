package com.csgomodel.mixin;

import com.csgomodel.FirstPersonModel;
import com.csgomodel.Safety;
import com.csgomodel.Scope;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A sword or bow in the main hand is drawn with the model's arms instead of vanilla's hand; both methods only draw.
 * Other mods change the size, place and swing of held items in these methods. The lowest priority and order put this
 * first: the arms are drawn before anything was changed, and what others do to the hand that is not drawn has no effect.
 */
@Mixin(value = FirstPersonHandsAndItemsRenderer.class, priority = 1)
public abstract class FirstPersonHandsMixin {
	/** The main hand of this call is already on the screen. */
	@Unique
	private boolean cshud$drawn;

	@Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true, order = 1)
	private void cshud$drawArms(float partialTick, PoseStack poseStack, SubmitNodeCollector collector, PlayerRenderState playerState,
			FirstPersonHandsAndItemsRenderState hands, CallbackInfo ci) {
		cshud$drawn = false;
		if (FirstPersonModel.hidesHands()) {
			ci.cancel();
			return;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || playerState.avatarRenderState == null) return;
		if (!FirstPersonModel.active() || !FirstPersonModel.shows(player)) return;
		PoseStack.Pose base = poseStack.last();
		try {
			if (Scope.isSeen()) {
				FirstPersonModel.follow(player, partialTick);
				ci.cancel();
				return;
			}
			FirstPersonModel.submit(player, partialTick, poseStack, collector, playerState.avatarRenderState.lightCoords);
			cshud$drawn = true;
			if (FirstPersonModel.needsBothHands(player.getMainHandItem()) || player.getOffhandItem().isEmpty()) ci.cancel();
		} catch (Exception e) {
			while (poseStack.last() != base && !poseStack.isEmpty()) poseStack.popPose();
			Safety.fail(Safety.Feature.FIRST_PERSON, e); // vanilla draws the hand
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true, order = 1)
	private void cshud$skipMainHand(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands, float partialTick, float xRot, InteractionHand hand, float attack,
			ItemStack shownItem, float lowered, PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (hand != InteractionHand.MAIN_HAND) return;
		// vanilla lowers the last item before it shows the next one: not a sword that was never seen
		if (cshud$drawn || FirstPersonModel.active() && FirstPersonModel.replaces(shownItem) && !hands.isScoping) ci.cancel();
	}
}
