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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * For making the effects around the start, a death and a failed run: writes down in order, with the time, what changes
 * during a run, while switched on with /cshud log. Unlike {@link TextRecorder} it keeps repeated texts, titles,
 * menus, the sounds around the moments of interest and who lies around after a death. To a file on this computer only; nothing is changed or sent.
 */
final class RunRecorder {
	private enum Part { BEFORE, RUN, OVER }

	private static final Pattern NUMBER = Pattern.compile("\\d+");
	private static final Pattern READY = Pattern.compile("is now ready!|^Starting in");
	private static final Pattern RUNNING = Pattern.compile("^Time Elapsed: ");
	private static final Pattern CLEARED = Pattern.compile("^\u2620 Defeated .+ in ");
	private static final Pattern OVER = Pattern.compile("^Team Score: ");
	private static final Pattern DIED = Pattern.compile("^\u2620 You .*\\bghost\\b|^You (died|became a ghost|are now a ghost)", Pattern.CASE_INSENSITIVE);
	/** Texts around which the sounds are kept as well. Broad, since the words for a failed run are not known yet. */
	private static final Pattern INTERESTING = Pattern.compile("ghost|\\bdied\\b|\\bdead\\b|killed by|fail|defeat|game over|time.s up|ran out|score|now ready|starting in|revive|warp", Pattern.CASE_INSENSITIVE);
	/** Of anyone in the party: a body is left behind then. */
	private static final Pattern GHOST = Pattern.compile("\\bghost\\b", Pattern.CASE_INSENSITIVE);
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
	private static final int MOST_LINES = 40_000, MOST_EARLIER = 500, MOST_SOUNDS = 200, LOOK_TICKS = 4, WRITE_TICKS = 40;
	private static final long SOUNDS_BEFORE = 2_000L, SOUNDS_AFTER = 10_000L, AROUND_AFTER = 15_000L;
	private static final double AROUND = 16;

	private record Heard(long at, String line) {}

	private static boolean on, listening, inside, full;
	private static int lines, ticks;
	private static final StringBuilder unwritten = new StringBuilder();
	/** What came since the world changed, until the scoreboard tells whether it is a dungeon; thrown away if it is none. */
	private static final ArrayDeque<String> earlier = new ArrayDeque<>();
	private static final ArrayDeque<Heard> sounds = new ArrayDeque<>();
	private static final Map<String, Set<String>> last = new HashMap<>();
	private static final Map<Integer, String> menu = new TreeMap<>();
	private static @Nullable ClientLevel level;
	private static @Nullable Screen screen;
	private static @Nullable Component title, subtitle;
	private static @Nullable Vec3 place;
	private static @Nullable Float watcher;
	private static String score = "";
	private static String map = "";
	private static String splits = "", terminals = "", dragons = "", quiver = "", killMobs = "", score300 = "", masks = "", pet = "", kills = "", alert = "", leaps = "", bossMap = "", lightning = "";
	/** Where the own player was when somebody became a ghost, and until when to note who and what is around. */
	private static @Nullable Vec3 deathPlace;
	private static long aroundUntil;
	private static final Map<Integer, String> around = new HashMap<>();
	private static Part part = Part.BEFORE;
	private static long soundsUntil;
	private static boolean sawBefore, sawStart, sawDeath, sawClear, sawOver;
	private static @Nullable String summary;

	private RunRecorder() {}

	static Path file() {
		return FabricLoader.getInstance().getGameDir().resolve("logs").resolve("cshud-run.txt");
	}

