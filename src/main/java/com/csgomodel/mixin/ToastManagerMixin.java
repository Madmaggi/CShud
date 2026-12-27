package com.csgomodel.mixin;

import com.csgomodel.Scope;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Not in front of the scope; this method only draws. */
@Mixin(ToastManager.class)
public abstract class ToastManagerMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void cshud$scope(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (Scope.isSeen()) ci.cancel();
	}
}
