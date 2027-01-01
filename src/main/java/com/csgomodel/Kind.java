package com.csgomodel;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Which of CS2's weapons is shown for an item. For the own player it is what is in the list of
 * {@link Loadout}. For the others of the team, who have no list, some items of SkyBlock have one of their own, told by
 * their id and the class in the run; all other swords are the karambit, all other bows the AK-47, and what is thrown is a grenade.
 */
enum Kind {
	KARAMBIT("Karambit", false, "karambit", "knife", "knife_karambit", "draw_karambit", "idle1_karambit", "light_miss1_karambit", "light_miss2_karambit"),
	BUTTERFLY("Butterfly Knife", false, "butterfly", "butterfly", "knife_butterfly", "draw_butterfly", "idle1_butterfly", "light_miss1_butterfly", "light_miss2_butterfly"),
	AK("AK-47", true, "ak47", "gun", "ak47", "draw_ak", "idle_ak", "shoot1_ak"),
	AWP("AWP", true, "awp", "awp", "awp", "draw_awp", "idle_awp", "shoot1_awp"),
	GLOCK("Glock-18", true, "glock18", "glock", "glock18", "draw_glock", "idle_glock", "shoot1_glock"),
	DEAGLE("Desert Eagle", true, "deagle", "deagle", "deagle", "draw_deagle", "idle_deagle", "shoot1_deagle"),
	M4A4("M4A4", true, "m4a4", "m4a4", "m4a4", "draw_m4a4", "idle_m4a4", "shoot1_m4a4"),
	MP9("MP9", true, "mp9", "mp9", "mp9", "draw_mp9", "idle_mp9", "shoot1_mp9"),
	TASER("Zeus x27", true, "taser", "taser", "taser", "draw_taser", "idle_taser", "shoot1_taser"),
	/** Its attack is planting it. */
	C4("C4 Explosive", false, "c4", "c4", "c4", "draw_c4", "idle_c4", "plant_c4"),
	SMOKE("Smoke Grenade", false, "smoke", null, "smokegrenade", "draw_smoke", "idle_smoke", "throw_overhand_smoke"),
	FLASHBANG("Flashbang", false, "flashbang", null, "flashbang", "draw_flashbang", "idle_flashbang", "throw_overhand_flashbang"),
	HE("HE Grenade", false, "hegrenade", null, "hegrenade", "draw_hegrenade", "idle_hegrenade", "throw_overhand_hegrenade"),
	BOWIE("Bowie Knife", "bowie"),
	PUSH("Shadow Daggers", "push"),
	SKELETON("Skeleton Knife", "skeleton"),
	KUKRI("Kukri Knife", "kukri"),
	TALON("Talon Knife", "talon");

	/** One entry in the list of weapons; which of them, and its {@link Finish}, is chosen for each item. */
	static final List<Kind> KNIVES = List.of(KARAMBIT, BUTTERFLY, BOWIE, PUSH, SKELETON, KUKRI, TALON);

	/** These open a menu, whatever Minecraft item they are. */
	private static final Set<String> NOT_THROWN = Set.of("SPIRIT_LEAP", "INFINITE_SPIRIT_LEAP");

	/** As CS2 calls it. */
	final String title;
	/** Held with both hands; its attack is a shot and not a swing. */
	final boolean gun;
	/** A grenade: its attack is a throw. */
	final boolean thrown;
	/** Folder of the model, picture for the HUD (null: the Minecraft item, to tell a pearl from a potion), and the name of the weapon's own bones in the model of the arms. */
	final String model;
	final @Nullable String picture;
	final String bones;
	final String draw, idle;
	/** One for each attack in turn. */
	final List<String> attacks;

	Kind(String title, boolean gun, String model, @Nullable String picture, String bones, String draw, String idle, String... attacks) {
		this.title = title;
		this.gun = gun;
		this.model = model;
		this.picture = picture;
		this.bones = bones;
		this.draw = draw;
		this.idle = idle;
		this.attacks = List.of(attacks);
		thrown = attacks[0].startsWith("throw");
	}

	Kind(String title, String knife) {
		this(title, false, knife, knife, "knife_" + knife, "draw_" + knife, "idle1_" + knife, "light_miss1_" + knife, "light_miss2_" + knife);
	}

	/** Held in one hand, seen from outside. */
	boolean isPistol() {
		return this == GLOCK || this == DEAGLE || this == TASER;
	}

	/** Goes on shooting while the button is held in CS2. */
	boolean isAutomatic() {
		return this == AK || this == M4A4 || this == MP9;
	}

	/** Seconds from one shot to the next while it goes on shooting: m_flCycleTime of CS2's weapons.vdata. */
	float cycle() {
		return this == MP9 ? 0.07F : this == M4A4 ? 0.09F : 0.1F;
	}

	/** Nothing else fits into the other hand. */
	boolean needsBothHands() {
		return gun || this == C4 || this == PUSH;
	}

	/** For the own player: only what is in the list of {@link Loadout}. Null: it stays the Minecraft item. */
	static @Nullable Kind of(ItemStack held) {
		Loadout.Choice choice = held.isEmpty() ? null : Loadout.of(held);
		return choice != null && choice.kind() != null && Assets.has(choice.kind()) ? choice.kind() : null;
	}

	/** For the others of the team. @param mage the class of whoever holds it */
	static @Nullable Kind of(ItemStack held, boolean mage) {
		if (held.isEmpty()) return null;
		SkyBlockItem item = SkyBlockItem.of(held);
		Kind own = item == null ? null : switch (item.id()) {
			case "HYPERION" -> mage ? AWP : BUTTERFLY;
			case "DARK_CLAYMORE" -> mage ? AWP : null;
			case "TERMINATOR" -> AK;
			case "LAST_BREATH" -> GLOCK; // made better with Livid's fragments it is STARRED_LAST_BREATH, see SkyBlockItem
			case "SKYBLOCK_MENU" -> C4;
			default -> null;
		};
		if (own != null && Assets.has(own)) return own;
		if (isBow(held)) return AK;
		if (held.is(ItemTags.SWORDS)) return KARAMBIT;
		Kind grenade = grenade(held.getItem());
		return grenade == null || !Assets.has(grenade) || item != null && NOT_THROWN.contains(item.id()) ? null : grenade;
	}

	/** What is seen in the main hand: a grenade until the end of the throw, even if it was the last one. */
	static @Nullable Kind inHand(LocalPlayer player) {
		ItemStack held = player.getMainHandItem();
		return held.isEmpty() ? AttackReader.throwing(player) : of(held);
	}

	/** Whether using it throws it. */
	static boolean isThrown(ItemStack held) {
		return grenade(held.getItem()) != null;
	}

	/** A bow, or something that is thrown. */
	static boolean needsUse(Item item) {
		return item instanceof BowItem || item instanceof CrossbowItem || grenade(item) != null;
	}

	private static @Nullable Kind grenade(Item item) {
		if (item instanceof EnderpearlItem) return HE;
		if (item instanceof SnowballItem) return FLASHBANG;
		return item instanceof EggItem || item instanceof ThrowablePotionItem || item instanceof ExperienceBottleItem ? SMOKE : null;
	}

	static boolean isBow(ItemStack held) {
		return held.getItem() instanceof BowItem || held.getItem() instanceof CrossbowItem;
	}

	/** Shoots at the click, not when it is let go. */
	static boolean isTerminator(ItemStack held) {
		SkyBlockItem item = SkyBlockItem.of(held);
		return item != null && item.id().equals("TERMINATOR");
	}
}
