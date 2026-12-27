package com.csgomodel;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which SkyBlock pet is out, also from before the dungeon: from the chat, the player list, and the menus the player opens
 * for pets and loadouts. Only read. Not known after the start of the game until one of them has told.
 */
final class Pet {
	private static final String LEVEL = "\\[(?:Lvl|Lv|Level)\\.? ?(\\d+)]\\s*";
	private static final Pattern OUT = Pattern.compile("^(?:You summoned your|Autopet equipped your) " + LEVEL + "(.+?)!(?:\\W.*)?$", Pattern.CASE_INSENSITIVE);
	private static final Pattern AWAY = Pattern.compile("^You despawned your .+$", Pattern.CASE_INSENSITIVE), LOADOUT = Pattern.compile("^You equipped (.+?)\\W?$", Pattern.CASE_INSENSITIVE);
	private static final Pattern LISTED = Pattern.compile("^" + LEVEL + "(.+)$", Pattern.CASE_INSENSITIVE), IN_MENU = Pattern.compile("^.{0,3}?" + LEVEL + "(.+)$", Pattern.CASE_INSENSITIVE); // a star can be in front
	private static final Pattern IN_LOADOUT = Pattern.compile("^Pet: (?:" + LEVEL + ")?(.+)$", Pattern.CASE_INSENSITIVE);
	private static final Pattern PETS = Pattern.compile("^(?:\\(\\d+/\\d+\\) )?Pets$"), LOADOUTS = Pattern.compile("^(?:\\(\\d+/\\d+\\) )?Loadouts$");
	private static final String NONE = "No pet selected", OUT_NOW = "Click to despawn!";
	/** Where the menu of the loadouts has the pet that is out. */
	private static final int PET_SLOT = 21;
	private static final int LOOK_TICKS = 10;
	/** The player list is behind the chat by some seconds. */
	private static final long LIST_LATE = 5_000_000_000L, MENU_LATE = 1_000_000_000L;

	/** @param level 0 when not known; color: 0 when not known, else the one of its rarity */
	record Shown(String name, int level, int color) {}

	private static final Shown AWAY_NOW = new Shown("", 0, 0);
	/** Its name is empty for none. Null when not known. */
	private static @Nullable Shown current;
	private static long told, said;
	private static final Map<String, Shown> loadouts = new HashMap<>();
	private static int untilLook;

	private Pet() {}

	static boolean isPhoenix() {
		return current != null && current.name.startsWith("Phoenix");
	}

	/** What is out now, or null when nothing is or it is not known. */
	static @Nullable Shown shown() {
		return current == null || current.name.isEmpty() ? null : current;
	}

	/** It has just saved the player. */
	static void isOut(String name) {
		isOut(current != null && current.name.startsWith(name) ? current : new Shown(name, 0, 0));
	}

	private static void isOut(Shown pet) {
		current = pet;
		told = System.nanoTime();
	}

	/** Its level and name are the first two groups. */
	private static Shown of(Matcher matcher, Component text) {
		String name = matcher.group(2).strip();
		return new Shown(name, matcher.group(1) == null ? 0 : Integer.parseInt(matcher.group(1)), Words.colour(text, name, 0));
	}

	/** A line of the chat, wherever the player is. */
	static void read(Component message) {
		String line = plain(message);
		Matcher matcher;
		if ((matcher = OUT.matcher(line)).matches()) isOut(of(matcher, message));
		else if (AWAY.matcher(line).matches()) isOut(AWAY_NOW);
		else if ((matcher = LOADOUT.matcher(line)).matches() && loadouts.containsKey(matcher.group(1))) isOut(loadouts.get(matcher.group(1)));
		else return;
		said = System.nanoTime();
	}

	static void tick(Minecraft minecraft) {
		if (minecraft.player == null || --untilLook > 0) return;
		untilLook = LOOK_TICKS;
		if (System.nanoTime() - said < MENU_LATE) return; // a menu can still have the one before
		if (minecraft.gui.screen() instanceof AbstractContainerScreen<?> container) {
			String title = plain(container.getTitle());
			if (PETS.matcher(title).matches()) pets(container.getMenu().slots);
			else if (LOADOUTS.matcher(title).matches()) loadouts(container.getMenu().slots);
			return;
		}
		if (System.nanoTime() - told < LIST_LATE) return;
		for (PlayerInfo entry : minecraft.player.connection.getListedOnlinePlayers()) {
			if (entry.getTabListDisplayName() == null) continue;
			String line = plain(entry.getTabListDisplayName());
			Matcher matcher = LISTED.matcher(line);
			if (matcher.matches()) current = of(matcher, entry.getTabListDisplayName());
			else if (line.equalsIgnoreCase(NONE)) current = AWAY_NOW;
		}
	}

	private static void pets(List<Slot> slots) {
		for (Slot slot : slots) {
			if (slot.container instanceof Inventory) continue;
			ItemStack stack = slot.getItem();
			for (Component line : lore(stack)) {
				if (!plain(line).equals(OUT_NOW)) continue;
				Matcher matcher = IN_MENU.matcher(plain(stack.getHoverName()));
				if (matcher.matches()) isOut(of(matcher, stack.getHoverName()));
			}
		}
	}

	private static void loadouts(List<Slot> slots) {
		for (Slot slot : slots) {
			if (slot.container instanceof Inventory) continue;
			String name = plain(slot.getItem().getHoverName());
			if (slot.index == PET_SLOT) {
				Matcher matcher = LISTED.matcher(name);
				if (matcher.matches()) isOut(of(matcher, slot.getItem().getHoverName()));
				continue;
			}
			for (Component line : lore(slot.getItem())) {
				Matcher matcher = IN_LOADOUT.matcher(plain(line));
				if (matcher.matches()) loadouts.put(name, matcher.group(2).equalsIgnoreCase("None") ? AWAY_NOW : of(matcher, line));
			}
		}
	}

	private static List<Component> lore(ItemStack stack) {
		return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
	}

	private static String plain(Component text) {
		return ChatFormatting.stripFormatting(text.getString()).strip();
	}

	/** For the recorder and the tests. */
	static String details() {
		return current == null ? "not known" : current.name.isEmpty() ? "none" : current.name;
	}
}
