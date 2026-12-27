package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What is in the place of the map once the bosses of floor 7 are there: the four of them with the time of each, and on M7,
 * from when the relics can be taken, the last room from above with the player and the five dragons. The room is always the
 * same, so its shape is written down here; nothing is looked up in the world. Of the team only the player is on it.
 */
final class BossMap {
	/** Ticks of the server from Necron's death until the relics are there. */
	static final float RELICS = 61F;
	private static final float ROW = 72.5F, FACE = 46F, FACE_X = 46F, LINE_X = 24F, NAME_X = 104F, RIGHT = 12F, HEAD = 34F, OWN_HEAD = 46F;
	private static final int WHITE = 0xFFFFFFFF, GREY = 0xFF8A9097, GREEN = 0xFF7CE07C, GOLD = 0xFFEABE54, RED = 0xFFFF5A4D, WAITING = 0xFF4A5056;
	private static final int FLOOR = 0xFF4C545C, MIDDLE = 0xFF5F6872, EDGE = 0xFFB9C0C8;

	/** The block at the upper left, and how many are from there to the other side. */
	private static final int FROM_X = -10, FROM_Z = 5, SPAN = 144;
	/** From north to south, one row of blocks after the other: from where to where there is floor, counted from the upper left. */
	private static final int[][] ROOM = rows("3e43.3c45.34373b46.3347494d.334e.324e.324f.314f.314f.3050.3050.09113051.08142f51.07182f51747a.061b30506f7b.051d3050677c.051f314f657d.0521324f647d.0522"
			+ "324f627d.0524324f617d.0526314f5f7c.052731505d7c.05292f515b7c.0552597c.0653587c.0655567c.067b.077b.077b.077a.077a.0879.0879.0879.0979.0978.0a78.0a77.0b"
			+ "77.0c76.0c76.0d75.0d75.0e74.0e73.0f72.1070.116d.126c.146b.186b.196b.1a6b.1a6b.1a6c.1a6d7174.1a7a.197c.187e.1682.1484.1285.1186.0f87.0e88.0d88.0b89.0a8"
			+ "a.098a.088b.088b.078c.078c.078c.078c.088b.088b.098a.0a89.0b88.0c87.0d85.0e83.0f80.117a.186c6f78.196b7275.1a6a.1a6a.1a6a.1a6a.1a6a.196b.186c.146e.1270."
			+ "1171.1072.1073.0f74.0e74.0e75.0d75.0c76.0c76.0b77.0b77.0a78.0a78.0979.0879.087a.077a.077b.077b.072d2e7b.072b307b.072a317b.0629317b.06283254557b.062632"
			+ "53577b.06253352587b.062333525a7b.052134525c7c.051f34515e7c.051e35515f7c.051c3550617c.061a364f647b.0715374e667b.0812384d687a.090e394c6a79.3a4a6d78.7377"
			+ "..........."),
			LOW = rows(".......................................3439.2f3b.2d3f4649.2b4e.2951.2854.2756.2757.2658.2658.2659.2759.275a.275a.275a.275b.265b.265b.255b.255c.245c.24"
			+ "5c.245c.245c.235c.235d.235d.235d.235d.235e.235e.245f.245f.245f.255f.255e.255e.265e.265e.265e.275d.275d.275d.285d.285d.285c.295c.295b.2a5b.2b5a.2c59.2e"
			+ "57.3050.3c4a.4047..................................................");

	/** Ticks until the relics are there; negative: Necron is not dead, or not seen to be. */
	private static float untilRelics = -1F;
	private static boolean relics;

	private BossMap() {}

	private static int[][] rows(String text) {
		String[] lines = text.split("\\.", -1);
		int[][] rows = new int[lines.length][];
		for (int i = 0; i < lines.length; i++) {
			rows[i] = new int[lines[i].length() / 2];
			for (int j = 0; j < rows[i].length; j++) rows[i][j] = Integer.parseInt(lines[i].substring(2 * j, 2 * j + 2), 16);
		}
		return rows;
	}

	static void clear() {
		untilRelics = -1F;
		relics = false;
	}

