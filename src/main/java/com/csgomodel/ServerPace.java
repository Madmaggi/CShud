package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Util;

import java.util.ArrayDeque;

/**
 * How fast the server runs and how far away it is, from what it sends by itself. Only read: this mod never asks it.
 * The answer to a ping is seen when the game (F3 with its charts) or another mod has asked.
 */
public final class ServerPace {
	/** The server tells the time every 20 of its ticks. */
	private static final int TICKS = 20, KEPT = 6, LEAST = 3, PINGS = 5;
	/** The same time again this soon is no sign of how fast it runs. */
	private static final long AGAIN = 500L;
	/** Later than this, the time is missing: the server hangs. */
	private static final long LATE = 1500L;
	/** Ticks without a sign, after which some of them were missed. */
	private static final double MISSED = 100D;
	private static final long PING_LASTS = 15_000L;

	private static final ArrayDeque<Long> times = new ArrayDeque<>(), pings = new ArrayDeque<>();
	private static long gameTime, ponged;
	/** Ticks of the server until its last sign, when that was, and how many of them were handed out by {@link #ticks}. */
	private static double counted, handed;
	private static long signed;
	/** The count and the moment of the last time the server told. */
	private static double timeCounted;
	private static long timeAt;
	/** Hypixel sends a ping with each of its ticks, which is what other mods count as well. When the last one came, how many came close together, and whether they are what is counted. */
	private static long pinged;
	private static int row;
	private static boolean pinging;
	private static final int ENOUGH = 20;
	/** Seconds: later than this, the next one is not of the same row; and after the longer one the pings are over. */
	private static final float CLOSE = 0.5F, OVER = 2F;
	/** The same as of the last tick in the run, which is where the count goes on after coming back to it; the time is 0 when there is none. */
	private static double keptCounted;
	private static long keptGame, keptAt;
	/** Since when it is tried to find out how many ticks were missed; 0: that is not needed. */
	private static long returning;
	private static boolean away, sure = true;
	/** So long the time of the server is waited for then. */
	private static final float WAITED = 3F;

	private ServerPace() {}

	static synchronized void clear() {
		times.clear();
		pings.clear();
		if (pinging) counted = now();
		pinging = false;
		row = 0;
		ponged = 0L;
	}

	/** As it arrives, on the thread of the network, so that a slow picture does not count. */
	public static synchronized void time(long game) {
		long now = Util.getMillis();
		if (!times.isEmpty() && game == gameTime && now - times.getLast() < AGAIN) return;
		sign(game - gameTime);
		gameTime = game;
		times.addLast(now);
		if (times.size() > KEPT) times.removeFirst();
	}

	/**
	 * The count goes on to exactly this moment. By how much, the time itself tells; should it stand still there or be that of
	 * another world, it is one more of those the server sends every 20 ticks. The pings are more exact, as long as they come.
	 */
	private static void sign(long passed) {
		long now = Util.getNanos();
		pinging &= (now - pinged) / 1e9F < OVER;
		if (!pinging) {
			if (timeAt != 0L) {
				double expected = (now - timeAt) / 1e9D * TICKS;
				if (passed > 0L && passed >= expected * 0.1D && passed <= expected * 1.25D + 10D) counted = timeCounted + passed;
				else counted = timeCounted + (times.isEmpty() || expected > MISSED ? expected : TICKS);
			}
			signed = now;
		}
		timeCounted = counted;
		timeAt = now;
	}

	/** A ping of the server has arrived. */
	public static synchronized void pinged() {
		long now = Util.getNanos();
		row = (now - pinged) / 1e9F < CLOSE ? row + 1 : 1;
		pinged = now;
		if (pinging) counted++;
		else if (row < ENOUGH) return;
		else counted = now();
		pinging = true;
		signed = now;
	}

	/** Ticks of the server, counted from any time: only the difference between two of them says something. */
	static synchronized double now() {
		if (signed == 0L) signed = Util.getNanos();
		float pace = tps();
		double since = (Util.getNanos() - signed) / 1e9D * (pace < 0F ? TICKS : pace);
		return counted + (pinging ? Math.min(1D, since) : times.isEmpty() ? since : Math.min(TICKS, since)); // it would have told that there are more
	}

	/** The run is left, maybe only for a moment. */
	static synchronized void leave() {
		away = true;
		sure = false;
		returning = 0L;
	}

	/** Back in the same run. */
	static synchronized void back() {
		away = false;
		returning = Util.getNanos();
	}

	/** Another run: nothing that was counted before matters. */
	static synchronized void forget() {
		away = false;
		sure = true;
		returning = keptAt = 0L;
	}

	/** Whether the count is right to the tick, also over the time the player was away. */
	static synchronized boolean isSure() {
		return sure;
	}

	/** How many ticks were missed. When the server does not tell, the time that has passed must do, which is not exact. */
	private static void find() {
		if (returning == 0L) return;
		double expected = (timeAt - keptAt) / 1e9D * TICKS;
		long passed = gameTime - keptGame;
		if (keptAt != 0L && !times.isEmpty() && passed > 0L && passed >= expected * 0.5D - TICKS && passed <= expected * 1.1D + TICKS) {
			double missed = keptCounted + passed - timeCounted;
			counted += missed;
			timeCounted += missed;
			sure = true;
		} else if ((Util.getNanos() - returning) / 1e9F < WAITED) {
			return;
		} else {
			DamageTicks.clear();
			sure = true; // for what begins from now on
		}
		returning = 0L;
	}

	/** @param asked when the question was sent */
	public static synchronized void pong(long asked) {
		long now = Util.getMillis();
		if (asked > now || now - asked > PING_LASTS) return; // not a time of this game
		if (now - ponged > PING_LASTS) pings.clear();
		ponged = now;
		pings.addLast(now - asked);
		if (pings.size() > PINGS) pings.removeFirst();
	}

	/** Up to 20, or negative when not known yet. */
	static synchronized float tps() {
		if (times.size() < LEAST) return -1F;
		long last = times.getLast(), waiting = Util.getMillis() - last, passed = last - times.getFirst();
		if (waiting > LATE) passed += waiting - 1000L;
		return Math.clamp(TICKS * 1000F * (times.size() - 1) / Math.max(1L, passed), 0F, TICKS);
	}

	/** Ticks of the server since the last call, as far as is known: a time that is counted in them goes on as slowly as it does. Below 0 when it was fewer than thought. */
	static synchronized float ticks() {
		find();
		if (!away && returning == 0L) {
			keptGame = gameTime;
			keptAt = times.isEmpty() ? 0L : timeAt;
			keptCounted = timeCounted;
		}
		double before = handed;
		handed = now();
		return (float) (handed - before);
	}

	/** Ticks since that was called last. */
	static synchronized float sinceTick() {
		return (float) Math.max(0D, now() - handed);
	}

	/** For the recorder. */
	static synchronized String details() {
		return String.format(java.util.Locale.ROOT, "%d, counted %.1f by %s%s", gameTime, now(), pinging ? "pings" : "time", sure ? "" : ", not sure");
	}

	/** In milliseconds, or negative when not known. */
	static int ping(Minecraft minecraft) {
		synchronized (ServerPace.class) {
			if (!pings.isEmpty() && Util.getMillis() - ponged < PING_LASTS) return (int) Math.round(pings.stream().mapToLong(Long::longValue).average().orElse(0D));
		}
		PlayerInfo own = minecraft.player == null ? null : minecraft.player.connection.getPlayerInfo(minecraft.player.getUUID());
		return own == null || own.getLatency() <= 1 ? -1 : own.getLatency(); // servers that do not tell send 0 or 1
	}
}
