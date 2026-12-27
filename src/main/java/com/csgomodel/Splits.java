package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * How long each part of the run took, below each other at the right: until the blood door is open, until the Watcher
 * lets the team pass, until the boss is there, and until the end; on floor 7 each of its bosses is a part. There the first
 * three become one once the boss is there, for there is no room for all. The whole run is below them. Only the time between things the server has said or
 * shown to everyone. Parts that have not begun are not there, nor is one whose begin or end was missed. Beside a part that
 * is over: how much longer or shorter it was than the best one on this floor before this run.
 */
final class Splits {
	/** What the parts are called on a floor; the first boss is always the fourth. */
	private static final String[] USUAL = {"BLOOD OPEN", "WATCHER", "PORTAL", "BOSS"},
			F7 = {"BLOOD OPEN", "WATCHER", "PORTAL", "MAXOR", "STORM", "TERMINALS", "GOLDOR", "NECRON"},
			M7 = {"BLOOD OPEN", "WATCHER", "PORTAL", "MAXOR", "STORM", "TERMINALS", "GOLDOR", "NECRON", "DRAGONS"};
	/** The parts before the boss as one, and the whole run. */
	private static final String ENTRY = "BOSS ENTRY", TOTAL = "TOTAL", GOLDORS = "GOLDOR WITH TERMINALS";
	private static final int BOSS = 3, STORM = 4, TERMINALS = 5, GOLDOR = 6, NECRON = 7, DRAGONS = 8;

	private static final float TOP = 481F, RIGHT = 10F, WIDTH = 290F, ROW = 28F, GAP = 2F;
	private static final int BACK = 0xA0000000, RUNNING = 0xFFEABE54, DONE = 0xFFFFFFFF, OVER = 0xFFB8B8B8, SHORTER = 0xFF7CE07C, LONGER = 0xFFFF5A4D;

	/** When the parts began; the last is the end of the run. 0: not seen. */
	private static final long[] times = new long[M7.length + 1];
	private static String[] names = USUAL;
	/** The part that is running, or how many there are once the run is over; -1 before the start. */
	private static int part = -1;
	/** The part in which the team has lost, which says nothing about how fast it was; -1: none. */
	private static int lost = -1;
	/** The best times on this floor before this run; null until the floor is known. */
	private static @Nullable Map<String, Float> bests;
	/** The bosses of floor 7 whose death was told. */
	private static final Set<Bosses.Kind> killed = EnumSet.noneOf(Bosses.Kind.class);

	/** The part that was running when the player left the run, -1: never; and when they came back last, 0: not yet. */
	private static int leftIn = -1;
	private static long back;
	/** A later part than the known one, by its boss, and since when that is there. */
	private static int later;
	private static long laterSince;
	/** Seconds: a boss that is there this soon after coming back had come before; and so long a later one must be there to believe that lines were missed. */
	private static final float AT_ONCE = 2F, CERTAIN = 2F;
	/** Goldor cannot be hurt before the core is open. */
	private static final float HURT = 0.97F;

	private Splits() {}

	/** The run is left, maybe only for a moment. */
	static void leave() {
		leftIn = part;
		back = 0L;
	}

	static void back() {
		back = System.nanoTime();
	}

