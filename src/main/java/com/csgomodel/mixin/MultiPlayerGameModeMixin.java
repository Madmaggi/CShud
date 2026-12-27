package com.csgomodel.mixin;

import com.csgomodel.AttackReader;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Notices when an item was used up into the air: not a click on a chest, and not while it cools down. What is done and sent stays as it is. */
@Mixin(value = MultiPlayerGameMode.class, priority = 1)
public abstract class MultiPlayerGameModeMixin {
	@WrapMethod(method = "useItem(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;")
	private InteractionResult cshud$thrown(Player player, InteractionHand hand, Operation<InteractionResult> original) {
		ItemStack before = player.getItemInHand(hand).copy(); // the last one is gone afterwards
		InteractionResult result = original.call(player, hand);
		if (hand == InteractionHand.MAIN_HAND && result.consumesAction()) AttackReader.noteThrow(player, before);
		return result;
	}
}
