package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Maxor is enraged!" and the same of Storm, large below the band at the top, as it is the sign for the ultimates. The
 * server writes it into the chat and the middle of the screen, where the display hides it; this only shows it another way.
 */
final class Enraged {
	private static final Pattern LINE = Pattern.compile("^\\W*(\\w{3,16}) is enraged\\W*$", Pattern.CASE_INSENSITIVE);
	/** Below the band, so that the time until the lightning stays readable. */
	private static final float TOP = 168F, HEIGHT = 64F, SIDES = 52F, SIGN = 40F, APART = 14F;
	/** Seconds: it stays, and blinks at first, once in each of these. */
	private static final float SHOWN = 4F, BLINK = 0.4F;
	private static final int BLINKS = 4, BACK = 0xE0A01010, EDGE = 0xFFFFC83C, WHITE = 0xFFFFFFFF;

	private static String boss = "";
	/** 0: none of them is. */
	private static long since;

	private Enraged() {}

	static void clear() {
		since = 0L;
	}

	/** A line of the chat or what is below a title, without colours; both come at the same time. */
	static void read(String line) {
		Matcher matcher = LINE.matcher(line.strip());
		if (!matcher.find()) return;
		String name = matcher.group(1).toUpperCase(Locale.ROOT);
		if (isRunning() && name.equals(boss)) return;
		boss = name;
		since = System.nanoTime();
		if (isShown()) Sounds.alert(Sounds.Cue.ALERT_ENRAGED, HudPart.ALERTS);
	}

	private static float age() {
		return (System.nanoTime() - since) / 1e9F;
	}

	private static boolean isRunning() {
		return since != 0L && age() < SHOWN + MessageBand.OPENING;
	}

	static boolean isShown() {
		return ModConfig.enraged && isRunning() && !Victory.isShown();
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		float age = age(), wide = Math.min(1F, age / MessageBand.OPENING) * (1F - Math.clamp((age - SHOWN) / MessageBand.OPENING, 0F, 1F));
		String words = boss + " ENRAGED!";
		int text = GameHud.textWidth(words, 42F), sign = GameHud.pictureWidth("warning", SIGN) + GameHud.px(APART), full = text + 2 * sign + GameHud.px(SIDES), half = Math.round(full * wide / 2F), middle = screenWidth / 2;
		int top = GameHud.px(TOP), bottom = top + GameHud.px(HEIGHT), side = Math.max(1, GameHud.px(5F));
		if (half <= side) return;
		float white = age < BLINKS * BLINK ? 0.75F * (1F - Math.min(1F, age % BLINK / (BLINK * 0.6F))) : 0F;
		graphics.fill(middle - half, top, middle + half, bottom, ARGB.srgbLerp(white, BACK, WHITE));
		graphics.fill(middle - half, top, middle - half + side, bottom, EDGE);
		graphics.fill(middle + half - side, top, middle + half, bottom, EDGE);
		if (wide < 1F) return;
		int left = middle - text / 2, centre = (top + bottom) / 2;
		GameHud.text(words, left, top + GameHud.px(47F), 42F, WHITE);
		GameHud.picture("warning", left - GameHud.px(APART), centre, SIGN, EDGE, false);
		GameHud.picture("warning", left + text + sign, centre, SIGN, EDGE, false);
	}

	/** For the recorder and the tests. */
	static String details() {
		return isRunning() ? boss : "";
	}
}
