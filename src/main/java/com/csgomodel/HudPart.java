package com.csgomodel;

import net.minecraft.client.Minecraft;

import java.util.Locale;

/**
 * The parts of the display that the user can move, resize and take away ({@link HudEditor}). Each is drawn as ever, only
 * in another scale and shifted, so nothing has to know its place. Lengths are for a screen 1080 high.
 */
enum HudPart {
	RADAR("Radar", 0F, 0F, 0F, 0F, 10F, 10F, 290F, 290F),
	NETWORK("TPS & Ping", 0F, 0F, 0F, 0F, 10F, 304F, 290F, 28F),
	TEAM("Clock, Team & Bosses", 0.5F, 0F, 0.5F, 0F, -322F, 2F, 644F, 82F),
	/** Where the game has its scoreboard, which the display hides. */
	TIMERS("Run Timers", 1F, 0F, 1F, 0.5F, -300F, 481F, 290F, 238F),
	/** Stands on the timers. */
	BOSS_INFO("Dragons", 1F, 0F, 1F, 1F, -300F, 390F, 290F, 85F),
	PUZZLES("Puzzles & Kills", 1F, 0F, 1F, 0F, -450F, 72F, 440F, 44F),
	ALERTS("Alerts", 0.5F, 0F, 0.5F, 0F, -205F, 120F, 410F, 130F),
	/** Only its size: elsewhere it would point at nothing. */
	CROSSHAIR("Crosshair", 0.5F, 0.5F, 0.5F, 0.5F, -16F, 524F, 32F, 32F),
	ROOM("Room, Secrets & Terminals", 0.5F, 1F, 0.5F, 1F, -170F, 756F, 340F, 46F),
	HEALTH("Health", 0.5F, 1F, 1F, 0.5F, -226F, 965F, 174F, 66F),
	MASKS("Masks & Phoenix", 0.5F, 1F, 1F, 0.5F, -386F, 965F, 150F, 66F),
	PET("Pet", 0.5F, 1F, 1F, 1F, -386F, 926F, 334F, 28F),
	EMBLEM("Emblem, Keys & Timers", 0.5F, 1F, 0.5F, 1F, -34F, 966F, 68F, 68F),
	MANA("Mana & Ammo", 0.5F, 1F, 0F, 0.5F, 52F, 965F, 230F, 66F),
	HOTBAR("Hotbar", 1F, 0F, 1F, 1F, -312F, 762F, 302F, 300F),
	SCORE("Score", 0F, 1F, 0F, 1F, 22F, 990F, 170F, 54F),
	/** The game's messages in the looks of {@link ChatLook}, which knows their size; the line to type in stays at the bottom. */
	CHAT("Chat", 0F, 0F, 0F, 1F, 0F, 0F, 1F, 1F),
	VANILLA_HOTBAR("Vanilla Hotbar", 0.5F, 1F, 0.5F, 1F, 0F, 0F, 0F, 0F);

	static final float LEAST = 0.5F, MOST = 2F;
	/** Of the game's hotbar: its lower edge unless moved, and its size in GUI pixels. */
	private static final float VANILLA_BOTTOM = 890F, VANILLA_WIDTH = 182F, VANILLA_HEIGHT = 22F;

	final String title;
	/** The point of the screen it is placed from, in shares of its width and height. */
	private final float fromX, fromY;
	/** The point of itself that stays when its size changes, in shares of its own. */
	private final float pivotX, pivotY;
	/** Where it is by itself: x from that point of the screen, y from the top. */
	private final float x, y, w, h;

	/** What the user has changed. */
	float movedX, movedY, scale = 1F;
	private boolean shown;

	HudPart(String title, float fromX, float fromY, float pivotX, float pivotY, float x, float y, float w, float h) {
		this.title = title;
		this.fromX = fromX;
		this.fromY = fromY;
		this.pivotX = pivotX;
		this.pivotY = pivotY;
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		this.shown = isUsual();
	}

	/** Whether it is there before the user has changed anything. */
	private boolean isUsual() {
		return w > 0F;
	}

	boolean isShown() {
		return switch (this) {
			case RADAR -> ModConfig.map;
			case TIMERS -> ModConfig.splits;
			case MASKS -> ModConfig.masks;
			default -> shown;
		};
	}

