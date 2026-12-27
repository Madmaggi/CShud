package com.csgomodel.mixin;

import com.csgomodel.Scope;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;

/** Only how wide the view is while looking through the scope; where the camera is and looks to stays as it is. */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@WrapMethod(method = "calculateFov(F)F")
	private float cshud$scope(float partialTicks, Operation<Float> original) {
		return Scope.fov(original.call(partialTicks));
	}
}
