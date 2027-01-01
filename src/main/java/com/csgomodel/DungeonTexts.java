package com.csgomodel;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the server shows about the dungeon run anyway: the time on the scoreboard, the team in the player list.
 * Only read, and only taken over as it stands: only {@link Score} works something out from it.
 */
public final class DungeonTexts {
	/**
	 * @param name   as the list writes it
	 * @param letter first letter of the class, also of a dead player; empty before one is chosen
	 * @param self   the player of this client
	 * @param health share of the most this player had in the run, or null when the scoreboard does not say
	 */
	record Mate(String name, PlayerInfo info, String letter, boolean dead, boolean self, @Nullable Float health) {}

	private static final Pattern ELAPSED = Pattern.compile("\\belapsed\\W+(?:(\\d+)h ?)?(?:(\\d+)m ?)?(\\d+)s", Pattern.CASE_INSENSITIVE);
	/** While the team gets ready: the time left until the server gives up on them. */
	private static final Pattern WAITING = Pattern.compile("\\bclosing in\\W+(\\d+:\\d\\d)", Pattern.CASE_INSENSITIVE);
	private static final Pattern STARTING = Pattern.compile("\\bstarting in\\W+(\\d+:\\d\\d)", Pattern.CASE_INSENSITIVE);
	private static final Pattern SCORE = Pattern.compile("\\bcleared\\W+(\\d{1,3})\\s*%", Pattern.CASE_INSENSITIVE);
	/** Such as [123] Name (Archer XLIV); instead of the class it can say DEAD, or EMPTY before one is chosen. */
	private static final Pattern MATE = Pattern.compile("^\\[\\d+] (?:\\[[^]]+] ?)*(\\w{1,16})\\b.*\\((\\w+)(?: \\w+)?\\)$");
	/** A line of the scoreboard such as [M] Name 12,345 and a heart; long names are cut off. */
	private static final Pattern HEALTH = Pattern.compile("^\\[\\w] (\\w{1,16}) ([\\d,]{1,12})\\W*$");
	/** A line of the player list. */
	private static final Pattern CRYPTS = Pattern.compile("\\bcrypts\\W+(\\d{1,4})\\b", Pattern.CASE_INSENSITIVE);
	/** A line of the player list such as Quiz: [mark] (Name), with the mark for solved, failed or neither yet. */
	private static final Pattern PUZZLE = Pattern.compile("^([^:\\[]{2,40}):\\s*\\[([\u2714\u2716\u2726])\uFE0F?](?:\\s*\\((\\w{1,16})\\))?");
	private static final int INTERVAL_TICKS = 4;
	private static final int MOST_MATES = 5;

	private static @Nullable String time;
	private static List<Mate> team = List.of();
	private static @Nullable Integer crypts;
	private static @Nullable Float secrets;
	private static final Map<String, String> classes = new HashMap<>();
	private static final Map<String, Long> health = new HashMap<>();
	private static final Map<String, Long> mostHealth = new HashMap<>();
	/** The marks of the puzzles in this run; empty until the list had one. */
	private static final Map<String, String> puzzles = new HashMap<>();
	private static @Nullable ClientLevel level;
	private static int untilLook;
	/** The scoreboard's first line, such as 12/26/26 m118AF: the number is that of the server, and every run has its own. */
	private static final Pattern SERVER = Pattern.compile("^\\d\\d/\\d\\d/\\d\\d (\\w+)");
	private static final int SERVER_TICKS = 20;
	/** Of the run that everything counted belongs to. */
	private static @Nullable String run;
	/** Whether that is the run the player is in: who comes back to it goes on with what was counted. */
	private static boolean settled = true;
	private static int unsettled;

