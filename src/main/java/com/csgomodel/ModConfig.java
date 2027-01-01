package com.csgomodel;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * User settings, in text files in config/cshud, one for each part of the screen for them. "key = value" lines, and one
 * line for each thing that was moved or swapped in layout.txt and itemswapper.txt; # starts a comment.
 */
final class ModConfig {
	/** The whole mod. Off: everything stays vanilla, also in dungeons. */
	static boolean enabled = true;
	/** The own player as a CS2 model, seen from outside. Off unless the user wants it. */
	static boolean avatar = false;
	/** The arms and weapons in first person sway with the steps as in CS2, whatever the game's own view bobbing is set to. */
	static boolean sway = true;
	/** While a CS2 gun is in the hand, the own arrows are neither seen nor heard. */
	static boolean hideArrows = true;
	/** The line of light a shot leaves for a moment. */
	static boolean tracers = true;
	/** The models with the relief, roughness and metal of CS2's materials (else only their colours). */
	static boolean surfaces = false;
	/** Sounds of the own knife, gun and steps (only where the mod is active), and their volume in percent. */
	static boolean sound = true;
	static int soundVolume = 50;
	/** Of that, in percent: what goes with a message, steps and hits, and the start and the end of a run with deaths. Each weapon has its own, see Loadout. */
	static int alertVolume = 100, stepVolume = 100, effectVolume = 100;
	/** Health, mana, hotbar and crosshair in the style of CS2 (only where the mod is active); it replaces much of the game's own and of other mods, so it is off unless the user wants it. */
	static boolean hud = false;
	/** The dungeon's map as CS2's radar, as a part of that display. */
	static boolean map = true;
	/** Whether the mayor Paul gives every run 10 points; the game does not show it in a dungeon. */
	static boolean paul = false;
	/**
	 * Before a run and as it starts CS2's paler colours, its sounds and messages; at death its red and black, the voice and the
	 * beeps, the messages, and the own body as the model (only where the mod is active).
	 */
	static boolean effects = true;
	/** The other players of the team as models too (only where the mod is active). Off unless the user wants it. */
	static boolean team = false;
	/** Steps of the others in the team, where the server sends them, as CS2's (only with the sounds above). */
	static boolean teamSteps = false;
	/** The sound of being hit as CS2's (only with the sounds above). */
	static boolean hurtSound = false;
	/** The room around the player gives back the own shots. */
	static boolean echo = true;
	/** The game's scoreboard at the right of the screen, which the display hides unless this is on. */
	static boolean scoreboard = false;
	/** The times of the parts of a run, as a part of the display. */
	static boolean splits = true;
	/** What can save the player from dying, left of the health. */
	static boolean masks = true;
	/** For how long nothing can harm the player after one of them was used. */
	static boolean maskTime = true;
	/** The ultimate of the own class, on the emblem. */
	static boolean ultimate = true;
	/** When the first mobs of the blood room can be killed, as a part of the display. */
	static boolean killMobs = false;
	/** On floor 7, all off unless the user wants them: how long some steps of the bosses take, which dragon to go to, and how many have leaped to the player. */
	/** Says it large when Maxor or Storm is enraged. */
	static boolean enraged = false;
	/** The time until Storm's lightning, and until Storm's pads and Goldor hurt again. */
	static boolean lightning = false, damageTicks = false;
	static boolean bossTimers = false, dragonAlert = false, leaps = false;
	/** Tells when the score gets to 300. */
	static boolean score300 = true;
	/** Folder with the models: in the game folder, or a full path. */
	static String assets = "csmodels";

	/** One "key = value" line. */
	private record Entry(String key, String comment, Supplier<String> get, Consumer<String> set) {}

	/** One file with such lines. */
	private record Page(String name, String about, List<Entry> entries) {}

