package com.csgomodel;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Is the player inside a Hypixel SkyBlock dungeon? Told by the scoreboard at the right of the screen, which the
 * server has sent anyway. Only read: no command or packet is sent to find out.
 * Once inside, it lasts until the world changes: a run has a world of its own, and in some boss fights (seen on F3)
 * the line with the floor is off the scoreboard for half a minute.
 */
final class Dungeon {
	/** Internal name of SkyBlock's scoreboard. Not documented by Hypixel. */
	private static final String SKYBLOCK_SIDEBAR = "SBScoreboard";
	/** E (entrance), F1 to F7 or M1 to M7. */
	private static final Pattern FLOOR = Pattern.compile("\\bCatacombs\\s*\\((\\w+)\\)", Pattern.CASE_INSENSITIVE);
	private static final int CHECK_INTERVAL_TICKS = 10;

	private static @Nullable String floor;
	/** Whether SkyBlock's scoreboard was there in this world. */
	private static boolean skyBlock;
	private static @Nullable ClientLevel level;
	private static int untilCheck;
	private static boolean failed;

	private Dungeon() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (failed) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				failed = true;
				skyBlock = false;
				floor = null; // counts as outside, so everything stays vanilla
				CsgoModelClient.LOGGER.error("[cshud] dungeon check failed and was disabled", e);
			}
		});
	}

	/** Only for trying things out in the development client: counts as inside, whatever the scoreboard says. */
	static boolean pretend;

	static boolean isInside() {
		return floor != null || pretend;
	}

	/** Anywhere in SkyBlock, which a dungeon is part of. */
	static boolean isSkyBlock() {
		return skyBlock || isInside();
	}

	/** Floor such as F7, or null outside dungeons. */
	static @Nullable String floor() {
		return floor;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != level) { // another world or server: nothing known about it yet
			level = minecraft.level;
			untilCheck = 0;
			skyBlock = false;
			change(null);
		}
		if (level == null || --untilCheck > 0) return;
		untilCheck = CHECK_INTERVAL_TICKS;
		Objective sidebar = level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
		skyBlock |= sidebar != null && isSkyBlock(sidebar);
		String found = read(level.getScoreboard());
		if (found != null) change(found);
	}

	private static void change(@Nullable String now) {
		if (now == null ? floor == null : now.equals(floor)) return;
		if (now != null) CsgoModelClient.LOGGER.info("[cshud] dungeon entered: {}", now);
		else CsgoModelClient.LOGGER.info("[cshud] dungeon left: {}", floor);
		floor = now;
	}

	/** Only lines that are on SkyBlock's scoreboard now; the text of a line is split over the prefix and the suffix of a team. */
	static List<String> lines(Scoreboard scoreboard) {
		List<String> lines = new ArrayList<>();
		Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (sidebar == null || !isSkyBlock(sidebar)) return lines;
		for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			if (team != null) lines.add(ChatFormatting.stripFormatting(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()));
		}
		return lines;
	}

	/** By the name nobody sees, or by its title should that change. */
	private static boolean isSkyBlock(Objective sidebar) {
		return SKYBLOCK_SIDEBAR.equals(sidebar.getName()) || ChatFormatting.stripFormatting(sidebar.getDisplayName().getString()).toLowerCase(Locale.ROOT).contains("skyblock");
	}

	private static @Nullable String read(Scoreboard scoreboard) {
		for (String line : lines(scoreboard)) {
			Matcher matcher = FLOOR.matcher(line);
			if (matcher.find()) return matcher.group(1).toUpperCase(Locale.ROOT);
		}
		return null;
	}
}
