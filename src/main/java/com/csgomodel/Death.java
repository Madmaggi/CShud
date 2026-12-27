package com.csgomodel;

import com.csgomodel.mixin.HudAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The own player becomes a ghost, in the way of CS2: red, a moment of black, who did it, and the seconds until being
 * revived, in the words of CS2. Follows what the server writes, and finds the body it lays down for the own player. Only reads and shows.
 */
final class Death {
	/** SkyBlock lets nobody really die in a dungeon; this line says it instead. */
	private static final Pattern KILLER = Pattern.compile("\\bby (.{1,40}?)\\W+and became a ghost\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern REVIVING = Pattern.compile("\\brevived in (\\d{1,2})\\s*s", Pattern.CASE_INSENSITIVE);

	/** Seconds: the red comes, black closes in and opens again. The lengths are this mod's, not CS2's. */
	private static final float RED_IN = 0.1F, CLOSES = 1.3F, CLOSED = 1.5F, OPENS = 1.7F, OPEN = 2.5F;
	/** CS2's death panel, for a screen 1080 high. It leaves the place of the messages free. */
	private static final float TOP = 170F, WIDTH = 410F, HEIGHT = 80F, FADE = 0.3F, SHOWN = 5F;
	private static final int NAME = 0xCCCCCC, RED = 0xC93121;
	/** The title is written again every second. */
	private static final float COUNT_HOLDS = 1.5F;
	/** The name tags of the body stand exactly below it. */
	private static final double TAGS_BESIDE = 0.1D, TAGS_BELOW = 3D;

	private static @Nullable ClientLevel level;
	private static boolean died;
	private static long diedAt, countSince, countAt;
	private static @Nullable String killer;
	private static @Nullable String count;
	private static @Nullable AbstractClientPlayer body;

	private Death() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (Safety.disabled(Safety.Feature.DEATH)) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				fail(e);
			}
		});
	}

	private static void fail(Exception e) {
		clear();
		Safety.fail(Safety.Feature.DEATH, e);
	}

	private static void clear() {
		died = false;
		killer = count = null;
		body = null;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != level) { // every run is a world of its own
			level = minecraft.level;
			clear();
		}
		if (!died || level == null || minecraft.player == null) return;
		if (body == null || body.isRemoved() || body.level() != level || !body.hasPose(Pose.SLEEPING)) body = findBody(minecraft);

		Component subtitle = ((HudAccessor) minecraft.gui.hud).cshud$title() == null ? null : ((HudAccessor) minecraft.gui.hud).cshud$subtitle();
		Matcher matcher = subtitle == null ? null : REVIVING.matcher(plain(subtitle));
		if (matcher != null && matcher.find()) {
			if (!matcher.group(1).equals(count)) {
				if (count == null) countSince = System.nanoTime();
				count = matcher.group(1);
				countAt = System.nanoTime();
				if (ModConfig.effects) Sounds.start(Sounds.Cue.COUNT);
			}
		}
		if (count != null && ago(countAt) > COUNT_HOLDS + MessageBand.OPENING) count = null;
	}

	/** A line of chat in a dungeon. */
	static void read(Component message) {
		if (Safety.disabled(Safety.Feature.DEATH)) return;
		try {
			String line = plain(message);
			if (!Words.starts(line, "you") || !Words.has(line, "became a ghost")) return;
			Matcher matcher = KILLER.matcher(line);
			killer = matcher.find() ? matcher.group(1).replaceAll("[^ -~]", "").strip() : null;
			if (killer != null && killer.isEmpty()) killer = null;
			died = true;
			diedAt = System.nanoTime();
			count = null;
			body = null;
			FallenBody.fall();
			if (ModConfig.effects) Sounds.start(Sounds.Cue.DEATH);
		} catch (Exception e) {
			fail(e);
		}
	}

	private static String plain(Component text) {
		return ChatFormatting.stripFormatting(text.getString()).strip();
	}

	/**
	 * The server lays down a sleeping player that is no real one (their ids are of another version), and below it the
	 * tags with the name of whom it stands for and DEAD. Only the own one counts; when in doubt there is none.
	 */
	private static @Nullable AbstractClientPlayer findBody(Minecraft minecraft) {
		String own = minecraft.player.getGameProfile().name();
		for (AbstractClientPlayer lying : level.players()) {
			if (lying == minecraft.player || !lying.hasPose(Pose.SLEEPING) || lying.getUUID().version() == 4) continue;
			AABB place = new AABB(lying.getX() - TAGS_BESIDE, lying.getY() - TAGS_BELOW, lying.getZ() - TAGS_BESIDE,
					lying.getX() + TAGS_BESIDE, lying.getY() + 1D, lying.getZ() + TAGS_BESIDE);
			boolean named = false, dead = false;
			for (ArmorStand stand : level.getEntitiesOfClass(ArmorStand.class, place)) {
				Component tag = stand.getCustomName();
				if (tag == null || Math.abs(stand.getX() - lying.getX()) > TAGS_BESIDE || Math.abs(stand.getZ() - lying.getZ()) > TAGS_BESIDE) continue;
				String text = plain(tag);
				dead |= Words.has(text, "dead");
				named |= List.of(text.split(" ")).contains(own);
			}
			if (named && dead) return lying;
		}
		return null;
	}

	private static float ago(long time) {
		return (System.nanoTime() - time) / 1e9F;
	}

	/** Seconds since the own player became a ghost the last time in this run; without end before. */
	static float sinceDeath() {
		return died ? ago(diedAt) : Float.POSITIVE_INFINITY;
	}

	/** Whether this is the body of the own player, to be drawn as the model. */
	static boolean isBody(int id) {
		return ModConfig.effects && body != null && body.getId() == id;
	}

	static boolean hasBody() {
		return ModConfig.effects && body != null;
	}

	/** How much of CS2's red is on the world. */
	static float red() {
		float time = sinceDeath();
		return !ModConfig.effects || time > (CLOSED + OPENS) / 2F ? 0F : Math.clamp(time / RED_IN, 0F, 1F);
	}

	/** How black the world is. */
	static float dark() {
		float time = sinceDeath();
		if (!ModConfig.effects || time >= OPEN) return 0F;
		return time < OPENS ? Math.clamp((time - CLOSES) / (CLOSED - CLOSES), 0F, 1F) : 1F - (time - OPENS) / (OPEN - OPENS);
	}

	/** Whether the band says how long it takes until being revived. */
	static boolean isCounting() {
		return count != null;
	}

	static boolean isShown() {
		return ModConfig.effects && !Safety.disabled(Safety.Feature.DEATH) && (sinceDeath() < SHOWN || count != null);
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		if (count != null) MessageBand.draw(graphics, screenWidth, "Respawning in", count + "...", ago(countSince), ago(countAt) - COUNT_HOLDS, 0F);
		float time = sinceDeath();
		int alpha = Math.round(255F * Math.min(Math.clamp(time / FADE, 0F, 1F), Math.clamp((SHOWN - time) / FADE, 0F, 1F)));
		if (alpha < 8) return;
		String words = killer == null ? "You were killed" : "killed you";
		int face = GameHud.px(HEIGHT), gap = GameHud.px(14F);
		int inside = Math.max(MessageBand.width(words), killer == null ? 0 : GameHud.textWidth(killer, 28F));
		int wide = Math.max(GameHud.px(WIDTH), face + inside + 2 * gap), left = (screenWidth - wide) / 2, top = GameHud.px(TOP), text = left + face + gap;
		graphics.fill(left, top, left + wide, top + face, alpha / 2 << 24);
		graphics.fill(left, top, left + face, top + face, alpha / 3 << 24);
		GameHud.picture("dead", left + face / 2 + GameHud.px(24F), top + face / 2, 48F, alpha << 24 | RED, false);
		if (killer != null) GameHud.text(killer, text, top + GameHud.px(36F), 28F, alpha << 24 | NAME);
		MessageBand.words(graphics, words, text, top + (killer == null ? face / 2 : GameHud.px(58F)), alpha << 24 | RED);
	}
}
