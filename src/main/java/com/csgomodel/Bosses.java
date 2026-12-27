package com.csgomodel;

import com.csgomodel.mixin.BossHealthOverlayAccessor;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.google.common.collect.ImmutableMultimap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The bosses of the floor for the enemy side of the bar at the top. Health is what the game's boss bars show, and
 * nothing is known about a boss before its bar was seen. Bosses can come back (Bonzo does): a new or filled bar
 * makes one alive again, unless the chat has said that the fight is over.
 */
final class Bosses {
	/** A boss of the floor. */
	static final class Boss {
		private final Kind kind;
		private @Nullable Float health;
		private boolean dead, over, alive;

		private Boss(Kind kind) {
			this.kind = kind;
		}

		Kind kind() {
			return kind;
		}

		/** Share left when its bar was last seen, or null before that. */
		@Nullable Float health() {
			return health;
		}

		boolean dead() {
			return dead;
		}

		@Override public String toString() {
			return kind + (dead ? "+" : "") + (health == null ? "" : String.format(Locale.ROOT, " %.2f", health));
		}
	}

	/** In the order of a run. The heads are those of SkyBlock's own items and mobs, loaded by the game like any player head. */
	enum Kind {
		WATCHER("Watcher", "5662b6fb4b8b586dc4cdf803b0444d9b41d245cdf668dab38fa6c064afe8e461"),
		BONZO("Bonzo", "12716ecbf5b8da00b05f316ec6af61e8bd02805b21eb8e440151468dc656549c"),
		SCARF("Scarf", "7de7bbbdf22bfe17980d4e20687e386f11d59ee1db6f8b4762391b79a5ac532d"),
		PROFESSOR("Professor", "9971cee8b833a62fc2a612f3503437fdf93cad692d216b8cf90bbb0538c47dd8"),
		THORN("Thorn", "8b6a72138d69fbbd2fea3fa251cabd87152e4f1c97e5f986bf685571db3cc0"),
		LIVID("Livid", "c1007c5b7114abec734206d4fc613da4f3a0e99f71ff949cedadc99079135a0b"),
		SADAN("Sadan", "fa06cb0c471c1c9bc169af270cd466ea701946776056e472ecdaeb49f0f4a4dc"),
		// the four withers look alike: each has the helmet of its own armour
		MAXOR("Maxor", "dbfb0ed5959190d415e726a15f2984007a67a5fd4ea5671d0d676f9f641b5bac"),
		STORM("Storm", "f83159c5bb7d80454d2d646b15774b7116aabcb3af5b6777a27573fc45f7854f"),
		GOLDOR("Goldor", "d4923e28a187fe6af2278b7394ef253a96331fa2dc0731879c780bfee244228a"),
		NECRON("Necron", "2bbb2fa7a6ca087280ea0cb564b41ef1ae404a19f7a8128d3d28c519a85e063f");

		private final String shown;
		private final String head;
		private @Nullable CompletableFuture<Optional<PlayerSkin>> skin;

		Kind(String shown, String head) {
			this.shown = shown;
			this.head = head;
		}

		/** A texture laid out like a player's skin, or null while it is loading. */
		@Nullable Identifier face() {
			if (skin == null) {
				String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + head + "\"}}}";
				Property textures = new Property("textures", Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
				UUID id = UUID.nameUUIDFromBytes(head.getBytes(StandardCharsets.UTF_8));
				skin = Minecraft.getInstance().getSkinManager().get(new GameProfile(id, "", new PropertyMap(ImmutableMultimap.of("textures", textures))));
			}
			if (!skin.isDone() || skin.isCompletedExceptionally()) return null;
			return skin.join().map(found -> found.body().texturePath()).orElse(null);
		}
	}

	/** A bar this empty that goes away was the end of its boss. */
	private static final float NEARLY_NOTHING = 0.01F;

	private static List<Boss> bosses = new ArrayList<>();
	private static @Nullable String floor;
	/** Whether the bar of the floor's first boss was there. It stays so: between two bosses there is no bar. */
	private static boolean begun;
	/** On M7: the Wither King has greeted the team, and since when the dragons are there instead of the bosses; 0: not yet. */
	private static boolean king;
	private static long dragonsSince;

	private Bosses() {}

	static void clear() {
		bosses = new ArrayList<>();
		floor = null;
		king = false;
		dragonsSince = 0L;
	}

	static void newRun() {
		begun = king = false;
		dragonsSince = 0L;
	}

	static List<Boss> all() {
		return bosses;
	}

