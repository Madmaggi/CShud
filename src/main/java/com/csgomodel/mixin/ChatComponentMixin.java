package com.csgomodel.mixin;

import com.csgomodel.ChatLook;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** The one method that both draws the chat and finds what is clicked: only what it draws with is wrapped. */
@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
	@Shadow @Final private List<GuiMessage.Line> trimmedMessages;

	@ModifyVariable(
			method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
			at = @At("HEAD"), argsOnly = true)
	private ChatComponent.ChatGraphicsAccess cshud$look(ChatComponent.ChatGraphicsAccess graphics) {
		return ChatLook.of(graphics, ((ChatComponent) (Object) this).isChatFocused(), trimmedMessages);
	}
}