	static void register() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> { if (!overlay) text("CHAT", message); });
		ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> { if (!overlay) text("CHAT, hidden by a mod", message); });
		ClientReceiveMessageEvents.TITLE.register(message -> text("TITLE", message));
		ClientReceiveMessageEvents.TITLE_CANCELED.register(message -> text("TITLE, hidden by a mod", message));
		ClientReceiveMessageEvents.SUBTITLE.register(message -> text("SUBTITLE", message));
		ClientReceiveMessageEvents.SUBTITLE_CANCELED.register(message -> text("SUBTITLE, hidden by a mod", message));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (on) safely(() -> tick(minecraft));
		});
	}

	static boolean isOn() {
		return on;
	}

	/** Returns whether it is on now. */
	static boolean toggle(Minecraft minecraft) {
		if (on) {
			safely(() -> {
				if (inside) leave("switched off");
				save();
			});
			on = false;
			return false;
		}
		if (Safety.disabled(Safety.Feature.CHECK)) return false;
		if (!listening) {
			listening = true;
			minecraft.getSoundManager().addListener((sound, events, range) -> {
				if (on && minecraft.isSameThread()) safely(() -> hear(minecraft, sound));
			});
		}
		lines = 0;
		full = false;
		summary = null;
		forget();
		level = minecraft.level;
		on = true;
		return true;
	}

	private static void safely(Runnable work) {
		try {
			work.run();
		} catch (Exception e) {
			on = false;
			Safety.fail(Safety.Feature.CHECK, e);
		}
	}

	private static void forget() {
		inside = false;
		part = Part.BEFORE;
		sawBefore = sawStart = sawDeath = sawClear = sawOver = false;
		soundsUntil = 0;
		earlier.clear();
		sounds.clear();
		last.clear();
		menu.clear();
		screen = null;
		watcher = null;
		score = map = "";
		title = subtitle = null;
		place = deathPlace = null;
		aroundUntil = 0;
		around.clear();
	}

	/** Called before anything is noted, as the first messages of a new world come before its first tick. */
	private static void checkWorld(Minecraft minecraft) {
		if (minecraft.level == level) return;
		if (inside) leave("the world changed");
		forget();
		level = minecraft.level;
	}

	private static void tick(Minecraft minecraft) {
		checkWorld(minecraft);
		LocalPlayer player = minecraft.player;
		if (level != null && player != null) {
			if (summary != null) {
				player.sendSystemMessage(Component.literal(summary));
				summary = null;
			}
			if (!inside && Dungeon.isInside()) enter(player);
			look(minecraft, player);
		}
		if (++ticks % WRITE_TICKS == 0) save();
	}

	private static void enter(LocalPlayer player) {
		inside = true;
		append("==================== " + LocalDate.now() + " dungeon " + Dungeon.floor());
		earlier.forEach(RunRecorder::append);
		earlier.clear();
		player.sendSystemMessage(Component.literal("[CSHUD] Writing down this run (/cshud log to stop)"));
	}

	private static void leave(String why) {
		note("END", why);
		summary = "[CSHUD] Written down: before the start " + mark(sawBefore) + " / start " + mark(sawStart) + " / death " + mark(sawDeath)
				+ " / end " + (sawClear ? "cleared" : sawOver ? "only a score (failed?)" : "no result (failed or left)");
		append("==================== before " + sawBefore + ", start " + sawStart + ", death " + sawDeath + ", cleared " + sawClear + ", score " + sawOver);
		save();
		inside = false;
	}

	private static String mark(boolean seen) {
		return seen ? "yes" : "no";
	}

	private static void look(Minecraft minecraft, LocalPlayer player) {
		titles(minecraft);
		menu(minecraft);
		Vec3 now = player.position();
		if (place != null && now.distanceToSqr(place) > 64) note("MOVED", String.format(Locale.ROOT, "%.1f %.1f %.1f -> %.1f %.1f %.1f", place.x, place.y, place.z, now.x, now.y, now.z));
		place = now;
		self(minecraft, player);
		if (ticks % LOOK_TICKS != 0) return;
		around(minecraft, player);
		Scoreboard scoreboard = minecraft.level.getScoreboard();
		List<String> found = new ArrayList<>();
		Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (sidebar != null) for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			if (team != null) found.add(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
		}
		for (String line : found) follow(plain(line), false);
		changes("SIDEBAR", found, part == Part.BEFORE, true);
		PlayerTabOverlay list = minecraft.gui.hud.getTabList();
		found = new ArrayList<>();
		for (PlayerInfo info : player.connection.getListedOnlinePlayers()) found.add(colored(list.getNameForDisplay(info)));
		changes("PLAYER LIST", found, part == Part.BEFORE, false);
		Component footer = ((PlayerTabOverlayAccessor) list).cshud$footer();
		changes("BELOW THE LIST", footer == null ? List.of() : footer.getString().lines().toList(), false, false);
		found = new ArrayList<>();
		for (var boss : ((BossHealthOverlayAccessor) minecraft.gui.hud.getBossOverlay()).cshud$events().values()) found.add(boss.getName().getString().strip());
		changes("BOSS BAR", found, false, false);
		watcher();
		if (!map.equals(RoomState.mapDetails())) note("MAP", map = RoomState.mapDetails());
		if (!score.equals(Score.details())) note("SCORE", score = Score.details());
		if (!killMobs.equals(KillMobs.details())) note("KILL MOBS", killMobs = KillMobs.details());
		if (!score300.equals(ScoreReached.details())) note("300 SCORE", score300 = ScoreReached.details());
		if (!pet.equals(Pet.details())) note("PET", pet = Pet.details());
		if (!masks.equals(Masks.details())) note("MASKS", masks = Masks.details());
		if (!splits.equals(Splits.details())) note("SPLITS", splits = Splits.details());
		if (!terminals.equals(Terminals.details())) note("TERMINALS", terminals = Terminals.details());
		if (!dragons.equals(Dragons.details())) note("DRAGONS", dragons = Dragons.details());
		if (!kills.equals(Notices.details())) note("KILLS AND CARDS", kills = Notices.details());
		if (!alert.equals(DragonAlert.details())) note("YOUR DRAGON", alert = DragonAlert.details());
		if (!lightning.equals(Lightning.details())) note("LIGHTNING", lightning = Lightning.details());
		if (!bossMap.equals(BossMap.details())) note("BOSS MAP", bossMap = BossMap.details());
		if (!leaps.equals(Leaps.details())) note("LEAPS", leaps = Leaps.details());
		if (Kind.isBow(minecraft.player.getMainHandItem())) {
			String left = Quiver.details(minecraft.player.getInventory());
			if (!quiver.equals(left)) note("QUIVER", quiver = left);
		}
		Component overlay = ((HudAccessor) minecraft.gui.hud).cshud$overlayMessage();
		changes("ACTIONBAR", overlay == null ? List.of() : List.of(overlay.getString()), false, false);
	}

	/** Each step of the Watcher's bar, to see how many it has. */
	private static void watcher() {
		Float now = Bosses.watcherDone();
		if (now == null || now.equals(watcher)) return;
		watcher = now;
		note("WATCHER", String.format(Locale.ROOT, "%.4f of the bar gone, room %s", now, RoomState.details()));
	}

	/** Straight from the display, for titles that came another way than the events tell. */
	private static void titles(Minecraft minecraft) {
		HudAccessor hud = (HudAccessor) minecraft.gui.hud;
		Component now = hud.cshud$title(), below = hud.cshud$subtitle();
		if (now != title) {
			title = now;
			note("TITLE ON SCREEN", now == null ? "(gone)" : colored(now) + "  fade in " + hud.cshud$titleFadeIn() + ", stays " + hud.cshud$titleStay() + ", fade out " + hud.cshud$titleFadeOut() + " ticks");
		}
		if (below != subtitle) {
			subtitle = below;
			note("SUBTITLE ON SCREEN", below == null ? "(gone)" : colored(below));
		}
	}

	/** Chests and the like, which is how SkyBlock makes its menus; not the own inventory. */
	private static void menu(Minecraft minecraft) {
		Screen now = minecraft.gui.screen();
		if (now != screen) {
			screen = now;
			menu.clear();
			note("SCREEN", now == null ? "(closed)" : now.getClass().getSimpleName() + ": " + colored(now.getTitle()));
		}
		if (!(now instanceof AbstractContainerScreen<?> container) || now instanceof InventoryScreen) return;
		for (Slot slot : container.getMenu().slots) {
			if (slot.container instanceof Inventory) continue;
			String item = describe(slot.getItem());
			String before = menu.put(slot.index, item);
			if (!item.equals(before == null ? "" : before)) note("MENU", "slot " + slot.index + ": " + (item.isEmpty() ? "(empty)" : item));
		}
	}

	private static String describe(ItemStack stack) {
		if (stack.isEmpty()) return "";
		StringBuilder text = new StringBuilder().append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append(" x").append(stack.getCount()).append(" | ").append(colored(stack.getHoverName()));
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore != null) for (Component line : lore.lines()) text.append(" | ").append(colored(line));
		return text.toString();
	}

	/**
	 * After somebody became a ghost: the players, NPCs and name tags close by, with how they lie or stand. SkyBlock is
	 * said to leave a sleeping NPC there. Those that were there before are marked, so that the new ones stand out.
	 */
	private static void around(Minecraft minecraft, LocalPlayer player) {
		boolean noting = System.currentTimeMillis() < aroundUntil;
		Map<Integer, String> now = new HashMap<>();
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity == player || entity.distanceToSqr(player) > AROUND * AROUND && (deathPlace == null || entity.distanceToSqr(deathPlace) > AROUND * AROUND)) continue;
			boolean person = entity instanceof Player, shownText = entity instanceof ArmorStand || entity instanceof Display.TextDisplay;
			if (!person && !shownText || shownText && entity.getCustomName() == null && !(entity instanceof Display.TextDisplay)) continue;
			String text = describe(entity);
			now.put(entity.getId(), text);
			if (!noting) continue;
			String before = around.get(entity.getId());
			if (text.equals(before)) continue;
			note(before == null ? "AROUND, new" : "AROUND, changed", String.format(Locale.ROOT, "#%d %s | at %.2f %.2f %.2f, yaw %.0f, pitch %.0f", entity.getId(), text, entity.getX(), entity.getY(), entity.getZ(), entity.getYRot(), entity.getXRot()));
		}
		if (noting) for (Map.Entry<Integer, String> old : around.entrySet()) if (!now.containsKey(old.getKey())) note("AROUND, gone", "#" + old.getKey() + " " + old.getValue());
		around.clear();
		around.putAll(now);
	}

	private static String describe(Entity entity) {
		StringBuilder text = new StringBuilder().append(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
		if (entity instanceof Player person) text.append(" profile ").append(person.getGameProfile().name()).append(", uuid version ").append(person.getUUID().version());
		Component name = entity.getCustomName();
		if (name != null) text.append(" | name ").append(colored(name)).append(entity.isCustomNameVisible() ? "" : " (not shown)");
		if (entity instanceof Player person && person.getTeam() instanceof PlayerTeam team) text.append(" | tag ").append(colored(PlayerTeam.formatNameForTeam(team, person.getName())));
		if (entity instanceof Display.TextDisplay display && display.textRenderState() != null) text.append(" | text ").append(colored(display.textRenderState().text()));
		text.append(" | pose ").append(entity.getPose()).append(entity.isInvisible() ? ", invisible" : "");
		if (entity instanceof LivingEntity living) {
			living.getSleepingPos().ifPresent(bed -> text.append(", in a bed at ").append(bed.toShortString()));
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				ItemStack stack = living.getItemBySlot(slot);
				if (!stack.isEmpty()) text.append(" | ").append(slot.getName()).append(' ').append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append(' ').append(stack.getHoverName().getString());
			}
		}
		return text.toString();
	}

	/** What changes about the own player, such as on becoming a ghost. */
	private static void self(Minecraft minecraft, LocalPlayer player) {
		List<String> now = new ArrayList<>();
		now.add("game mode " + (minecraft.gameMode == null ? "?" : minecraft.gameMode.getPlayerMode().getName()));
		now.add("may fly " + player.getAbilities().mayfly + ", flying " + player.getAbilities().flying);
		now.add("invisible " + player.isInvisible() + ", dead " + player.isDeadOrDying());
		Set<String> effects = new TreeSet<>();
		player.getActiveEffects().forEach(effect -> effects.add(effect.getEffect().getRegisteredName()));
		now.add("effects " + effects);
		StringBuilder items = new StringBuilder("hotbar");
		for (int slot = 0; slot < 9; slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			items.append(" / ").append(stack.isEmpty() ? "-" : stack.getHoverName().getString());
		}
		now.add(items.toString());
		changes("SELF", now, false, false);
	}

	/** Notes the lines that were not there at the last look. Without exact, a change of only the numbers does not count. */
	private static void changes(String where, List<String> now, boolean exact, boolean colorsCount) {
		Set<String> before = last.getOrDefault(where, Set.of()), keys = new LinkedHashSet<>();
		for (String line : now) {
			String key = colorsCount && exact ? line.strip() : plain(line);
			if (key.isEmpty()) continue;
			if (!exact) key = NUMBER.matcher(key).replaceAll("#");
			if (keys.add(key) && !before.contains(key)) note(where, line);
		}
		last.put(where, keys);
	}

	private static void text(String where, Component message) {
		if (!on) return;
		safely(() -> {
			checkWorld(Minecraft.getInstance());
			String whole = plain(message.getString());
			if (where.startsWith("CHAT") && TextRecorder.PEOPLE.matcher(whole).matches()) return;
			colored(message).lines().forEach(line -> note(where, line));
			message.getString().lines().forEach(line -> follow(plain(line), true));
		});
	}

	/** Which part of the run it is, told by the texts. */
	private static void follow(String line, boolean message) {
		if (part == Part.BEFORE && READY.matcher(line).find()) sawBefore = true;
		if (part == Part.BEFORE && RUNNING.matcher(line).find()) {
			part = Part.RUN;
			sawStart = sawBefore;
			note("PART", "the run has started");
			keepSounds();
		}
		if (!message) return;
		if (DIED.matcher(line).find()) sawDeath = true;
		if (CLEARED.matcher(line).find()) sawClear = true;
		if (OVER.matcher(line).find()) {
			sawOver = true;
			part = Part.OVER;
		}
		if (INTERESTING.matcher(line).find()) keepSounds();
		if (GHOST.matcher(line).find()) startAround();
	}

	private static void startAround() {
		long now = System.currentTimeMillis();
		if (now >= aroundUntil) { // else the title or the message of the same death
			LocalPlayer player = Minecraft.getInstance().player;
			deathPlace = place != null ? place : player == null ? null : player.position();
			if (deathPlace != null) note("DEATH", String.format(Locale.ROOT, "somebody became a ghost, the own player was at %.2f %.2f %.2f", deathPlace.x, deathPlace.y, deathPlace.z));
			for (Map.Entry<Integer, String> there : around.entrySet()) note("AROUND, before", "#" + there.getKey() + " " + there.getValue());
		}
		aroundUntil = now + AROUND_AFTER;
	}

	private static void hear(Minecraft minecraft, SoundInstance sound) {
		checkWorld(minecraft);
		if (level == null || sound.getIdentifier().getNamespace().equals("cshud")) return;
		String from = minecraft.player == null || sound.isRelative() ? "" : String.format(Locale.ROOT, ", %.0f blocks away", Math.sqrt(minecraft.player.distanceToSqr(sound.getX(), sound.getY(), sound.getZ())));
		String line = String.format(Locale.ROOT, "%s volume %.2f pitch %.2f%s", sound.getIdentifier(), sound.getVolume(), sound.getPitch(), from);
		long now = System.currentTimeMillis();
		if (now < soundsUntil || part == Part.BEFORE) {
			note("SOUND", line);
			return;
		}
		sounds.add(new Heard(now, LocalTime.now().format(CLOCK) + " [SOUND, a little before] " + line));
		while (sounds.size() > MOST_SOUNDS || !sounds.isEmpty() && sounds.peek().at < now - SOUNDS_BEFORE) sounds.poll();
	}

	private static void keepSounds() {
		long now = System.currentTimeMillis();
		soundsUntil = now + SOUNDS_AFTER;
		for (Heard heard : sounds) if (heard.at >= now - SOUNDS_BEFORE) add(heard.line);
		sounds.clear();
	}

	private static String plain(String text) {
		return ChatFormatting.stripFormatting(text).strip();
	}

	/** With the colours in braces, as they are needed for making something that looks like it. */
	private static String colored(Component text) {
		StringBuilder line = new StringBuilder();
		String color = "";
		for (Component piece : text.toFlatList()) {
			TextColor its = piece.getStyle().getColor();
			String now = (its == null ? "" : its.serialize()) + (piece.getStyle().isBold() ? " bold" : "");
			if (!now.equals(color)) line.append('{').append(now.strip()).append('}');
			color = now;
			line.append(piece.getString());
		}
		return line.toString();
	}

	private static void note(String where, String line) {
		if (plain(line).isEmpty()) return;
		add(LocalTime.now().format(CLOCK) + " [" + where + "] " + line);
	}

	private static void add(String line) {
		if (inside) {
			append(line);
			return;
		}
		earlier.add(line);
		if (earlier.size() > MOST_EARLIER) earlier.poll();
	}

	private static void append(String line) {
		if (++lines <= MOST_LINES) unwritten.append(line).append('\n');
		else if (!full) {
			full = true;
			unwritten.append("too many lines, the rest is left out\n");
		}
	}

	private static void save() {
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
