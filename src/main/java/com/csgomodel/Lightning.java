package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

import java.util.Locale;

/**
 * When Storm's lightning strikes on floor 7, on the band at the top, counted in ticks of the server: from his first words,
 * and from each number the server shows in the middle of the screen before it, where the display hides them. Switched off,
 * those numbers are on the band just as they come.
 */
final class Lightning {
	/** Ticks of the server from his first words until the first one; from a number of the server on, each of which stays as long; and how much earlier than their end it strikes. As recorded in a run. */
	private static final float FIRST = 497F, STEP = 25F, EARLIER = 5F;
	/** Seconds: red from then on; how long it says so; and how long a number of the server stays when no other comes. */
	private static final float SOON = 5F, NOW = 2F, NUMBER = 2F;
	private static final int MOST = 9, STORM = 0xFF55DDFF, RED = 0xFFFF4A3D;

	/** Ticks until it strikes, since when it is counted, and when it was over; since 0: it is not counted. */
	private static float left;
	private static long since, struck;
	/** What the server has shown last, when, and since when it counts; 0: it does not. */
	private static int number;
	private static long shown, counting;
	private static boolean over;

	private Lightning() {}

	static void clear() {
		since = struck = shown = counting = 0L;
		over = false;
	}

	/** He is dead. */
	static void end() {
		over = true;
	}

	/** Storm speaks for the first time. */
	static void begin() {
		if (since == 0L) count(FIRST);
	}

	private static void count(float ticks) {
		if (since == 0L || struck != 0L && ago(struck) >= NOW) since = System.nanoTime(); // else it is there, and only gets more exact
		struck = 0L;
		left = ticks;
	}

	/** @param ticks of the server since the last time */
	static void tick(float ticks) {
		if (since != 0L && !over && struck == 0L && (left -= ticks) <= 0F) struck = System.nanoTime() + (long) (left / 20F * 1e9F); // long ago, if that was missed
	}

	/** A title the server shows while Storm is there. */
	static void title(String text) {
		if (text.length() != 1 || text.charAt(0) < '1' || text.charAt(0) > '0' + MOST) return;
		long now = System.nanoTime();
		if (shown == 0L || ago(shown) >= NUMBER) counting = now;
		shown = now;
		number = text.charAt(0) - '0';
		count(number * STEP - EARLIER);
	}

	private static float ago(long time) {
		return (System.nanoTime() - time) / 1e9F;
	}

	private static boolean isCounted() {
		return ModConfig.lightning && since != 0L && (struck == 0L || ago(struck) < NOW + MessageBand.OPENING);
	}

	private static boolean isNumber() {
		return shown != 0L && ago(shown) < NUMBER + MessageBand.OPENING;
	}

	/** The band can only be used for one thing, and the time until being revived goes first. */
	static boolean isShown() {
		return !over && Splits.isStorm() && (isCounted() || isNumber()) && !Death.isCounting() && !Victory.isShown();
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		if (isCounted()) {
			boolean now = struck != 0L;
			float seconds = now ? 0F : Math.max(0F, left - ServerPace.sinceTick()) / 20F, part = seconds % 1F;
			band(graphics, screenWidth, now ? "NOW" : String.format(Locale.ROOT, "%.1f", seconds), ago(since), now ? ago(struck) - NOW : 0F, seconds <= SOON, now ? flash(ago(struck)) : seconds < SOON ? flash(1F - part) : 0F);
		} else {
			band(graphics, screenWidth, Integer.toString(number), ago(counting), ago(shown) - NUMBER, true, flash(ago(shown)));
		}
	}

	/** Bright each time a second is over, and when it strikes. */
	private static float flash(float age) {
		return 0.7F * (1F - Math.clamp(age / MessageBand.CLEARING, 0F, 1F));
	}

	private static void band(GuiGraphicsExtractor graphics, int screenWidth, String number, float open, float closing, boolean soon, float flash) {
		int color = soon ? RED : STORM;
		MessageBand.draw(graphics, screenWidth, "LIGHTNING", number, open, closing, flash, "00.0", ARGB.opaque(ARGB.scaleRGB(color, soon ? 0.55F : 0.3F)), color);
	}

	/** For the recorder and the tests. */
	static String details() {
		if (over || !Splits.isStorm()) return "";
		return isCounted() ? struck != 0L ? "now" : "counted" : isNumber() ? "server " + number : "";
	}
}
