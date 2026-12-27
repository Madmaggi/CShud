package com.csgomodel.mixin;

import com.csgomodel.ChatLook;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only the looks of the open chat: the bar behind the line to type in, and where that line starts and ends. */
@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Shadow protected EditBox input;

	@Inject(method = "init", at = @At("TAIL"))
	private void cshud$place(CallbackInfo ci) {
		ChatLook.place(input);
	}

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
	private void cshud$box(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color, Operation<Void> original) {
		if (!ChatLook.box(graphics, input, ((ChatScreen) (Object) this).height)) original.call(graphics, x0, y0, x1, y1, color);
	}
}
