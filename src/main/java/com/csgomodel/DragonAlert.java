package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Which of the dragons on M7 the player should go to, and how long until it is there, in a band of its colour. The game
 * shows the flames where one is coming; from the first of them the time is counted here. Of the first two the healer has the
 * later one and everyone else the earlier one; after that all go to the one that comes first.
 */
public final class DragonAlert {
	/** Ticks of the server from the first flame until it is there. */
	private static final float COMING = 100F;
	/** So many come at first. */
	private static final int FIRST = 2;
	/** Seconds that it still says so, and for which flames that are left do not count. */
	private static final float SHOWN = 1.2F, LEFTOVER = 3F;
	/** Seconds after which the scoreboard has told that it is there. */
	private static final float UNTOLD = 2F;
	/** The other of the first two is there by then. */
	private static final float PAIR = 8F;

	private static final Map<Dragons, Float> coming = new EnumMap<>(Dragons.class);
	private static final Map<Dragons, Long> there = new EnumMap<>(Dragons.class);
	private static int come, second;
	/** The one of the first two that was the own one is there. */
	private static boolean own;
	private static @Nullable Dragons shown;
	private static long since, over;

	private DragonAlert() {}

	static void clear() {
		coming.clear();
		there.clear();
		come = second = 0;
		own = false;
		shown = null;
		since = over = 0L;
	}

	/** Back in the run: the first two are over when there was one before. */
	static void back() {
		if (Dragons.haveCome()) come = Math.max(come, FIRST);
	}

	/** Only looks at it: the game draws the flames as always. */
	public static void particles(ClientboundLevelParticlesPacket packet) {
		if (!ModConfig.dragonAlert || packet.particle().getType() != ParticleTypes.FLAME || packet.count() != 20 || packet.y() != 19D
				|| packet.xDist() != 2F || packet.yDist() != 3F || packet.zDist() != 2F || packet.xMaxSpeed() != 0F || packet.yMaxSpeed() != 0F || packet.zMaxSpeed() != 0F
				|| packet.x() % 1D != 0D || packet.z() % 1D != 0D || !"M7".equals(Dungeon.floor()) && !Dungeon.pretend) return;
		Dragons dragon = Dragons.at(packet.x(), packet.z());
		if (dragon == null || coming.containsKey(dragon) || dragon.isAlive() || there.containsKey(dragon) && ago(there.get(dragon)) < LEFTOVER) return;
		coming.put(dragon, COMING);
	}

	/** @param ticks of the server since the last time */
	static void tick(float ticks) {
		Dragons next = next();
		if (next != null && next != shown) {
			shown = next;
			since = System.nanoTime();
			over = 0L;
			second = 0;
		}
		for (Dragons dragon : Dragons.values()) {
			Float left = coming.get(dragon);
			if (left == null) continue;
			if (left > ticks) {
				coming.put(dragon, left - ticks);
				continue;
			}
			coming.remove(dragon);
			long then = System.nanoTime() + (long) ((left - ticks) / 20F * 1e9F); // long ago, if that was missed
			there.put(dragon, then);
			if (dragon == shown) {
				over = then;
				if (isShown()) Sounds.alert(Sounds.Cue.ALERT_DRAGON_NOW, HudPart.ALERTS);
				if (come < FIRST) own = true;
			}
			come++;
		}
		Float left = shown == null || over != 0L ? null : coming.get(shown);
		if (left == null || second == (int) Math.ceil(left / 20F)) return;
		second = (int) Math.ceil(left / 20F);
		if (isShown()) Sounds.alert(Sounds.Cue.ALERT_DRAGON, HudPart.ALERTS);
	}

	private static @Nullable Dragons next() {
		if (over != 0L && ago(over) < SHOWN) return null; // that one stays for a moment
		if (come < FIRST && own && ago(over) < PAIR) return null; // the other one is for the others
		Comparator<Dragons> first = Comparator.<Dragons>comparingDouble(coming::get).thenComparing(Comparator.naturalOrder());
		boolean later = come < FIRST && DungeonTexts.ownClass().equals("H");
		return coming.keySet().stream().min(later ? first.reversed() : first).orElse(null);
	}

	private static float ago(long time) {
		return (System.nanoTime() - time) / 1e9F;
	}

	/** The one the player should go to, from its first flames until it is dead; null: none, or the user does not want to be told. */
	static @Nullable Dragons own() {
		if (!ModConfig.dragonAlert || shown == null || shown.isBeaten()) return null;
		return coming.containsKey(shown) || shown.isAlive() || over != 0L && ago(over) < UNTOLD && !shown.hasDiedSince(over) ? shown : null;
	}

	/** The band can only be used for one thing, and the time until being revived goes first. */
	static boolean isShown() {
		return ModConfig.dragonAlert && shown != null && (over == 0L || ago(over) < SHOWN + MessageBand.OPENING) && !Death.isCounting() && !Victory.isShown();
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		if (shown == null) return;
		boolean now = over != 0L;
		float left = now ? 0F : Math.max(0F, coming.getOrDefault(shown, 0F) - ServerPace.sinceTick());
		MessageBand.draw(graphics, screenWidth, shown.name() + " DRAGON", now ? "NOW" : (int) Math.ceil(left) * 50 + " ms", ago(since), now ? ago(over) - SHOWN : 0F,
				now ? 0.8F * (1F - Math.clamp(ago(over) / MessageBand.CLEARING, 0F, 1F)) : 0F, "0000 ms", ARGB.opaque(ARGB.scaleRGB(shown.color, 0.5F)), shown.color);
	}

	/** For the recorder and the tests. */
	static String details() {
		StringBuilder text = new StringBuilder(shown == null ? "" : shown.name() + (over == 0L ? "" : " is there"));
		for (Map.Entry<Dragons, Float> one : coming.entrySet()) text.append(String.format(Locale.ROOT, ", %s coming", one.getKey()));
		return text.toString();
	}
}
