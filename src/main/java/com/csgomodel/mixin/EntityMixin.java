package com.csgomodel.mixin;

import com.csgomodel.Sounds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The sound of the own player's steps, which the game makes on this side only. When and on what a step falls stays the
 * game's decision; everyone else's steps, swimming and anything the server sends are left alone.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
	@Inject(method = "playStepSound(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V", at = @At("HEAD"), cancellable = true)
	private void cshud$step(BlockPos pos, BlockState state, CallbackInfo ci) {
		if (Sounds.step((Entity) (Object) this, state)) ci.cancel();
	}

	/** On something thin such as a carpet the game also plays the block below. */
	@Inject(method = "playCombinationStepSounds(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V", at = @At("HEAD"), cancellable = true)
	private void cshud$stepOnTwo(BlockState upper, BlockState lower, CallbackInfo ci) {
		if (Sounds.step((Entity) (Object) this, upper)) ci.cancel();
	}
}