	static void tick(Minecraft minecraft) {
		if (!Dungeon.isInside()) {
			if (!bosses.isEmpty()) clear();
			return;
		}
		String now = Dungeon.floor();
		if (now != null && !now.equals(floor)) {
			floor = now;
			for (Kind kind : of(now)) find(kind);
		}
		boolean[] seen = new boolean[Kind.values().length];
		int latest = -1;
		for (LerpingBossEvent bar : ((BossHealthOverlayAccessor) minecraft.gui.hud.getBossOverlay()).cshud$events().values()) {
			Kind kind = named(bar.getName().getString());
			if (kind == null) continue;
			Boss boss = find(kind);
			seen[kind.ordinal()] = true;
			if (kind == first()) begun = true;
			if (boss.over) continue;
			boss.health = Math.clamp(bar.getProgress(), 0F, 1F);
			boss.alive |= boss.health > NEARLY_NOTHING;
			boss.dead = boss.alive && boss.health <= 0F; // it is empty as well when one has just come
			if (!boss.dead) latest = Math.max(latest, kind.ordinal());
		}
		for (Boss boss : bosses) { // one after the other: the next one only comes when the last is gone
			if (seen[boss.kind.ordinal()] || boss.dead) continue;
			if (boss.kind.ordinal() < latest || boss.alive && boss.health <= NEARLY_NOTHING) boss.dead = true;
		}
		for (Boss boss : bosses) if (boss.dead && boss.alive) Splits.killed(boss.kind); // not when that was missed
		if (!isDragonTime()) dragonsSince = 0L;
		else if (dragonsSince == 0L) dragonsSince = System.nanoTime();
	}

	/** The Wither King has spoken on M7; or that was missed, and the first of his dragons is there. */
	private static boolean isDragonTime() {
		return "M7".equals(floor) && (king || Splits.isAtDragons() || Dragons.haveCome());
	}

	/** When the dragons took the place of the bosses (System.nanoTime), or 0. */
	static long dragonsSince() {
		return dragonsSince;
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isWatcherDone(line)) {
			end(Kind.WATCHER);
		} else if (begun && Words.isKing(line)) {
			king = true;
		} else if (Words.isWon(line)) {
			for (Kind kind : Kind.values()) if (Words.has(line, kind.shown.toLowerCase(Locale.ROOT))) end(kind);
		}
	}

	/**
	 * Whether the fight with the floor's boss has begun, which is when the rooms are over. What the bosses say is no sign
	 * of it: the Watcher sends out copies of those of lower floors, and they speak as well, but have no bar.
	 */
	static boolean haveBegun() {
		return begun;
	}

	/** Whether its bar is there and not empty. */
	static boolean isFighting(Kind kind) {
		return bosses.stream().anyMatch(boss -> boss.kind == kind && boss.alive && !boss.dead);
	}

	static boolean isOver(Kind kind) {
		return bosses.stream().anyMatch(boss -> boss.kind == kind && boss.dead);
	}

	/** Share left; 1 when that is not known. */
	static float health(Kind kind) {
		for (Boss boss : bosses) if (boss.kind == kind && boss.health != null) return boss.health;
		return 1F;
	}

	/** The boss that comes first after the Watcher: Maxor on floor 7. */
	private static @Nullable Kind first() {
		List<Kind> kinds = floor == null ? List.of() : of(floor);
		return kinds.size() < 2 ? null : kinds.get(1);
	}

	/** Whether the floor's first boss says this line. */
	static boolean isFirst(String line) {
		Kind first = first();
		return first != null && Words.says(line, first.shown) != null;
	}

	/** How much of the Watcher's bar is gone, which it loses with each of its mobs; null before the bar was seen. */
	static @Nullable Float watcherDone() {
		for (Boss boss : bosses) {
			if (boss.kind == Kind.WATCHER) return boss.dead ? Float.valueOf(1F) : boss.health == null ? null : Float.valueOf(1F - boss.health);
		}
		return null;
	}

	private static void end(Kind kind) {
		Boss boss = find(kind);
		boss.dead = boss.over = true;
	}

	private static List<Kind> of(String floor) {
		return switch (floor) {
			case "E" -> List.of(Kind.WATCHER);
			case "F1", "M1" -> List.of(Kind.WATCHER, Kind.BONZO);
			case "F2", "M2" -> List.of(Kind.WATCHER, Kind.SCARF);
			case "F3", "M3" -> List.of(Kind.WATCHER, Kind.PROFESSOR);
			case "F4", "M4" -> List.of(Kind.WATCHER, Kind.THORN);
			case "F5", "M5" -> List.of(Kind.WATCHER, Kind.LIVID);
			case "F6", "M6" -> List.of(Kind.WATCHER, Kind.SADAN);
			case "F7" -> List.of(Kind.WATCHER, Kind.MAXOR, Kind.STORM, Kind.GOLDOR, Kind.NECRON);
			case "M7" -> List.of(Kind.WATCHER, Kind.MAXOR, Kind.STORM, Kind.GOLDOR, Kind.NECRON); // the Wither King has no place: the dragons come instead of all of them
			default -> List.of();
		};
	}

	private static @Nullable Kind named(String bar) {
		String plain = ChatFormatting.stripFormatting(bar);
		for (Kind kind : Kind.values()) if (plain.contains(kind.shown)) return kind;
		return null;
	}

	/** Adds it in its place when the floor was not known to have it. */
	private static Boss find(Kind kind) {
		int at = 0;
		for (Boss boss : bosses) {
			if (boss.kind == kind) return boss;
			if (boss.kind.ordinal() < kind.ordinal()) at++;
		}
		Boss added = new Boss(kind);
		bosses.add(at, added);
		return added;
	}
}
