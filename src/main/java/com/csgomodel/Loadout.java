package com.csgomodel;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which weapon the user wants to see for an item, by the own class. Everything else stays the Minecraft item; for the
 * own player only. What is chosen for a class goes before what is chosen for any, and within each what is chosen for one
 * single item before what is chosen for all with its id.
 */
final class Loadout {
	/**
	 * @param kind null: it stays the Minecraft item
	 * @param left, right whether a click with that button is seen and heard as an attack
	 * @param scope for the AWP: holding the right button looks through its scope
	 * @param finish the paint, for a knife
	 * @param volume of its sounds, in percent
	 * @param size of the arms and the weapon in first person, in percent
	 */
	record Choice(@Nullable Kind kind, boolean left, boolean right, boolean scope, Finish finish, int volume, int size) {
		Choice {
			volume = Math.clamp(volume, 0, USUAL);
			size = Math.clamp(size, LEAST_SIZE, MOST_SIZE);
		}

		Choice(@Nullable Kind kind, boolean left, boolean right) {
			this(kind, left, right, false, Finish.NONE, USUAL, USUAL);
		}

		boolean isKnife() {
			return kind != null && Kind.KNIVES.contains(kind);
		}

		Choice withKind(@Nullable Kind other) {
			return new Choice(other, left, right, scope, finish, volume, size);
		}

		Choice withLeft(boolean on) {
			return new Choice(kind, on, right, scope, finish, volume, size);
		}

		Choice withRight(boolean on) {
			return new Choice(kind, left, on, scope, finish, volume, size);
		}

		Choice withScope(boolean on) {
			return new Choice(kind, left, right, on, finish, volume, size);
		}

		Choice withFinish(Finish other) {
			return new Choice(kind, left, right, scope, other, volume, size);
		}

		Choice withVolume(int percent) {
			return new Choice(kind, left, right, scope, finish, percent, size);
		}

		Choice withSize(int percent) {
			return new Choice(kind, left, right, scope, finish, volume, percent);
		}
	}

	/** By the first letter that the player list has; the first stands for all, and counts outside of dungeons too. */
	enum Role {
		ANY("Everywhere", ""), MAGE("Mage", "M"), BERSERK("Berserk", "B"), ARCHER("Archer", "A"), HEALER("Healer", "H"), TANK("Tank", "T");

		final String title, letter;

		Role(String title, String letter) {
			this.title = title;
			this.letter = letter;
		}

		private static Role of(String letter) {
			for (Role role : values()) if (role.letter.equals(letter)) return role;
			return ANY;
		}
	}

	/** In percent: the volume and the size of a new entry. At the least size a gun covers about as much of the screen as Minecraft's bow and a knife as its sword, so that smaller ones show nothing more. */
	static final int USUAL = 100, LEAST_SIZE = 80, MOST_SIZE = 150;
	private static final String NONE = "NONE", VOLUME = "VOLUME=", SIZE = "SIZE=";
	/** In the files of an older version, which had one knife for all items (see {@link ModConfig}). */
	static final String KNIFE = "KNIFE";
	private static final Map<Role, Map<String, Choice>> choices = new HashMap<>();
	private static Choice last = usual(null);

	private Loadout() {}

	/** What the own class or any has for it; null: nothing. */
	static @Nullable Choice of(ItemStack held, Role role) {
		if (choices.isEmpty()) return null;
		String item = id(held), single = single(held);
		Choice own = get(role, item, single);
		return own != null || role == Role.ANY ? own : get(Role.ANY, item, single);
	}

	private static @Nullable Choice get(Role role, String item, @Nullable String single) {
		Choice one = single == null ? null : get(role, single);
		return one != null ? one : get(role, item);
	}

	/** Each once. */
	static List<Choice> all() {
		return choices.values().stream().flatMap(items -> items.values().stream()).distinct().toList();
	}

	static @Nullable Choice of(ItemStack held) {
		return choices.isEmpty() ? null : of(held, own());
	}

	/** What is set for the item in the own hand; when that was the last one and is thrown, still what was set for it. */
	static Choice inHand(LocalPlayer player) {
		Choice now = of(player.getMainHandItem());
		if (now != null) last = now;
		return last;
	}

	/** For all that are in the list. */
	static void setVolume(int percent) {
		choices.values().forEach(items -> items.replaceAll((item, choice) -> choice.withVolume(percent)));
	}

	/** The own class in this run, or ANY before it is known and outside of dungeons. */
	static Role own() {
		return Dungeon.isInside() ? Role.of(DungeonTexts.ownClass()) : Role.ANY;
	}

