package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The score of the run as other dungeon mods work it out: from the player list, the scoreboard and the chat, with
 * the Watcher's and the boss's room counted from the beginning. So it is what the run would end with now, not a number
 * the server shows. Nothing is asked of any server.
 */
final class Score {
	private static final Pattern ROOMS = Pattern.compile("\\bcompleted rooms\\W+(\\d{1,3})\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern SECRETS = Pattern.compile("\\bsecrets found\\W+(\\d{1,3}(?:\\.\\d+)?)\\s*%", Pattern.CASE_INSENSITIVE);
	private static final Pattern DEATHS = Pattern.compile("\\bdeaths\\W+(\\d{1,3})\\b", Pattern.CASE_INSENSITIVE);
	/** What someone of the team writes, by hand or with a mod, in many ways; but not a question, and not that it still lives. */
	private static final Pattern MIMIC = Pattern.compile("^Party > [^:]+: (?:.*(?<!\\bis )\\bmimic\\W*(?:(?:is|was|has|been|got|just|already|now)\\W+)*(?:dead|killed|died|down|done|slain)\\b(?!\\W*\\?)"
			+ "|(?:.*\\W)?killed (?:the |a )?mimic\\b(?!\\W*\\?)|\\$SKYTILS-DUNGEON-SCORE-MIMIC\\$)", Pattern.CASE_INSENSITIVE);
	/** The rooms of a large floor, until the first one is completed and the scoreboard's share tells how many there are. */
	private static final int MOST_ROOMS = 36;
	/** The player list is behind the chat: the Watcher's room is in its number this long after he has said so. */
	private static final float LIST_DELAY = 5.5F;

	private static @Nullable Integer rooms, deaths;
	private static @Nullable Float secrets;
	private static int openPuzzles;
	private static boolean mimic, prince, bat;
	/** Unlike for the score, only once it is really dead: the secret of its chest counts before that. */
	private static boolean mimicDead;
	private static long bloodDone;
	private static @Nullable Integer score;
	private static String details = "";

	private Score() {}

	static void clear() {
		begin();
		mimic = prince = bat = mimicDead = false;
		bloodDone = 0;
		score = null;
		details = "";
	}

	/** What a run would get now, or null when something for it is not known. */
	static @Nullable Integer now() {
		return score;
	}

	/** For the recorder. */
	static String details() {
		return details;
	}

	/** Before the lines of the player list. */
	static void begin() {
		rooms = deaths = null;
		secrets = null;
		openPuzzles = 0;
	}

	/** A line of the player list. */
	static void line(String line) {
		Matcher matcher;
		if ((matcher = ROOMS.matcher(line)).find()) rooms = Integer.valueOf(matcher.group(1));
		else if ((matcher = SECRETS.matcher(line)).find()) secrets = Float.valueOf(matcher.group(1));
		else if ((matcher = DEATHS.matcher(line)).find()) deaths = Integer.valueOf(matcher.group(1));
	}

	/** How often someone of the team died, as the player list says; null when it does not. */
	static @Nullable Integer deaths() {
		return deaths;
	}

	/** How many percent of the secrets are found, as the player list says; null when it does not. */
	static @Nullable Float secrets() {
		return secrets;
	}

	/** A puzzle in the player list that failed or is not solved yet. */
	static void openPuzzle() {
		openPuzzles++;
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		if (Words.isWatcherDone(line)) bloodDone = System.nanoTime();
		else if (Words.has(line, "prince", "bonus score")) prince = true;
		else if (Words.has(line, "bat", "bonus score")) bat = true;
		else if (hasMimic(Dungeon.floor()) && (MIMIC.matcher(line).find() || Words.has(line, "charmed", "mimic"))) mimicDied(null, "chat");
	}

	/** The mimic is a baby zombie without armour; it is only counted once it has died in sight. */
	static void tick(Minecraft minecraft) {
		if (mimicDead || minecraft.level == null || !hasMimic(Dungeon.floor())) return;
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (!(entity instanceof Zombie zombie) || !zombie.isBaby() || !zombie.isDeadOrDying() || !isBare(zombie)) continue;
			DamageSource hit = zombie.getLastDamageSource();
			mimicDied(hit != null && hit.getEntity() instanceof Player killer ? killer : null, "seen");
			return;
		}
		String other = OtherMods.mimicKilled();
		if (other != null) mimicDied(null, other); // after the own eyes, which also see who it was
	}

