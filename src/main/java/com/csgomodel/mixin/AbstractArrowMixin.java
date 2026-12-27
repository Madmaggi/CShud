package com.csgomodel.mixin;

import com.csgomodel.Arrows;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** No trail of particles behind an arrow that is not drawn. In this place the game asks for nothing else, and only on this side something is changed. */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
	@WrapOperation(method = "tick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/arrow/AbstractArrow;isCritArrow()Z"))
	private boolean cshud$noTrail(AbstractArrow arrow, Operation<Boolean> original) {
		return original.call(arrow) && !(arrow.level().isClientSide() && Arrows.isHidden(arrow));
	}
}