	/** Its id in SkyBlock, else that of the Minecraft item. */
	static String id(ItemStack stack) {
		SkyBlockItem item = SkyBlockItem.of(stack);
		return item != null ? item.id() : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** What a new entry is for: only this one item, or all with its id when nothing tells it from them. */
	static String entry(ItemStack stack) {
		String single = single(stack);
		return single == null ? id(stack) : single;
	}

	/** For only this one of them, or null when nothing tells it from the others. */
	static @Nullable String single(ItemStack stack) {
		SkyBlockItem item = SkyBlockItem.of(stack);
		return item == null ? null : item.single();
	}

	static boolean isSingle(String item) {
		return item.indexOf(SkyBlockItem.ONE) >= 0;
	}

	/** Both buttons are on until the user turns one off. */
	static Choice usual(@Nullable Kind kind) {
		return new Choice(kind, true, true);
	}

	/** The Minecraft item of an id, or an empty stack for one of SkyBlock. */
	static ItemStack stack(String item) {
		return item.startsWith("minecraft:") ? BuiltInRegistries.ITEM.getValue(Identifier.parse(item)).getDefaultInstance() : ItemStack.EMPTY;
	}

	static @Nullable Choice get(Role role, String item) {
		return choices.getOrDefault(role, Map.of()).get(item);
	}

	/** Which others have the same item, so that only one of them is used: for any class all those that have their own, for a class the one for any. */
	static List<Role> doubles(Role role, String item) {
		List<Role> others = role == Role.ANY ? List.of(Role.values()).subList(1, Role.values().length) : List.of(Role.ANY);
		return others.stream().filter(other -> get(other, item) != null).toList();
	}

	static List<String> items(Role role) {
		return List.copyOf(choices.getOrDefault(role, Map.of()).keySet());
	}

	/** @param choice null: not in the list any more */
	static void set(Role role, String item, @Nullable Choice choice) {
		if (item.isEmpty() || item.matches(".*[\\s,].*")) return; // would not come back from the file
		if (choice != null) {
			choices.computeIfAbsent(role, key -> new LinkedHashMap<>()).put(item, choice);
			return;
		}
		Map<String, Choice> all = choices.get(role);
		if (all == null) return;
		all.remove(item);
		if (all.isEmpty()) choices.remove(role);
	}

	static void clear() {
		choices.clear();
	}

	/** CLASS ITEM WEAPON BUTTONS, SCOPE for an AWP that has it or the finish of a knife, the volume and the size if they were changed, with commas between them. */
	static String write() {
		StringBuilder text = new StringBuilder();
		for (Role role : Role.values()) {
			for (String item : items(role)) {
				Choice choice = get(role, item);
				text.append(text.isEmpty() ? "" : ", ").append(role).append(' ').append(item).append(' ').append(choice.kind == null ? NONE : choice.kind.name())
						.append(' ').append(choice.left ? choice.right ? "BOTH" : "LEFT" : choice.right ? "RIGHT" : "OFF").append(choice.scope && choice.kind == Kind.AWP ? " SCOPE" : choice.isKnife() && choice.finish != Finish.NONE ? " " + choice.finish.name() : "");
				if (choice.volume != USUAL) text.append(' ').append(VOLUME).append(choice.volume);
				if (choice.size != USUAL) text.append(' ').append(SIZE).append(choice.size);
			}
		}
		return text.toString();
	}

	/** At the start of the game too, when there are no stacks yet. */
	static void read(String text) {
		clear();
		for (String one : text.split("[,\n]")) {
			if (one.isBlank()) continue;
			String[] values = one.strip().split(" +");
			try {
				String item = values[1];
				boolean scope = false;
				Finish finish = Finish.NONE;
				int volume = USUAL, size = USUAL;
				for (int i = 4; i < values.length; i++) {
					if (values[i].equals("SCOPE")) scope = true;
					else if (values[i].startsWith(VOLUME)) volume = Integer.parseInt(values[i].substring(VOLUME.length()));
					else if (values[i].startsWith(SIZE)) size = Integer.parseInt(values[i].substring(SIZE.length()));
					else finish = Finish.valueOf(values[i]);
				}
				Kind kind = values[2].equals(NONE) ? null : values[2].equals(KNIFE) ? Kind.KARAMBIT : Kind.valueOf(values[2]);
				if (get(Role.valueOf(values[0]), item) != null) CsgoModelClient.LOGGER.warn("[cshud] itemswapper.txt: {} is there more than once for {}, the last one is used", item, values[0]);
				set(Role.valueOf(values[0]), item, values.length < 4 // as written before the buttons could be chosen
						? usual(kind)
						: switch (values[3]) {
							case "BOTH" -> new Choice(kind, true, true, scope, finish, volume, size);
							case "LEFT" -> new Choice(kind, true, false, scope, finish, volume, size);
							case "RIGHT" -> new Choice(kind, false, true, scope, finish, volume, size);
							case "OFF" -> new Choice(kind, false, false, scope, finish, volume, size);
							default -> throw new IllegalArgumentException(values[3]);
						});
			} catch (RuntimeException e) {
				CsgoModelClient.LOGGER.warn("[cshud] itemswapper.txt: \"{}\" is not understood", one.strip());
			}
		}
	}
}
