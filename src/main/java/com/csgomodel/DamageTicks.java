package com.csgomodel;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * How long until the next time the player is hurt on floor 7, below the clock: Storm's pads hurt every 20 ticks of the
 * server from his first words until he is dead, and Goldor every 60 from his until the core opens. Which of the ticks it is
 * follows from the line in the chat; when that was missed, or the count was lost by leaving, nothing is shown.
 */
final class DamageTicks {
	enum Cycle {
		PAD("Storm Pad", 20, Bosses.Kind.STORM), GOLDOR("Goldor", 60, Bosses.Kind.GOLDOR);

		final String title;
		final int ticks;
		private final Bosses.Kind boss;

		Cycle(String title, int ticks, Bosses.Kind boss) {
			this.title = title;
			this.ticks = ticks;
			this.boss = boss;
		}
	}

	/** With no more than this share of the time left it is red. */
	private static final float SOON = 1F / 3F;

	private static @Nullable Cycle cycle;
	/** The tick of the server it is counted from. */
	private static double since;

	private DamageTicks() {}

	static void clear() {
		cycle = null;
	}

	private static void begin(Cycle next) {
		cycle = next;
		since = ServerPace.now();
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isStormBegin(line)) begin(Cycle.PAD);
		else if (Words.isTerminals(line)) begin(Cycle.GOLDOR);
		else if (Words.isStormDead(line) || Words.isCore(line) || Words.isEnd(line) || Words.isWon(line)) clear();
	}

	/** The one that counts now, or null: none, or not known for sure. */
	static @Nullable Cycle now() {
		return ModConfig.damageTicks && cycle != null && ServerPace.isSure() && !Bosses.isOver(cycle.boss) && Splits.isSeven() ? cycle : null;
	}

	/** Ticks until it hurts, from all of them down to nearly 0. */
	static float left(Cycle cycle) {
		double passed = Math.max(0D, ServerPace.now() - since);
		return (float) (cycle.ticks - passed % cycle.ticks);
	}

	static boolean isSoon(Cycle cycle, float left) {
		return left <= cycle.ticks * SOON;
	}

	static String text(float left) {
		return String.format(Locale.ROOT, "%.1fs", left / 20F);
	}
}
