package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the server says about the run once more in CS2's places: keys and blessings from the chat on its kill
 * cards by the emblem, puzzles from the player list in its kill feed at the top right. The chat itself stays
 * as it is, and nothing is shown that is not said there. The death of the mimic is told there too, once it was seen or
 * someone of the team has written it.
 */
final class Notices {
	/** @param name whom the list names beside the puzzle, or empty */
	private record Notice(String name, String puzzle, boolean solved, boolean own, long since, @Nullable Kill kill) {
		private Notice(String name, String puzzle, boolean solved, boolean own, long since) {
			this(name, puzzle, solved, own, since, null);
		}
	}

	/**
	 * The mimic or one of the last bosses is dead. @param name of who did it and the picture of the weapon; empty and null when the server does not say
	 * @param boss, dragon who it was, both null for the mimic; time how long the fight took, or empty
	 */
	private record Kill(String name, @Nullable String weapon, Bosses.@Nullable Kind boss, @Nullable Dragons dragon, String time) {}

	/** The user's own pictures, and CS2's where they are missing. For the times of the bosses only CS2's, in a colour of their own. */
	enum Icon {
		WITHER("card_wither", "key"), BLOOD("card_blood", "key"), BLESSING("card_blessing", "blessing"),
		MAXOR("MAXOR", "dead", 0xFFD08CFF), CRYSTAL("CRYSTAL", "blessing", 0xFF7CE8FF), PURPLE("PURPLE", "warning", 0xFFC76BFF),
		TERMINALS("TERMINALS", "c4", 0xFF7CE07C), RELIC("RELICS", "key", 0xFFFF7A5C);

		private final String picture, instead;
		/** The name on the card and its colour, for a time; else empty and 0. */
		private final String title;
		private final int tint;

		Icon(String picture, String instead) {
			this.picture = picture;
			this.instead = instead;
			title = "";
			tint = 0;
		}

		Icon(String title, String instead, int tint) {
			picture = "";
			this.instead = instead;
			this.title = title;
			this.tint = tint;
		}
	}

	/** A time that is counted down on a card, in ticks of the server. */
	private static final class Timer {
		private final Icon icon;
		private final float all;
		private final long since = System.nanoTime();
		private float left;
		private long over;

		private Timer(Icon icon, float all) {
			this.icon = icon;
			this.all = left = all;
		}
	}

	/** One of CS2's cards. All six are always there; those that are not needed are hidden behind the emblem. */
	private static final class Card {
		private Icon icon = Icon.BLESSING;
		private boolean used;
		/** When it was lit up last. */
		private long lit;
		/** Where it moves from and to, and since when: aside, down (CS2's pixels) and turned (degrees). */
		private float fromX, fromY = HIDDEN, fromTurn, toX, toY = HIDDEN, toTurn;
		private long moved;

		private float progress(long now) {
			float t = Math.min(1F, (now - moved) / 1e9F / MOVE);
			return t * t * (3F - 2F * t);
		}

		private void moveTo(float x, float y, float turn, long now) {
			if (x == toX && y == toY && turn == toTurn) return;
			float t = progress(now);
			fromX = Mth.lerp(t, fromX, toX);
			fromY = Mth.lerp(t, fromY, toY);
			fromTurn = Mth.lerp(t, fromTurn, toTurn);
			toX = x;
			toY = y;
			toTurn = turn;
			moved = now;
		}
	}

	/** What is written above the cards. @param name who found it, empty when the line does not say */
	private record Label(String name, String item, int color, boolean own) {}

	private static final Pattern KEY = Pattern.compile("^(?:\\[[^]]+]\\s*)*(\\w{1,16}) (?:has |have )?(?:obtained|found|picked up) (?:an? |the )?(.*\\bKey)\\W*$", Pattern.CASE_INSENSITIVE);
	private static final Pattern BLESSING = Pattern.compile("\\bDUNGEON BUFF\\W+(?:(\\w{1,16}) (?:has )?found )?(?:an? )?(Blessing of \\w+(?: [IVXLC]+\\b)?)", Pattern.CASE_INSENSITIVE);