	/** @param from how it came to be known, for the log */
	private static void mimicDied(@Nullable Player killer, String from) {
		CsgoModelClient.LOGGER.info("[cshud] mimic dead ({}): {}", from, mimicDead ? "already counted" : mimic ? "its points were already in the score" : "counted, score " + score + " before");
		mimic = true;
		if (mimicDead) return;
		mimicDead = true;
		Notices.mimic(killer);
	}

	private static boolean isBare(Zombie zombie) {
		for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (!zombie.getItemBySlot(slot).isEmpty()) return false;
		}
		return true;
	}

	private static boolean hasMimic(@Nullable String floor) {
		return floor != null && (floor.endsWith("6") || floor.endsWith("7"));
	}

	/**
	 * After the lines of the player list.
	 * @param cleared percent on the scoreboard
	 * @param seconds the time of the run
	 */
	static void finish(@Nullable String floor, @Nullable Integer cleared, @Nullable Integer seconds, @Nullable Integer crypts) {
		score = null;
		if (floor == null || cleared == null || seconds == null || rooms == null || secrets == null || deaths == null) return;
		boolean entrance = floor.equals("E"), blood = bloodDone != 0 && (System.nanoTime() - bloodDone) / 1e9F > LIST_DELAY;
		if (hasMimic(floor) && secrets >= 100F) mimic = true; // one of the secrets is its chest
		int total = rooms > 0 && cleared > 0 ? Math.max(1, Math.round(rooms * 100F / cleared)) : MOST_ROOMS;
		int completed = Math.min(total, rooms + (blood ? 0 : 1) + (entrance ? 0 : 1));
		int needed = secretsNeeded(floor);

		int skill = 20 + Math.clamp(80 * completed / total - 10 * openPuzzles - 2 * deaths, 0, 80);
		int explore = 60 * completed / total + (int) (40F * Math.min(needed, secrets) / needed);
		int speed = speed(seconds, limit(floor));
		int bonus = Math.min(crypts == null ? 0 : crypts, 5) + (mimic ? 2 : 0) + (prince ? 1 : 0) + (bat ? 1 : 0) + (ModConfig.paul ? 10 : 0);
		if (entrance) {
			skill = Math.round(skill * 0.7F);
			explore = Math.round(explore * 0.7F);
			speed = Math.round(speed * 0.7F);
			bonus = Math.round(bonus * 0.7F);
		}
		score = skill + explore + speed + bonus;
		details = score + " = skill " + skill + ", explore " + explore + ", speed " + speed + ", bonus " + bonus + " | rooms " + completed + " of " + total
				+ " (list " + rooms + ", cleared " + cleared + "%), secrets " + secrets + "% of " + needed + "%, open puzzles " + openPuzzles + ", deaths " + deaths
				+ ", crypts " + crypts + ", mimic " + mimic + ", blood " + blood;
	}

	/** How many percent count for the score. */
	static int secretsNeeded(@Nullable String floor) {
		return switch (floor == null ? "" : floor) {
			case "E", "F1" -> 30;
			case "F2" -> 40;
			case "F3" -> 50;
			case "F4" -> 60;
			case "F5" -> 70;
			case "F6" -> 85;
			default -> 100;
		};
	}

	/** Seconds until the speed begins to go down. */
	private static int limit(String floor) {
		return switch (floor) {
			case "E" -> 1200;
			case "F4", "F6" -> 720;
			case "F7", "M7" -> 840;
			case "M1", "M2", "M3", "M4", "M5" -> 480;
			default -> 600;
		};
	}

	/** Being late, in percent of the limit: from the first number on, each time the second number is one point less. */
	private static final int[][] LATE = {{0, 2}, {20, 4}, {40, 5}, {50, 6}, {60, 7}};

	private static int speed(int seconds, int limit) {
		double late = 100D * (seconds - limit) / limit, points = 100D;
		for (int i = 0; i < LATE.length && late > LATE[i][0]; i++) {
			double end = i + 1 < LATE.length ? Math.min(late, LATE[i + 1][0]) : late;
			points -= (end - LATE[i][0]) / LATE[i][1];
		}
		return Math.max(0, (int) Math.ceil(points));
	}

}
