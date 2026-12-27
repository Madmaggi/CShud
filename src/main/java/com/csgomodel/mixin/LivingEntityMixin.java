package com.csgomodel.mixin;

import com.csgomodel.Sounds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only what is heard when the own player is hit: the game takes the news of it as always. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@WrapOperation(method = "handleDamageEvent(Lnet/minecraft/world/damagesource/DamageSource;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V"))
	private void cshud$hurt(LivingEntity self, SoundEvent sound, float volume, float pitch, Operation<Void> original, DamageSource source) {
		if (!Sounds.hurt(self, sound)) original.call(self, sound, volume, pitch);
	}
}
