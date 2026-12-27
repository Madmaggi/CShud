package com.csgomodel.mixin;

import com.csgomodel.AttackReader;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only notes that the own arm swings; the swing and what is sent for it stay as they are. */
@Mixin(value = LivingEntity.class, priority = 1)
public abstract class SwingMixin {
	@Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z", at = @At("HEAD"), order = 1)
	private void cshud$noteSwing(InteractionHand hand, SwingAnimation animation, boolean sendToSwingingEntity, CallbackInfoReturnable<Boolean> cir) {
		if (hand == InteractionHand.MAIN_HAND && (Object) this instanceof LocalPlayer player) AttackReader.noteSwing(player);
	}
}
