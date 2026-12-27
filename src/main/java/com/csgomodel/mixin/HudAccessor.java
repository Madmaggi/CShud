package com.csgomodel.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the text above the hotbar and the title, however they came there. */
@Mixin(Hud.class)
public interface HudAccessor {
	@Accessor("overlayMessageString")
	@Nullable Component cshud$overlayMessage();

	@Accessor("title")
	@Nullable Component cshud$title();

	@Accessor("subtitle")
	@Nullable Component cshud$subtitle();

	@Accessor("titleFadeInTime")
	int cshud$titleFadeIn();

	@Accessor("titleStayTime")
	int cshud$titleStay();

	@Accessor("titleFadeOutTime")
	int cshud$titleFadeOut();
}