	private static final float TOP = 72F;
	/** The kill feed against CS2's sizes. */
	private static final float LARGER = 1.35F;
	/** CS2's times and colours. */
	private static final float LIFE = 5F, OWN_LIFE = 7.5F, FADE = 1F;
	/**
	 * CS2's kill cards (hudhealthammocenter): a card moves in the first time, and is six times as bright for the first 30%
	 * of the second, with a light above it. They turn around a point this far below their middle, 2 above that of the
	 * emblem, and hide this far down. As with the kills of a round, they stay until the end of the run.
	 */
	private static final float MOVE = 0.2F, FLASH = 0.7F, FLASH_HOLD = 0.3F * FLASH, HIDDEN = 42F;
	static final float BRIGHT = 6F;
	private static final float WIDE = 34F, TALL = 46F, PIVOT = 43F, ABOVE_EMBLEM = 2F, EMBLEM = 52F;
	/** The light: how wide, and from where to where above that point. */
	private static final float LIGHT = 36F, LIGHT_BOTTOM = 50F, LIGHT_TOP = 150F;
	/** How far apart several cards are, by their number. */
	private static final float[][] ASIDE = {{0F}, {-2F, 2F}, {-3F, 0F, 3F}, {-5F, -2F, 2F, 5F}, {-7F, -3F, 0F, 3F, 7F}};
	private static final float TURN = 12F, STEP_DOWN = 2F;
	/** The next name is written after this, so that each can be read. */
	private static final float APART = 1F;
	private static final int OTHER_BACK = 0xA0000000, OWN_BACK = 0xE7000000, OWN_BORDER = 0xFFE10000, NAME = 0xFF6F9CE6, WHITE = 0xFFFFFFFF,
			SOLVED = 0xFF7CE07C, VICTIM = 0xFFEABE54, FAILED = 0xFFFF5A4D;
	private static final int MOST_NOTICES = 6, MOST_CARDS = 5, MOST_LABELS = 8, MOST_SHOWS = 5;
	private static final int GOLD = 0xFFFFC83C;
	/** A key is shown large first: it turns, stays, and gets smaller on its way into the row. How often it turns, how much larger it is, and how far above the lower edge. */
	private static final float SPIN = 0.9F, STAY = 0.45F, JOIN = 0.45F, TURNS = 2F, SHOW = 3F, SHOW_HEIGHT = 425F;
	/** The light that runs over the cards: how often, how long, and how much later on the next one. */
	private static final float SHINE_EVERY = 3F, SHINE = 0.8F, SHINE_NEXT = 0.12F;
	private static final float ICON = 26F;
	/** The card of a time: how much larger it is, how far above the lower edge, how far apart, and how long it takes to come and to turn when it is over. */
	private static final float TIMER = 2F, TIMER_HEIGHT = 200F, TIMERS_APART = 78F, COME = 0.25F, FLIP = 0.35F;

	private static final List<Notice> notices = new ArrayList<>();
	/** Those for the first five, and the one that takes their place after that and has the number of all. */
	private static final List<Card> cards = new ArrayList<>();
	private static int count;
	/** Keys that are not in the row yet; the first one is on the screen. */
	private static final List<Icon> shows = new ArrayList<>();
	private static long showSince;
	private static final List<Timer> timers = new ArrayList<>();
	/** Those of the rooms are gone from the row. */
	private static boolean boss;
	private static final List<Label> labels = new ArrayList<>();
	private static long labelSince;
	private static float behind;
	private static long lastFrame;

	static {
		clear();
	}

	private Notices() {}

	static void clear() {
		notices.clear();
		emptyRow();
		boss = false;
		cards.clear();
		for (int i = 0; i <= MOST_CARDS; i++) cards.add(new Card());
	}

	private static void emptyRow() {
		labels.clear();
		labelSince = 0;
		count = 0;
		shows.clear();
		showSince = 0;
		timers.clear();
	}

	/** The team is with the bosses of floor 7: the cards of the rooms go back behind the emblem, for the times that come now. */
	static void enterBoss() {
		if (!boss) emptyRow();
		boss = true;
	}

	/** Begins to count down. */
	static void timer(Icon icon, float ticks) {
		if (timers.stream().noneMatch(timer -> timer.icon == icon && timer.over == 0L)) timers.add(new Timer(icon, ticks));
	}

	/** It is over before its time, or not needed any more. */
	static void endTimer(Icon icon) {
		for (Timer timer : timers) {
			if (timer.icon != icon || timer.over != 0L) continue;
			timer.left = 0F;
			timer.over = System.nanoTime();
		}
	}

	/** @param ticks of the server since the last time */
	static void tick(float ticks) {
		for (Timer timer : timers) if (timer.over == 0L && (timer.left -= ticks) <= 0F) endTimer(timer.icon);
	}

	static void read(Component message) {
		StringBuilder raw = new StringBuilder();
		List<Style> styles = new ArrayList<>();
		StringDecomposer.iterateFormatted(message, Style.EMPTY, (position, style, codePoint) -> {
			raw.appendCodePoint(codePoint);
			for (int i = Character.charCount(codePoint); i > 0; i--) styles.add(style);
			return true;
		});
		String text = raw.toString().stripTrailing();
		int start = text.length() - text.stripLeading().length();
		text = text.substring(start);
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || text.isEmpty() || Words.isTalk(text)) return;
		String own = player.getGameProfile().name();

