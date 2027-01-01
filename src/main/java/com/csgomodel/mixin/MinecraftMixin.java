package com.csgomodel.mixin;

import com.csgomodel.AttackReader;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Tells attacks from uses. The buttons are only read: what the game does for them, and when, stays as it is. */
@Mixin(value = Minecraft.class, priority = 1)
public abstract class MinecraftMixin {
	@Shadow
	public @Nullable LocalPlayer player;

	@WrapMethod(method = "startAttack()Z")
	private boolean cshud$attack(Operation<Boolean> original) {
		AttackReader.notePress();
		AttackReader.attacking(true);
		try {
			return original.call();
		} finally {
			AttackReader.attacking(false);
		}
	}

	@WrapMethod(method = "continueAttack(Z)V")
	private void cshud$keepAttacking(boolean down, Operation<Void> original) {
		AttackReader.attacking(true);
		try {
			original.call(down);
		} finally {
			AttackReader.attacking(false);
		}
	}

	@WrapMethod(method = "startUseItem()V")
	private void cshud$use(Operation<Void> original) {
		if (player != null) AttackReader.noteUse(player);
		original.call();
	}
}
