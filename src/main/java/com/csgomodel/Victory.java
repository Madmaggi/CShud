package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CS2's banner for a won or a lost match when the server ends the run: once per run, and with nothing in it but the
 * score the server has written just before. The server writes the score, then the boss if it is defeated, then the line
 * for more. Sizes and times are those of CS2's endofmatch-win; it stands below the bar with the team, not in its place.
 */
final class Victory {
	/** The line can end with more, such as a new record. */
	private static final Pattern SCORE = Pattern.compile("\\bteam score\\W+([\\d,]{1,7})\\W+([A-Z]\\+?)(?!\\w)", Pattern.CASE_INSENSITIVE);

	private static final int GREEN = 0x0F9D58, LOST = 0xDB4437, GREY = 0x808080, BRIGHT = 0x1EFFB0, WHITE = 0xFFFFFF;
	private static final float TOP = 92F, WIDTH = 1340F, SCORE_HEIGHT = 40F, GAP = 10F, HEIGHT = 90F;
	private static final float TITLE_SIZE = 64F, SPACING = 8F, SPACE_BESIDE = 100F, ARROWS_OUT = 80F, LINES_WIDTH = 804F, GLITCH_WIDTH = 720F;
	/** The sides fade out over this share of the width. */
	private static final float SOFT = 0.25F;
	private static final int STRIPS = 200, GLITCHES = 10;
	private static final float SHOWN = 5F, LEAVING = 0.3F;

	private static @Nullable String score;
	private static boolean won, lost;
	private static long since;

	private Victory() {}

	static void clear() {
		score = null;
		won = lost = false;
	}

	static void read(String line) {
		Matcher matcher = SCORE.matcher(line);
		if (matcher.find() && !Words.isTalk(line)) {
			score = matcher.group(1) + "  (" + matcher.group(2) + ")";
		} else if (won || lost) {
			return;
		} else if (Words.isWon(line)) {
			won = true;
			since = System.nanoTime();
			Sounds.end(Sounds.Cue.VICTORY);
		} else if (score != null && Words.isEnd(line)) { // without the line of the boss before it: the server has no words for a failed run
			lost = true;
			since = System.nanoTime();
			Sounds.end(Sounds.Cue.DEFEAT);
		}
	}

	private static float seconds() {
		return (System.nanoTime() - since) / 1e9F;
	}

	/** Seconds since the boss was defeated; without end when it is not. */
	static float sinceWon() {
		return won ? seconds() : Float.POSITIVE_INFINITY;
	}

	static boolean isShown() {
		return (won || lost) && seconds() < SHOWN + LEAVING;
	}

	private static String title() {
		return won ? "VICTORY" : "DEFEAT";
	}

	private static int color() {
		return won ? GREEN : LOST;
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		float time = seconds();
		if (!won && !lost || time >= SHOWN + LEAVING) return;
		float all = Math.min(1F, (SHOWN + LEAVING - time) / LEAVING);
		int middle = screenWidth / 2, top = GameHud.px(TOP), result = top + GameHud.px(SCORE_HEIGHT + GAP), bottom = result + GameHud.px(HEIGHT);
		float wide = GameHud.px(WIDTH) * (1.8F - 0.8F * out(time / 0.25F));
		int line = Math.max(1, GameHud.px(1.25F)), behind = won ? GREEN : GREY;

		if (score != null) band(graphics, middle, wide, top, top + GameHud.px(SCORE_HEIGHT), behind, all);
		band(graphics, middle, wide, result, bottom, 0x000000, 0.8F * all);
		band(graphics, middle, wide, result, bottom, behind, 0.25F * all);
		pictures(graphics, "lines", LINES_WIDTH, middle, wide, result, color(), 0.9F * out(time / 0.75F) * all);
		band(graphics, middle, wide, result, result + line, color(), all);
		band(graphics, middle, wide, bottom - line, bottom, color(), all);

		if (score != null) {
			GameHud.text(score, middle - GameHud.textWidth(score, 28F) / 2, top + GameHud.px(30F), 28F, alpha(all) | WHITE);
		}
		title(graphics, middle, result + GameHud.px(HEIGHT / 2F), 1.2F - 0.2F * out(time), out(time) * all);
		int half = GameHud.px(titleWidth() / 2F + SPACE_BESIDE);
		brackets(graphics, middle, half, result, bottom, out((time - 0.5F) / 0.5F), all);
		float arrows = out((time - 1F) / 0.5F);
		if (arrows > 0F) {
			int away = half + GameHud.px(ARROWS_OUT * arrows), centre = (result + bottom) / 2, color = alpha(arrows * all) | lit(color(), 10F - 9F * arrows), size = GameHud.px(15F);
			GameHud.picture("arrows", middle - away + size / 2, centre, 16F, color, true);
			GameHud.picture("arrows", middle + away + size / 2, centre, 16F, color, false);
		}
		band(graphics, middle, wide, result, bottom, WHITE, (1F - out(time / 0.5F)) * all);
		if (time < 1F) pictures(graphics, "glitch_" + (int) (time * GLITCHES), GLITCH_WIDTH, middle, wide, result, color(), (1F - out(time)) * all);
	}

