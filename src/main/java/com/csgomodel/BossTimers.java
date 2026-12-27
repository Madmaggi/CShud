package com.csgomodel;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Times in the fights of floor 7 that begin with something everyone sees or hears and always take as long, on a card above
 * the emblem that goes into the row when its time is over ({@link Notices}). They are counted in ticks of the server.
 */
public final class BossTimers {
	private static final float MAXOR = 83F, CRYSTAL = 34F, PURPLE = 62F, TERMINALS = 64F, RELIC = BossMap.RELICS;

	private static boolean purple, relic;

	private BossTimers() {}

	static void clear() {
		purple = relic = false;
	}

	/** Back in the run: the first purple pad may be over. */
	static void back() {
		purple |= Splits.isStorm();
	}

	private static boolean isOn() {
		return ModConfig.bossTimers && GameHud.isOn() && Splits.isSeven();
	}

	/** A line of the chat, without its colours; after {@link Splits}, which knows by it who is there. */
	static void read(String line) {
		if (!isOn()) return;
		if (Words.says(line, "maxor", "well well well", "look whos here")) {
			Notices.timer(Notices.Icon.MAXOR, MAXOR);
		} else if (Words.says(line, "maxor", "that beam") || Words.says(line, "maxor", "you tricked me")) {
			Notices.timer(Notices.Icon.CRYSTAL, CRYSTAL);
		} else if (!purple && (Words.says(line, "storm", "energy heed my call") || Words.says(line, "storm", "thunder let me be your catalyst"))) {
			purple = true;
			Notices.timer(Notices.Icon.PURPLE, PURPLE);
		} else if (Words.isStormDead(line)) {
			Notices.endTimer(Notices.Icon.PURPLE);
			Notices.timer(Notices.Icon.TERMINALS, TERMINALS);
		}
	}

	/** A title the server shows. */
	public static void title(Component title) {
		String text = title.getString().replaceAll("\u00a7.", "").strip();
		if (Splits.isStorm()) Lightning.title(text);
	}

	/** The sound with which Necron dies: louder than any other of its kind. */
	public static void sound(SoundEvent sound, float volume, float pitch) {
		if (volume != 15F || pitch != 1F || !sound.location().equals(SoundEvents.WITHER_HURT.location()) || !Splits.isNecron()) return;
		Splits.killed(Bosses.Kind.NECRON);
		BossMap.necronDead();
		if (relic || !"M7".equals(Dungeon.floor()) || !isOn()) return;
		relic = true;
		Notices.timer(Notices.Icon.RELIC, RELIC);
	}
}
