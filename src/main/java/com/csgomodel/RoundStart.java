package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The start of a run in the way of CS2's rounds: the time to buy while the team gets ready, the last seconds, and go.
 * Follows what the server writes on the scoreboard and in the chat, and only shows and plays something: nothing is
 * pressed, sent or held up. Whoever comes in once the run is on sees none of it.
 */
final class RoundStart {
	private enum Phase { NONE, WAITING, COUNTING, STARTED }

	private static final Pattern READY = Pattern.compile("^(?:\\[[^]]+]\\s*)*(\\w{1,16}) is now ready\\W*$", Pattern.CASE_INSENSITIVE);
	private static final Pattern COUNT = Pattern.compile("^\\W*(?:\\w+ )?starting in (\\d{1,2})\\s*s(?:ec\\w*)?\\W*$", Pattern.CASE_INSENSITIVE);

	private static final float FADE = 0.5F;
	/** The scoreboard is behind the chat by up to a second, so for this long it cannot take the count back. */
	private static final float COUNT_HOLDS = 2F;
	/** Being ready can be said before the scoreboard tells that this is a dungeon. */
	private static final float READY_HOLDS = 3F;

	private static final float GO_SHOWN = 3.7F;

	private static Phase phase = Phase.NONE;
	private static long since, countAt, readyAt, bannerAt;
	private static boolean ownReady;
	private static @Nullable String count;

	private RoundStart() {}

	/** Another world. */
	static void clear() {
		phase = Phase.NONE;
		count = null;
		countAt = readyAt = 0;
	}

	/** What the scoreboard says now; at most one of these is true. */
	static void look(boolean waiting, boolean starting, boolean running) {
		if (phase == Phase.STARTED) return;
		if (running) {
			if (phase == Phase.NONE) enter(Phase.STARTED, false); // came in later
			else enter(Phase.STARTED, true);
		} else if (starting) {
			if (phase != Phase.COUNTING) enter(Phase.COUNTING, true);
		} else if (waiting && phase != Phase.WAITING && (countAt == 0 || ago(countAt) > COUNT_HOLDS)) {
			enter(Phase.WAITING, true);
			count = null;
		}
	}

	/** A line of chat, also from outside a dungeon. */
	static void read(String line) {
		if (phase == Phase.STARTED) return;
		Matcher matcher = READY.matcher(line);
		if (matcher.find()) {
			var player = Minecraft.getInstance().player;
			ownReady = player != null && matcher.group(1).equals(player.getGameProfile().name());
			readyAt = System.nanoTime();
			if (phase != Phase.NONE) ready();
			return;
		}
		if (!Dungeon.isInside()) return;
		if ((matcher = COUNT.matcher(line)).find()) {
			if (phase != Phase.COUNTING) enter(Phase.COUNTING, true);
			if (count == null) bannerAt = System.nanoTime();
			count = matcher.group(1);
			countAt = System.nanoTime();
			if (soundsOn()) Sounds.start(Sounds.Cue.COUNT);
		} else if ((phase == Phase.WAITING || phase == Phase.COUNTING) && Words.isStart(line)) {
			enter(Phase.STARTED, true);
		}
	}

	private static void enter(Phase to, boolean seen) {
		Phase from = phase;
		phase = to;
		if (from == Phase.NONE) {
			since = System.nanoTime();
			if (seen && readyAt != 0 && ago(readyAt) < READY_HOLDS) ready();
		}
		if (to != Phase.STARTED) return;
		since = seen ? System.nanoTime() : System.nanoTime() - 60_000_000_000L; // long over
		if (!seen) return;
		DungeonTexts.newRun();
		if (count == null) bannerAt = since;
		if (soundsOn()) {
			Sounds.start(Sounds.Cue.LETS_GO);
			Sounds.startMusic();
		}
	}

	private static void ready() {
		readyAt = 0;
		if (soundsOn()) Sounds.start(ownReady ? Sounds.Cue.PICK_UP : Sounds.Cue.BUY);
	}

	private static boolean soundsOn() {
		return ModConfig.effects && !Safety.disabled(Safety.Feature.START);
	}

	private static float ago(long time) {
		return (System.nanoTime() - time) / 1e9F;
	}

	/** Before the start, while the team is still to get ready: CS2's sign for being where things can be bought. */
	static boolean isWaiting() {
		return phase == Phase.WAITING || phase == Phase.COUNTING;
	}

	static boolean isCounting() {
		return phase == Phase.COUNTING;
	}

	static boolean isStarted() {
		return phase == Phase.STARTED;
	}

	/** How much of the colours of the time to buy is on the world, 0 to 1. */
	static float colours() {
		if (!ModConfig.effects || !CsgoModelClient.isActive() || phase == Phase.NONE) return 0F;
		float share = Math.clamp(ago(since) / FADE, 0F, 1F);
		return phase == Phase.STARTED ? 1F - share : share;
	}

	static boolean isBannerShown() {
		return ModConfig.effects && !Safety.disabled(Safety.Feature.START)
				&& (phase == Phase.COUNTING && count != null || phase == Phase.STARTED && ago(since) < GO_SHOWN + MessageBand.OPENING);
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		boolean go = phase == Phase.STARTED;
		float started = ago(since);
		MessageBand.draw(graphics, screenWidth, go ? "MATCH STARTING" : "MATCH STARTING IN", go ? "" : count + "...", ago(bannerAt), go ? started - GO_SHOWN : 0F,
				go ? 0.6F * (1F - Math.clamp(started / MessageBand.CLEARING, 0F, 1F)) : 0F); // flashes on the start
	}
}
