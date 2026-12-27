package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The dragons of the Wither King, by the lines of the scoreboard, which the display hides: a bar with the name and the health
 * for each above the times of the run, which comes in from the left, and once it is dead turns red and leaves to the right.
 * All five are by their faces in the bar at the top. Nothing is read from the dragons themselves.
 */
enum Dragons {
	/** The names are those of the server; the colours those of their statues. In front of these, flames tell that one is coming. */
	POWER(0xFFFF5555, 24, 30, 56, 62),
	FLAME(0xFFFFAA00, 82, 88, 53, 59),
	APEX(0xFF55FF55, 23, 29, 91, 97),
	ICE(0xFF55FFFF, 82, 88, 91, 97),
	SOUL(0xFFD060FF, 53, 59, 122, 128);

	/** Such as - Ice Dragon 1B and a heart. */
	private static final Pattern ALIVE = Pattern.compile("^\\W*(\\w+) Dragon\\W+([\\d,.]{1,14})\\s*([KMB]?)\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern NONE = Pattern.compile("\\bno alive dragons?\\b", Pattern.CASE_INSENSITIVE);
	/** Seconds that one must be missing on the scoreboard, which is not always written at once. */
	private static final float MISSING = 0.4F;
	/** The same when it says nothing about any of them. */
	private static final float UNTOLD = 2F;
	/** Of the bars: where they end at the bottom, and their lengths. */
	private static final float BOTTOM = 475F, RIGHT = 10F, WIDTH = 290F, HEIGHT = 40F, STEP = 45F, HEAD = 34F;
	/** Seconds to come in, to be red, and to leave. */
	private static final float COMING = 0.35F, RED = 0.55F, LEAVING = 0.35F;
	private static final int WHITE = 0xFFFFFFFF, TRACK = 0x40FFFFFF, BACK = 0xB0000000, DEAD = 0xFFFF2020;

	final int color;
	private final int fromX, toX, fromZ, toZ;

	/** What the scoreboard has said last, its share of the most it had, and since when; came is 0 before the first time. */
	private String health = "";
	private @Nullable Float share;
	private double most;
	private boolean alive, beaten;
	/** It was there since the player has come (back) to the run. */
	private boolean seen;
	private long came, missing, died;
	/** The place of its bar, counted from the lowest one. */
	private float place;

	private static long lastFrame;
	/** The run is won: what the scoreboard says is old. */
	private static boolean won;
	/** When the Wither King has counted one whose death the scoreboard has not told yet, or 0. */
	private static long counted;
	/** Seconds between the two. */
	private static final float TOGETHER = 4F;

	Dragons(int color, int fromX, int toX, int fromZ, int toZ) {
		this.color = color;
		this.fromX = fromX;
		this.toX = toX;
		this.fromZ = fromZ;
		this.toZ = toZ;
	}

	/** For the bar at the top. @param health share of the most it had; null: not seen yet */
	record Face(int color, @Nullable Float health, boolean dead) {}

	static void clear() {
		won = false;
		counted = 0L;
		for (Dragons dragon : values()) {
			dragon.health = "";
			dragon.share = null;
			dragon.most = 0D;
			dragon.alive = dragon.beaten = false;
			dragon.came = dragon.missing = dragon.died = 0L;
		}
	}

	/** The one whose flames are there, or null. */
	static @Nullable Dragons at(double x, double z) {
		for (Dragons dragon : values()) if (x >= dragon.fromX && x <= dragon.toX && z >= dragon.fromZ && z <= dragon.toZ) return dragon;
		return null;
	}

	/** Whether the scoreboard has shown a dragon in this run. */
	static boolean haveCome() {
		return Arrays.stream(values()).anyMatch(dragon -> dragon.came != 0L);
	}

	boolean isAlive() {
		return alive;
	}

	boolean hasDiedSince(long time) {
		return died != 0L && died - time > 0L;
	}

	/** Whether it is dead for good. */
	boolean isBeaten() {
		return beaten;
	}

	double x() {
		return (fromX + toX) / 2D + 0.5D;
	}

	double z() {
		return (fromZ + toZ) / 2D + 0.5D;
	}

	/** The Wither King has said so: it is the one that died last, or that will be told to have died next. */
	static void counted() {
		long now = System.nanoTime();
		Dragons last = null;
		for (Dragons dragon : values()) {
			if (!dragon.alive && !dragon.beaten && dragon.died != 0L && seconds(now - dragon.died) < TOGETHER && (last == null || dragon.died > last.died)) last = dragon;
		}
		if (last == null) counted = now;
		else last.beaten = true;
	}

	static List<Face> faces() {
		return Arrays.stream(values()).map(dragon -> new Face(dragon.color, dragon.share, !dragon.alive && dragon.died != 0L)).toList();
	}

	/** All lines of the scoreboard, without their colours. */
	static void look(List<String> lines) {
		Map<String, Matcher> found = new HashMap<>();
		boolean told = false;
		for (String line : lines) {
			Matcher matcher = ALIVE.matcher(line);
			if (NONE.matcher(line).find()) {
				told = true;
			} else if (matcher.find()) {
				told = true;
				found.put(matcher.group(1).toUpperCase(Locale.ROOT), matcher);
			}
		}
		if (won || lines.isEmpty()) return;
		long now = System.nanoTime();
		for (Dragons dragon : values()) {
			Matcher line = found.get(dragon.name());
			double left = line == null ? 0D : number(line.group(2), line.group(3));
			if (left > 0D) {
				if (!dragon.alive) dragon.came = now;
				dragon.alive = dragon.seen = true;
				dragon.beaten = false;
				dragon.missing = 0L;
				dragon.health = line.group(2) + line.group(3).toUpperCase(Locale.ROOT);
				dragon.most = Math.max(dragon.most, left);
				dragon.share = (float) (left / dragon.most);
			} else if (dragon.alive) {
				if (dragon.missing == 0L) dragon.missing = now;
				if (line != null || seconds(now - dragon.missing) >= (told ? MISSING : UNTOLD)) dragon.die(now);
			}
		}
	}

	/** Back in the run: when one is not there any more, nobody knows since when. */
	static void back() {
		for (Dragons dragon : values()) dragon.seen = false;
	}

	/** The fight is won: the scoreboard may not have come that far. */
	static void won() {
		won = true;
		for (Dragons dragon : values()) {
			if (dragon.alive) dragon.die(System.nanoTime());
			dragon.beaten |= dragon.died != 0L;
		}
	}

	private void die(long now) {
		alive = false;
		died = now;
		share = 0F;
		if (counted != 0L && seconds(now - counted) < TOGETHER) beaten = true;
		counted = 0L;
		if (seen) Notices.killed(this, (missing == 0L ? now : missing) - came);
	}

	private static double number(String digits, String unit) {
		try {
			return Double.parseDouble(digits.replace(",", "")) * switch (unit.toUpperCase(Locale.ROOT)) {
				case "K" -> 1e3;
				case "M" -> 1e6;
				case "B" -> 1e9;
				default -> 1;
			};
		} catch (NumberFormatException e) {
			return 0D;
		}
	}

	private static float seconds(long nanos) {
		return nanos / 1e9F;
	}

	private boolean isBarShown(long now) {
		return alive || died != 0L && seconds(now - died) < RED + LEAVING;
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		long now = System.nanoTime();
		float follow = 1F - (float) Math.exp(-12F * Math.min(0.1F, seconds(now - lastFrame)));
		lastFrame = now;
		List<Dragons> shown = Arrays.stream(values()).filter(dragon -> dragon.isBarShown(now)).sorted(Comparator.comparingLong(dragon -> dragon.came)).toList();
		for (int i = 0; i < shown.size(); i++) {
			Dragons dragon = shown.get(i);
			float age = seconds(now - dragon.came), over = dragon.alive ? 0F : seconds(now - dragon.died);
			dragon.place = age < 0.1F ? i : dragon.place + (i - dragon.place) * follow;
			float in = 1F - (float) Math.pow(1F - Math.clamp(age / COMING, 0F, 1F), 3D), out = Math.clamp((over - RED) / LEAVING, 0F, 1F);
			bar(graphics, screenWidth, dragon, dragon.place, dragon.health, dragon.share == null ? 0F : dragon.share, (in - 1F) * WIDTH + out * out * (WIDTH + RIGHT), in * (1F - out), dragon.alive ? -1F : over);
		}
	}

	static void sample(GuiGraphicsExtractor graphics, int screenWidth) {
		bar(graphics, screenWidth, ICE, 0F, "1B", 1F, 0F, 1F, -1F);
		bar(graphics, screenWidth, SOUL, 1F, "412M", 0.41F, 0F, 1F, -1F);
	}

	/** @param aside how far it is from its place, seen how much of it can be seen, dead seconds since then or negative */
	private static void bar(GuiGraphicsExtractor graphics, int screenWidth, Dragons dragon, float place, String health, float share, float aside, float seen, float dead) {
		int left = screenWidth - GameHud.px(RIGHT + WIDTH - aside), right = left + GameHud.px(WIDTH), tall = GameHud.px(HEIGHT), top = GameHud.px(BOTTOM - HEIGHT - place * STEP);
		if (seen < 0.03F) return;
		// white for a moment, then red
		int color = dead < 0F ? dragon.color : DEAD;
		int back = dead < 0F ? BACK : ARGB.srgbLerp(Math.clamp(1F - dead / 0.25F, 0F, 1F), 0xE0C01010, 0xFFFFFFFF);
		graphics.fill(left, top, right, top + tall, faded(back, seen));
		graphics.fill(left, top, left + Math.max(1, GameHud.px(3F)), top + tall, faded(color, seen));
		if (dead >= 0F) { // the light around it
			float light = 1F - Math.clamp(dead / RED, 0F, 1F);
			for (int i = 1; i <= 4; i++) {
				int out = GameHud.px(2.5F * i);
				graphics.outline(left - out, top - out, right - left + 2 * out, tall + 2 * out, faded(0x90FF2020, seen * light / i));
			}
		}
		int head = GameHud.px(HEAD), from = left + GameHud.px(10F) + head + GameHud.px(8F), to = right - GameHud.px(10F);
		TeamBar.head(graphics, dragon.color, dead >= 0F, left + GameHud.px(9F), top + (tall - head) / 2, head, seen);
		int text = faded(dead < 0F ? dragon.color : WHITE, seen);
		GameHud.text(dragon.name() + " DRAGON", from, top + GameHud.px(21F), 18F, text);
		String value = dead < 0F ? health : "DEAD";
		GameHud.text(value, to - GameHud.textWidth(value, 18F), top + GameHud.px(21F), 18F, faded(WHITE, seen));
		graphics.fill(from, top + GameHud.px(27F), to, top + GameHud.px(34F), faded(TRACK, seen));
		graphics.fill(from, top + GameHud.px(27F), from + Math.round((to - from) * share), top + GameHud.px(34F), faded(color, seen));
	}

	static int faded(int color, float seen) {
		return Math.round((color >>> 24) * Math.clamp(seen, 0F, 1F)) << 24 | color & 0xFFFFFF;
	}

	/** For the recorder and the tests. */
	static String details() {
		StringBuilder text = new StringBuilder();
		for (Dragons dragon : values()) {
			if (dragon.came == 0L) continue;
			text.append(text.isEmpty() ? "" : ", ").append(dragon.name());
			text.append(dragon.alive ? String.format(Locale.ROOT, " %s %.2f", dragon.health, dragon.share) : " dead");
		}
		return text.toString();
	}
}
