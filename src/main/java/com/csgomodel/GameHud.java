package com.csgomodel;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * CS2's look for what the game shows anyway: health and mana (from SkyBlock's text), the number of items in the hand,
 * the hotbar and the crosshair. Shows nothing the game does not, and takes no input. Drawn in real pixels, with the
 * lengths of CS2's own layout for a screen 1080 high.
 */
final class GameHud {
	/** CS2's colours of the terrorists: t-color and the paler color-T. */
	private static final int GOLD = 0xFFEABE54;
	private static final int MANA = 0xFFEAD18A;
	private static final int DANGER = 0xFFFF0000;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int SHADOW = 0xB0000000;
	private static final int CROSSHAIR = 0xFF3EFF24;

	private static final int[] FONT_SIZES = {14, 18, 22, 28, 36, 42, 50, 56, 70, 84};
	private static final int BASELINE = 7; // of every font in the game

	private static final int SLOTS = 9;
	/** The first slots roll by as rows, three at a time; the others stand side by side below as CS2's grenades do. */
	private static final int ROWS = 5;
	private static final float SHOWN = 1.5F; // rows on either side of the middle: the slot before, the selected one, the one after
	private static final float ROLL_SPEED = 18F;
	private static final float ROW = 70F, MIDDLE_ROW = 864F, GRENADES = 1020F, GRENADE_WIDTH = 74F;
	/** CS2 has 0.7 and 0.9 of 48; a little larger here. */
	private static final float ITEM = 40F, SELECTED_ITEM = 50F, NAME = 18F;
	/** The middle of the emblem, health and mana above the bottom of the screen; kill cards and secrets go by it too. */
	static final float RAISED = 28F;
	/** How far left of the middle of the screen the masks end: beside a health of five digits. */
	private static final float MASKS = 236F;

	/** CS2's own pictures, by file name. What is missing is not drawn (weapons: the item is drawn instead). */
	static final List<String> PICTURES = List.of("emblem", "health", "mana", "gun", "knife", "secrets", "dead", "key", "blessing", "solved", "failed", "mask_spirit", "mask_bonzo", "mask_phoenix", "warning", "buyzone",
			"awp", "butterfly", "glock", "deagle", "m4a4", "mp9", "taser", "bowie", "push", "skeleton", "kukri", "talon", "c4", "arrows", "map_dot", "map_arrow", "card_shape", "card_border", "card_pattern", "card_1", "card_2", "card_3", "card_4", "card_5", "card_glow", "card_wither", "card_blood", "card_blessing", "card_wither_large", "card_blood_large", "card_blessing_large", "lines", "glitch_0", "glitch_1", "glitch_2", "glitch_3", "glitch_4", "glitch_5", "glitch_6", "glitch_7", "glitch_8", "glitch_9", "reset", "expand", "scope_circle", "scope_lens", "scope_blur", "headshot", "mimic");
	private static final Map<String, NativeImage> loaded = new ConcurrentHashMap<>();
	private static final Map<String, Picture> pictures = new HashMap<>();

	private record Picture(Identifier texture, float aspect) {}

	/** How long it says that the room or the Watcher is over, and since when it is shown and over; 0: not. */
	private static final float CLEAR_SHOWN = 2F;
	private static long watcherSince, watcherDone;
	private static final int GREEN = 0xFF7CE07C, QUIET = 0xFFB4BAC0, SLOW = 0xFFFFD75E, BAD = 0xFFFF5A4D;
	/** Seconds the number of secrets may lag behind when going to another room. */
	private static final float SECRETS_LATE = 2.5F;
	/** What this message says no to: the words turn red and shake like a head. Seconds of either, how far and how often. */
	private static final float DENIED = 0.9F, SHAKING = 0.5F, SHAKE = 16F, SHAKES = 4F;
	private static long deniedAt;
	/** The cleared room that was seen with secrets left, and the one where the last was found with the player in it, and when. */
	private static int openSecrets = -1, secretsRoom = -1;
	private static long secretsDone;
	/** Rooms that were seen with nothing left in them, and the last clearing that was looked at. */
	private static final java.util.Set<Integer> complete = new java.util.HashSet<>();
	private static long lastCleared;
	/** The last thing there was to do. */
	private static @Nullable String lastTodo;
	private static float roll = -1F;
	private static long lastFrame;
	/** The row in the middle: the selected one, or the last that was while one of the grenades is. */
	private static int row;

	/** Set for the time of drawing. */
	private static GuiGraphicsExtractor graphics;
	private static Font font;
	private static float unit;
	private static int width, height;

	private GameHud() {}

