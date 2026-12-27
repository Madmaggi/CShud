package com.csgomodel;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which SkyBlock item a stack is, from what the server puts on it: its own id in the custom data, rarity and kind in
 * the last line of the description. Only read. The name is not used: reforges, stars and languages change it.
 *
 * @param id     such as HYPERION or TERMINATOR; the ones bought with stars have STARRED_ in front, which is left out
 * @param rarity such as LEGENDARY, or empty when the description does not say
 * @param type   such as SWORD, BOW or DUNGEON ITEM without the DUNGEON, or empty
 * @param single the id with the number that only this one item has (its uuid), or null when it has none, as things that stack
 */
record SkyBlockItem(String id, String rarity, String type, @Nullable String single) {
	/** Between the id and the number; not in any id, and no comment in the files. */
	static final char ONE = '@';
	private static final Pattern NUMBER = Pattern.compile("[0-9a-fA-F-]{8,40}");
	/** A recombobulated item has an obfuscated letter on both sides. */
	private static final Pattern KIND = Pattern.compile("^(?:\\w )?(?:SHINY )?(VERY SPECIAL|SPECIAL|ULTIMATE|DIVINE|MYTHIC|LEGENDARY|EPIC|RARE|UNCOMMON|COMMON|SUPREME|ADMIN)"
			+ "(?: DUNGEON)?(?: ([A-Z][A-Z '-]*?))?(?: \\w)?$");
	private static final String STARRED = "STARRED_";
	private static final int MOST_KNOWN = 256;
	/** Copying the data of an item is slow, and the same item is asked for every frame. Render and client thread are the same. */
	private static final Map<CustomData, Optional<SkyBlockItem>> known = new IdentityHashMap<>();

	/** Null for everything that is not an item of SkyBlock. */
	static @Nullable SkyBlockItem of(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		Optional<SkyBlockItem> found = known.get(data);
		if (found == null) {
			found = Optional.ofNullable(read(data, stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY)));
			if (known.size() >= MOST_KNOWN) known.clear();
			known.put(data, found);
		}
		return found.orElse(null);
	}

	private static @Nullable SkyBlockItem read(CustomData data, ItemLore lore) {
		CompoundTag tag = data.copyTag();
		String id = tag.getStringOr("id", ""), number = tag.getStringOr("uuid", "");
		if (id.isEmpty()) return null;
		if (id.startsWith(STARRED)) id = id.substring(STARRED.length());
		String single = NUMBER.matcher(number).matches() ? id + ONE + number : null;
		List<Component> lines = lore.lines();
		for (int i = lines.size() - 1; i >= 0; i--) {
			Matcher matcher = KIND.matcher(ChatFormatting.stripFormatting(lines.get(i).getString()).strip());
			if (matcher.matches()) return new SkyBlockItem(id, matcher.group(1), matcher.group(2) == null ? "" : matcher.group(2), single);
		}
		return new SkyBlockItem(id, "", "", single);
	}
}