		Matcher matcher = KEY.matcher(text);
		if (matcher.find()) {
			add(matcher.group(1), matcher.group(2), Words.has(matcher.group(2), "blood") ? Icon.BLOOD : Icon.WITHER, color(styles, start + matcher.end(2) - 1), own);
			Sounds.alert(Sounds.Cue.ALERT_KEY, HudPart.EMBLEM);
		} else if ((matcher = BLESSING.matcher(text)).find()) {
			String name = matcher.group(1) == null ? "" : matcher.group(1).equalsIgnoreCase("You") ? own : matcher.group(1);
			add(name, matcher.group(2), Icon.BLESSING, color(styles, start + matcher.end(2) - 1), own);
		}
	}

	/** A puzzle's mark in the player list has changed. */
	static void puzzle(String puzzle, String name, boolean solved) {
		LocalPlayer player = Minecraft.getInstance().player;
		String shown = plain(puzzle);
		if (player == null || shown.isEmpty()) return;
		add(new Notice(name, shown, solved, name.equals(player.getGameProfile().name()), System.nanoTime()));
	}

	/** The mimic has died. @param killer when the server has said who hit it last */
	static void mimic(@Nullable Player killer) {
		if (!GameHud.isOn()) return;
		String name = killer == null ? "" : killer.getGameProfile().name();
		Kind kind = killer == null ? null : killer instanceof LocalPlayer ? Kind.of(killer.getMainHandItem()) : Kind.of(killer.getMainHandItem(), DungeonTexts.isMage(name));
		add(new Notice(name, "Mimic", true, killer instanceof LocalPlayer, System.nanoTime(), new Kill(name, kind == null ? null : kind.picture, null, null, "")));
		Sounds.alert(Sounds.Cue.ALERT_MIMIC, HudPart.PUZZLES);
	}

	/** One of the last bosses is dead. @param nanos how long the fight with him took */
	static void killed(Bosses.Kind boss, long nanos) {
		if (GameHud.isOn()) add(new Notice("", boss.name(), true, false, System.nanoTime(), new Kill("", null, boss, null, Splits.clock(nanos))));
	}

	/** @param nanos how long it was alive */
	static void killed(Dragons dragon, long nanos) {
		if (GameHud.isOn()) add(new Notice("", dragon.name() + " DRAGON", true, false, System.nanoTime(), new Kill("", null, null, dragon, Splits.clock(nanos))));
	}

	/** Who was killed last in the feed; for the tests. */
	static String details() {
		StringBuilder text = new StringBuilder();
		for (Notice notice : notices) if (notice.kill != null) text.append(text.isEmpty() ? "" : ", ").append(notice.puzzle);
		text.append(" | ").append(count).append(" cards");
		for (Timer timer : timers) text.append(", ").append(timer.icon).append(timer.over == 0L ? "" : " over");
		return text.toString();
	}

	private static void add(Notice notice) {
		if (notices.size() >= MOST_NOTICES) notices.removeFirst();
		notices.add(notice);
	}

	private static void add(String name, String item, Icon icon, int color, String own) {
		String shown = plain(item);
		if (shown.isEmpty()) return;
		if (labels.size() >= MOST_LABELS) labels.remove(1);
		labels.add(new Label(name, shown, color, name.equals(own)));
		if (icon == Icon.BLESSING) join(icon);
		else if (shows.size() < MOST_SHOWS) shows.add(icon);
		else join(icon);
	}

	/** One more card in the row, which comes up from behind the emblem. */
	private static Card join(Icon icon) {
		Card card = cards.get(Math.min(count++, MOST_CARDS));
		card.icon = icon;
		card.used = true;
		card.lit = System.nanoTime();
		return card;
	}

	/** The letters the font of the display has; SkyBlock's symbols are not among them. */
	private static String plain(String text) {
		return text.replaceAll("[^\\x20-\\x7E]", "").replaceAll(" {2,}", " ").strip();
	}

	/** The colour of the name in the chat; dark ones are mixed with white, to be read on the dark background. */
	private static int color(List<Style> styles, int at) {
		if (at < 0 || at >= styles.size() || styles.get(at).getColor() == null) return WHITE;
		int color = styles.get(at).getColor().getValue();
		int red = color >> 16 & 255, green = color >> 8 & 255, blue = color & 255;
		float white = Math.max(0F, (175F - (3 * red + 6 * green + blue) / 10F) / 255F);
		return 0xFF000000 | lighter(red, white) << 16 | lighter(green, white) << 8 | lighter(blue, white);
	}

	private static int lighter(int part, float white) {
		return Math.round(part + (255 - part) * white);
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth, int guiScale) {
		long now = System.nanoTime();
		notices.removeIf(notice -> opacity(now - notice.since, notice.own ? OWN_LIFE : LIFE) <= 0F);
		int y = Math.max(GameHud.px(TOP), belowEffects() * guiScale);
		for (Notice notice : notices) {
			notice(graphics, notice, screenWidth - GameHud.px(10F), y, opacity(now - notice.since, notice.own ? OWN_LIFE : LIFE));
			y += GameHud.px(35F * LARGER);
		}
	}

	/** To place them outside of a run. */
	static void sample(GuiGraphicsExtractor graphics, int screenWidth) {
		notice(graphics, new Notice("Player", "Ice Fill", true, false, 0L), screenWidth - GameHud.px(10F), GameHud.px(TOP), 1F);
	}

	/** How bright everything beside the emblem is, as CS2 lights up the whole row for a moment with each kill. */
	static float brightness() {
		return count == 0 ? 1F : brightness(cards.get(Math.min(count, MOST_CARDS + 1) - 1), System.nanoTime());
	}

	private static float brightness(Card card, long now) {
		return 1F + (BRIGHT - 1F) * flash(card, now);
	}

	private static float flash(Card card, long now) {
		if (!card.used) return 0F;
		float left = 1F - Math.clamp(((now - card.lit) / 1e9F - FLASH_HOLD) / (FLASH - FLASH_HOLD), 0F, 1F);
		return left * left; // CS2's "ease-out"
	}

	/** @param color of the display: CS2 gives the cards the same */
	static void drawCards(GuiGraphicsExtractor graphics, int middle, int screenHeight, int color) {
		long now = System.nanoTime();
		float seconds = Math.min(0.25F, (now - lastFrame) / 1e9F);
		lastFrame = now;
		boolean many = count > MOST_CARDS;
		for (int i = 0; i <= MOST_CARDS; i++) {
			Card card = cards.get(i);
			if (many ? i == MOST_CARDS : i < count) {
				if (many) card.moveTo(0F, 0F, 0F, now);
				else card.moveTo(ASIDE[count - 1][i], STEP_DOWN * (count - 1 - i), TURN * (i - (count - 1) / 2F), now);
			} else {
				card.moveTo(0F, HIDDEN, 0F, now);
			}
			if (card.used && (card.toY != HIDDEN || card.progress(now) < 1F)) card(graphics, card, i, middle, screenHeight, color, now);
		}
		behind = count > 0 ? 1F : Math.max(0F, behind - seconds / MOVE);
		if (behind > 0F) disc(graphics, middle, screenHeight - GameHud.px(EMBLEM + GameHud.RAISED), GameHud.px(31F), faded(0xFF14181D, behind));
		show(graphics, middle, screenHeight, color, now);
		timers(graphics, middle, screenHeight, color, now);
		label(graphics, middle, screenHeight - GameHud.px(EMBLEM + 82F + GameHud.RAISED), now);
	}

	/** Behind the emblem: CS2 blurs what is there. */
	private static void disc(GuiGraphicsExtractor graphics, int x, int y, int radius, int color) {
		for (int row = -radius; row < radius; row++) {
			int half = (int) Math.round(Math.sqrt(radius * radius - (row + 0.5) * (row + 0.5)));
			graphics.fill(x - half, y + row, x + half, y + row + 1, color);
		}
	}

	private static float opacity(long age, float life) {
		return Math.clamp((life + FADE - age / 1e9F) / FADE, 0F, 1F);
	}

	private static int faded(int color, float opacity) {
		return Math.round((color >>> 24) * opacity) << 24 | color & 0xFFFFFF;
	}

	/** The game's icons for potion effects are in the same corner: one row for good ones, one for bad ones. */
	private static int belowEffects() {
		LocalPlayer player = Minecraft.getInstance().player;
		int below = 0;
		if (player == null) return below;
		for (MobEffectInstance effect : player.getActiveEffects()) {
			if (effect.showIcon()) below = Math.max(below, effect.getEffect().value().isBeneficial() ? 28 : 54);
		}
		return below;
	}

	/** As CS2 tells of a kill: who, with what, the sign of a headshot, and the victim with its face. */
	private static void kill(GuiGraphicsExtractor graphics, Notice notice, Kill kill, int right, int top, float opacity) {
		int pad = GameHud.px(10F * LARGER), gap = GameHud.px(7F * LARGER), tall = GameHud.px(32F * LARGER), middle = top + tall / 2, baseline = top + GameHud.px(22F * LARGER);
		float text = 16F * LARGER, sign = 24F * LARGER, face = 27F * LARGER, weapon = 19F * LARGER;
		int nameWidth = kill.name.isEmpty() ? 0 : GameHud.textWidth(kill.name, text) + gap;
		int weaponWidth = kill.weapon == null ? 0 : GameHud.pictureWidth(kill.weapon, weapon), signWidth = GameHud.pictureWidth("headshot", sign), faceWidth = GameHud.pictureWidth("mimic", face);
		if (weaponWidth > 0) weaponWidth += gap;
		if (signWidth > 0) signWidth += gap;
		if (faceWidth > 0) faceWidth += gap;
		int left = right - (2 * pad + nameWidth + weaponWidth + signWidth + faceWidth + GameHud.textWidth(notice.puzzle, text)), x = left + pad;
		graphics.fill(left, top, right, top + tall, faded(notice.own ? OWN_BACK : OTHER_BACK, opacity));
		if (notice.own) frame(graphics, left, top, right, top + tall, Math.max(1, GameHud.px(2F)), faded(OWN_BORDER, opacity));
		if (nameWidth > 0) GameHud.text(kill.name, x, baseline, text, faded(NAME, opacity));
		x += nameWidth + weaponWidth;
		if (weaponWidth > 0) GameHud.picture(kill.weapon, x - gap, middle, weapon, faded(WHITE, opacity), false);
		x += signWidth;
		if (signWidth > 0) GameHud.picture("headshot", x - gap, middle, sign, faded(WHITE, opacity), false);
		x += faceWidth;
		if (faceWidth > 0) GameHud.picture("mimic", x - gap, middle, face, faded(WHITE, opacity), false);
		GameHud.text(notice.puzzle, x, baseline, text, faded(VICTIM, opacity));
	}

	/** One of the last bosses: the skull, his face, his name and how long it took. The server does not say who did it. */
	private static void fallen(GuiGraphicsExtractor graphics, Notice notice, Kill kill, int right, int top, float opacity) {
		int pad = GameHud.px(10F * LARGER), gap = GameHud.px(7F * LARGER), tall = GameHud.px(32F * LARGER), middle = top + tall / 2, baseline = top + GameHud.px(22F * LARGER), face = GameHud.px(24F * LARGER);
		float text = 16F * LARGER, sign = 20F * LARGER;
		int signWidth = GameHud.pictureWidth("dead", sign) + gap, nameWidth = GameHud.textWidth(notice.puzzle, text) + GameHud.px(12F * LARGER);
		int left = right - (2 * pad + signWidth + face + gap + nameWidth + GameHud.textWidth(kill.time, text)), x = left + pad + signWidth;
		graphics.fill(left, top, right, top + tall, faded(OTHER_BACK, opacity));
		GameHud.picture("dead", x - gap, middle, sign, faded(WHITE, opacity), false);
		if (kill.dragon != null) {
			TeamBar.head(graphics, kill.dragon.color, false, x, middle - face / 2, face, opacity);
		} else if (kill.boss != null && kill.boss.face() instanceof Identifier skin) {
			PlayerFaceExtractor.extractRenderState(graphics, skin, x, middle - face / 2, face, true, false, faded(WHITE, opacity));
		}
		x += face + gap;
		GameHud.text(notice.puzzle, x, baseline, text, faded(kill.dragon != null ? kill.dragon.color : VICTIM, opacity));
		GameHud.text(kill.time, x + nameWidth, baseline, text, faded(WHITE, opacity));
	}

	private static void notice(GuiGraphicsExtractor graphics, Notice notice, int right, int top, float opacity) {
		if (notice.kill != null && !notice.kill.time.isEmpty()) {
			fallen(graphics, notice, notice.kill, right, top, opacity);
			return;
		}
		if (notice.kill != null) {
			kill(graphics, notice, notice.kill, right, top, opacity);
			return;
		}
		int pad = GameHud.px(10F * LARGER), gap = GameHud.px(6F * LARGER), icon = GameHud.px(24F * LARGER), tall = GameHud.px(32F * LARGER);
		int nameWidth = notice.name.isEmpty() ? 0 : GameHud.textWidth(notice.name, 16F * LARGER) + gap;
		String result = notice.solved ? "SOLVED" : "FAILED";
		int color = notice.solved ? SOLVED : FAILED, puzzleWidth = GameHud.textWidth(notice.puzzle, 16F * LARGER) + gap;
		int left = right - (2 * pad + nameWidth + icon + gap + puzzleWidth + GameHud.textWidth(result, 16F * LARGER)), x = left + pad;
		graphics.fill(left, top, right, top + tall, faded(notice.own ? OWN_BACK : OTHER_BACK, opacity));
		if (notice.own) frame(graphics, left, top, right, top + tall, Math.max(1, GameHud.px(2F)), faded(OWN_BORDER, opacity));
		int baseline = top + GameHud.px(22F * LARGER);
		if (nameWidth > 0) GameHud.text(notice.name, x, baseline, 16F * LARGER, faded(NAME, opacity));
		x += nameWidth + icon;
		GameHud.picture(notice.solved ? "solved" : "failed", x - GameHud.px(3F * LARGER), top + GameHud.px(16F * LARGER), 18F * LARGER, faded(color, opacity), false);
		GameHud.text(notice.puzzle, x + gap, baseline, 16F * LARGER, faded(WHITE, opacity));
		GameHud.text(result, x + gap + puzzleWidth, baseline, 16F * LARGER, faded(color, opacity));
	}

	private static void card(GuiGraphicsExtractor graphics, Card card, int index, int middle, int screenHeight, int color, long now) {
		float t = card.progress(now), unit = GameHud.unit(), flash = flash(card, now);
		int bright = brighter(color, brightness(card, now));
		graphics.pose().pushMatrix();
		graphics.pose().translate(middle + unit * Mth.lerp(t, card.fromX, card.toX),
				screenHeight - GameHud.px(EMBLEM + ABOVE_EMBLEM + GameHud.RAISED) + unit * Mth.lerp(t, card.fromY, card.toY));
		graphics.pose().rotate((float) Math.toRadians(Mth.lerp(t, card.fromTurn, card.toTurn)));
		graphics.pose().pushMatrix();
		graphics.pose().translate(0F, -PIVOT * unit);
		float shine = (float) ((now / 1e9 + (MOST_CARDS - index) * SHINE_NEXT) % SHINE_EVERY) / SHINE;
		face(graphics, card.icon, Integer.toString(index == MOST_CARDS ? count : index + 1), 1F, bright, shine, now);
		graphics.pose().popMatrix();
		if (flash > 0F) {
			int side = GameHud.px(LIGHT) / 2;
			graphics.fillGradient(-side, -GameHud.px(LIGHT_TOP), side, -GameHud.px(LIGHT_BOTTOM), 0x00FFFFFF, faded(0x33FFFFFF, flash));
		}
		graphics.pose().popMatrix();
	}

	/**
	 * The front of a card around the origin: CS2's shape and pattern, an edge and a glow in gold, and the picture.
	 * @param number none on the back of the card, which has no picture either
	 * @param shine how far the light is that runs over it; outside 0 to 1 there is none
	 */
	private static void face(GuiGraphicsExtractor graphics, Icon icon, @Nullable String number, float larger, int color, float shine, long now) {
		float pulse = 0.5F + 0.5F * (float) Math.sin(now / 1e9 % 1.6 * Math.PI * 2D / 1.6D), tall = TALL * larger;
		int right = GameHud.px(WIDE * larger) / 2;
		GameHud.picture("card_glow", GameHud.px(62F * larger) / 2, 0, 74F * larger, faded(GOLD, 0.35F + 0.4F * pulse), false);
		if (GameHud.picture("card_shape", right, 0, tall, 0xA0000000, false) == 0) { // files from before there was one
			graphics.fill(-right, -GameHud.px(tall) / 2, right, GameHud.px(tall) / 2, 0xA0000000);
			frame(graphics, -right, -GameHud.px(tall) / 2, right, GameHud.px(tall) / 2, Math.max(1, GameHud.px(1.2F)), GOLD);
		}
		GameHud.picture("card_pattern", right, 0, tall, faded(color, 0.2F), false);
		if (number != null) {
			String picture = larger > 1F ? icon.picture + "_large" : icon.picture;
			int half = GameHud.px(ICON * larger) / 2;
			if (icon.tint != 0) GameHud.picture(icon.instead, GameHud.pictureWidth(icon.instead, ICON * larger * 0.9F) / 2, GameHud.px(3F * larger), ICON * larger * 0.9F, icon.tint, false);
			else if (GameHud.picture(picture, half, GameHud.px(3F * larger), ICON * larger, WHITE, false) == 0) GameHud.picture(icon.instead, half, GameHud.px(3F * larger), ICON * larger * 0.8F, color, false);
			if (!number.isEmpty()) GameHud.plainText(number, -GameHud.px(14F * larger), -GameHud.px(10.5F * larger), 13F, color);
		}
		GameHud.picture("card_border", right, 0, tall, GOLD, false);
		GameHud.picture("card_border", right, 0, tall, faded(WHITE, 0.6F * pulse), false);
		if (shine > 0F && shine < 1F) shine(right * 2, GameHud.px(tall), -0.4F + 2.2F * shine);
	}

	/** A slanting stripe of light, only on the card. */
	private static void shine(int wide, int tall, float at) {
		int rows = Math.clamp(tall / 2, 1, 72);
		for (int row = 0; row < rows; row++) {
			int top = tall * row / rows, height = tall * (row + 1) / rows - top;
			float middle = at - 0.4F * row / rows;
			for (float width : new float[]{0.6F, 0.48F, 0.36F, 0.24F, 0.12F}) {
				int from = Math.round(wide * Math.clamp(middle - width / 2F, 0F, 1F)), to = Math.round(wide * Math.clamp(middle + width / 2F, 0F, 1F));
				GameHud.part("card_shape", from - wide / 2, top - tall / 2, to - from, height, (float) from / wide, (float) top / tall, (float) (to - from) / wide, (float) height / tall, 0x22FFF3C8);
			}
		}
	}

	/** The key that was just found, large above the row and then on its way into it. */
	private static void show(GuiGraphicsExtractor graphics, int middle, int screenHeight, int color, long now) {
		if (shows.isEmpty()) return;
		if (showSince == 0) showSince = now;
		float age = (now - showSince) / 1e9F, way = Math.max(0F, (age - SPIN - STAY) / JOIN);
		Icon icon = shows.getFirst();
		if (way >= 1F) {
			shows.removeFirst();
			showSince = 0;
			arrive(graphics, icon, middle, screenHeight, color, now);
			return;
		}
		float spin = Math.min(1F, age / SPIN), slowing = 1F - (1F - spin) * (1F - spin) * (1F - spin);
		float seen = (float) Math.cos(slowing * TURNS * Math.PI * 2D);
		onTheWay(graphics, middle, screenHeight, way, 0F, SHOW_HEIGHT, Math.min(1F, 0.2F + 0.8F * slowing), SHOW, seen,
				() -> face(graphics, icon, seen >= 0F ? "" : null, SHOW, color, (age - SPIN * 0.7F) / SHINE, now));
	}

	/** Where the next card of the row will be and how it is turned. */
	private static float nextX() {
		return count >= MOST_CARDS ? 0F : ASIDE[count][count];
	}

	private static float nextTurn() {
		return count >= MOST_CARDS ? 0F : TURN * count / 2F;
	}

	/** It is in the row now, where it has been moved to. */
	private static void arrive(GuiGraphicsExtractor graphics, Icon icon, int middle, int screenHeight, int color, long now) {
		float x = nextX(), turn = nextTurn();
		int slot = Math.min(count, MOST_CARDS);
		Card card = join(icon);
		card.fromX = card.toX = x;
		card.fromY = card.toY = 0F;
		card.fromTurn = card.toTurn = turn;
		card(graphics, card, slot, middle, screenHeight, color, now);
	}

	/**
	 * A large card in front of everything, or on its way from there into the row.
	 * @param way from 0 to 1, fromX and fromHeight where it comes from, larger how much larger it is there, seen how much of it can be seen while it turns
	 */
	private static void onTheWay(GuiGraphicsExtractor graphics, int middle, int screenHeight, float way, float fromX, float fromHeight, float scale, float larger, float seen, Runnable front) {
		float unit = GameHud.unit(), eased = way * way * (3F - 2F * way);
		double angle = Math.toRadians(nextTurn());
		float x = nextX() + (float) Math.sin(angle) * PIVOT, y = EMBLEM + ABOVE_EMBLEM + (float) Math.cos(angle) * PIVOT; // its middle in the row, up from the lower edge
		scale = Mth.lerp(eased, scale, 1F / larger);
		graphics.nextStratum();
		graphics.pose().pushMatrix();
		graphics.pose().translate(middle + unit * Mth.lerp(eased, fromX, x), screenHeight - unit * (Mth.lerp(eased, fromHeight, y) + GameHud.RAISED));
		graphics.pose().rotate((float) angle * eased);
		graphics.pose().scale(scale * Math.max(0.02F, Math.abs(seen)), scale);
		front.run();
		graphics.pose().popMatrix();
		graphics.nextStratum();
	}

	/** The times that are counted now, side by side. One that is over turns to its picture and goes into the row. */
	private static void timers(GuiGraphicsExtractor graphics, int middle, int screenHeight, int color, long now) {
		if (!shows.isEmpty()) return;
		for (int i = 0; i < timers.size(); i++) {
			Timer timer = timers.get(i);
			float over = timer.over == 0L ? 0F : (now - timer.over) / 1e9F, way = Math.max(0F, (over - FLIP) / JOIN);
			if (way >= 1F) {
				timers.remove(i--);
				arrive(graphics, timer.icon, middle, screenHeight, color, now);
				continue;
			}
			float come = Math.min(1F, (now - timer.since) / 1e9F / COME), turn = Math.min(1F, over / FLIP);
			boolean picture = turn >= 0.5F;
			onTheWay(graphics, middle, screenHeight, way, (i - (timers.size() - 1) / 2F) * TIMERS_APART, TIMER_HEIGHT, 0.3F + 0.7F * come * (2F - come), TIMER, (float) Math.cos(turn * Math.PI), () -> {
				if (picture) face(graphics, timer.icon, "", TIMER, color, (over - FLIP / 2F) / SHINE, now);
				else time(graphics, timer, color, now);
			});
		}
	}

	/** The front of a card while its time is counted: the background empties with it. */
	private static void time(GuiGraphicsExtractor graphics, Timer timer, int color, long now) {
		face(graphics, timer.icon, null, TIMER, color, -1F, now);
		float left = timer.over != 0L ? 0F : Math.max(0F, timer.left - ServerPace.sinceTick()), share = Math.min(1F, left / timer.all);
		int right = GameHud.px(WIDE * TIMER) / 2, half = GameHud.px(TALL * TIMER) / 2, empty = Math.round(2 * half * (1F - share));
		GameHud.part("card_shape", -right, empty - half, 2 * right, 2 * half - empty, 0F, 1F - share, 1F, share, faded(timer.icon.tint, 0.4F));
		GameHud.picture(timer.icon.instead, GameHud.pictureWidth(timer.icon.instead, 20F) / 2, -GameHud.px(27F), 20F, timer.icon.tint, false);
		String seconds = String.format(Locale.ROOT, "%.1f", Math.ceil(left / 2F) / 10F);
		GameHud.plainText(seconds, -GameHud.textWidth(seconds, 34F) / 2, GameHud.px(14F), 34F, WHITE);
		int wide = GameHud.textWidth(timer.icon.title, 14F);
		float fits = Math.min(1F, (float) GameHud.px(WIDE * TIMER - 12F) / Math.max(1, wide)); // inside of the frame; there is no smaller font
		graphics.pose().pushMatrix();
		graphics.pose().translate(0F, GameHud.px(33F));
		graphics.pose().scale(fits, fits);
		GameHud.plainText(timer.icon.title, -wide / 2, 0, 14F, WHITE);
		graphics.pose().popMatrix();
	}

	static int brighter(int color, float times) {
		return color & 0xFF000000 | Math.min(255, Math.round((color >> 16 & 255) * times)) << 16
				| Math.min(255, Math.round((color >> 8 & 255) * times)) << 8 | Math.min(255, Math.round((color & 255) * times));
	}

	/** Who got what, above the cards, one after the other. */
	private static void label(GuiGraphicsExtractor graphics, int middle, int baseline, long now) {
		if (labels.isEmpty()) return;
		if (labelSince == 0) labelSince = now;
		float age = (now - labelSince) / 1e9F;
		if (age > (labels.size() > 1 ? APART : LIFE + FADE)) {
			labels.removeFirst();
			labelSince = labels.isEmpty() ? 0 : now;
			if (labels.isEmpty()) return;
			age = 0F;
		}
		Label label = labels.getFirst();
		float opacity = Math.min(Math.min(1F, 0.1F + age / (MOVE / 2F)), opacity(now - labelSince, LIFE));
		int gap = GameHud.px(8F), nameWidth = label.own || label.name.isEmpty() ? 0 : GameHud.textWidth(label.name, 18F) + gap;
		int x = middle - (nameWidth + GameHud.textWidth(label.item, 18F)) / 2;
		if (nameWidth > 0) GameHud.text(label.name, x, baseline, 18F, faded(NAME, opacity));
		GameHud.text(label.item, x + nameWidth, baseline, 18F, faded(label.color, opacity));
	}

	private static void frame(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int line, int color) {
		graphics.fill(left, top, right, top + line, color);
		graphics.fill(left, bottom - line, right, bottom, color);
		graphics.fill(left, top + line, left + line, bottom - line, color);
		graphics.fill(right - line, top + line, right, bottom - line, color);
	}
}
