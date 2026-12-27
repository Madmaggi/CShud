package com.csgomodel;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How far the team is with the terminals of floor 7, in the band above the emblem: just what the chat says to everyone, put
 * together. That is how many are done in this section and of which kind, and whether its gate is gone.
 * When the gate opens it closes, and the next section comes with its begin.
 */
public final class Terminals {
	private static final int SECTIONS = 4;
	/** Such as Name activated a terminal! (3/7); behind the name there can be a sign. */
	private static final Pattern DONE = Pattern.compile("^(?:\\[[^]]+]\\s*)*(\\w{1,16})\\b[^\\w:]* (?:activated|completed) (?:an? )?(terminal|lever|device)\\W+(\\d{1,2})/(\\d{1,2})\\b", Pattern.CASE_INSENSITIVE);
	private static final int GREEN = 0xFF7CE07C, QUIET = 0xFFB4BAC0, WHITE = 0xFFFFFFFF, GOLD = 0xFFEABE54, EMPTY = 0x40FFFFFF, BACK = 0xB0000000;
	/** Every section has as many levers and one device; the rest are terminals. */
	private static final int LEVERS = 2, DEVICES = 1;
	private static final float WIDTH = 340F, HEIGHT = 74F, FLASH = 0.4F;

	/** A section stays this long after its last one is done, and closes to the middle then. */
	private static final float HOLD = 0.7F;

	private static final class Section {
		/** From 1; 0: not known, for its begin was missed. */
		private final int number;
		private int done, all, terminals, levers, devices;
		private boolean gate;
		/** Some were not seen being done, so it is not known of which kind they are. */
		private boolean missed;
		/** When it is shown from, when the last of them was done, and when it is over; 0: not yet. */
		private final long since;
		private long last, over;

		private Section(int number, long since) {
			this.number = number;
			this.since = since;
		}

		private boolean isDone() {
			return all > 0 && done >= all;
		}

		/** How many there are; before the first is done, as many as there always are. */
		private int all() {
			return all > 0 ? all : number == 2 ? 8 : 7;
		}

		private void end() {
			if (over == 0L) over = System.nanoTime();
		}

		private long gone() {
			return over + (long) ((HOLD + MessageBand.OPENING) * 1e9F);
		}

		private boolean isShown() {
			long now = System.nanoTime();
			return now >= since && (over == 0L || now < gone());
		}
	}

	/** The one the team is in, and the one before that while it closes. */
	private static @Nullable Section section, before;

	private Terminals() {}

	static void clear() {
		section = before = null;
	}