	private static final List<Page> PAGES = List.of(
			new Page("general", "General settings (Dungeon > Mod in the settings)", List.of(
					flag("enabled", "The whole mod, inside dungeons and for CS Items in all of SkyBlock (true / false)", () -> enabled, on -> enabled = on),
					flag("hud", "The CS2 UI: health, mana, hotbar, crosshair and the rest look like CS2 (true / false). Hides Minecraft's own, with its scoreboard, boss bars and titles. Turn off the same parts in other mods, or they show twice", () -> hud, on -> hud = on),
					flag("paul", "true while Mayor Paul's perk EZPZ is active: adds 10 to the score", () -> paul, on -> paul = on))),
			new Page("sounds", "Sounds (Cosmetic > Volume; Dungeon > Alerts)", List.of(
					flag("sound", "Weapons, steps, effects and messages have the sounds of CS2 (true / false; also /cshud sound on). With false all below are silent too", () -> sound, on -> sound = on),
					number("soundVolume", "Volume of everything (0 to 100)", () -> soundVolume, value -> soundVolume = value),
					number("alertVolume", "The sounds of messages on the HUD (0 to 100, of the volume above; so are the next two, and those of the weapons in itemswapper.txt)", () -> alertVolume, value -> alertVolume = value),
					number("stepVolume", "Footsteps and hits", () -> stepVolume, value -> stepVolume = value),
					number("effectVolume", "The start and the end of a run, and deaths", () -> effectVolume, value -> effectVolume = value),
					flag("echo", "Your shots echo in rooms, as in CS2", () -> echo, on -> echo = on),
					flag("teamSteps", "Steps of your team sound like CS2, heard from as far as ever. A grey area in Hypixel's rules", () -> teamSteps, on -> teamSteps = on),
					flag("hurtSound", "Being hit sounds like CS2. A grey area in Hypixel's rules", () -> hurtSound, on -> hurtSound = on))),
			new Page("hud", "What the HUD shows (HUD Editor > Elements, and the Dungeon tab). Needs hud = true in general.txt. Places and sizes are in layout.txt", List.of(
					flag("map", "The dungeon map as a CS2 radar, at the top left; on floor 7 the bosses with their times, then the room of the dragons", () -> map, on -> map = on),
					flag("splits", "The times of the parts of a run and the difference to your best, on the right", () -> splits, on -> splits = on),
					flag("scoreboard", "Minecraft's scoreboard on the right", () -> scoreboard, on -> scoreboard = on),
					flag("masks", "Spirit Mask, Bonzo's Mask and Phoenix, with their cooldowns. A grey area in Hypixel's rules", () -> masks, on -> masks = on),
					flag("maskTime", "How long you cannot be harmed after one of them saved you, on its picture. A grey area in Hypixel's rules", () -> maskTime, on -> maskTime = on),
					flag("ultimate", "The seconds until you can use the ultimate of your class again, on the emblem", () -> ultimate, on -> ultimate = on),
					flag("killMobs", "Tells when the first mobs of the blood room can be killed. An estimate. A grey area in Hypixel's rules", () -> killMobs, on -> killMobs = on),
					flag("score300", "Tells once when the score reaches 300, and on floors 1 to 4 also at 270. The score is worked out by the mod. A grey area in Hypixel's rules", () -> score300, on -> score300 = on),
					flag("bossTimers", "Floor 7: counts down to the next step of Maxor, Storm, the terminals and the relics, on the cards above the emblem. A grey area in Hypixel's rules", () -> bossTimers, on -> bossTimers = on),
					flag("enraged", "F7: says it large when Maxor or Storm is enraged, as the server writes it", () -> enraged, on -> enraged = on),
					flag("lightning", "F7: the time until Storm's lightning. A grey area in Hypixel's rules", () -> lightning, on -> lightning = on),
					flag("damageTicks", "Floor 7: the time until Storm's pads and Goldor hurt again, below the clock. A grey area in Hypixel's rules", () -> damageTicks, on -> damageTicks = on),
					flag("dragonAlert", "M7: the dragon your class goes to, and the time until it is there. A grey area in Hypixel's rules", () -> dragonAlert, on -> dragonAlert = on),
					flag("leaps", "Floor 7: how many of your team have leaped to you, also behind walls. A grey area in Hypixel's rules", () -> leaps, on -> leaps = on))),
			new Page("models", "Models and effects (Cosmetic). They need the CS2 models. The weapons for items are in itemswapper.txt", List.of(
					flag("sway", "Arms and weapon sway a little as you walk, as in CS2. The view does not move. false follows Minecraft's View Bobbing", () -> sway, on -> sway = on),
					flag("hideArrows", "Your own arrows and their sounds are hidden while your bow is a CS2 gun. Those of others stay", () -> hideArrows, on -> hideArrows = on),
					flag("tracers", "Your shots leave a thin line of light for a moment, as in CS2. It shows where you look, not the way of an arrow", () -> tracers, on -> tracers = on),
					flag("avatar", "Yourself, seen from outside", () -> avatar, on -> avatar = on),
					flag("team", "Your team, on your screen only. Hitboxes and name tags stay the same. A grey area in Hypixel's rules", () -> team, on -> team = on),
					flag("effects", "The start of a run and deaths look and sound like CS2: colors, sounds, banners (need hud = true in general.txt) and your fallen body", () -> effects, on -> effects = on),
					flag("surfaces", "HD models: finer relief, shine and metal on CS2 weapons, gloves and characters. false is faster", () -> surfaces, on -> surfaces = on))));
	private static final Entry ASSETS = new Entry("assets", "The folder with the CS2 models: its name in the game folder, or a full path", () -> assets, value -> {
		if (!value.isEmpty()) assets = value;
	});
	private static final String EDITING = "There is no need to edit this file: everything is in the settings, /cshud in the game.";

