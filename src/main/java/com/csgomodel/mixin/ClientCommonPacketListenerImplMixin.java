package com.csgomodel.mixin;

import com.csgomodel.ServerPace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only counts the pings of the server as they arrive. The game answers them itself, as ever; nothing is sent or changed here. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientCommonPacketListenerImplMixin {
	/** The game takes it twice: as it arrives, and then on its own thread. */
	@Inject(method = "handlePing(Lnet/minecraft/network/protocol/common/ClientboundPingPacket;)V", at = @At("HEAD"))
	private void cshud$countPing(ClientboundPingPacket packet, CallbackInfo ci) {
		if (!Minecraft.getInstance().isSameThread() && packet.getId() != 0) ServerPace.pinged();
	}
}
