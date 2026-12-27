package com.csgomodel;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

/** The arrows left, as SkyBlock writes them on the arrow it puts into the inventory: into the last slot of the hotbar while a bow is in the hand. */
final class Quiver {
	private static final Pattern LEFT = Pattern.compile("\\barrows remaining\\W+([\\d,]{1,9})", Pattern.CASE_INSENSITIVE);
	private static final int[] SLOTS = {8, 9};

	private Quiver() {}

	/** For the recorder: the number, or what is there instead. */
	static String details(Inventory inventory) {
		String arrows = arrows(inventory);
		if (arrows != null) return arrows + " left";
		StringBuilder text = new StringBuilder("no number");
		for (int slot : SLOTS) {
			ItemStack stack = inventory.getItem(slot);
			ItemLore lore = stack.get(DataComponents.LORE);
			text.append("; slot ").append(slot + 1).append(": ").append(stack.getItem()).append(" with ").append(lore == null ? 0 : lore.lines().size()).append(" lines");
		}
		return text.toString();
	}

	/** The number as it is written there, or null. */
	static @Nullable String arrows(Inventory inventory) {
		for (int slot : SLOTS) {
			String arrows = arrows(inventory.getItem(slot));
			if (arrows != null) return arrows;
		}
		return null;
	}

	private static @Nullable String arrows(ItemStack stack) {
		for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
			Matcher matcher = LEFT.matcher(ChatFormatting.stripFormatting(line.getString()).strip());
			if (matcher.find()) return matcher.group(1);
		}
		return null;
	}
}