	static void necronDead() {
		if (!relics && untilRelics < 0F && "M7".equals(Dungeon.floor())) untilRelics = RELICS;
	}

	/** @param ticks of the server since the last time */
	static void tick(float ticks) {
		if (untilRelics < 0F) return;
		untilRelics -= ticks;
		if (untilRelics < 0F) relics = true;
	}

	static boolean isShown() {
		return ModConfig.map && !Safety.disabled(Safety.Feature.MAP) && (Splits.isAtBosses() || isRoom());
	}

	/** Until the run is over; then the times are there again. */
	private static boolean isRoom() {
		return "M7".equals(Dungeon.floor()) && Splits.isSeven() && (relics || Splits.isAtDragons() || Dragons.haveCome());
	}

	static void draw(GuiGraphicsExtractor graphics) {
		if (isRoom()) room(graphics);
		else bosses(graphics);
	}

	private static void bosses(GuiGraphicsExtractor graphics) {
		int left = GameHud.px(Radar.MARGIN), size = GameHud.px(Radar.PANEL), top = left, right = left + size - GameHud.px(RIGHT), line = left + GameHud.px(LINE_X), thin = Math.max(1, GameHud.px(3F));
		Radar.panel(graphics);
		List<Splits.Phase> phases = Splits.phases();
		for (int i = 0; i < phases.size(); i++) {
			Splits.Phase phase = phases.get(i);
			int from = top + GameHud.px(i * ROW), to = top + GameHud.px((i + 1) * ROW), middle = (from + to) / 2, face = GameHud.px(FACE);
			boolean running = phase.state() == Splits.State.RUNNING, over = phase.state() == Splits.State.OVER, failed = phase.state() == Splits.State.FAILED;
			int color = running ? GOLD : over ? GREEN : failed ? RED : WAITING;
			if (running) graphics.fill(left + thin, Math.max(from, top + thin), left + size - thin, Math.min(to, top + size - thin), 0x30EABE54);
			if (i > 0) graphics.fill(line - thin / 2, from, line - thin / 2 + thin, middle, color);
			if (i < phases.size() - 1) graphics.fill(line - thin / 2, middle, line - thin / 2 + thin, to, over ? phases.get(i + 1).state() == Splits.State.WAITING ? WAITING : GREEN : WAITING);
			GameHud.picture("map_dot", line + GameHud.px(18F) / 2, middle, 18F, 0xFF101316, false);
			GameHud.picture("map_dot", line + GameHud.px(13F) / 2, middle, 13F, color, false);
			TeamBar.face(graphics, phase.boss().face(), true, left + GameHud.px(FACE_X), middle - face / 2, face, running ? GOLD : over ? GREY : failed ? RED : WAITING, over, null);
			if (phase.state() == Splits.State.WAITING) graphics.fill(left + GameHud.px(FACE_X), middle - face / 2, left + GameHud.px(FACE_X) + face, middle - face / 2 + face, 0x90101316);
			GameHud.text(phase.boss().name(), left + GameHud.px(NAME_X), middle + GameHud.px(8F), 22F, over || phase.state() == Splits.State.WAITING ? GREY : color);
			if (phase.nanos() < 0L) continue;
			String time = Splits.clock(phase.nanos());
			boolean beside = !phase.difference().isEmpty();
			GameHud.text(time, right - GameHud.textWidth(time, 22F), middle + GameHud.px(beside ? -1F : 8F), 22F, over ? WHITE : color);
			if (beside) GameHud.text(phase.difference(), right - GameHud.textWidth(phase.difference(), 18F), middle + GameHud.px(20F), 18F, Splits.color(phase.difference()));
		}
	}

	private static float x(double block) {
		return GameHud.px(Radar.MARGIN) + (float) (block - FROM_X) * GameHud.px(Radar.PANEL) / SPAN;
	}

	private static float y(double block) {
		return GameHud.px(Radar.MARGIN) + (float) (block - FROM_Z) * GameHud.px(Radar.PANEL) / SPAN;
	}

