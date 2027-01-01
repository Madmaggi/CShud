package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * When the first mobs of the blood room can be killed, for a few seconds on the band that also counts down to being revived.
 * The server does not tell: it is a usual time after the Watcher's first words, different on every floor, as other mods use it.
 * Counted in ticks of the server, so that it does not come too early when the server is slow.
 */
final class KillMobs {
	/** Ticks of the server from the Watcher's first words, for the entrance and floors 1 to 7. */
	private static final int[] WAIT = {480, 580, 500, 500, 500, 470, 470, 420};
	private static final float SHOWN = 3F;

	/** The door opened while the player was here, so the next words of the Watcher are his first. */
	private static boolean open, spoken, heard;
	/** Ticks of all and those that are left; and when it was time, 0: not yet. */
	private static int wait;
	private static float left;
	private static long since;

	private KillMobs() {}

	static void clear() {
		open = spoken = heard = false;
		since = 0L;
	}

	/** Back in the run: the Watcher may have spoken. */
	static void back() {
		if (!spoken) open = false;
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isBloodDoor(line)) {
			open = true;
		} else if (Words.isWatcherDone(line)) {
			clear(); // all are dead already
		} else if (open && !spoken && Words.isWatcher(line)) {
			spoken = true;
			left = wait = WAIT[number(Dungeon.floor())];
		}
	}

	/**
	 * Heard once, when it is first seen.
	 * @param ticks of the server since the last time
	 */
	static void tick(float ticks) {
		if (spoken && since == 0L && (left -= ticks) <= 0F) since = System.nanoTime() + (long) (left / 20F * 1e9F); // long ago, if that was missed
		if (heard || !isShown()) return;
		heard = true;
		Sounds.alert(Sounds.Cue.ALERT_MOBS, HudPart.ALERTS);
	}

	/** The number in "F7" or "M7"; 0 for the entrance. */
	private static int number(@Nullable String floor) {
		int number = floor == null || floor.isEmpty() ? 0 : Character.digit(floor.charAt(floor.length() - 1), 10);
		return number < 0 || number >= WAIT.length ? 0 : number;
	}

	/** Seconds since it is time. */
	private static float age() {
		return (System.nanoTime() - since) / 1e9F;
	}

	private static boolean isTime() {
		return since != 0L && age() < SHOWN + MessageBand.OPENING;
	}

	/** The band can only be used for one thing, and the time until being revived goes first. */
	static boolean isShown() {
		return ModConfig.killMobs && isTime() && !Death.isCounting() && !Bosses.haveBegun() && !Victory.isShown();
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		MessageBand.draw(graphics, screenWidth, "KILL MOBS", "", age(), age() - SHOWN, 0F);
	}

	/** For the recorder and the tests. */
	static String details() {
		return !spoken ? "" : isTime() ? "now" : since == 0L ? String.format(java.util.Locale.ROOT, "%.1f seconds after the first words", wait / 20F) : "over";
	}
}
