package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * Once in a run, when the score of the display ({@link Score}) gets to 300, the best rating, and on the first four floors
 * also at 270, the one before it: a few seconds on the band, with a sound.
 */
final class ScoreReached {
	private static final int BEST = 300, GOOD = 270;
	/** The player list is rewritten piece by piece, and the score may jump for a moment. */
	private static final float HOLDS = 1F;
	private static final float SHOWN = 3F;

	/** The least that was seen in this run, so that nothing is told to those who come in late. */
	private static int least;
	/** Which of the two was told last and which one is waited for; 0: none. */
	private static int told, next;
	private static long enoughSince, since;

	static {
		clear();
	}

	private ScoreReached() {}

	static void clear() {
		least = Integer.MAX_VALUE;
		told = next = 0;
		enoughSince = since = 0L;
	}

	/** Whenever the score was worked out. */
	static void look(@Nullable Integer score) {
		if (score == null) return;
		least = Math.min(least, score);
		int reached = score >= BEST ? BEST : score >= GOOD && isEarly(Dungeon.floor()) ? GOOD : 0;
		if (reached <= told || least >= reached) {
			next = 0;
			enoughSince = 0L;
			return;
		}
		if (next != reached) enoughSince = System.nanoTime();
		next = reached;
		if (ago(enoughSince) < HOLDS || !ModConfig.score300 || !GameHud.isOn() || isTaken()) return;
		told = reached;
		since = System.nanoTime();
		Sounds.alert(Sounds.Cue.ALERT_SCORE, HudPart.ALERTS);
	}

	/** Floors 1 to 4, also of the master mode. */
	private static boolean isEarly(@Nullable String floor) {
		return floor != null && floor.matches("[FM][1-4]");
	}

	/** The band can only be used for one thing, and this one can wait. */
	private static boolean isTaken() {
		return Death.isShown() || RoundStart.isBannerShown() || KillMobs.isShown() || DragonAlert.isShown() || Lightning.isShown() || Victory.isShown();
	}

	private static float ago(long time) {
		return (System.nanoTime() - time) / 1e9F;
	}

	static boolean isShown() {
		return since != 0L && ago(since) < SHOWN + MessageBand.OPENING && ModConfig.score300 && !isTaken();
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		MessageBand.draw(graphics, screenWidth, told + " Score", "", ago(since), ago(since) - SHOWN, 0F);
	}

	/** For the recorder and the tests. */
	static String details() {
		return (told == 0 ? "" : "told " + told) + (next == 0 ? "" : " enough for " + next);
	}
}