	void show(boolean on) {
		switch (this) {
			case RADAR -> ModConfig.map = on;
			case TIMERS -> ModConfig.splits = on;
			case MASKS -> ModConfig.masks = on;
			default -> shown = on;
		}
	}

	boolean isFixed() {
		return this == CROSSHAIR;
	}

	void reset() {
		movedX = movedY = 0F;
		scale = 1F;
		show(isUsual());
	}

	// ---- on the screen, in its pixels; unit: how many of them one of the lengths here has

	float wide(float unit) {
		return switch (this) {
			case VANILLA_HOTBAR -> VANILLA_WIDTH * gui();
			case CHAT -> ChatLook.closedWidth() * gui();
			default -> w * unit;
		} * scale;
	}

	float tall(float unit) {
		return switch (this) {
			case VANILLA_HOTBAR -> VANILLA_HEIGHT * gui();
			case CHAT -> ChatLook.closedHeight() * gui();
			default -> h * unit;
		} * scale;
	}

	private static int gui() {
		return Minecraft.getInstance().getWindow().getGuiScale();
	}

	private float usualPivotX(int screenWidth, float unit) {
		if (this == CHAT) return ChatLook.LEFT * gui();
		return fromX * screenWidth + (x + pivotX * w) * unit;
	}

	private float usualPivotY(float unit) {
		if (this == CHAT) return ChatLook.closedBottom() * gui();
		return (this == VANILLA_HOTBAR ? VANILLA_BOTTOM : y + pivotY * h) * unit;
	}

	float left(int screenWidth, float unit) {
		return usualPivotX(screenWidth, unit) + movedX * unit - pivotX * wide(unit);
	}

	float top(float unit) {
		return usualPivotY(unit) + movedY * unit - pivotY * tall(unit);
	}

	/** With its size as it is. */
	void moveTo(float left, float top, int screenWidth, float unit) {
		if (isFixed()) return;
		movedX = (left + pivotX * wide(unit) - usualPivotX(screenWidth, unit)) / unit;
		movedY = (top + pivotY * tall(unit) - usualPivotY(unit)) / unit;
	}

	/** How far to shift what is drawn in the changed scale, whose lengths count from the same edges of the screen as ever. */
	int shiftX(int screenWidth, float unit) {
		return Math.round((usualPivotX(screenWidth, unit) - fromX * screenWidth) * (1F - scale) + movedX * unit);
	}

	int shiftY(int screenHeight, float unit) {
		return Math.round((usualPivotY(unit) - fromY * screenHeight) * (1F - scale) + movedY * unit);
	}

	// ---- in the file

	/** What is not as usual: NAME x y percent on/off, with commas between the parts. */
	static String write() {
		StringBuilder text = new StringBuilder();
		for (HudPart part : values()) {
			if (part.movedX == 0F && part.movedY == 0F && part.scale == 1F && part.isShown() == part.isUsual()) continue;
			text.append(text.isEmpty() ? "" : ", ").append(String.format(Locale.ROOT, "%s %.1f %.1f %d %s", part.name(), part.movedX, part.movedY, Math.round(part.scale * 100F), part.isShown() ? "on" : "off"));
		}
		return text.toString();
	}

	/** From the file, where three of them have a line of their own that says whether they are there. */
	static void load(String text) {
		boolean map = ModConfig.map, splits = ModConfig.splits, masks = ModConfig.masks;
		read(text);
		ModConfig.map = map;
		ModConfig.splits = splits;
		ModConfig.masks = masks;
	}

	static void read(String text) {
		for (HudPart part : values()) part.reset();
		for (String one : text.split("[,\n]")) {
			if (one.isBlank()) continue;
			String[] values = one.strip().split(" +");
			try {
				HudPart part = valueOf(values[0]);
				float movedX = Float.parseFloat(values[1]), movedY = Float.parseFloat(values[2]), scale = Integer.parseInt(values[3]) / 100F;
				if (!Float.isFinite(movedX) || !Float.isFinite(movedY)) throw new IllegalArgumentException("not a number");
				part.movedX = part.isFixed() ? 0F : movedX;
				part.movedY = part.isFixed() ? 0F : movedY;
				part.scale = Math.clamp(scale, LEAST, MOST);
				part.show(values[4].equals("on"));
			} catch (RuntimeException e) {
				CsgoModelClient.LOGGER.warn("[cshud] layout.txt: \"{}\" is not understood", one.strip());
			}
		}
	}
}
