package com.csgomodel.mixin;

import com.csgomodel.AttackReader;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only notes that the own arm swings; the swing and what is sent for it stay as they are. */
@Mixin(value = LocalPlayer.class, priority = 1)
public abstract class LocalPlayerMixin {
	@Inject(method = "swing(Lnet/minecraft/world/InteractionHand;)V", at = @At("HEAD"), order = 1)
	private void cshud$noteSwing(InteractionHand hand, CallbackInfo ci) {
		if (hand == InteractionHand.MAIN_HAND) AttackReader.noteSwing((LocalPlayer) (Object) this);
	}
}
