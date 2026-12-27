package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * The number and the bar of the own health as CS2's hudhealthammocenter has them: brighter with a red glow when low, a
 * jolt and a red copy that drops away when some is lost. Shows the same amount as before.
 */
final class Health {
	/** CS2's client gives the number its "low" look at this part of the most, or less. */
	static final float LOW = 0.2F;
	private static final float LOW_BRIGHT = 1.75F, BRIGHTEST = 5F;
	private static final int SIZE = 42;
	private static final float BAR_HEIGHT = 8F;
	private static final int RED = 0xDD0000, WHITE = 0xFFFFFFFF;
	/** Seconds: the jolt, and the red copy. */
	private static final float JOLT = 0.15F, COPY = 0.6F;
	/** Of each jolt: when (as a part of it), how large, moved right and down, how bright. */
	private static final float[][] NUMBER_JOLT = {{0F, 1.15F, -3F, -4F, 3F}, {0.25F, 1F, 0F, -2F, 5F}, {0.5F, 1F, 3F, 5F, 3F}, {1F, 1F, 0F, 0F, 1F}};
	private static final float[][] BAR_JOLT = {{0F, 1.15F, -2F, 2F, 3F}, {0.25F, 1F, 0F, 2F, 5F}, {0.5F, 1F, 2F, -3F, 3F}, {1F, 1F, 0F, 0F, 1F}};
	/** The copy ends a quarter of its height lower. */
	private static final float DROP = 12F;

	private static final long PAUSE = 1_000_000_000L;

	private static ActionBar.Amount last = new ActionBar.Amount(0, 0);
	private static long hitAt, drawnAt;
	private static boolean hit;

	private Health() {}

	/** Another most is other armour, not a hit; after a pause without the display there is nothing to compare with. */
	private static void follow(ActionBar.Amount amount) {
		long now = System.nanoTime();
		if (amount.most() != last.most() || now - drawnAt > PAUSE) hit = false;
		else if (amount.now() < last.now()) {
			hit = true;
			hitAt = now;
		}
		drawnAt = now;
		last = amount;
	}

	static void draw(GuiGraphicsExtractor graphics, ActionBar.Amount amount, int left, int centre, int wide, int color, float bright) {
		follow(amount);
		float since = hit ? (System.nanoTime() - hitAt) / 1e9F : Float.POSITIVE_INFINITY;
		String number = String.format(Locale.ROOT, "%,d", amount.now());
		int x = left + (wide - GameHud.textWidth(number, SIZE)) / 2, baseline = centre + GameHud.px(12F);
		boolean low = amount.share() <= LOW;

		float[] jolt = at(NUMBER_JOLT, since / JOLT);
		push(graphics, jolt, left + wide / 2F, baseline - GameHud.px(60F));
		if (since < COPY) copy(graphics, number, x, baseline, since / COPY);
		if (low) glow(graphics, number, x, baseline, 1F);
		GameHud.text(number, x, baseline, SIZE, Notices.brighter(color, jolt[4] * bright * (low ? LOW_BRIGHT : 1F)));
		graphics.pose().popMatrix();

		int top = centre + GameHud.px(17F), tall = GameHud.px(BAR_HEIGHT);
		push(graphics, at(BAR_JOLT, since / JOLT), left + wide / 2F, top - tall / 2F);
		bar(graphics, left, top, wide, tall, amount.share());
		graphics.pose().popMatrix();
	}

	private static float[] at(float[][] steps, float time) {
		float[] end = steps[steps.length - 1];
		if (time >= 1F) return end;
		int i = 1;
		while (time >= steps[i][0]) i++;
		float[] from = steps[i - 1], to = steps[i], now = new float[end.length];
		float part = (time - from[0]) / (to[0] - from[0]);
		part = 1F - (1F - part) * (1F - part); // CS2's "ease-out"
		for (int k = 0; k < now.length; k++) now[k] = from[k] + (to[k] - from[k]) * part;
		return now;
	}

	private static void push(GuiGraphicsExtractor graphics, float[] jolt, float aroundX, float aroundY) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(aroundX, aroundY);
		graphics.pose().scale(jolt[1]);
		graphics.pose().translate(jolt[2] * GameHud.unit() - aroundX, jolt[3] * GameHud.unit() - aroundY);
	}

	/** @param time 0 to 1 */
	private static void copy(GuiGraphicsExtractor graphics, String number, int x, int baseline, float time) {
		float opacity = time < 0.1F ? 1F : time < 0.75F ? 1F - 0.5F * (time - 0.1F) / 0.65F : 0.5F * (1F - time) / 0.25F;
		float bright = time < 0.1F ? 1F + (BRIGHTEST - 1F) * time / 0.1F : Math.max(1F, BRIGHTEST - (BRIGHTEST - 1F) * (time - 0.1F) / 0.65F);
		int drop = time < 0.1F ? 0 : Math.round(GameHud.px(DROP) * (time - 0.1F) / 0.9F), alpha = Math.round(255F * opacity);
		if (time < 0.1F) glow(graphics, number, x, baseline, 1F - time / 0.1F);
		if (alpha >= 8) GameHud.text(number, x, baseline + drop, SIZE, Notices.brighter(alpha << 24 | RED, bright));
	}

	private static void glow(GuiGraphicsExtractor graphics, String number, int x, int baseline, float strength) {
		Component styled = GameHud.styled(number, SIZE);
		int color = Math.round(0x38 * strength) << 24 | RED;
		if (color >>> 24 < 4) return;
		for (int ring = 3; ring >= 1; ring--) {
			int away = Math.max(ring, GameHud.px(ring * 1.5F));
			for (int i = 0; i < 8; i++) {
				double angle = Math.PI / 4D * i;
				GameHud.plain(styled, x + (int) Math.round(Math.cos(angle) * away), baseline + (int) Math.round(Math.sin(angle) * away), color);
			}
		}
	}

	/** White for what is left; the rest is always red, fading towards the right end from the middle on. */
	private static void bar(GuiGraphicsExtractor graphics, int x, int y, int wide, int tall, float share) {
		int filled = Math.round(wide * share);
		graphics.fill(x - 1, y - 1, x + wide + 1, y, 0xFF000000);
		graphics.fill(x - 1, y + tall, x + wide + 1, y + tall + 1, 0xFF000000);
		graphics.fill(x - 1, y, x, y + tall, 0xFF000000);
		graphics.fill(x + wide, y, x + wide + 1, y + tall, 0xFF000000);
		graphics.fill(x, y, x + filled, y + tall, WHITE);
		int middle = Math.max(filled, wide / 2);
		if (middle > filled) graphics.fill(x + filled, y, x + middle, y + tall, 0xFFFF0000);
		for (int i = middle; i < wide; i++) {
			float opacity = 0.1F + 0.9F * Math.min(1F, (wide - i - 0.5F) / (wide / 2F));
			graphics.fill(x + i, y, x + i + 1, y + tall, Math.round(255F * opacity) << 24 | 0xFF0000);
		}
	}
}