	private static void fill(GuiGraphicsExtractor graphics, int[][] rows, int more, int color) {
		for (int row = 0; row < rows.length; row++) {
			int top = Math.round(y(FROM_Z + row)) - more, bottom = Math.round(y(FROM_Z + row + 1)) + more;
			for (int i = 0; i < rows[row].length; i += 2) graphics.fill(Math.round(x(FROM_X + rows[row][i])) - more, top, Math.round(x(FROM_X + rows[row][i + 1])) + more, bottom, color);
		}
	}

	private static void room(GuiGraphicsExtractor graphics) {
		Radar.panel(graphics);
		fill(graphics, ROOM, Math.max(1, GameHud.px(1.5F)), EDGE);
		fill(graphics, ROOM, 0, FLOOR);
		fill(graphics, LOW, 0, MIDDLE);
		graphics.nextStratum();
		Dragons own = DragonAlert.own();
		for (Dragons dragon : Dragons.values()) if (dragon != own) dragon(graphics, dragon, false);
		if (own != null) dragon(graphics, own, true);
		graphics.nextStratum();
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Radar.own(graphics, x(Math.clamp(Mth.lerp(partial, player.xo, player.getX()), FROM_X, FROM_X + SPAN)), y(Math.clamp(Mth.lerp(partial, player.zo, player.getZ()), FROM_Z, FROM_Z + SPAN)), player.getViewYRot(partial));
	}

	/** Where it comes: dark while it is not there, crossed out once the Wither King has counted it, and with a light around it when it is the player's. */
	private static void dragon(GuiGraphicsExtractor graphics, Dragons dragon, boolean own) {
		int size = GameHud.px(own ? OWN_HEAD : HEAD), left = Math.round(x(dragon.x())) - size / 2, top = Math.round(y(dragon.z())) - size / 2;
		if (own) {
			float light = 0.55F + 0.45F * (float) Math.sin(System.nanoTime() / 1e9D * 2D * Math.PI * 1.5D);
			for (int i = 1; i <= 4; i++) {
				int out = GameHud.px(2F * i);
				graphics.fill(left - out, top - out, left + size + out, top + size + out, Dragons.faded(i == 1 ? WHITE : dragon.color, i == 1 ? 1F : light * 0.55F));
			}
		}
		TeamBar.head(graphics, dragon.color, dragon.isBeaten(), left, top, size, 1F);
		if (dragon.isBeaten()) cross(graphics, left + size / 2F, top + size / 2F, size);
		else if (!own && !dragon.isAlive()) graphics.fill(left, top, left + size, top + size, 0x90101316);
		if (!own) return;
		String name = dragon.name();
		GameHud.text(name, left + size / 2 - GameHud.textWidth(name, 18F) / 2, top + size + GameHud.px(25F), 18F, ARGB.srgbLerp(0.35F, dragon.color, WHITE));
	}

	private static void cross(GuiGraphicsExtractor graphics, float x, float y, int size) {
		int half = Math.round(size * 0.68F), thin = Math.max(1, GameHud.px(2.5F)), dark = thin + Math.max(1, GameHud.px(1.5F));
		for (boolean edge : new boolean[]{true, false}) {
			for (int turn : new int[]{-45, 45}) {
				graphics.pose().pushMatrix();
				graphics.pose().translate(x, y);
				graphics.pose().rotate((float) Math.toRadians(turn));
				int wide = edge ? dark : thin, more = edge ? dark - thin : 0;
				graphics.fill(-half - more, -wide, half + more, wide, edge ? 0xFF101316 : RED);
				graphics.pose().popMatrix();
			}
		}
	}

	/** For the recorder and the tests. */
	static String details() {
		if (!isShown()) return "";
		List<String> all = new ArrayList<>();
		if (isRoom()) {
			for (Dragons dragon : Dragons.values()) all.add(dragon + (dragon.isBeaten() ? " beaten" : dragon.isAlive() ? " there" : "") + (dragon == DragonAlert.own() ? " own" : ""));
			return "room: " + String.join(", ", all);
		}
		for (Splits.Phase phase : Splits.phases()) all.add(phase.boss().name() + " " + phase.state().name().toLowerCase(Locale.ROOT));
		return String.join(", ", all);
	}
}