	private DungeonTexts() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (Safety.disabled(Safety.Feature.HUD)) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				Safety.fail(Safety.Feature.HUD, e);
			}
		});
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != level) { // every run is a world of its own
			level = minecraft.level;
			ServerPace.clear();
			Notices.clear();
			GameHud.clear();
			Bosses.clear();
			Victory.clear();
			RoundStart.clear();
			classes.clear();
			mostHealth.clear();
			puzzles.clear();
			untilLook = unsettled = 0;
			settled = run == null;
			if (settled) {
				newRun();
			} else {
				ServerPace.leave();
				Splits.leave();
			}
		}
		if (level == null) return;
		if (!settled && Dungeon.isInside()) settle();
		Pet.tick(minecraft);
		Bosses.tick(minecraft);
		Splits.tick();
		if (Splits.isSeven()) Notices.enterBoss();
		float ticks = ServerPace.ticks();
		Notices.tick(ticks);
		DragonAlert.tick(ticks);
		BossMap.tick(ticks);
		Lightning.tick(ticks);
		Leaps.tick(minecraft);
		KillMobs.tick(ticks);
		Masks.tick();
		if (Dungeon.isInside() && minecraft.player != null) Ultimate.tick(minecraft.player);
		if (Dungeon.isInside()) Score.tick(minecraft);
		if (--untilLook > 0) return;
		untilLook = INTERVAL_TICKS;
		time = null;
		Integer seconds = null, cleared = null;
		crypts = null;
		secrets = null;
		team = List.of();
		health.clear();
		if (!Dungeon.isInside() || minecraft.player == null) return;
		boolean waiting = false, starting = false, running = false;
		List<String> lines = Dungeon.lines(level.getScoreboard());
		Dragons.look(lines);
		for (String line : lines) {
			String plain = line.strip();
			Matcher matcher = ELAPSED.matcher(plain);
			if (matcher.find()) {
				int minutes = number(matcher.group(1)) * 60 + number(matcher.group(2));
				time = clock(minutes, number(matcher.group(3)));
				seconds = minutes * 60 + number(matcher.group(3));
				running = true;
			} else if ((matcher = STARTING.matcher(plain)).find()) {
				time = matcher.group(1);
				starting = true;
			} else if ((matcher = WAITING.matcher(plain)).find()) {
				if (!RoundStart.isStarted()) time = matcher.group(1); // it may also close after the run
				waiting = true;
			} else if ((matcher = SCORE.matcher(plain)).find()) {
				cleared = Integer.valueOf(matcher.group(1));
			} else if ((matcher = HEALTH.matcher(plain)).find()) {
				long now = Long.parseLong(matcher.group(2).replace(",", ""));
				health.put(matcher.group(1), now);
				mostHealth.merge(matcher.group(1), now, Math::max);
			}
		}
		if (settled && run == null) run = server();
		RoundStart.look(waiting, starting, running);
		if (starting && RoundStart.isStarted()) time = clock(0, 0); // the scoreboard is a second behind
		Score.begin();
		boolean first = puzzles.isEmpty(); // what was solved before this client came is not news
		for (PlayerInfo entry : minecraft.player.connection.getListedOnlinePlayers()) {
			Component shown = entry.getTabListDisplayName();
			if (shown == null) continue;
			String line = ChatFormatting.stripFormatting(shown.getString()).strip();
			Matcher matcher = CRYPTS.matcher(line);
			if (matcher.find()) crypts = Integer.valueOf(matcher.group(1));
			else if ((matcher = PUZZLE.matcher(line)).find()) {
				if (!matcher.group(2).equals("\u2714")) Score.openPuzzle();
				puzzle(matcher.group(1), matcher.group(2), matcher.group(3), first);
			} else Score.line(line);
		}
		secrets = Score.secrets();
		Score.finish(Dungeon.floor(), cleared, seconds, crypts);
		ScoreReached.look(Score.now());
		team = readTeam(minecraft.player.connection, minecraft.player.getGameProfile().name());
	}

	private static void settle() {
		String now = server();
		if (now == null && ++unsettled <= SERVER_TICKS) return; // the scoreboard comes in pieces
		if (run.equals(now)) back();
		else newRun();
		run = now;
		settled = true;
	}

	/** What was counted goes on; what may have happened meanwhile is not guessed. */
	private static void back() {
		ServerPace.back();
		Splits.back();
		BossTimers.back();
		Terminals.back();
		Dragons.back();
		DragonAlert.back();
		KillMobs.back();
	}

	private static @Nullable String server() {
		for (String line : Dungeon.lines(level.getScoreboard())) {
			Matcher matcher = SERVER.matcher(line.strip());
			if (matcher.find()) return matcher.group(1);
		}
		return null;
	}

	/** Also when a run starts that the player has been waiting for. */
	static void newRun() {
		Score.clear();
		OtherMods.newRun();
		ScoreReached.clear();
		ServerPace.forget();
		Splits.clear();
		DamageTicks.clear();
		Terminals.clear();
		Dragons.clear();
		DragonAlert.clear();
		BossTimers.clear();
		BossMap.clear();
		Lightning.clear();
		Enraged.clear();
		Leaps.clear();
		KillMobs.clear();
		Masks.clear();
		Ultimate.clear();
		Bosses.newRun();
	}

	private static void puzzle(String name, String mark, @Nullable String player, boolean first) {
		if (mark.equals(puzzles.put(name, mark)) || first || mark.equals("\u2726") || !GameHud.isOn()) return;
		Notices.puzzle(name, player == null ? "" : player, mark.equals("\u2714"));
	}

	private static int number(@Nullable String digits) {
		return digits == null || digits.length() > 6 ? 0 : Integer.parseInt(digits);
	}

	private static String clock(int minutes, int seconds) {
		return String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
	}

	private static List<Mate> readTeam(ClientPacketListener connection, String own) {
		List<PlayerInfo> entries = new ArrayList<>(connection.getListedOnlinePlayers());
		entries.sort(Comparator.<PlayerInfo>comparingInt(entry -> -entry.getTabListOrder()).thenComparing(entry -> entry.getProfile().name()));
		List<Mate> found = new ArrayList<>();
		for (PlayerInfo entry : entries) {
			Component shown = entry.getTabListDisplayName();
			if (shown == null || found.size() >= MOST_MATES) continue;
			Matcher matcher = MATE.matcher(ChatFormatting.stripFormatting(shown.getString()).strip());
			if (!matcher.find()) continue;
			String name = matcher.group(1), role = matcher.group(2);
			PlayerInfo player = connection.getPlayerInfo(name); // the line in the list may be a made up player with another skin
			boolean known = !role.equalsIgnoreCase("DEAD") && !role.equalsIgnoreCase("EMPTY");
			if (known) classes.put(name, role.substring(0, 1));
			found.add(new Mate(name, player != null ? player : entry, classes.getOrDefault(name, ""), role.equalsIgnoreCase("DEAD"), name.equals(own), healthOf(name)));
		}
		return found;
	}

	private static @Nullable Float healthOf(String name) {
		for (Map.Entry<String, Long> entry : health.entrySet()) {
			if (name.startsWith(entry.getKey())) return (float) entry.getValue() / Math.max(1L, mostHealth.get(entry.getKey()));
		}
		return null;
	}

	private static void readPet(Component message) {
		try {
			Pet.read(message);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
		}
	}

	/** A line of chat as it arrives. */
	public static void readChat(Component message) {
		readStart(message);
		if (Minecraft.getInstance().isSameThread() && Dungeon.isInside()) Death.read(message);
		if (Minecraft.getInstance().isSameThread() && !Safety.disabled(Safety.Feature.HUD)) readPet(message);
		if (!Minecraft.getInstance().isSameThread() || !Dungeon.isInside() || Safety.disabled(Safety.Feature.HUD)) return;
		try {
			String plain = ChatFormatting.stripFormatting(message.getString()).strip();
			Bosses.read(plain);
			Score.read(plain);
			Victory.read(plain);
			Splits.read(plain);
			if (Splits.isSeven()) Notices.enterBoss(); // before the first of the times
			BossTimers.read(plain);
			DamageTicks.read(plain);
			Terminals.read(plain);
			Enraged.read(plain);
			if (Words.isWon(plain)) Dragons.won();
			else if (Words.isDragonCounted(plain)) Dragons.counted();
			KillMobs.read(plain);
			Masks.read(plain);
			Ultimate.read(plain);
			if (Words.has(plain, "chest", "locked")) GameHud.locked();
			if (GameHud.isOn()) Notices.read(message);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
		}
	}

	/** Something of the fights on floor 7 has arrived. */
	public static void onFloor7(Runnable look) {
		if (!Minecraft.getInstance().isSameThread() || !Dungeon.isInside() || Safety.disabled(Safety.Feature.HUD)) return;
		try {
			look.run();
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
		}
	}

	private static void readStart(Component message) {
		if (!Minecraft.getInstance().isSameThread() || Safety.disabled(Safety.Feature.START)) return;
		try {
			boolean before = RoundStart.isStarted();
			RoundStart.read(ChatFormatting.stripFormatting(message.getString()).strip());
			if (RoundStart.isStarted() != before) untilLook = 0; // for the clock
		} catch (Exception e) {
			Safety.fail(Safety.Feature.START, e);
		}
	}

	static @Nullable String time() {
		return time;
	}

	/** How many percent of the secrets the team has found, as the player list says; null when it does not. */
	static @Nullable Float secrets() {
		return secrets;
	}

	/** How many crypts are open, as the player list says; null when it does not. */
	static @Nullable Integer crypts() {
		return crypts;
	}

	static @Nullable String score() {
		Integer score = Score.now();
		return score == null ? null : score.toString();
	}

	static List<Mate> team() {
		return team;
	}

	/** The first letter of the own class, once it was seen in the player list during this run; else empty. */
	static String ownClass() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null ? "" : classes.getOrDefault(player.getGameProfile().name(), "");
	}

	/** Whether someone in the team is a mage, once it was seen in the player list during this run. */
	static boolean isMage(String name) {
		return "M".equals(classes.get(name));
	}
}