	/** Back in the run: which section it is and what is done of it comes with the next one that is done. */
	static void back() {
		clear();
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isTerminals(line)) {
			before = null;
			section = new Section(1, System.nanoTime());
		} else if (Words.isCore(line)) {
			if (section != null) section.end();
			before = section;
			section = null;
		} else if (Words.isEnd(line)) {
			clear();
		} else if (section != null && isOpening(line)) {
			section.end();
		} else if (section != null && Words.has(line, "gate", "destroyed")) {
			section.gate = true;
			if (section.isDone() || section.over != 0L) next();
		} else {
			Matcher matcher = DONE.matcher(line);
			if (matcher.find()) one(matcher.group(2).toLowerCase(Locale.ROOT), Integer.parseInt(matcher.group(3)), Integer.parseInt(matcher.group(4)));
		}
	}

	/** The server also writes in the middle of the screen that the gate opens, as a title or below an empty one, which is when the section is over. */
	public static void title(Component title) {
		String text = ChatFormatting.stripFormatting(title.getString());
		Enraged.read(text);
		if (section != null && isOpening(text)) section.end();
	}

	/** The gate will open in 5 seconds! It says so when all of the section are done and the gate is still there. */
	private static boolean isOpening(String text) {
		return Words.has(text, "gate", "open");
	}

	private static void one(String kind, int number, int of) {
		if (of == 0 || number > of) return;
		if (section == null) section = new Section(0, System.nanoTime());
		if (number < section.done) next(); // it never goes back, so the end of a section was missed
		section.missed |= number != section.done + 1;
		section.done = number;
		section.all = of;
		section.last = System.nanoTime();
		switch (kind) {
			case "lever" -> section.levers++;
			case "device" -> section.devices++;
			default -> section.terminals++;
		}
		if (section.isDone() && section.gate && section.number != SECTIONS) next(); // the last one has no gate
	}

	/** The next one comes when this one has closed. */
	private static void next() {
		section.end();
		before = section;
		section = new Section(section.number > 0 ? Math.min(section.number + 1, SECTIONS) : 0, Math.max(System.nanoTime(), section.gone()));
	}

	private static @Nullable Section shown() {
		return before != null && before.isShown() ? before : section != null && section.isShown() ? section : null;
	}

	static boolean isShown() {
		return shown() != null;
	}

	private static float ago(long time) {
		return time == 0L ? Float.MAX_VALUE : (System.nanoTime() - time) / 1e9F;
	}

	/** Ends at the given height. Returns where it starts. */
	static int draw(GuiGraphicsExtractor graphics, int middle, int bottom) {
		Section shown = shown();
		if (shown == null) return bottom;
		float open = Math.clamp(ago(shown.since) / MessageBand.OPENING, 0F, 1F), light = 1F - Math.clamp((ago(shown.since) - MessageBand.OPENING) / MessageBand.CLEARING, 0F, 1F);
		if (shown.over != 0L) open *= 1F - Math.clamp((ago(shown.over) - HOLD) / MessageBand.OPENING, 0F, 1F);
		int half = Math.round(GameHud.px(WIDTH) / 2F * open), top = bottom - GameHud.px(HEIGHT), side = Math.max(1, GameHud.px(3F)), color = shown.isDone() ? GREEN : GOLD;
		if (half <= side) return top;
		int left = middle - half, right = middle + half;
		graphics.fill(left, top, right, bottom, BACK);
		if (open >= 1F) front(graphics, shown, left, right, top);
		if (light > 0F) graphics.fill(left, top, right, bottom, Math.round(255F * light) << 24 | 0xFFFFFF);
		graphics.fill(left, top, left + side, bottom, color);
		graphics.fill(right - side, top, right, bottom, color);
		return top;
	}

	private static void front(GuiGraphicsExtractor graphics, Section shown, int left, int right, int top) {
		int all = shown.all(), pad = GameHud.px(16F), gap = Math.max(1, GameHud.px(3F)), wide = right - left - 2 * pad;
		float flash = 1F - Math.clamp(ago(shown.last) / FLASH, 0F, 1F);
		String number = shown.done + "/" + all;
		GameHud.picture("c4", left + pad + GameHud.pictureWidth("c4", 22F), top + GameHud.px(19F), 22F, WHITE, false);
		GameHud.text(shown.number > 0 ? "TERMINALS " + shown.number + "/" + SECTIONS : "TERMINALS", left + pad + GameHud.px(28F), top + GameHud.px(27F), 22F, WHITE);
		GameHud.text(number, right - pad - GameHud.textWidth(number, 22F), top + GameHud.px(27F), 22F, shown.isDone() ? GREEN : ARGB.srgbLerp(flash, GOLD, WHITE));
		for (int i = 0; i < all; i++) {
			int from = left + pad + (wide + gap) * i / all, to = left + pad + (wide + gap) * (i + 1) / all - gap;
			graphics.fill(from, top + GameHud.px(36F), to, top + GameHud.px(44F), i < shown.done ? i == shown.done - 1 ? ARGB.srgbLerp(flash, GREEN, WHITE) : GREEN : EMPTY);
		}
		if (shown.missed) return;
		int kinds = all - LEVERS - DEVICES;
		String[] texts = {"TERMS " + shown.terminals + "/" + kinds, "LEVERS " + shown.levers + "/" + LEVERS, "DEVICE " + shown.devices + "/" + DEVICES, shown.number == SECTIONS ? "" : "GATE"};
		boolean[] over = {shown.terminals >= kinds, shown.levers >= LEVERS, shown.devices >= DEVICES, shown.gate};
		int free = wide;
		for (String text : texts) free -= GameHud.textWidth(text, 16F);
		int x = left + pad, between = free / (shown.number == SECTIONS ? 2 : 3);
		for (int i = 0; i < texts.length; i++) {
			GameHud.text(texts[i], x, top + GameHud.px(64F), 16F, over[i] ? GREEN : QUIET);
			x += GameHud.textWidth(texts[i], 16F) + between;
		}
	}

	/** For the recorder and the tests. */
	static String details() {
		if (section == null) return "";
		return "section " + section.number + " " + section.done + "/" + section.all + ", terminals " + section.terminals + ", levers " + section.levers + ", device " + section.devices
				+ (section.gate ? ", gate" : "") + (section.over != 0L ? ", over" : "");
	}
}