	/** Those that were there but could not be read when the game started. */
	private static final Set<Path> unread = new HashSet<>();

	private ModConfig() {}

	static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("cshud");
	}

	static Path assetFolder() {
		return FabricLoader.getInstance().getGameDir().resolve(assets);
	}

	private static List<Entry> entries(Page page) {
		if (!page.name.equals("general")) return page.entries;
		List<Entry> all = new ArrayList<>(page.entries);
		all.add(ASSETS);
		return all;
	}

	static void load() {
		Settings.remember();
		Path old = FabricLoader.getInstance().getConfigDir().resolve("csgomodel.txt");
		if (!Files.isDirectory(folder()) && Files.isRegularFile(old)) {
			loadOld(old);
			return;
		}
		for (Page page : PAGES) {
			for (String line : lines(folder().resolve(page.name + ".txt"))) set(entries(page), line);
		}
		HudPart.load(String.join("\n", lines(folder().resolve("layout.txt"))));
		Loadout.read(withKnife(String.join("\n", lines(folder().resolve("itemswapper.txt")))));
		volumeOfAll(lines(folder().resolve("sounds.txt")));
		save(); // files that are missing are there then, to be found
		unread.clear();
	}

	/** An older version had one knife for all items that had KNIFE, and wrote which one and its finish into models.txt. */
	private static String withKnife(String weapons) {
		String knife = Kind.KARAMBIT.name(), finish = "";
		for (String line : lines(folder().resolve("models.txt"))) {
			String value = line.substring(line.indexOf('=') + 1).strip();
			if (line.startsWith("knife =")) knife = value;
			else if (line.startsWith("knifeSkin =")) finish = value;
		}
		return weapons.replaceAll("(?m)^(\\S+ \\S+) " + Loadout.KNIFE + " (\\S+)$", "$1 " + knife + " $2 " + finish);
	}

	/** An older version had one volume for all weapons: each of the list goes on with it. */
	private static void volumeOfAll(List<String> lines) {
		set(List.of(number("weaponVolume", "", () -> Loadout.USUAL, Loadout::setVolume)), lines.stream().filter(line -> line.startsWith("weaponVolume")).findFirst().orElse(""));
	}

	/** The files from when the mod was called CSGO Model. They are left as they are. */
	private static void loadOld(Path file) {
		String layout = "", weapons = "";
		for (String line : lines(file)) {
			String value = line.substring(line.indexOf('=') + 1).strip();
			if (line.startsWith("layout =")) layout = value;
			else if (line.startsWith("weapons =")) weapons = value;
			else if (!line.equals("assets = csgomodel-assets")) for (Page page : PAGES) set(entries(page), line);
		}
		HudPart.load(layout);
		Loadout.read(weapons);
		volumeOfAll(lines(file));
		Path bests = file.resolveSibling("csgomodel-bests.txt");
		if (Files.isRegularFile(bests)) try {
			write("bests", text(bests));
		} catch (IOException e) {
			CsgoModelClient.LOGGER.error("[cshud] failed to read {}", bests, e);
		}
		if (save()) CsgoModelClient.LOGGER.info("[cshud] the settings of {} are in {} now", file, folder());
	}

	/** Whatever encoding an editor has given it: what counts is plain letters, which only UTF-16 writes in another way. */
	static String text(Path file) throws IOException {
		byte[] bytes = Files.readAllBytes(file);
		boolean wide = bytes.length > 1 && (bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE || bytes[0] == (byte) 0xFE && bytes[1] == (byte) 0xFF);
		return new String(bytes, wide ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
	}

	/** Without comments and empty lines; none if the file is not there. */
	private static List<String> lines(Path file) {
		if (!Files.isRegularFile(file)) return List.of();
		try {
			List<String> lines = new ArrayList<>();
			for (String line : text(file).lines().toList()) {
				int comment = line.indexOf('#');
				if (comment >= 0) line = line.substring(0, comment);
				line = line.replace("\uFEFF", "").strip(); // some editors begin a file with that
				if (!line.isEmpty()) lines.add(line);
			}
			return lines;
		} catch (IOException e) {
			CsgoModelClient.LOGGER.error("[cshud] failed to read {}, using defaults", file, e);
			unread.add(file);
			return List.of();
		}
	}

	private static void set(List<Entry> entries, String line) {
		int equals = line.indexOf('=');
		if (equals <= 0) return;
		String key = line.substring(0, equals).strip();
		for (Entry entry : entries) if (entry.key.equals(key)) entry.set.accept(line.substring(equals + 1).strip());
	}

	private static Entry flag(String key, String comment, BooleanSupplier get, Consumer<Boolean> set) {
		return new Entry(key, comment, () -> Boolean.toString(get.getAsBoolean()), text -> {
			if (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("false")) set.accept(Boolean.parseBoolean(text));
			else CsgoModelClient.LOGGER.warn("[cshud] {} = {} is not true / false, using {}", key, text, get.getAsBoolean());
		});
	}

	private static Entry number(String key, String comment, IntSupplier get, IntConsumer set) {
		return new Entry(key, comment, () -> Integer.toString(get.getAsInt()), text -> {
			try {
				set.accept(Math.clamp(Integer.parseInt(text), 0, 100));
			} catch (NumberFormatException e) {
				CsgoModelClient.LOGGER.warn("[cshud] {} = {} is not a number, using {}", key, text, get.getAsInt());
			}
		});
	}

	/** Returns false if a file could not be written (the setting then lasts until the game is closed). */
	static boolean save() {
		boolean saved = true;
		for (Page page : PAGES) {
			StringBuilder text = new StringBuilder("# " + page.about + "\n# " + EDITING + "\n");
			for (Entry entry : entries(page)) text.append("\n# ").append(entry.comment).append('\n').append(entry.key).append(" = ").append(entry.get.get()).append('\n');
			saved &= write(page.name, text.toString());
		}
		saved &= write("layout", """
				# Places and sizes of the HUD (HUD Editor, /cshud gui). One in a line; without any all are where they usually are
				# %s
				# NAME, moved to the right, moved down, size (100 is the usual one), on or off

				%s""".formatted(EDITING, list(HudPart.write())));
		saved &= write("itemswapper", """
				# The items that look like CS2 weapons in your hands (CS Items, /csitem). One in a line
				# %s
				# CLASS, id of the item (with @ and its uuid: only that one), WEAPON (NONE: the Minecraft item), buttons (LEFT, RIGHT, BOTH, OFF), then SCOPE for an AWP or the skin of a knife, then VOLUME=0 to 100 and SIZE=%d to %d (in first person) if they are not 100

				%s""".formatted(EDITING, Loadout.LEAST_SIZE, Loadout.MOST_SIZE, list(Loadout.write())));
		return saved;
	}

	private static String list(String all) {
		return all.isEmpty() ? "" : all.replace(", ", "\n") + "\n";
	}

	/** Only what has changed. */
	static boolean write(String name, String text) {
		Path file = folder().resolve(name + ".txt"), next = folder().resolve(name + ".tmp");
		if (unread.contains(file)) return true; // what it says is not lost only because it could not be read just now
		try {
			if (Files.isRegularFile(file) && text(file).equals(text)) return true;
		} catch (IOException e) {
			CsgoModelClient.LOGGER.warn("[cshud] {} cannot be read, writing it anew", file);
		}
		try {
			Files.createDirectories(folder());
			Files.writeString(next, text); // whole or not at all, should the game end meanwhile
			Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
			return true;
		} catch (IOException e) {
			CsgoModelClient.LOGGER.error("[cshud] failed to write {}", file, e);
			return false;
		}
	}
}
