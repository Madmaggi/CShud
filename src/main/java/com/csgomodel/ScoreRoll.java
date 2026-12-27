package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Arrays;

/**
 * The score as CS2 writes money (hudmoney, digitpanel): each place is a wheel with all the signs below each other, and
 * turns to its new one, up or down past those in between.
 */
final class ScoreRoll {
	/** CS2's "#buymenu_money_digitpanel_digits", and its time. */
	private static final String SIGNS = " $0123456789";
	private static final float TIME = 0.6F;
	/** CS2 has as many as its most money needs; the score is never more than three digits. */
	private static final int PLACES = 4;
	/** CS2's writing is 38 high in rows of 36. */
	private static final float ROW = 36F / 38F, CAPITAL = 0.7F;

	private static final float[] from = new float[PLACES], to = new float[PLACES];
	private static final long[] moved = new long[PLACES];

	private ScoreRoll() {}

	static void clear() {
		Arrays.fill(from, 0F);
		Arrays.fill(to, 0F);
	}

	static void draw(GuiGraphicsExtractor graphics, String score, int left, int baseline, float size, int color) {
		String text = " ".repeat(Math.max(0, PLACES - score.length())) + score;
		if (text.length() > PLACES) return;
		long now = System.nanoTime();
		int wide = 0, row = GameHud.px(size * ROW);
		for (int i = 1; i < SIGNS.length(); i++) wide = Math.max(wide, GameHud.textWidth(SIGNS.substring(i, i + 1), size));
		int top = baseline - GameHud.px(size * CAPITAL) - (row - GameHud.px(size * CAPITAL)) / 2;
		graphics.enableScissor(left, top, left + PLACES * wide + GameHud.px(4F), top + row + GameHud.px(2F));
		try {
			for (int place = 0; place < PLACES; place++) {
				int sign = Math.max(0, SIGNS.indexOf(text.charAt(place)));
				float at = at(place, now);
				if (sign != to[place]) {
					from[place] = at;
					to[place] = sign;
					moved[place] = now;
					at = at(place, now);
				}
				for (int i = Math.max(1, (int) Math.floor(at)); i <= Math.min(SIGNS.length() - 1, (int) Math.ceil(at)); i++) {
					String shown = SIGNS.substring(i, i + 1);
					GameHud.text(shown, left + place * wide + (wide - GameHud.textWidth(shown, size)) / 2, baseline + Math.round((i - at) * row), size, color);
				}
			}
		} finally {
			graphics.disableScissor();
		}
	}

	private static float at(int place, long now) {
		return from[place] + (to[place] - from[place]) * eased(Math.min(1F, (now - moved[place]) / 1e9F / TIME));
	}

	/** CS2's "cubic-bezier( 0.9, 0.01, 0.1, 1 )". */
	static float eased(float time) {
		if (time <= 0F || time >= 1F) return Math.clamp(time, 0F, 1F);
		float low = 0F, high = 1F;
		for (int i = 0; i < 16; i++) {
			float middle = (low + high) / 2F;
			if (bezier(middle, 0.9F, 0.1F) < time) low = middle;
			else high = middle;
		}
		return bezier(low, 0.01F, 1F);
	}

	private static float bezier(float t, float first, float second) {
		float left = 1F - t;
		return 3F * left * left * t * first + 3F * left * t * t * second + t * t * t;
	}
}
