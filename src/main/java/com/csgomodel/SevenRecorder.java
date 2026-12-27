package com.csgomodel;

import com.csgomodel.mixin.BossHealthOverlayAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * For making what belongs to floor 7: writes down its titles as they arrive, also those another mod hides, with what the
 * bosses say, their bars, the sounds of the fights and what this mod made of them, while switched on with /cshud f7log.
 * Each line tells how long the part of the run has taken, in seconds and in ticks of the server. Names of players are left
 * out. To a file on this computer only; nothing is changed or sent.
 */
public final class SevenRecorder {
	/** Beside what the bosses say. */
	private static final Pattern CHAT = Pattern.compile("^\\[BOSS]|\\bgate\\b|core entrance|\\((\\d+)/(\\d+)\\)|lightning|enraged|energy laser|crystal|relic|dragon|saved your life|\\bghost\\b|blood door|defeated|extra stats", Pattern.CASE_INSENSITIVE);
	private static final Pattern SOUNDS = Pattern.compile("lightning|entity\\.wither\\.|ender_dragon|explode|end_portal|anvil|firework");
	private static final Pattern NAME = Pattern.compile("\\w{3,16}");
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
	private static final int MOST_LINES = 20_000, WRITE_TICKS = 40, TIME_TICKS = 200, BAR_STEPS = 20;
	/** The same sound again within this many milliseconds is not written. */
	private static final long SOUND_APART = 500L;

	/** What this mod makes of it, by the name it is written under. */
	private static final Map<String, Supplier<String>> OWN = Map.of("LIGHTNING", Lightning::details, "TERMINALS", Terminals::details, "SPLITS", Splits::details,
			"KILLS AND CARDS", Notices::details, "DRAGONS", Dragons::details, "YOUR DRAGON", DragonAlert::details, "MASKS", Masks::details, "BOSS MAP", BossMap::details, "BELOW THE CLOCK", TeamBar::details, "ENRAGED", Enraged::details);

	private static boolean on, inside, full;
	private static int lines, sinceWrite, sinceTime;
	private static String part = "";
	private static long since;
	private static float ticks;
	private static final Map<String, String> last = new HashMap<>();
	private static final Map<String, Long> heard = new HashMap<>();
	private static final StringBuilder unwritten = new StringBuilder();

	private SevenRecorder() {}

	static Path file() {
		return FabricLoader.getInstance().getGameDir().resolve("logs").resolve("cshud-f7.txt");
	}

	/** Returns whether it is on now. */
	static boolean toggle() {
		if (on) {
			safely(SevenRecorder::leave);
			on = false;
			return false;
		}
		if (Safety.disabled(Safety.Feature.CHECK)) return false;
		lines = 0;
		inside = full = false;
		return on = true;
	}

	private static void safely(Runnable work) {
		try {
			work.run();
		} catch (Exception e) {
			on = false;
			Safety.fail(Safety.Feature.CHECK, e);
		}
	}

	private static boolean isSeven() {
		String floor = Dungeon.isInside() ? Dungeon.floor() : null;
		return "F7".equals(floor) || "M7".equals(floor);
	}

	private static boolean isWanted() {
		return on && Minecraft.getInstance().isSameThread() && isSeven();
	}

	/** @param passed ticks of the server since the last time */
	static void tick(Minecraft minecraft, float passed) {
		if (on) safely(() -> look(minecraft, passed));
	}

	private static void look(Minecraft minecraft, float passed) {
		boolean seven = isSeven();
		if (inside && !seven) leave();
		if (!seven) return;
		if (!inside) enter();
		ticks += passed;
		if (++sinceTime >= TIME_TICKS) { // whether its time goes on by 20 each second tells how well the ticks can be counted
			sinceTime = 0;
			note("SERVER TIME", ServerPace.details());
		}
		follow();
		for (var boss : ((BossHealthOverlayAccessor) minecraft.gui.hud.getBossOverlay()).cshud$events().values()) {
			String name = plain(boss.getName());
			int step = (int) Math.ceil(boss.getProgress() * BAR_STEPS);
			if (!Integer.toString(step).equals(last.put("BOSS BAR " + name, Integer.toString(step)))) note("BOSS BAR", name + " " + step * 100 / BAR_STEPS + "%");
		}
		OWN.forEach((where, text) -> {
			String now = text.get();
			if (!now.equals(last.put(where, now)) && !now.isEmpty()) note("CSHUD " + where, now);
		});
		if (++sinceWrite >= WRITE_TICKS) save();
	}