	static void register() {
		replace(VanillaHudElements.CROSSHAIR, () -> isOn() && HudPart.CROSSHAIR.isShown(), () -> within(HudPart.CROSSHAIR, GameHud::crosshair));
		HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, original -> (HudElement) (graphics, delta) -> {
			gamesHotbar = original;
			if (HudEditor.isOpen()) return;
			if (!isOn() || !draw(graphics, GameHud::bottom)) original.extractRenderState(graphics, delta);
			else if (HudPart.VANILLA_HOTBAR.isShown()) gamesHotbar(graphics);
		});
		for (Identifier hidden : new Identifier[]{VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP,
				VanillaHudElements.HEALTH_BAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.TITLE_AND_SUBTITLE,
				VanillaHudElements.OVERLAY_MESSAGE}) {
			replace(hidden, GameHud::isOn, () -> {});
		}
		replace(VanillaHudElements.SCOREBOARD, () -> isOn() && !ModConfig.scoreboard, () -> {}); // still read, only not drawn
		lift(VanillaHudElements.AIR_BAR, 39);
		lift(VanillaHudElements.MOUNT_HEALTH, 39);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "notices"), (graphics, delta) -> {
			if (HudEditor.isOpen()) return;
			if (isOn() && (Radar.isShown() || BossMap.isShown()) && !Minecraft.getInstance().debugEntries.isOverlayVisible()) draw(graphics, GameHud::radar);
			if (isOn() && RoundStart.isBannerShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> RoundStart.draw(GameHud.graphics, width)));
			if (isOn() && Death.isShown() && !Victory.isShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> Death.draw(GameHud.graphics, width)));
			if (isOn() && KillMobs.isShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> KillMobs.draw(GameHud.graphics, width)));
			if (isOn() && ScoreReached.isShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> ScoreReached.draw(GameHud.graphics, width)));
			if (isOn() && Lightning.isShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> Lightning.draw(GameHud.graphics, width)));
			if (isOn() && Enraged.isShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> Enraged.draw(GameHud.graphics, width)));
			if (isOn() && DragonAlert.isShown()) draw(graphics, () -> within(HudPart.ALERTS, () -> DragonAlert.draw(GameHud.graphics, width)));
			if (isOn() && Victory.isShown()) draw(graphics, () -> Victory.draw(GameHud.graphics, width));
			if (isOn()) draw(graphics, () -> {
				within(HudPart.NETWORK, () -> network(ServerPace.tps(), ServerPace.ping(Minecraft.getInstance())));
				within(HudPart.TIMERS, () -> Splits.draw(GameHud.graphics, width));
				within(HudPart.BOSS_INFO, () -> Dragons.draw(GameHud.graphics, width));
				within(HudPart.PUZZLES, () -> Notices.draw(GameHud.graphics, width, Minecraft.getInstance().getWindow().getGuiScale()));
			});
		});
		HudElementRegistry.replaceElement(VanillaHudElements.BOSS_BAR, original -> (HudElement) (graphics, delta) -> {
			// the bosses are in the bar at the top, so the game's own bars are not shown
			if (HudEditor.isOpen()) return;
			if (!isOn() || !HudPart.TEAM.isShown() || TeamBar.isShown() && !draw(graphics, () -> within(HudPart.TEAM, () -> TeamBar.draw(GameHud.graphics, width)))) original.extractRenderState(graphics, delta);
		});
	}

	/** On the loading thread. */
	static void setPicture(String name, NativeImage image) {
		if (name.equals("emblem")) {
			loaded.put("emblem_lit", lit(image));
			loaded.put("emblem_grey", Ultimate.grey(image));
			loaded.put("ultimate_ring", Ultimate.rings());
		}
		loaded.put(name, image);
	}

	/** As bright as CS2 makes its display for a moment, which a tint cannot do. */
	private static NativeImage lit(NativeImage image) {
		NativeImage lit = new NativeImage(image.getWidth(), image.getHeight(), false);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) lit.setPixel(x, y, Notices.brighter(image.getPixel(x, y), Notices.BRIGHT));
		}
		return lit;
	}

	static boolean isOn() {
		Minecraft minecraft = Minecraft.getInstance();
		return ModConfig.hud && CsgoModelClient.isActive() && !Safety.disabled(Safety.Feature.HUD)
				&& minecraft.player != null && !minecraft.player.isSpectator() && minecraft.getCameraEntity() == minecraft.player;
	}

	private static void replace(Identifier element, BooleanSupplier when, Runnable drawing) {
		HudElementRegistry.replaceElement(element, original -> (HudElement) (graphics, delta) -> {
			if (HudEditor.isOpen() || when.getAsBoolean() && draw(graphics, drawing)) return;
			original.extractRenderState(graphics, delta);
		});
	}

	/** Moves an element of the game, which ends the given GUI pixels above the bottom of the screen, up as far as needed to clear what this display has there. */
	private static void lift(Identifier element, int bottom) {
		HudElementRegistry.replaceElement(element, original -> (HudElement) (graphics, delta) -> {
			Window window = Minecraft.getInstance().getWindow();
			int up = isOn() ? Math.ceilDiv(Math.round(window.getHeight() * (100F + RAISED) / 1080F), window.getGuiScale()) - bottom : 0;
			if (up <= 0) original.extractRenderState(graphics, delta);
			else moved(original, graphics, delta, -up);
		});
	}

	private static void moved(HudElement element, GuiGraphicsExtractor graphics, DeltaTracker delta, int down) {
		graphics.pose().pushMatrix();
		try {
			graphics.pose().translate(0F, down);
			element.extractRenderState(graphics, delta);
		} finally {
			graphics.pose().popMatrix();
		}
	}

	private static boolean draw(GuiGraphicsExtractor to, Runnable drawing) {
		to.pose().pushMatrix();
		try {
			Window window = Minecraft.getInstance().getWindow();
			graphics = to;
			font = Minecraft.getInstance().font;
			width = window.getWidth();
			height = window.getHeight();
			unit = height / 1080F;
			to.pose().scale(1F / window.getGuiScale());
			drawing.run();
			return true;
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
			return false;
		} finally {
			to.pose().popMatrix();
		}
	}

	/** Older assets do not have it. */
	static boolean hasScope() {
		return List.of("scope_circle", "scope_lens", "scope_blur").stream().allMatch(name -> loaded.containsKey(name) || pictures.containsKey(name));
	}

	/** CS2's scope: black but for a round window as high as the screen, with dirt on the glass and two lines. */
	static boolean scope(GuiGraphicsExtractor to, float share, float blur) {
		boolean[] done = {false};
		draw(to, () -> {
			try {
				int size = height + height % 2, left = (width - size) / 2, right = left + size, black = Math.round(255F * share) << 24, white = black | 0xFFFFFF;
				part("scope_lens", left, 0, size, size, 0F, 0F, 1F, 1F, white);
				part("scope_circle", left, 0, size, size, 0F, 0F, 1F, 1F, white);
				if (left > 0) graphics.fill(0, 0, left, height, black);
				if (right < width) graphics.fill(right, 0, width, height, black);
				int line = Math.max(1, px(1F)), thick = px(26F), soft = Math.round(255F * share * blur) << 24 | 0xFFFFFF;
				graphics.fill(width / 2, 0, width / 2 + line, height, black);
				graphics.fill(left, height / 2, right, height / 2 + line, black);
				if (blur > 0.02F) {
					part("scope_blur", (width - thick) / 2, 0, thick, height, 0F, 0F, 1F, 1F, soft);
					graphics.pose().pushMatrix();
					graphics.pose().translate(width / 2F, height / 2F);
					graphics.pose().rotate((float) Math.PI / 2F);
					part("scope_blur", -thick / 2, -size / 2, thick, size, 0F, 0F, 1F, 1F, soft);
					graphics.pose().popMatrix();
				}
				done[0] = true;
			} catch (Exception e) {
				Safety.fail(Safety.Feature.SCOPE, e);
			}
		});
		return done[0];
	}

	/** On its own, so that the rest goes on without it. */
	private static void radar() {
		try {
			within(HudPart.RADAR, () -> {
				if (BossMap.isShown()) BossMap.draw(graphics);
				else Radar.draw(graphics);
			});
		} catch (Exception e) {
			Safety.fail(Safety.Feature.MAP, e);
		}
	}

	/** For drawing outside of the display itself, in a pose that counts the pixels of the screen. */
	static void at(GuiGraphicsExtractor to, float scale, Runnable drawing) {
		Window window = Minecraft.getInstance().getWindow();
		graphics = to;
		font = Minecraft.getInstance().font;
		width = window.getWidth();
		height = window.getHeight();
		unit = scale;
		drawing.run();
	}

	/** A part of the display in the place and size the user has given it. */
	private static void within(HudPart part, Runnable drawing) {
		if (!part.isShown()) return;
		float usual = unit;
		graphics.pose().pushMatrix();
		try {
			graphics.pose().translate(part.shiftX(width, usual), part.shiftY(height, usual));
			unit = usual * part.scale;
			drawing.run();
		} finally {
			unit = usual;
			graphics.pose().popMatrix();
		}
	}

	private static @Nullable HudElement gamesHotbar;

	/** The game's own, in a pose that counts GUI pixels. */
	private static void gamesHotbar(GuiGraphicsExtractor to) {
		if (gamesHotbar == null) return;
		Window window = Minecraft.getInstance().getWindow();
		float gui = window.getGuiScale(), one = window.getHeight() / 1080F;
		HudPart part = HudPart.VANILLA_HOTBAR;
		to.pose().pushMatrix();
		try {
			to.pose().translate((part.left(window.getWidth(), one) + part.wide(one) / 2F) / gui, (part.top(one) + part.tall(one)) / gui);
			to.pose().scale(part.scale);
			to.pose().translate(-window.getGuiScaledWidth() / 2F, -window.getGuiScaledHeight());
			gamesHotbar.extractRenderState(to, Minecraft.getInstance().getDeltaTracker());
		} finally {
			to.pose().popMatrix();
		}
	}

	/** What the part looks like in a run, for placing it: with made up numbers. Like {@link #at}. */
	static void sample(GuiGraphicsExtractor to, HudPart part, float scale) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		if (part == HudPart.VANILLA_HOTBAR) {
			to.pose().pushMatrix();
			to.pose().scale(Minecraft.getInstance().getWindow().getGuiScale());
			gamesHotbar(to);
			to.pose().popMatrix();
			return;
		}
		if (part == HudPart.CHAT) {
			ChatLook.sample(to);
			return;
		}
		at(to, scale, () -> within(part, () -> {
			int middle = width / 2;
			switch (part) {
				case RADAR -> Radar.sample(graphics);
				case TEAM -> TeamBar.sample(graphics, width);
				case TIMERS -> Splits.sample(graphics, width);
				case BOSS_INFO -> Dragons.sample(graphics, width);
				case PUZZLES -> Notices.sample(graphics, width);
				case ALERTS -> MessageBand.draw(graphics, width, "KILL MOBS", "", 1F, 0F, 0F);
				case CROSSHAIR -> crossLines();
				case ROOM -> amountOfSecrets(middle, new ActionBar.Amount(3, 7));
				case NETWORK -> network(20F, 45);
				case PET -> pet(middle, new Pet.Shown("Golden Dragon", 200, 0xFFFFAA00));
				case HEALTH -> health(middle, new ActionBar.Amount(2100, 2400));
				case MASKS -> masks(middle);
				case EMBLEM -> emblem(middle);
				case MANA -> mana(middle, player, new ActionBar.Amount(900, 1200));
				case HOTBAR -> hotbar(player);
				case SCORE -> ScoreRoll.draw(graphics, "$268", px(26F), height - px(44F), 50F, GOLD);
				default -> {}
			}
		}));
	}

	static float unit() {
		return unit;
	}

	static int px(float length) {
		return Math.round(length * unit);
	}

	// ---- crosshair

	/** Four still lines, in first person only like the game's. Does not react to anything. */
	private static void crosshair() {
		Minecraft minecraft = Minecraft.getInstance();
		if (!minecraft.options.getCameraType().isFirstPerson() || minecraft.debugEntries.isCurrentlyEnabled(DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR)) return;
		graphics.nextStratum();
		crossLines();
	}

	private static void crossLines() {
		int thick = Math.max(1, px(2F)), gap = px(4F), length = px(9F);
		int left = (width - thick) / 2, top = (height - thick) / 2;
		line(left - gap - length, top, length, thick);
		line(left + thick + gap, top, length, thick);
		line(left, top - gap - length, thick, length);
		line(left, top + thick + gap, thick, length);
	}

	private static void line(int x, int y, int w, int h) {
		graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0x90000000);
		graphics.fill(x, y, x + w, y + h, CROSSHAIR);
	}

	// ---- bottom of the screen

	private static void bottom() {
		LocalPlayer player = Minecraft.getInstance().player;
		graphics.fillGradient(0, height - px(150F + RAISED), width, height, 0, 0x78000000);
		int middle = width / 2;
		within(HudPart.EMBLEM, () -> emblem(width / 2));
		ActionBar.Amount health = ActionBar.health() != null ? ActionBar.health() // else what the hearts would show, out of 100 as in CS2
				: new ActionBar.Amount((long) Math.ceil(100F * Math.clamp(player.getHealth() / player.getMaxHealth(), 0F, 1F)), 100);
		within(HudPart.HEALTH, () -> health(middle, health));
		within(HudPart.MASKS, () -> masks(middle));
		if (Pet.shown() != null) within(HudPart.PET, () -> pet(middle, Pet.shown()));
		within(HudPart.MANA, () -> mana(middle, player, ActionBar.mana()));
		within(HudPart.HOTBAR, () -> hotbar(player));
		within(HudPart.ROOM, () -> secrets(middle));
		within(HudPart.SCORE, GameHud::score);
	}

	/** How far below the top of the screen the middle of the row is. */
	private static int centre() {
		return height - px(52F + RAISED);
	}

	private static void emblem(int middle) {
		Notices.drawCards(graphics, middle, height, GOLD); // they come up from behind the emblem
		if (Ultimate.isShown() && !HudEditor.isOpen()) {
			Ultimate.draw(middle, centre());
			return;
		}
		float bright = Notices.brightness();
		picture("emblem", middle + px(32F), centre(), 64F, WHITE, false);
		if (bright > 1F) picture("emblem_lit", middle + px(32F), centre(), 64F, Math.round(255F * (bright - 1F) / (Notices.BRIGHT - 1F)) << 24 | 0xFFFFFF, false);
	}

	private static void health(int middle, ActionBar.Amount health) {
		float bright = Notices.brightness();
		int own = Notices.brighter(GOLD, bright), centre = centre(), healthWidth = amountWidth(health, 42), left = middle - px(54F) - healthWidth;
		Health.draw(graphics, health, left, centre, healthWidth, GOLD, bright);
		picture("health", left - px(5F), centre - px(3F), 22F, own, false);
		left -= px(27F);
		if (HudPart.MASKS.isShown() && HudPart.MASKS.movedX == 0F && HudPart.MASKS.movedY == 0F) left = Math.min(left, middle - px(MASKS + 150F * HudPart.MASKS.scale)); // it begins beside them
		fadingLine(left - px(12F), centre, -1);
	}

	private static void masks(int middle) {
		Masks.draw(graphics, middle - px(MASKS), centre(), Notices.brighter(GOLD, Notices.brightness()));
	}

	/** On the right of its place, above the health: the level and the name in the colour of its rarity. */
	private static void pet(int middle, Pet.Shown pet) {
		String level = pet.level() > 0 ? "LV " + pet.level() : "PET";
		int right = middle - px(54F), base = height - px(134F), left = right - textWidth(pet.name(), 20F);
		text(pet.name(), left, base, 20F, pet.color() == 0 ? GOLD : ARGB.srgbLerp(0.3F, pet.color(), WHITE)); // some of them are dark
		text(level, left - px(8F) - textWidth(level, 16F), base, 16F, QUIET);
	}

	/** One line under the map. What is not known is not there. */
	private static void network(float tps, int ping) {
		int x = px(16F), base = px(325F);
		if (tps >= 0F) x = figure("TPS", String.format(Locale.ROOT, "%.1f", tps), x, base, tps >= 18.5F ? WHITE : tps >= 15F ? SLOW : BAD);
		if (ping >= 0) figure("PING", ping + " ms", x, base, ping < 150 ? WHITE : ping < 300 ? SLOW : BAD);
	}

	private static int figure(String name, String value, int x, int base, int color) {
		text(name, x, base, 16F, QUIET);
		x += textWidth(name, 16F) + px(6F);
		text(value, x, base, 20F, color);
		return x + textWidth(value, 20F) + px(18F);
	}

	private static void mana(int middle, LocalPlayer player, ActionBar.@Nullable Amount mana) {
		float bright = Notices.brightness();
		int own = Notices.brighter(GOLD, bright), pale = Notices.brighter(MANA, bright), centre = centre(), right = middle + px(54F);
		if (mana != null) {
			right += amountWidth(mana, 42);
			amount(mana, right, centre, 42, 8F, pale);
			right += px(5F + 18F);
			picture("mana", right, centre - px(3F), 22F, pale, false);
			right += px(20F);
		}
		ItemStack held = player.getMainHandItem();
		String arrows = Kind.isBow(held) ? Quiver.arrows(player.getInventory()) : null;
		if (arrows != null) { // in the same place: what the bow has left
			int size = mana != null ? 28 : 42, wide = textWidth(arrows, size);
			right += Math.max(px(22F), picture("arrows", right + px(22F), centre, 26F, own, false));
			right += px(6F);
			text(arrows, right, centre + px(12F), size, own);
			right += wide + px(20F);
		} else if (held.getCount() > 1) { // where CS2 has the spare bullets, or in the place of the mana when there is none
			String count = Integer.toString(held.getCount());
			int size = mana != null ? 28 : 42, wide = Math.max(px(mana != null ? 40F : 65F), textWidth(count, size));
			text(count, right + (wide - textWidth(count, size)) / 2, centre + px(12F), size, own);
			bar(right, centre + px(19F), wide, px(4F), (float) held.getCount() / held.getMaxStackSize(), own);
			right += wide + px(20F);
		}
		fadingLine(right, centre, 1);
	}

	private static void score() {
		// CS2's sign that things can be bought, beside where the money is
		if (RoundStart.isWaiting() && ModConfig.effects && !(Minecraft.getInstance().gui.screen() instanceof ChatScreen)) picture("buyzone", px(26F + 40F), height - px(62F), 40F, 0xFF90EE90, false);
		String score = Bosses.haveBegun() ? null : DungeonTexts.score();
		if (score == null) ScoreRoll.clear();
		// written like CS2's money, in its place; the open chat reaches down there
		if (score != null && !(Minecraft.getInstance().gui.screen() instanceof ChatScreen)) ScoreRoll.draw(graphics, "$" + score, px(26F), height - px(44F), 50F, GOLD);
	}

	/**
	 * CS2's message bar above the health: what there is to do in a room that is not cleared or how far the Watcher is, and
	 * after that its secrets. In a cleared room without any left it stays, and says so: COMPLETE when it had some and all
	 * were found, and for puzzles and the yellow room, else ROOM CLEAR. Of those only Higher or Lower and Tic Tac Toe have
	 * a secret, which then has to be found first.
	 */
	private static void secrets(int at) {
		int middle = at + shaken();
		if (watcher(middle) || lastBosses(middle)) return;
		RoomState.State state = RoomState.now();
		if (RoomState.room() >= 0 && RoomState.room() != openSecrets) openSecrets = -1; // what the others do there is not told on coming back
		String todo = switch (state) {
			case NOT_CLEARED -> "CLEAR THE ROOM";
			case MINIBOSS -> "KILL MINIBOSS";
			case PUZZLE -> "SOLVE THE PUZZLE";
			default -> null;
		};
		if (todo != null) {
			lastTodo = todo;
			warning(middle, todo);
			return;
		}
		if (state == RoomState.State.BLOOD) lastTodo = null;
		ActionBar.Amount secrets = ActionBar.secrets();
		boolean cleared = state == RoomState.State.CLEARED, open = secrets != null && secrets.now() < secrets.most();
		if (!cleared) {
			if (secrets != null) amountOfSecrets(middle, secrets);
			else if (denied() < DENIED) band(middle, "LOCKED", "secrets", WHITE); // nothing else is there to turn red
			return;
		}
		long now = System.nanoTime();
		// just after coming in, the number is still the one of the room before
		boolean known = secrets != null && RoomState.stayed() > SECRETS_LATE;
		if (known && open) openSecrets = RoomState.room();
		else if (known) {
			complete.add(RoomState.room());
			if (openSecrets == RoomState.room()) {
				openSecrets = -1;
				secretsDone = now;
				secretsRoom = RoomState.room();
				Sounds.alert(Sounds.Cue.ALERT_COMPLETE, HudPart.ROOM);
			} else if (RoomState.clearedAt() != 0L && RoomState.clearedAt() != lastCleared) { // the secrets were first
				Sounds.alert(Sounds.Cue.ALERT_COMPLETE, HudPart.ROOM);
			}
		}
		boolean solved = secrets == null && RoomState.isSpecial();
		if (solved && RoomState.clearedAt() != 0L && RoomState.clearedAt() != lastCleared) Sounds.alert(Sounds.Cue.ALERT_COMPLETE, HudPart.ROOM);
		if (known || solved) lastCleared = RoomState.clearedAt();
		String words = complete.contains(RoomState.room()) || solved ? "COMPLETE" : "ROOM CLEAR";
		float room = RoomState.clearedAt() == 0 ? Float.MAX_VALUE : (now - RoomState.clearedAt()) / 1e9F;
		float all = secretsDone == 0 || secretsRoom != RoomState.room() ? Float.MAX_VALUE : (now - secretsDone) / 1e9F;
		float since = Math.min(room, all);
		if (since < CLEAR_SHOWN + MessageBand.OPENING) {
			// under the white: what was there before
			if (since < MessageBand.OPENING) {
				if (room <= all && lastTodo != null) warning(middle, lastTodo);
				else if (secrets != null) amountOfSecrets(middle, secrets);
			}
			roomClear(middle, since, words);
		} else if (open) amountOfSecrets(middle, secrets);
		else band(middle, words, "solved", GREEN);
	}

	/** On floor 7: the terminals, and above them who has leaped here. Returns whether there is one of them. */
	private static boolean lastBosses(int middle) {
		int bottom = height - px(250F + RAISED);
		boolean terminals = Terminals.isShown(), leaps = Leaps.isShown();
		int top = terminals ? Terminals.draw(graphics, middle, bottom) : bottom + px(6F);
		if (leaps) Leaps.draw(graphics, middle, top);
		return terminals || leaps;
	}

	/** The chest of a secret is locked. Each further try starts it anew. */
	static void locked() {
		deniedAt = System.nanoTime();
	}

	/** Seconds since then. */
	private static float denied() {
		return deniedAt == 0 ? Float.MAX_VALUE : (System.nanoTime() - deniedAt) / 1e9F;
	}

	private static int shaken() {
		float since = denied();
		return since >= SHAKING ? 0 : Math.round(px(SHAKE) * Mth.sin(since / SHAKING * SHAKES * Mth.TWO_PI) * (1F - since / SHAKING));
	}

	private static void amountOfSecrets(int middle, ActionBar.Amount secrets) {
		band(middle, "Secrets " + secrets.now() + "/" + secrets.most(), "secrets", secrets.now() >= secrets.most() ? GREEN : WHITE);
	}

	private static void band(int middle, String text, String picture, int color) {
		int wide = px(300F), tall = px(38F), left = middle - wide / 2, top = height - px(292F + RAISED), side = Math.max(1, px(2F));
		// red at once, and back to its own colours at the end
		float red = Math.clamp((DENIED - denied()) / (DENIED - SHAKING), 0F, 1F);
		int edge = ARGB.srgbLerp(red, color == GREEN ? GREEN : WHITE, DANGER);
		graphics.fill(left, top, left + wide, top + tall, ARGB.srgbLerp(red, 0x80000000, 0xD0A01010));
		graphics.fill(left, top, left + side, top + tall, edge);
		graphics.fill(left + wide - side, top, left + wide, top + tall, edge);
		if (color == GREEN) color = ARGB.srgbLerp(red, GREEN, WHITE); // green on red is hard to read
		int from = middle - (textWidth(text, 18F) + px(26F)) / 2;
		picture(picture, from + px(18F), top + tall / 2, 18F, color, false);
		text(text, from + px(26F), top + px(25F), 18F, color);
	}

	/** The room was cleared just now: like CS2's messages white opens from the middle and clears to the words. At the end it becomes as small as the band that stays. */
	private static void roomClear(int middle, float since, String words) {
		float open = Math.min(1F, since / MessageBand.OPENING), light = 1F - Math.clamp((since - MessageBand.OPENING) / MessageBand.CLEARING, 0F, 1F);
		float small = Math.clamp((since - CLEAR_SHOWN) / MessageBand.OPENING, 0F, 1F);
		small = small * small * (3F - 2F * small);
		int half = Math.round(px(Mth.lerp(small, 340F, 300F)) / 2F * open), tall = px(Mth.lerp(small, 46F, 38F)), top = height - px(Mth.lerp(small, 296F, 292F) + RAISED), side = Math.max(1, px(Mth.lerp(small, 3F, 2F)));
		if (half <= side) return;
		int left = middle - half, right = middle + half;
		graphics.fill(left, top, right, top + tall, Math.round(Mth.lerp(small, 0xA0, 0x80)) << 24);
		if (light > 0F) graphics.fill(left, top, right, top + tall, Math.round(255F * light) << 24 | 0xFFFFFF);
		graphics.fill(left, top, left + side, top + tall, GREEN);
		graphics.fill(right - side, top, right, top + tall, GREEN);
		int alpha = Math.round(255F * (1F - light));
		if (alpha < 8) return;
		int color = alpha << 24 | GREEN & 0xFFFFFF;
		float size = Mth.lerp(small, 24F, 18F), space = Mth.lerp(small, 32F, 26F);
		int from = middle - (textWidth(words, size) + px(space)) / 2, sign = px(size);
		// the sign comes down onto its place
		float large = size * (1F + 0.8F * light * light);
		picture("solved", from + sign / 2 + px(large) / 2, top + tall / 2, large, color, false);
		text(words, from + px(space), top + px(Mth.lerp(small, 32F, 25F)), size, color);
	}

	/** Forgets the Watcher and the rooms of the last run. */
	static void clear() {
		watcherSince = watcherDone = secretsDone = deniedAt = 0;
		openSecrets = secretsRoom = -1;
		complete.clear();
		lastCleared = 0L;
		lastTodo = null;
	}

	/**
	 * In the Watcher's room, from its boss bar: it fills up while the bar goes down. When nothing is left it says so for a
	 * moment and closes to the middle as CS2's messages do. Returns whether it is there.
	 */
	private static boolean watcher(int middle) {
		long now = System.nanoTime();
		Float done = Bosses.watcherDone();
		if (watcherDone == 0) {
			if (RoomState.now() != RoomState.State.BLOOD || done == null || done >= 1F && watcherSince == 0) {
				watcherSince = 0;
				return false;
			}
			if (watcherSince == 0) watcherSince = now;
			if (done >= 1F) watcherDone = now;
		}
		boolean over = watcherDone != 0;
		float open = Math.min(1F, (now - watcherSince) / 1e9F / MessageBand.OPENING);
		float closing = over ? ((now - watcherDone) / 1e9F - CLEAR_SHOWN) / MessageBand.OPENING : 0F;
		if (closing >= 1F) return false;
		int color = over ? GREEN : DANGER;
		int tall = px(46F), half = Math.round(px(340F) / 2F * open * (1F - Math.max(0F, closing))), top = height - px(296F + RAISED), side = Math.max(1, px(3F));
		if (half <= side) return true;
		int left = middle - half, right = middle + half;
		graphics.fill(left, top, right, top + tall, 0xA0000000);
		graphics.fill(left, top, left + side, top + tall, color);
		graphics.fill(right - side, top, right, top + tall, color);
		if (open < 1F || closing > 0F) return true; // the words are only there while it is open
		if (over) {
			String text = "WATCHER CLEAR";
			int from = middle - (textWidth(text, 24F) + px(32F)) / 2;
			picture("solved", from + px(24F), top + tall / 2, 24F, color, false);
			text(text, from + px(32F), top + px(32F), 24F, color);
			return true;
		}
		String percent = (int) (done * 100F + 0.01F) + "%";
		picture("dead", left + px(38F), top + px(19F), 22F, WHITE, false);
		text("WATCHER", left + px(48F), top + px(27F), 22F, WHITE);
		text(percent, right - px(16F) - textWidth(percent, 22F), top + px(27F), 22F, WHITE);
		bar(left + px(16F), top + px(35F), right - left - 2 * px(16F), px(5F), done, color);
		return true;
	}

	/** Red and larger than the secrets, and its background swells slowly. */
	private static void warning(int middle, String text) {
		int wide = px(340F), tall = px(46F), left = middle - wide / 2, top = height - px(296F + RAISED), side = Math.max(1, px(3F));
		double swell = denied() < DENIED ? 1 : 0.5 + 0.5 * Math.sin(System.nanoTime() / 1e9 * Math.PI * 2D / 1.6D);
		graphics.fill(left, top, left + wide, top + tall, (int) (0x90 + 0x50 * swell) << 24 | 0x7A1010);
		graphics.fill(left, top, left + side, top + tall, DANGER);
		graphics.fill(left + wide - side, top, left + wide, top + tall, DANGER);
		int from = middle - (textWidth(text, 24F) + px(36F)) / 2;
		picture("warning", from + px(26F), top + tall / 2, 26F, WHITE, false);
		text(text, from + px(36F), top + px(32F), 24F, WHITE);
	}

	/** A number over its bar, ending at the given place on the right. Returns where it starts. */
	private static int amountWidth(ActionBar.Amount amount, int size) {
		return Math.max(px(65F), textWidth(String.format(Locale.ROOT, "%,d", amount.now()), size));
	}

	private static int amount(ActionBar.Amount amount, int right, int centre, int size, float barHeight, int color) {
		String number = String.format(Locale.ROOT, "%,d", amount.now());
		int wide = amountWidth(amount, size);
		int x = right - (wide + textWidth(number, size)) / 2;
		text(number, x, centre + px(12F), size, color);
		bar(right - wide, centre + px(17F), wide, px(barHeight), amount.share(), color);
		return right - wide;
	}

	static void bar(int x, int y, int w, int h, float share, int color) {
		graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, SHADOW);
		graphics.fill(x, y, x + Math.round(w * share), y + h, color);
	}

	private static void fadingLine(int from, int y, int direction) {
		int parts = 20, part = px(9F);
		for (int i = 0; i < parts; i++) {
			int a = from + direction * i * part, b = a + direction * part;
			graphics.fill(Math.min(a, b), y, Math.max(a, b), y + 1, (int) (200F * (parts - i) / parts) << 24 | 0xFFFFFF);
		}
	}

	private static @Nullable Picture picture(String name) {
		NativeImage image = loaded.remove(name);
		if (image != null) {
			Identifier texture = Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "dynamic/hud/" + name);
			pictures.put(name, new Picture(texture, (float) image.getWidth() / image.getHeight()));
			Minecraft.getInstance().getTextureManager().register(texture, new SmoothTexture(texture, image));
		}
		return pictures.get(name);
	}

	/** Ends at the given place on the right. Returns how wide it is, 0 without the picture. */
	static int picture(String name, int right, int middle, float size, int color, boolean mirrored) {
		Picture picture = picture(name);
		if (picture == null) return 0;
		int h = px(size), w = Math.round(h * picture.aspect);
		int pixels = 1024; // only the share of the texture counts
		graphics.blit(RenderPipelines.GUI_TEXTURED, picture.texture, right - w, middle - h / 2, mirrored ? pixels : 0F, 0F, w, h, mirrored ? -pixels : pixels, pixels, pixels, pixels, color);
		return w;
	}

	/** 0 without the picture. */
	static int pictureWidth(String name, float size) {
		Picture picture = picture(name);
		return picture == null ? 0 : Math.round(px(size) * picture.aspect);
	}

	/** Only the part of a picture between these shares of its width and height. */
	static void part(String name, int x, int y, int w, int h, float u, float v, float share, float down, int color) {
		Picture picture = picture(name);
		if (picture == null || w <= 0 || h <= 0) return;
		int pixels = 4096;
		graphics.blit(RenderPipelines.GUI_TEXTURED, picture.texture, x, y, u * pixels, v * pixels, w, h, Math.round(share * pixels), Math.round(down * pixels), pixels, pixels, color);
	}

	/** A piece of a picture that goes on from side to side; from and share are parts of its width. */
	static void strip(String name, int x, int y, int w, int h, float from, float share, int color) {
		Picture picture = picture(name);
		if (picture == null || w <= 0) return;
		int pixels = 4096;
		float start = (from - (float) Math.floor(from)) * pixels;
		int first = start + share * pixels > pixels ? Math.round(w * (pixels - start) / (share * pixels)) : w; // up to the edge, then from the other one
		if (first > 0) graphics.blit(RenderPipelines.GUI_TEXTURED, picture.texture, x, y, start, 0F, first, h, Math.round(share * pixels * first / w), pixels, pixels, pixels, color);
		if (first < w) graphics.blit(RenderPipelines.GUI_TEXTURED, picture.texture, x + first, y, 0F, 0F, w - first, h, Math.round(share * pixels * (w - first) / w), pixels, pixels, pixels, color);
	}

	/** The selected slot is larger, brighter and has a light behind it. Rows roll so that the selected one is in the middle; the others stay where they are. */
	private static void hotbar(LocalPlayer player) {
		int selected = player.getInventory().getSelectedSlot();
		if (selected < ROWS) row = selected;
		long now = System.nanoTime();
		float seconds = Math.min((now - lastFrame) / 1e9F, 0.1F);
		lastFrame = now;
		if (roll < 0F) roll = row;
		float ahead = around(row - roll);
		roll = Math.abs(ahead) < 0.01F ? row : (roll + ahead * (1F - (float) Math.exp(-ROLL_SPEED * seconds)) + ROWS) % ROWS;
		if (selected < ROWS) light(width - px(10F), px(MIDDLE_ROW - 30F), px(260F), px(60F));
		for (int slot = 0; slot < ROWS; slot++) {
			float away = around(slot - roll);
			float visible = Math.clamp((SHOWN - Math.abs(away)) * 2F, 0F, 1F);
			float near = slot == selected ? 1F - Math.min(1F, Math.abs(away)) : 0F;
			if (visible > 0F) row(player, slot, MIDDLE_ROW + away * ROW, near, visible, slot == selected);
		}
		for (int slot = ROWS; slot < SLOTS; slot++) grenade(player, slot, slot == selected);
		ItemStack offhand = player.getOffhandItem();
		if (!offhand.isEmpty()) item(player, offhand, width - px(16F + GRENADE_WIDTH * (SLOTS - ROWS) + 20F + ITEM), px(GRENADES - ITEM / 2F), ITEM, SLOTS + 1);
	}

	/** The shorter way around the rows. */
	private static float around(float slots) {
		return slots - ROWS * Math.round(slots / ROWS);
	}

	private static int color(boolean selected, float visible) {
		return Math.round((selected ? 255F : 204F) * visible) << 24 | (selected ? WHITE : GOLD) & 0xFFFFFF;
	}

	private static void row(LocalPlayer player, int slot, float y, float near, float visible, boolean selected) {
		ItemStack stack = player.getInventory().getItem(slot);
		String key = Integer.toString(slot + 1);
		int right = width - px(16F), color = color(selected, visible);
		if (color >>> 24 < 8) return;
		text(key, right - textWidth(key, 18F), px(y) + px(6F), 18F, color);
		if (stack.isEmpty()) return;
		right -= px(26F);
		float size = ITEM + (SELECTED_ITEM - ITEM) * near;
		int wide = weapon(stack, right, y, size, color);
		if (wide == 0 && visible > 0.5F) item(player, stack, right - px(size), px(y - size / 2F), size, slot + 1);
		// one picture stands for all bows or swords, so these keep their name when not selected
		if (selected || wide > 0) name(stack, right, px(y + size / 2F + 1F), color >>> 24);
	}

	private static void grenade(LocalPlayer player, int slot, boolean selected) {
		ItemStack stack = player.getInventory().getItem(slot);
		String key = Integer.toString(slot + 1);
		float size = selected ? SELECTED_ITEM : ITEM;
		int cell = px(GRENADE_WIDTH), left = width - px(16F) - cell * (SLOTS - slot), middle = left + cell / 2;
		if (selected) graphics.fillGradient(left, px(GRENADES - 32F), left + cell, px(GRENADES + 26F), 0x00FFFFFF, 0x40FFFFFF);
		if (!stack.isEmpty()) {
			String weapon = weaponPicture(stack);
			Picture picture = weapon == null ? null : picture(weapon);
			float fits = picture == null ? size : Math.min(size, (GRENADE_WIDTH - 8F) / picture.aspect);
			int wide = picture == null ? 0 : weapon(stack, middle + Math.round(px(fits) * picture.aspect) / 2, GRENADES, fits, color(selected, 1F));
			if (wide == 0) item(player, stack, middle - px(size) / 2, px(GRENADES - size / 2F), size, slot + 1);
			if (selected) name(stack, width - px(16F), px(GRENADES + 27F), 255);
		}
		text(key, left + px(3F), px(GRENADES - 18F), 16F, color(selected, 1F));
	}

	private static @Nullable String weaponPicture(ItemStack stack) {
		Kind kind = Kind.of(stack);
		return kind == null ? null : kind.picture;
	}

	/** Returns how wide it is, 0 when it is no weapon or the picture is missing. */
	private static int weapon(ItemStack stack, int right, float y, float size, int color) {
		String weapon = weaponPicture(stack);
		int wide = weapon == null ? 0 : picture(weapon, right, px(y), size, color, true); // CS2 mirrors these too
		if (wide > 0) onItem(stack, right - (wide + px(size)) / 2, px(y - size / 2F), size);
		return wide;
	}

	/** Behind the selected row, fading out to the left. */
	private static void light(int right, int top, int wide, int tall) {
		int parts = 26;
		for (int i = 0; i < parts; i++) {
			graphics.fill(right - wide * (i + 1) / parts, top, right - wide * i / parts, top + tall, 0x40 * (parts - i) / parts << 24 | 0xFFFFFF);
		}
	}

	/** For drawing outside of the display, in {@link #at}. */
	static void icon(ItemStack stack, int x, int y, float size) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) item(player, stack, x, y, size, 0);
	}

	/** In the letters of the display and the item's own colours. Signs that font lacks, such as stars, stay the game's. */
	private static void name(ItemStack stack, int right, int y, int alpha) {
		record Part(StringBuilder text, Style style, boolean own) {}
		List<Part> parts = new ArrayList<>();
		Component name = Component.empty().append(stack.getHoverName()).withStyle(stack.getRarity().color());
		name.getVisualOrderText().accept((index, style, letter) -> {
			boolean own = letter >= ' ' && letter < 0x7F && FontDescription.DEFAULT.equals(style.getFont());
			Part last = parts.isEmpty() ? null : parts.getLast();
			if (last == null || last.own != own || !last.style.equals(style)) parts.add(last = new Part(new StringBuilder(), style, own));
			last.text.appendCodePoint(letter);
			return true;
		});
		int scale = Math.max(1, Math.round(16F * unit / 9F)), left = right, baseline = y + px(14F);
		for (Part part : parts) left -= part.own ? textWidth(part.text.toString(), NAME) : font.width(Component.literal(part.text.toString()).withStyle(part.style)) * scale;
		for (Part part : parts) {
			String text = part.text.toString();
			if (part.own) {
				int color = part.style.getColor() == null ? 0xFFFFFF : part.style.getColor().getValue();
				text(text, left, baseline, NAME, alpha << 24 | color & 0xFFFFFF);
				left += textWidth(text, NAME);
				continue;
			}
			Component sign = Component.literal(text).withStyle(part.style);
			graphics.pose().pushMatrix();
			graphics.pose().translate(left, baseline - BASELINE * scale);
			graphics.pose().scale(scale);
			graphics.text(font, sign, 0, 0, alpha << 24 | 0xFFFFFF, true);
			graphics.pose().popMatrix();
			left += font.width(sign) * scale;
		}
	}

	/** What the game draws on an item, with the number in the letters of the display. */
	private static void onItem(ItemStack stack, int x, int y, float size) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(px(size) / 16F);
		graphics.itemDecorations(font, stack, 0, 0, ""); // wear and cooldown
		graphics.pose().popMatrix();
		if (stack.getCount() == 1) return;
		String count = Integer.toString(stack.getCount());
		float high = Math.max(16F, size * 0.45F);
		text(count, x + px(size) + px(2F) - textWidth(count, high), y + px(size), high, WHITE);
	}

	/** With all the game draws on an item: number, wear, cooldown. */
	private static void item(LocalPlayer player, ItemStack stack, int x, int y, float size, int seed) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(px(size) / 16F);
		graphics.item(player, stack, 0, 0, seed);
		graphics.pose().popMatrix();
		onItem(stack, x, y, size);
	}

	// ---- text

	/** Drawn from the font size closest to what is needed, pixel by pixel, so that it stays sharp. */
	static Component styled(String text, float size) {
		int best = FONT_SIZES[0];
		for (int candidate : FONT_SIZES) if (Math.abs(candidate - size * unit) < Math.abs(best - size * unit)) best = candidate;
		return Component.literal(text).withStyle(Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "hud_" + best))));
	}

	static int textWidth(String text, float size) {
		return font.width(styled(text, size));
	}

	/** Without the shadow. */
	static void plain(Component styled, int x, int baseline, int color) {
		graphics.text(font, styled, x, baseline - BASELINE, color, false);
	}

	static void text(String text, int x, int baseline, float size, int color) {
		Component styled = styled(text, size);
		int shift = Math.max(1, px(1.5F));
		graphics.text(font, styled, x + shift, baseline - BASELINE + shift, (color >>> 24) * 3 / 4 << 24, false);
		graphics.text(font, styled, x, baseline - BASELINE, color, false);
	}

	/** Without the shadow. */
	static void plainText(String text, int x, int baseline, float size, int color) {
		graphics.text(font, styled(text, size), x, baseline - BASELINE, color, false);
	}

	private static final class SmoothTexture extends DynamicTexture {
		SmoothTexture(Identifier id, NativeImage image) {
			super(id::toString, image);
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}
	}
}
