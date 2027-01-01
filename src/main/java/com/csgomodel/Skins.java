package com.csgomodel;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who looks like which of the characters: drawn by lot for every run and kept until its end, nobody twice as long as
 * there are enough. Only on this screen; the team is the one the player list names.
 */
final class Skins {
	/** Ready to be drawn. Used by one player after the other: what is drawn is copied out at once. */
	record Worn(CpuSkinner skinner, List<Identifier> textures, @Nullable Eyes eyes) {}

	private static @Nullable ClientLevel level;
	/** Numbers of the skins in the order in which they are given out; the first is the own one. */
	private static List<Integer> order = List.of();
	private static final Map<String, Integer> places = new HashMap<>();

	private static Assets.@Nullable All preparedFor;
	private static final Map<String, Worn> worn = new HashMap<>();

	private Skins() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			try {
				tick(minecraft);
			} catch (Exception e) {
				Safety.fail(Safety.Feature.TEAM, e);
			}
		});
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != level) { // every run is a world of its own
			level = minecraft.level;
			order = List.of();
			places.clear();
		}
		if (level == null || !Dungeon.isInside()) return;
		for (DungeonTexts.Mate mate : DungeonTexts.team()) {
			if (!mate.self() && !places.containsKey(mate.name())) places.put(mate.name(), free());
		}
	}

	/** The first place that nobody of the team as it is now has; those who left before the start do not count. */
	private static int free() {
		Set<Integer> taken = new HashSet<>();
		for (DungeonTexts.Mate mate : DungeonTexts.team()) if (places.containsKey(mate.name())) taken.add(places.get(mate.name()));
		int place = 1;
		while (taken.contains(place)) place++;
		return place;
	}

	/** Whether the player list has named this player in this run. */
	static boolean isMate(String name) {
		return places.containsKey(name);
	}

	static Assets.Skin own(Assets.All assets) {
		return skin(assets, 0);
	}

	static Assets.Skin of(String mate, Assets.All assets) {
		return skin(assets, places.getOrDefault(mate, 0));
	}

	private static Assets.Skin skin(Assets.All assets, int place) {
		int count = assets.skins().size();
		if (order.size() != count) {
			List<Integer> lots = new ArrayList<>();
			for (int i = 0; i < count; i++) lots.add(i);
			Collections.shuffle(lots);
			order = lots;
		}
		return assets.skins().get(order.get(place % count));
	}

	static Worn body(Assets.Skin skin) {
		return worn(skin, skin.body(), "body", skin.eyes());
	}

	static Worn arms(Assets.Skin skin) {
		return worn(skin, skin.arms(), "arms", null);
	}

	private static Worn worn(Assets.Skin skin, Assets.Loaded loaded, String part, @Nullable Eyes eyes) {
		if (preparedFor != Assets.get()) {
			preparedFor = Assets.get();
			worn.clear();
		}
		return worn.computeIfAbsent(skin.name() + part, key -> {
			List<Identifier> textures = Parts.textures(loaded, part, Surface.Look.BODY);
			if (eyes != null) eyes.prepare(loaded, textures);
			return new Worn(new CpuSkinner(loaded.model()), textures, eyes);
		});
	}
}
