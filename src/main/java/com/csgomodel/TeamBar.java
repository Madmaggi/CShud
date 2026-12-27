package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * CS2's bar at the top: the clock with the time of the run, on its left the faces of the team, in the colour of their
 * class and with their health, and on its right in the same way the bosses of the floor. On M7 the five dragons take their places once the Wither King speaks.
 */
final class TeamBar {
	private static final int CLOCK = 0xF0000000, WHITE = 0xFFFFFFFF, NO_CLASS = 0xFF96C8FA, LOW = 0xFFE10000, TRACK = 0xC0000000, ENEMY = 0xFFEABE54, COUNTING = 0xFFFF0000;
	/** CS2's lengths. */
	private static final float TOP = 2F, CLOCK_WIDTH = 84F, CLOCK_HEIGHT = 32F, FACE = 54F, GAP = 2F, HEALTH = 4F, LINE = 22F;
	private static final int ENOUGH = 0xFF7CE07C, SOON = 0xFFFF5A4D;
	/** As many count for the score. */
	private static final int CRYPTS = 5;

	private static final float LOW_HEALTH = 0.25F;

	/** The dragons come: a face turns to its edge and back as the other one in this time each, the next face so much later, and the white on it clears. */
	private static final float TURN = 0.16F, NEXT = 0.11F, CLEAR = 0.35F;
	private static final Identifier DRAGON = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png"), DRAGON_EYES = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon_eyes.png");

	private TeamBar() {}

	/** The game's player list is up there too: this makes way for it. */
	static boolean isShown() {
		return GameHud.isOn() && !Minecraft.getInstance().options.keyPlayerList.isDown()
				&& (DungeonTexts.time() != null || DungeonTexts.secrets() != null || !DungeonTexts.team().isEmpty() || !Bosses.all().isEmpty());
	}

	static void draw(GuiGraphicsExtractor graphics, int screenWidth) {
		int middle = screenWidth / 2, top = GameHud.px(TOP);
		int clockWidth = GameHud.px(CLOCK_WIDTH), left = middle - clockWidth / 2;
		String time = DungeonTexts.time();
		if (time != null) {
			graphics.fill(left, top, left + clockWidth, top + GameHud.px(CLOCK_HEIGHT), CLOCK);
			GameHud.text(time, middle - GameHud.textWidth(time, 28F) / 2, top + GameHud.px(26F), 28F, RoundStart.isCounting() ? COUNTING : WHITE);
		}
		int y = top + GameHud.px(CLOCK_HEIGHT + GAP);
		for (Line line : lines()) {
			below(graphics, line.text, middle, y, clockWidth, line.color);
			y += GameHud.px(LINE + GAP);
		}
		int size = GameHud.px(FACE), step = size + GameHud.px(GAP);
		int x = left - DungeonTexts.team().size() * step;
		for (DungeonTexts.Mate mate : DungeonTexts.team()) {
			Float health = mate.dead() ? Float.valueOf(0F) : mate.self() ? Float.valueOf(ownHealth()) : mate.health();
			face(graphics, mate.info().getSkin().body().texturePath(), true, x, top, size, classColor(mate.letter()), mate.dead(), health);
			x += step;
		}
		x = left + clockWidth + GameHud.px(GAP);
		List<Bosses.Boss> bosses = Bosses.all();
		List<Dragons.Face> dragons = Bosses.dragonsSince() == 0L ? List.of() : Dragons.faces();
		float since = (System.nanoTime() - Bosses.dragonsSince()) / 1e9F;
		for (int i = 0; i < Math.max(bosses.size(), dragons.size()); i++) {
			float turned = dragons.isEmpty() ? -1F : since - i * NEXT, wide = turned <= 0F ? 1F : Math.min(1F, Math.abs(turned - TURN) / TURN);
			graphics.pose().pushMatrix();
			graphics.pose().translate((x + size / 2F) * (1F - wide), 0F);
			graphics.pose().scale(wide, 1F);
			if (turned < TURN && i < bosses.size()) boss(graphics, bosses.get(i), x, top, size);
			else if (turned >= TURN && i < dragons.size()) {
				dragon(graphics, dragons.get(i), x, top, size);
				float white = 1F - Math.max(0F, turned - 2F * TURN) / CLEAR;
				if (white > 0F) graphics.fill(x, top, x + size, top + size, Math.round(255F * white) << 24 | 0xFFFFFF);
			}
			graphics.pose().popMatrix();
			x += step;
		}
	}

	private static void boss(GuiGraphicsExtractor graphics, Bosses.Boss boss, int x, int top, int size) {
		face(graphics, boss.kind().face(), true, x, top, size, ENEMY, boss.dead(), boss.dead() ? Float.valueOf(0F) : boss.health());
	}

	private static void dragon(GuiGraphicsExtractor graphics, Dragons.Face dragon, int x, int top, int size) {
		head(graphics, dragon.color(), dragon.dead(), x, top, size, 1F);
		health(graphics, x, top, size, dragon.dead(), dragon.dead() ? Float.valueOf(0F) : dragon.health());
	}

	/** The front of the head of the game's dragon, put together from its texture as its model has it, before the colour of its statue. @param seen how much of it can be seen */
	static void head(GuiGraphicsExtractor graphics, int color, boolean dead, int x, int top, int size, float seen) {
		int line = Math.max(1, GameHud.px(3F)), tint = Dragons.faded(dead ? 0x40FFFFFF : WHITE, seen);
		graphics.fill(x, top, x + size, top + size, Dragons.faded(color, seen));
		graphics.fill(x + line, top + line, x + size - line, top + size - line, Dragons.faded(dead ? 0xFF202020 : ARGB.scaleRGB(color, 0.6F), seen));
		float pixel = (size - 2F * line) / 20F; // 16 wide and 20 high with its horns
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + size / 2F - 8F * pixel, top + line);
		graphics.pose().scale(pixel, pixel);
		piece(graphics, DRAGON, 3, 0, 6, 6, 2, 4, tint);
		piece(graphics, DRAGON, 11, 0, 6, 6, 2, 4, tint);
		piece(graphics, DRAGON, 0, 4, 128, 46, 16, 16, tint);
		if (!dead) piece(graphics, DRAGON_EYES, 0, 4, 128, 46, 16, 16, tint);
		piece(graphics, DRAGON, 2, 11, 192, 60, 12, 5, tint);
		piece(graphics, DRAGON, 2, 16, 192, 81, 12, 4, tint);
		piece(graphics, DRAGON, 3, 9, 116, 4, 2, 2, tint);
		piece(graphics, DRAGON, 11, 9, 116, 4, 2, 2, tint);
		graphics.pose().popMatrix();
	}

	private static void piece(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int u, int v, int w, int h, int color) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, w, h, w, h, 256, 256, color);
	}

	/** A team of five and a boss, to place the bar outside of a run. */
	static void sample(GuiGraphicsExtractor graphics, int screenWidth) {
		int middle = screenWidth / 2, top = GameHud.px(TOP), clockWidth = GameHud.px(CLOCK_WIDTH), left = middle - clockWidth / 2, size = GameHud.px(FACE), step = size + GameHud.px(GAP);
		graphics.fill(left, top, left + clockWidth, top + GameHud.px(CLOCK_HEIGHT), CLOCK);
		GameHud.text("05:12", middle - GameHud.textWidth("05:12", 28F) / 2, top + GameHud.px(26F), 28F, WHITE);
		int y = top + GameHud.px(CLOCK_HEIGHT + GAP);
		below(graphics, "Secrets 64%", middle, y, clockWidth, WHITE);
		below(graphics, "Crypts 3", middle, y + GameHud.px(LINE + GAP), clockWidth, WHITE);
		LocalPlayer player = Minecraft.getInstance().player;
		Identifier skin = player == null ? null : player.getSkin().body().texturePath();
		String[] classes = {"A", "B", "H", "M", "T"};
		for (int i = 0; i < classes.length; i++) face(graphics, skin, true, left - (classes.length - i) * step, top, size, classColor(classes[i]), false, 1F - 0.15F * i);
		face(graphics, null, false, left + clockWidth + GameHud.px(GAP), top, size, ENEMY, false, 0.6F);
	}

	/** A line under the clock. */
	private record Line(String text, int color) {}

	/**
	 * What still matters for the score: the secrets and crypts on the way, green when there are enough. With the bosses of
	 * floor 7 there are none left to find, so it is when the player is hurt next, red when that is soon.
	 */
	private static List<Line> lines() {
		List<Line> lines = new ArrayList<>();
		if (Splits.isSeven()) {
			DamageTicks.Cycle cycle = DamageTicks.now();
			if (cycle == null) return lines;
			float left = DamageTicks.left(cycle);
			lines.add(new Line(cycle.title, WHITE));
			lines.add(new Line(DamageTicks.text(left), DamageTicks.isSoon(cycle, left) ? SOON : ENOUGH));
			return lines;
		}
		Float secrets = DungeonTexts.secrets();
		Integer crypts = DungeonTexts.crypts();
		if (secrets != null) lines.add(new Line("Secrets " + (int) (float) secrets + "%", secrets >= Score.secretsNeeded(Dungeon.floor()) ? ENOUGH : WHITE));
		if (crypts != null) lines.add(new Line("Crypts " + crypts, crypts >= CRYPTS ? ENOUGH : WHITE));
		return lines;
	}

	/** For the recorder and the tests, without the time, which is another one each time. */
	static String details() {
		if (Splits.isSeven()) return DamageTicks.now() == null ? "" : DamageTicks.now().title;
		return String.join(", ", lines().stream().map(Line::text).toList());
	}

	private static void below(GuiGraphicsExtractor graphics, String text, int middle, int y, int wide, int color) {
		graphics.fill(middle - wide / 2, y, middle - wide / 2 + wide, y + GameHud.px(LINE), 0xB0000000);
		GameHud.text(text, middle - GameHud.textWidth(text, 16F) / 2, y + GameHud.px(17F), 16F, color);
	}

	/** The usual colours of the classes, as the Odin mod has them too. */
	static int classColor(String letter) {
		return switch (letter) {
			case "A" -> 0xFFFFAA00;
			case "B" -> 0xFFAA0000;
			case "H" -> 0xFFFF55FF;
			case "M" -> 0xFF55FFFF;
			case "T" -> 0xFF00AA00;
			default -> NO_CLASS;
		};
	}

	/** @param health null when it is not known: no bar then */
	static void face(GuiGraphicsExtractor graphics, @Nullable Identifier skin, boolean hat, int x, int top, int size, int color, boolean dead, @Nullable Float health) {
		int line = Math.max(1, GameHud.px(3F));
		graphics.fill(x, top, x + size, top + size, color);
		graphics.fill(x + line, top + line, x + size - line, top + size - line, dead ? 0xFF202020 : 0xFF7F7F7F);
		if (skin != null) {
			PlayerFaceExtractor.extractRenderState(graphics, skin, x + line, top + line, size - 2 * line, hat, false, dead ? 0x40FFFFFF : WHITE);
		}
		health(graphics, x, top, size, dead, health);
	}

	/** The skull over it and the bar below it. */
	private static void health(GuiGraphicsExtractor graphics, int x, int top, int size, boolean dead, @Nullable Float health) {
		if (dead) GameHud.picture("dead", x + size / 2 + GameHud.px(20F), top + size / 2, 40F, 0x80FFFFFF, false);
		if (health == null) return;
		int y = top + size + GameHud.px(GAP), tall = Math.max(2, GameHud.px(HEALTH));
		graphics.fill(x, y, x + size, y + tall, TRACK);
		graphics.fill(x, y, x + Math.round(size * Math.clamp(health, 0F, 1F)), y + tall, health <= LOW_HEALTH ? LOW : WHITE);
	}

	private static float ownHealth() {
		ActionBar.Amount health = ActionBar.health();
		if (health != null) return health.share();
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null ? 0F : player.getHealth() / player.getMaxHealth();
	}
}