	private static void enter() {
		inside = true;
		part = "";
		ticks = 0F;
		since = System.nanoTime();
		last.clear();
		heard.clear();
		append("==================== " + LocalDate.now() + " " + Dungeon.floor());
	}

	private static void leave() {
		if (inside) append("==================== end");
		inside = false;
		save();
	}

	/** Before each line, as it is what begins a part that is of the most interest. */
	private static void follow() {
		String now = Splits.part();
		if (now.equals(part)) return;
		note("PART", now.isEmpty() ? "the run is over" : now + " begins");
		part = now;
		since = System.nanoTime();
		ticks = 0F;
	}

	/** A line of the chat, without its colours, once everything else has read it. */
	static void chat(String line) {
		if (isWanted() && CHAT.matcher(line).find() && !Words.isTalk(line)) safely(() -> {
			note("CHAT", line);
			follow();
		});
	}

	/** @param where TITLE or SUBTITLE */
	public static void title(String where, Component text) {
		if (isWanted() && !text.getString().isBlank()) safely(() -> note(where, text.getString().replace("\n", " / ") + (text.getStyle().getColor() == null ? "" : "  {" + text.getStyle().getColor().serialize() + "}")));
	}

	/** How long the titles are shown from now on, in ticks; and when the server takes them away. */
	public static void times(String text) {
		if (isWanted()) safely(() -> note("TITLE TIMES", text));
	}

	public static void sound(SoundEvent sound, float volume, float pitch) {
		if (!isWanted()) return;
		Identifier id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
		String name = id == null ? sound.location().getPath() : id.getPath();
		if (!SOUNDS.matcher(name).find()) return;
		long now = System.currentTimeMillis();
		Long before = heard.put(name, now);
		if (before == null || now - before >= SOUND_APART) safely(() -> note("SOUND", String.format(Locale.ROOT, "%s volume %.2f pitch %.2f", name, volume, pitch)));
	}

	private static String plain(Component text) {
		return ChatFormatting.stripFormatting(text.getString()).strip();
	}

	private static void note(String where, String line) {
		String clean = withoutNames(ChatFormatting.stripFormatting(line).strip());
		append(String.format(Locale.ROOT, "%s %-14s %7.2fs %5.0ft [%s] %s", LocalTime.now().format(CLOCK), part.isEmpty() ? "-" : part, (System.nanoTime() - since) / 1e9F, ticks + ServerPace.sinceTick(), where, clean));
	}

	/** Everyone who is here is only called a player. */
	private static String withoutNames(String line) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) return line;
		Set<String> names = new HashSet<>(List.of(minecraft.player.getGameProfile().name()));
		for (PlayerInfo info : minecraft.player.connection.getOnlinePlayers()) names.add(info.getProfile().name());
		for (DungeonTexts.Mate mate : DungeonTexts.team()) names.add(mate.name());
		for (String name : names) if (NAME.matcher(name).matches()) line = line.replaceAll("\\b" + name + "\\b", "<player>");
		return line.replaceAll("^((?:\\[[^]]+]\\s*)*)\\w{3,16}\\b(?=[^\\w:]* (?:activated|completed) )", "$1<player>");
	}

	private static void append(String line) {
		if (++lines <= MOST_LINES) unwritten.append(line).append('\n');
		else if (!full) {
			full = true;
			unwritten.append("too many lines, the rest is left out\n");
		}
	}

	private static void save() {
		sinceWrite = 0;
		if (unwritten.isEmpty()) return;
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), unwritten, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			unwritten.setLength(0);
		} catch (IOException e) {
			throw new IllegalStateException("cannot write " + file().getFileName(), e);
		}
	}
}