	static void clear() {
		leftIn = -1;
		back = laterSince = 0L;
		Arrays.fill(times, 0L);
		part = lost = -1;
		names = USUAL;
		bests = null;
		killed.clear();
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isMap(line)) {
			if (part < 0) reach(0);
		} else if (part < 0) {
			return; // came in later: there is nothing to count from
		} else if (Words.isBloodDoor(line)) {
			reach(1);
		} else if (Words.isWatcherDone(line)) {
			reach(2);
		} else if (Words.isWatcher(line)) {
			if (part == 0 && leftIn == 0) miss(1); // it may not be his first
			else reach(1);
		} else if (Words.isWon(line) || Words.isEnd(line)) {
			if (part == names.length) return;
			int last = part;
			times[last + 1] = times[names.length] = System.nanoTime(); // of this part, and of the run
			part = names.length;
			if (Words.isWon(line)) killed(Bosses.Kind.NECRON);
			if (Words.isWon(line) && last == names.length - 1) {
				done(names[last], nanos(last));
				done(TOTAL, between(0, part));
			} else {
				lost = last;
			}
		} else if (part == BOSS - 1 && Bosses.isFirst(line)) {
			reach(BOSS); // as Odin has it; before the Watcher is done, its copies of bosses speak as well
		} else if (names.length > USUAL.length && part >= BOSS) {
			readSeven(line);
		}
	}

	/** What the bosses of floor 7 say when the next part begins, by the same lines as Odin. */
	private static void readSeven(String line) {
		if (Words.isStormBegin(line)) {
			killed(Bosses.Kind.MAXOR); // in case his bar did not tell
			reach(STORM);
			Lightning.begin();
		} else if (Words.isStormDead(line)) {
			killed(Bosses.Kind.STORM);
			Lightning.end();
		} else if (Words.isTerminals(line)) {
			killed(Bosses.Kind.STORM);
			reach(TERMINALS);
		} else if (Words.isCore(line)) {
			reach(GOLDOR);
		} else if (Words.says(line, "necron", "further than any human")) {
			killed(Bosses.Kind.GOLDOR);
			reach(NECRON);
		} else if (names.length > DRAGONS && part == NECRON && Words.isKing(line)) {
			killed(Bosses.Kind.NECRON);
			reach(DRAGONS);
		}
	}

	/** One of the four is dead: told once, when it was seen how he came, and only until the next part is over. */
	static void killed(Bosses.Kind kind) {
		int from = switch (kind) {
			case MAXOR -> BOSS;
			case STORM -> STORM;
			case GOLDOR -> GOLDOR;
			case NECRON -> NECRON;
			default -> -1;
		};
		if (from < 0 || names.length <= USUAL.length || from > part || part > from + 1 || times[from] == 0L || !killed.add(kind)) return;
		Notices.killed(kind, System.nanoTime() - times[from]);
	}

	/** Whether the team is with the bosses of floor 7. */
	static boolean isSeven() {
		String floor = Dungeon.floor();
		return ("F7".equals(floor) || "M7".equals(floor)) && (part >= BOSS ? part < names.length : Bosses.haveBegun());
	}

	/** The part that is running; empty before and after the run. */
	static String part() {
		return part >= 0 && part < names.length ? names[part] : "";
	}

	static boolean isStorm() {
		return part == STORM;
	}

	static boolean isNecron() {
		return part == NECRON && names.length > USUAL.length;
	}

	/** The boss is there, which its bar tells as well. */
	static void tick() {
		String floor = Dungeon.floor();
		if (part >= 0 && bests == null && floor != null) {
			bests = Bests.of(floor);
			names = floor.equals("F7") ? F7 : floor.equals("M7") ? M7 : USUAL;
		}
		if (part >= 0 && part < BOSS && Bosses.haveBegun()) {
			if (leftIn >= 0 && (back == 0L || (System.nanoTime() - back) / 1e9F < AT_ONCE)) miss(BOSS);
			else reach(BOSS);
		}
		if (part >= BOSS && part < DRAGONS && names.length > USUAL.length) catchUp();
	}

	/** Lines were missed when the boss of a later part is there: the parts between are over, but nobody knows since when. */
	private static void catchUp() {
		int there = names.length > DRAGONS && Dragons.haveCome() ? DRAGONS : Bosses.isFighting(Bosses.Kind.NECRON) ? NECRON
				: Bosses.isFighting(Bosses.Kind.GOLDOR) ? Bosses.health(Bosses.Kind.GOLDOR) < HURT ? GOLDOR : TERMINALS : Bosses.isFighting(Bosses.Kind.STORM) ? STORM : BOSS;
		if (there <= part) {
			laterSince = 0L;
		} else if (laterSince == 0L || there != later) {
			later = there;
			laterSince = System.nanoTime();
		} else if ((System.nanoTime() - laterSince) / 1e9F >= CERTAIN) {
			laterSince = 0L;
			miss(there);
		}
	}

	/** It is this part, but when it began is not known, and neither how long the one before took. */
	private static void miss(int next) {
		for (int i = part + 1; i <= next; i++) times[i] = 0L;
		part = next;
	}

	private static void reach(int next) {
		if (next <= part) return;
		part = next;
		times[next] = System.nanoTime();
		if (next > 0) done(names[next - 1], nanos(next - 1));
		if (next == BOSS) done(ENTRY, between(0, BOSS));
		if (next == NECRON) done(GOLDORS, between(TERMINALS, NECRON));
	}

	private static void done(String name, long nanos) {
		String floor = Dungeon.floor();
		if (nanos <= 0L || floor == null) return;
		if (bests == null) bests = Bests.of(floor); // those from before
		Bests.done(floor, name, nanos / 1e9F);
	}

	/** Against the best time, or empty: there is none, or the part is still running and may become the best. */
	private static String difference(String name, long nanos, boolean running, boolean failed) {
		Float best = bests == null || failed ? null : bests.get(name);
		return best == null ? "" : difference(nanos / 1e9F - best, running);
	}

	private static String difference(float seconds, boolean running) {
		int tenths = Math.round(Math.abs(seconds) * 10F);
		if (running && (seconds < 0F || tenths == 0)) return "";
		String sign = tenths == 0 ? "\u00b1" : seconds < 0F ? "-" : "+";
		return tenths < 600 ? String.format(Locale.ROOT, "%s%d.%d", sign, tenths / 10, tenths % 10) : String.format(Locale.ROOT, "%s%d:%02d", sign, tenths / 600, tenths / 10 % 60);
	}

	/** How long a part took, or takes until now; negative when that is not known. */
	private static long nanos(int index) {
		if (index > part || index >= names.length) return -1L;
		return between(index, index + 1);
	}

	/** From the begin of a part to that of another, or until now when that has not come. */
	private static long between(int from, int to) {
		if (times[from] == 0L) return -1L;
		if (to > part) return System.nanoTime() - times[from];
		return times[to] == 0L ? -1L : times[to] - times[from];
	}

	enum State { WAITING, RUNNING, OVER, FAILED }

	/** One of the four bosses of floor 7, Goldor with his terminals. @param nanos how long it took or takes, negative when that is not known */
	record Phase(Bosses.Kind boss, long nanos, String difference, State state) {}

	/** Whether the four are the parts, and the first of them has begun. */
	static boolean isAtBosses() {
		return names.length > USUAL.length && part >= BOSS;
	}

	static boolean isAtDragons() {
		return names.length > DRAGONS && part == DRAGONS;
	}

	static List<Phase> phases() {
		return List.of(phase(Bosses.Kind.MAXOR, "MAXOR", BOSS, STORM), phase(Bosses.Kind.STORM, "STORM", STORM, TERMINALS),
				phase(Bosses.Kind.GOLDOR, GOLDORS, TERMINALS, NECRON), phase(Bosses.Kind.NECRON, "NECRON", NECRON, DRAGONS));
	}

	private static Phase phase(Bosses.Kind boss, String name, int from, int to) {
		int now = lost >= 0 ? lost : part;
		State state = now < from ? State.WAITING : now >= to ? State.OVER : lost >= 0 ? State.FAILED : State.RUNNING;
		long nanos = state == State.WAITING ? -1L : between(from, state == State.FAILED ? names.length : to);
		return new Phase(boss, nanos, nanos < 0L ? "" : difference(name, nanos, state == State.RUNNING, state == State.FAILED), state);
	}

	static int color(String difference) {
		return difference.startsWith("-") ? SHORTER : difference.startsWith("+") ? LONGER : OVER;
	}

	private record Row(String name, long nanos, String difference, boolean running) {}

	/** @param four whether those of the four bosses are wanted, which are at the top left as long as that is there */
	private static List<Row> rows(boolean four) {
		List<Row> rows = new ArrayList<>();
		if (part < 0) return rows;
		boolean together = names.length > USUAL.length && part >= BOSS;
		if (together) add(rows, ENTRY, between(0, BOSS), false, false);
		for (int i = !together ? 0 : four ? BOSS : DRAGONS; i < names.length; i++) add(rows, names[i], nanos(i), i == part, i == lost);
		add(rows, TOTAL, between(0, names.length), part < names.length, lost >= 0);
		return rows;
	}

	private static void add(List<Row> rows, String name, long nanos, boolean running, boolean failed) {
		if (nanos >= 0L) rows.add(new Row(name, nanos, difference(name, nanos, running, failed), running && !name.equals(TOTAL)));
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		int top = GameHud.px(TOP);
		for (Row row : rows(!BossMap.isShown())) {
			row(graphics, row.name, clock(row.nanos), row.difference, row.running, screenWidth, top);
			top += GameHud.px(ROW + GAP);
		}
	}

	private static void row(GuiGraphicsExtractor graphics, String name, String time, String difference, boolean running, int screenWidth, int top) {
		int right = screenWidth - GameHud.px(RIGHT), left = right - GameHud.px(WIDTH), tall = GameHud.px(ROW), side = Math.max(1, GameHud.px(3F));
		graphics.fill(left, top, right, top + tall, BACK);
		if (running) graphics.fill(left, top, left + side, top + tall, RUNNING);
		GameHud.text(name, left + GameHud.px(12F), top + GameHud.px(20F), 18F, running ? RUNNING : OVER);
		GameHud.text(time, right - GameHud.px(10F) - GameHud.textWidth(time, 18F), top + GameHud.px(20F), 18F, running ? RUNNING : DONE);
		GameHud.text(difference, right - GameHud.px(94F) - GameHud.textWidth(difference, 16F), top + GameHud.px(20F), 16F, color(difference));
	}

	/** To place them outside of a run. */
	static void sample(GuiGraphicsExtractor graphics, int screenWidth) {
		String[] names = {ENTRY, "MAXOR", "STORM", "TERMINALS", "GOLDOR", "NECRON", "DRAGONS", TOTAL};
		String[] times = {"2:41.35", "0:23.10", "0:41.50", "0:48.72", "0:09.85", "0:29.25", "0:12.40", "5:26.17"}, differences = {"-3.2", "+5.4", "+0.8", "-1.1", "+0.3", "-2.0", "", ""};
		for (int i = 0; i < names.length; i++) row(graphics, names[i], times[i], differences[i], i == names.length - 2, screenWidth, GameHud.px(TOP) + i * GameHud.px(ROW + GAP));
	}

	static String clock(long nanos) {
		long hundredths = nanos / 10_000_000L;
		return String.format(Locale.ROOT, "%d:%02d.%02d", hundredths / 6000, hundredths / 100 % 60, hundredths % 100);
	}

	/** For the tests: what is beside the times. */
	static String differences() {
		StringBuilder text = new StringBuilder();
		for (Row row : rows(true)) text.append('[').append(row.difference).append(']');
		return text.toString();
	}

	/** For the recorder and the tests. */
	static String details() {
		StringBuilder text = new StringBuilder();
		for (Row row : rows(true)) if (!row.name.equals(TOTAL)) text.append(text.isEmpty() ? "" : ", ").append(row.name).append(row.running ? " running" : "");
		return text.toString();
	}
}
