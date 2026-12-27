package com.csgomodel.mixin;

import com.csgomodel.Sounds;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Lets the game find this mod's own steps, which are not in a resource pack, among its short sounds: it can play far more
 * of these at once than of streamed ones. The game's sounds are left alone.
 */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {
	@Shadow
	@Final
	private Map<Identifier, CompletableFuture<SoundBuffer>> cache;

	@Inject(method = "getCompleteBuffer(Lnet/minecraft/resources/Identifier;)Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"))
	private void cshud$ownSteps(Identifier location, CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
		if (cache.containsKey(location)) return;
		SoundBuffer own = Sounds.shortSound(location);
		if (own != null) cache.put(location, CompletableFuture.completedFuture(own));
	}
}
