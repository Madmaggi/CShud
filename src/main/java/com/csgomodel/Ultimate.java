package com.csgomodel;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The ultimate of the own class, on the emblem: from when it was used, a grey ring that fills up until it can be used
 * again, with the seconds left. In a run the server shows this with the experience bar: the level is the seconds left, the
 * bar how much has passed. The bar can stand still for some seconds, so the time goes on here and is only corrected by it.
 */
final class Ultimate {
	private static final Set<String> NAMES = Set.of("ragnarok", "castle of stone", "thunderstorm", "rapid fire", "wish");
	private static final Pattern USED = Pattern.compile("^Used ([A-Za-z ]+)!");
	/** The bar comes at the latest this long after the use, and changes each second. */
	private static final float BAR_AFTER = 4F, BAR_STEP = 3F;
	/** The bar only has whole seconds, and is a little late at times. */
	private static final float NEARLY = 1F;
	/** The pictures of the ring in one: so many in a row, each this large, and drawn as wide as this. */
	private static final int IN_ROW = 12, FRAMES = IN_ROW * IN_ROW, FRAME = 96;
	private static final float WIDE = 72F, OUTER = 34F, INNER = 28.5F;
	private static final float NUMBER = 30F, LONG_NUMBER = 24F;
	private static final int GREY = 0xFFB4BAC0, TRACK = 0xE014181D, WHITE = 0xFFFFFFFF;

	/** When it was used (0: not in this run), and when it can be used again. */
	private static long used, end;
	private static float total;
	private static int level;
	private static float bar;
	private static long changed;

	private Ultimate() {}

	static void clear() {
		used = end = changed = 0L;
		level = 0;
		bar = 1F;
	}

	/** A line of the chat, without its colours. That it is available again is told too late to be of use. */
	static void read(String line) {
		Matcher matcher = USED.matcher(line);
		if (matcher.find() && NAMES.contains(matcher.group(1).toLowerCase(Locale.ROOT))) used = end = System.nanoTime();
	}

	static void tick(LocalPlayer player) {
		int nowLevel = player.experienceLevel;
		float nowBar = player.experienceProgress;
		if (nowLevel == level && nowBar == bar) return;
		long now = System.nanoTime();
		boolean step = level - nowLevel == 1 && seconds(changed, now) < BAR_STEP, after = used != 0L && seconds(used, now) < BAR_AFTER;
		level = nowLevel;
		bar = nowBar;
		changed = now;
		if (nowLevel == 0) {
			if (!after) end = now;
		} else if (nowBar < 1F && (step || after || end > now)) { // else it may be another level
			total = nowLevel / (1F - nowBar);
			if (Math.abs(seconds(now, end) - nowLevel) > NEARLY) end = now + nowLevel * 1_000_000_000L;
		}
	}

	private static float seconds(long from, long to) {
		return (to - from) / 1e9F;
	}

	/** Whether the emblem shows it; else it is as ever. */
	static boolean isShown() {
		return ModConfig.ultimate && end > System.nanoTime();
	}

	static void draw(int middle, int centre) {
		float left = Math.max(0F, seconds(System.nanoTime(), end));
		GameHud.picture("emblem_grey", middle + GameHud.px(32F), centre, 64F, ARGB.srgbLerp(0.62F, GREY, 0xFF000000), false);
		ring(1F, middle, centre, TRACK);
		ring(1F - left / Math.max(1F, total), middle, centre, GREY);
		String text = Integer.toString((int) Math.ceil(left));
		float size = text.length() > 2 ? LONG_NUMBER : NUMBER;
		GameHud.text(text, middle - GameHud.textWidth(text, size) / 2, centre + GameHud.px(size * 0.36F), size, WHITE);
	}

	private static void ring(float share, int middle, int centre, int color) {
		int frame = Math.clamp(Math.round(share * (FRAMES - 1)), 0, FRAMES - 1), wide = GameHud.px(WIDE);
		GameHud.part("ultimate_ring", middle - wide / 2, centre - wide / 2, wide, wide, (float) (frame % IN_ROW) / IN_ROW, (float) (frame / IN_ROW) / IN_ROW, 1F / IN_ROW, 1F / IN_ROW, color);
	}

	/** White, from the top clockwise, from nothing to the whole. On the loading thread. */
	static NativeImage rings() {
		NativeImage image = new NativeImage(IN_ROW * FRAME, IN_ROW * FRAME, true);
		float scale = FRAME / WIDE;
		for (int y = 0; y < FRAME; y++) {
			for (int x = 0; x < FRAME; x++) {
				float across = x + 0.5F - FRAME / 2F, down = y + 0.5F - FRAME / 2F, away = (float) Math.sqrt(across * across + down * down);
				float there = Math.clamp(Math.min(OUTER * scale - away, away - INNER * scale) + 0.5F, 0F, 1F);
				if (there <= 0F) continue;
				float turn = (float) (Math.atan2(across, -down) / (2D * Math.PI));
				if (turn < 0F) turn += 1F;
				float around = (float) (2D * Math.PI * away); // for a soft end
				for (int frame = 1; frame < FRAMES; frame++) {
					float to = (float) frame / (FRAMES - 1), seen = frame == FRAMES - 1 ? 1F : Math.clamp((to - turn) * around + 0.5F, 0F, 1F);
					if (seen > 0F) image.setPixel(frame % IN_ROW * FRAME + x, frame / IN_ROW * FRAME + y, Math.round(255F * there * seen) << 24 | 0xFFFFFF);
				}
			}
		}
		return image;
	}

	/** Without its colour, so that it can be given another. */
	static NativeImage grey(NativeImage image) {
		NativeImage grey = new NativeImage(image.getWidth(), image.getHeight(), false);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int color = image.getPixel(x, y), light = Math.max(ARGB.red(color), Math.max(ARGB.green(color), ARGB.blue(color)));
				grey.setPixel(x, y, color & 0xFF000000 | light * 0x010101);
			}
		}
		return grey;
	}

	/** For the recorder and the tests. */
	static String details() {
		return end > System.nanoTime() ? "waiting, " + Math.round(total) + " seconds" : "ready";
	}
}