	/** CSS's ease-out, nearly. 0 before the start and 1 after the end. */
	private static float out(float t) {
		float left = 1F - Math.clamp(t, 0F, 1F);
		return 1F - left * left;
	}

	private static int alpha(float share) {
		return Math.round(255F * Math.clamp(share, 0F, 1F)) << 24;
	}

	private static int lit(int color, float times) {
		int r = Math.min(255, Math.round((color >> 16 & 255) * times)), g = Math.min(255, Math.round((color >> 8 & 255) * times)), b = Math.min(255, Math.round((color & 255) * times));
		return r << 16 | g << 8 | b;
	}

	/** How strong the banner is at a share of its width. */
	private static float soft(float at) {
		return Math.clamp(Math.min(at, 1F - at) / SOFT, 0F, 1F);
	}

	private static void band(GuiGraphicsExtractor graphics, int middle, float wide, int top, int bottom, int color, float strength) {
		if (strength <= 0F) return;
		float left = middle - wide / 2F;
		for (int i = 0; i < STRIPS; i++) {
			graphics.fill(Math.round(left + wide * i / STRIPS), top, Math.round(left + wide * (i + 1) / STRIPS), bottom, alpha(strength * soft((i + 0.5F) / STRIPS)) | color);
		}
	}

	/** A picture as high as the banner, side by side from the middle. */
	private static void pictures(GuiGraphicsExtractor graphics, String name, float pictureWidth, int middle, float wide, int top, int color, float strength) {
		if (strength <= 0F) return;
		float left = middle - wide / 2F, one = GameHud.px(pictureWidth);
		for (int i = 0; i < STRIPS; i++) {
			int from = Math.round(left + wide * i / STRIPS), to = Math.round(left + wide * (i + 1) / STRIPS);
			GameHud.strip(name, from, top, to - from, GameHud.px(HEIGHT), (from - middle) / one + 0.5F, (to - from) / one, alpha(strength * soft((i + 0.5F) / STRIPS)) | color);
		}
	}

	private static float titleWidth() {
		float width = -SPACING;
		for (int i = 0; i < title().length(); i++) width += GameHud.textWidth(title().substring(i, i + 1), TITLE_SIZE) / GameHud.unit() + SPACING;
		return width;
	}

	private static void title(GuiGraphicsExtractor graphics, int middle, int centre, float scale, float strength) {
		if (strength < 0.05F) return;
		graphics.pose().pushMatrix();
		graphics.pose().translate(middle, centre);
		graphics.pose().scale(scale);
		int x = -GameHud.px(titleWidth() / 2F), baseline = GameHud.px(TITLE_SIZE * 0.35F), near = Math.max(1, GameHud.px(2F));
		for (int i = 0; i < title().length(); i++) {
			String letter = title().substring(i, i + 1);
			for (int away = 3; away > 0; away--) { // light around it
				int glow = alpha(strength * 0.05F) | 0xDDDDDD;
				for (int side = 0; side < 8; side++) {
					double turn = side * Math.PI / 4;
					GameHud.plainText(letter, x + (int) Math.round(Math.cos(turn) * away * near), baseline + (int) Math.round(Math.sin(turn) * away * near), TITLE_SIZE, glow);
				}
			}
			GameHud.plainText(letter, x, baseline, TITLE_SIZE, alpha(strength) | (won ? BRIGHT : lit(LOST, 1.8F)));
			x += GameHud.textWidth(letter, TITLE_SIZE) + GameHud.px(SPACING);
		}
		graphics.pose().popMatrix();
	}

	/** Four corners around the title, which come in from the right. */
	private static void brackets(GuiGraphicsExtractor graphics, int middle, int half, int top, int bottom, float in, float all) {
		if (in <= 0F) return;
		int color = alpha(in * all) | lit(color(), 10F - 9F * in), shift = GameHud.px(100F * (1F - in));
		int length = GameHud.px(16F), thick = Math.max(1, GameHud.px(4F)), edge = GameHud.px(6F);
		int left = middle - half + shift, right = middle + half + shift;
		int high = top + edge, low = bottom - edge;
		for (int y : new int[]{high, low - thick}) {
			graphics.fill(left, y, left + length, y + thick, color);
			graphics.fill(right - length, y, right, y + thick, color);
		}
		for (int x : new int[]{left, right - thick}) {
			graphics.fill(x, high + thick, x + thick, high + length, color);
			graphics.fill(x, low - length, x + thick, low - thick, color);
		}
	}
}
