package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** CS2's bar for messages (hudalerts): opens from the middle in white, which clears to the words; closes to the middle. */
final class MessageBand {
	/** For a screen 1080 high. */
	private static final float TOP = 120F, HEIGHT = 40F, SIDES = 48F, LEAST_WIDTH = 300F;
	private static final int GREEN = 0xC6E075, WHITE = 0xFFFFFF;
	/** Seconds to open or close, and for the white to clear. */
	static final float OPENING = 0.25F, CLEARING = 0.25F;

	private MessageBand() {}

	/**
	 * @param number behind the words, or empty
	 * @param open seconds since it came, closing seconds since it began to go (0 or less: not yet)
	 * @param flash more white on it, 0 to 1
	 */
	static void draw(GuiGraphicsExtractor graphics, int screenWidth, String words, String number, float open, float closing, float flash) {
		draw(graphics, screenWidth, words, number, open, closing, flash, "0...", 0x80000000, 0);
	}

	/** @param widest the widest the number can be, so that nothing moves; edge the colour of its sides, or 0 for the usual look */
	static void draw(GuiGraphicsExtractor graphics, int screenWidth, String words, String number, float open, float closing, float flash, String widest, int back, int edge) {
		float wide = Math.clamp(open / OPENING, 0F, 1F) * (1F - Math.clamp(closing / OPENING, 0F, 1F));
		float light = Math.max(flash, 1F - Math.clamp((open - OPENING) / CLEARING, 0F, 1F));
		int wordsWidth = width(words), gap = number.isEmpty() ? 0 : GameHud.px(8F), numberWidth = number.isEmpty() ? 0 : GameHud.textWidth(widest, 24F);
		int full = Math.max(GameHud.px(LEAST_WIDTH), wordsWidth + gap + numberWidth + GameHud.px(SIDES));
		int middle = screenWidth / 2, half = Math.round(full * wide / 2F), top = GameHud.px(TOP), bottom = top + GameHud.px(HEIGHT), side = Math.max(1, GameHud.px(2F));
		if (half <= side) return;
		int sides = edge == 0 ? 0xFF000000 | WHITE : edge, letters = edge == 0 ? GREEN : WHITE;
		graphics.fill(middle - half, top, middle + half, bottom, back);
		if (light > 0F) graphics.fill(middle - half, top, middle + half, bottom, Math.round(255F * light) << 24 | WHITE);
		graphics.fill(middle - half, top, middle - half + side, bottom, sides);
		graphics.fill(middle + half - side, top, middle + half, bottom, sides);
		int alpha = closing > 0F ? 0 : Math.round(255F * Math.clamp((open - OPENING) / CLEARING, 0F, 1F));
		if (alpha < 8) return;
		int left = middle - (wordsWidth + gap + numberWidth) / 2, centre = (top + bottom) / 2;
		words(graphics, words, left, centre, alpha << 24 | letters);
		if (!number.isEmpty()) GameHud.text(number, left + wordsWidth + gap, centre + GameHud.px(9F), 24F, alpha << 24 | letters);
	}

	/** The font of the display has no Japanese letters. */
	private static boolean ownFont(String words) {
		return words.chars().allMatch(letter -> letter < 0x7F);
	}

	/** The game's letters, for the Japanese ones, are only sharp in whole steps. */
	private static int scale() {
		return Math.max(1, Math.round(18F * GameHud.unit() / 9F));
	}

	static int width(String words) {
		return ownFont(words) ? GameHud.textWidth(words, 24F) : Minecraft.getInstance().font.width(words) * scale();
	}

	/** Around the height centre; Japanese is 18 high. */
	static void words(GuiGraphicsExtractor graphics, String words, int left, int centre, int color) {
		if (ownFont(words)) {
			GameHud.text(words, left, centre + GameHud.px(9F), 24F, color);
			return;
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(left, centre - 4F * scale());
		graphics.pose().scale(scale());
		graphics.text(Minecraft.getInstance().font, Component.literal(words), 0, 0, color, true);
		graphics.pose().popMatrix();
	}
}
