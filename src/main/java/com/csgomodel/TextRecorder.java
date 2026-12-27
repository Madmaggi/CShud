package com.csgomodel;

import com.csgomodel.mixin.BossHealthOverlayAccessor;
import com.csgomodel.mixin.HudAccessor;
import com.csgomodel.mixin.PlayerTabOverlayAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * For making the HUD: writes down the texts the server shows inside a dungeon, to a file on this computer only, while
 * switched on with /cshud check. Texts that differ only in their numbers are written once. Nothing is changed or sent.
 */
final class TextRecorder {
	/** What people write to each other is none of our business. */
	static final Pattern PEOPLE = Pattern.compile("^(From|To|Party|P|Guild|G|Officer|O|Co-op) .*|^(?!\\[(BOSS|NPC|STATUE|CROWD)])(\\[[^]]+] ?)*[^\\w\\[]*\\w{2,16}( \\[[^]]+])?: .*");
	private static final Pattern NUMBER = Pattern.compile("\\d+");
	private static final int MOST_LINES = 3000;
	private static final int INTERVAL_TICKS = 20;

	private static final Set<String> seen = new HashSet<>();
	private static final StringBuilder unwritten = new StringBuilder();
	private static boolean on;
	private static int untilLook;

	private TextRecorder() {}

	static Path file() {
		return FabricLoader.getInstance().getGameDir().resolve("logs").resolve("cshud-check.txt");
	}

	static void register() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> note(overlay ? "ACTIONBAR" : "CHAT", message));
		ClientReceiveMessageEvents.TITLE.register(message -> note("TITLE", message));
		ClientReceiveMessageEvents.SUBTITLE.register(message -> note("SUBTITLE", message));
		ClientTickEvents.END_CLIENT_TICK.register(TextRecorder::tick);
	}

	/** Returns whether it is on now. */
	static boolean toggle() {
		on = !on && !Safety.disabled(Safety.Feature.CHECK);
		seen.clear();
		untilLook = 0;
		return on;
	}

	private static void tick(Minecraft minecraft) {
		if (!on || minecraft.level == null || --untilLook > 0) return;
		untilLook = INTERVAL_TICKS;
		if (Dungeon.isInside()) {
			try {
				look(minecraft);
			} catch (Exception e) {
				fail(e);
			}
		}
		if (unwritten.isEmpty()) return;
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), unwritten, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			unwritten.setLength(0);
		} catch (IOException e) {
			fail(e);
		}
	}

	private static void look(Minecraft minecraft) {
		Scoreboard scoreboard = minecraft.level.getScoreboard();
		Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (sidebar != null) {
			note("SIDEBAR TITLE", sidebar.getDisplayName());
			for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
				PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
				if (team != null) write("SIDEBAR", team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
			}
		}
		for (int slot = 0; slot < 9; slot++) {
			SkyBlockItem item = SkyBlockItem.of(minecraft.player.getInventory().getItem(slot));
			if (item != null) write("ITEM", item.id() + " / " + item.type() + " / " + item.rarity());
		}
		Component overlay = ((HudAccessor) minecraft.gui.hud).cshud$overlayMessage();
		if (overlay != null) note("ACTIONBAR", overlay);
		PlayerTabOverlay list = minecraft.gui.hud.getTabList();
		for (PlayerInfo player : minecraft.player.connection.getListedOnlinePlayers()) note("PLAYER LIST", list.getNameForDisplay(player));
		Component footer = ((PlayerTabOverlayAccessor) list).cshud$footer();
		if (footer != null) footer.getString().lines().forEach(line -> write("BELOW THE LIST", line));
		((BossHealthOverlayAccessor) minecraft.gui.hud.getBossOverlay()).cshud$events().values().forEach(boss -> note("BOSS BAR", boss.getName()));
		write("BOSSES", Bosses.all().toString());
		write("ROOM", RoomState.details());
	}

	private static void note(String where, Component text) {
		if (!on || !Dungeon.isInside()) return;
		try {
			text.getString().lines().forEach(line -> write(where, line));
		} catch (Exception e) {
			fail(e);
		}
	}

	private static void write(String where, String line) {
		String plain = ChatFormatting.stripFormatting(line).strip();
		if (plain.isEmpty() || seen.size() >= MOST_LINES || where.equals("CHAT") && PEOPLE.matcher(plain).matches()) return;
		if (!seen.add(where + NUMBER.matcher(plain).replaceAll("#"))) return;
		unwritten.append(LocalTime.now().truncatedTo(ChronoUnit.SECONDS)).append(" [").append(where).append("] ").append(line).append('\n');
	}

	private static void fail(Exception e) {
		on = false;
		Safety.fail(Safety.Feature.CHECK, e);
	}
}
