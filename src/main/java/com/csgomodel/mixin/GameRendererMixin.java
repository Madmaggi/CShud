package com.csgomodel.mixin;

import com.csgomodel.Sway;
import com.csgomodel.WorldColours;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world and the hand are drawn, the display comes next. Only colours are changed: camera and view stay as they are. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Shadow
	@Final
	private CrossFrameResourcePool resourcePool;
	@Shadow
	@Final
	private RenderTarget mainRenderTarget;

	@Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
	private void cshud$colours(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
		WorldColours.apply(mainRenderTarget, resourcePool);
	}

	/** Only noted, for the arms in first person, which have a sway of their own. */
	@Inject(method = "bobView", at = @At("HEAD"))
	private void cshud$beforeBobbing(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
		Sway.beforeBobbing(poseStack);
	}
}
