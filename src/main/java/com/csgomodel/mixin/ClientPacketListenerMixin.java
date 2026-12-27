package com.csgomodel.mixin;

import com.csgomodel.ActionBar;
import com.csgomodel.Arrows;
import com.csgomodel.BossTimers;
import com.csgomodel.DragonAlert;
import com.csgomodel.DungeonTexts;
import com.csgomodel.MateSteps;
import com.csgomodel.ServerPace;
import com.csgomodel.SevenRecorder;
import com.csgomodel.Sounds;
import com.csgomodel.Terminals;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only reads the text for above the hotbar (it can come in two ways) and the server's chat lines when they arrive, and how fast it answers. Nothing
 * received or sent is changed; the arrows of the own Terminator are heard as shots of the gun
 * instead, and the steps of the team and the own player being hit as CS2's.
 */
@Mixin(value = ClientPacketListener.class, priority = 1)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handleSystemChat(Lnet/minecraft/network/protocol/game/ClientboundSystemChatPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readOverlay(ClientboundSystemChatPacket packet, CallbackInfo ci) {
		if (packet.overlay()) ActionBar.read(packet.content());
		else DungeonTexts.readChat(packet.content());
	}

	/** Only what is heard here: the game takes the packet as always. */
	@WrapOperation(method = "handleSoundEvent(Lnet/minecraft/network/protocol/game/ClientboundSoundPacket;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;playSeededSound(Lnet/minecraft/world/entity/Entity;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V"))
	private void cshud$otherSound(ClientLevel level, Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed, Operation<Void> original) {
		DungeonTexts.onFloor7(() -> {
			BossTimers.sound(sound.value(), volume, pitch);
			SevenRecorder.sound(sound.value(), volume, pitch);
		});
		if (!Sounds.arrow(x, y, z, sound.value()) && !Arrows.isSilent(x, y, z, sound.value()) && !Sounds.hurt(x, y, z, sound.value()) && !MateSteps.replace(x, y, z, sound.value(), source)) original.call(level, except, x, y, z, sound, source, volume, pitch, seed);
	}

	@Inject(method = "setActionBarText(Lnet/minecraft/network/protocol/game/ClientboundSetActionBarTextPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readActionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
		ActionBar.read(packet.text());
	}

	/** Read before the game takes it as always. */
	@Inject(method = "setTitleText(Lnet/minecraft/network/protocol/game/ClientboundSetTitleTextPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readTitle(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
		DungeonTexts.onFloor7(() -> {
			SevenRecorder.title("TITLE", packet.text());
			BossTimers.title(packet.text());
			Terminals.title(packet.text());
		});
	}

	@Inject(method = "setSubtitleText(Lnet/minecraft/network/protocol/game/ClientboundSetSubtitleTextPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readSubtitle(ClientboundSetSubtitleTextPacket packet, CallbackInfo ci) {
		DungeonTexts.onFloor7(() -> {
			SevenRecorder.title("SUBTITLE", packet.text());
			Terminals.title(packet.text());
		});
	}

	@Inject(method = "setTitlesAnimation(Lnet/minecraft/network/protocol/game/ClientboundSetTitlesAnimationPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readTitleTimes(ClientboundSetTitlesAnimationPacket packet, CallbackInfo ci) {
		DungeonTexts.onFloor7(() -> SevenRecorder.times("fade in " + packet.getFadeIn() + ", stays " + packet.getStay() + ", fade out " + packet.getFadeOut()));
	}

	@Inject(method = "handleTitlesClear(Lnet/minecraft/network/protocol/game/ClientboundClearTitlesPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readTitleEnd(ClientboundClearTitlesPacket packet, CallbackInfo ci) {
		DungeonTexts.onFloor7(() -> SevenRecorder.times("taken away"));
	}

	/** The flames where a dragon is coming; the game draws them as always. */
	@Inject(method = "handleParticleEvent(Lnet/minecraft/network/protocol/game/ClientboundLevelParticlesPacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readFlames(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().isSameThread()) DungeonTexts.onFloor7(() -> DragonAlert.particles(packet));
	}

	/** The game takes it twice: as it arrives, and then on its own thread. */
	@Inject(method = "handleSetTime(Lnet/minecraft/network/protocol/game/ClientboundSetTimePacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
		if (!Minecraft.getInstance().isSameThread()) ServerPace.time(packet.gameTime());
	}

	/** The answer to what the game or another mod has asked; this mod does not. */
	@Inject(method = "handlePongResponse(Lnet/minecraft/network/protocol/ping/ClientboundPongResponsePacket;)V", at = @At("HEAD"), order = 1)
	private void cshud$readPong(ClientboundPongResponsePacket packet, CallbackInfo ci) {
		ServerPace.pong(packet.time());
	}
}
