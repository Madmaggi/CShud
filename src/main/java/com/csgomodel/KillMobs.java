package com.csgomodel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * When the first mobs of the blood room can be killed, for a few seconds on the band that also counts down to being revived.
 * The server does not tell: it is a usual time after the Watcher's first words, different on every floor, as other mods use it.
 */
final class KillMobs {
	/** Seconds from the Watcher's first words, for the entrance and floors 1 to 7. */
	private static final float[] WAIT = {24F, 29F, 25F, 25F, 25F, 23.5F, 23.5F, 21F};
	private static final float SHOWN = 3F;

	/** The door opened while the player was here, so the next words of the Watcher are his first. */
	private static boolean open, heard;
	private static long since;
	private static float wait;

	private KillMobs() {}

	static void clear() {
		open = heard = false;
		since = 0L;
	}

	/** Back in the run: the Watcher may have spoken. */
	static void back() {
		if (since == 0L) open = false;
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isBloodDoor(line)) {
			open = true;
		} else if (Words.isWatcherDone(line)) {
			clear(); // all are dead already
		} else if (open && since == 0L && Words.isWatcher(line)) {
			since = System.nanoTime();
			wait = WAIT[number(Dungeon.floor())];
		}
	}

	/** Heard once, when it is first seen. */
	static void tick() {
		if (heard || !isShown()) return;
		heard = true;
		Sounds.alert(Sounds.Cue.ALERT_MOBS, HudPart.ALERTS);
	}

	/** The number in "F7" or "M7"; 0 for the entrance. */
	private static int number(@Nullable String floor) {
		int number = floor == null || floor.isEmpty() ? 0 : Character.digit(floor.charAt(floor.length() - 1), 10);
		return number < 0 || number >= WAIT.length ? 0 : number;
	}

	/** Seconds since it is time; negative before. */
	private static float age() {
		return (System.nanoTime() - since) / 1e9F - wait;
	}

	private static boolean isTime() {
		return since != 0L && age() >= 0F && age() < SHOWN + MessageBand.OPENING;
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
		return since == 0L ? "" : isTime() ? "now" : age() < 0F ? String.format(java.util.Locale.ROOT, "%.1f seconds after the first words", wait) : "over";
	}
}
