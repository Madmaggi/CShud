package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * How many of the team have leaped to the player in the last part of floor 7, in a band above the emblem. While the player
 * stands where the team leaps to, everyone who comes into the section there counts once. The places are where the
 * server has put the others; nothing is asked for. What NoammAddons counts as well, with the same places.
 */
enum Leaps {
	SIMON_SAYS(box(106, 119, 92, 109, 121, 96), 3, 1),
	ENTRY_2(box(57, 108, 130, 59, 110, 132), 4, 2),
	HIGH_ENTRY_2(box(57, 132, 138, 62, 133, 140), 4, 2),
	ENTRY_3(box(1, 108, 101, 3, 110, 107), 3, 3),
	CORE(box(51, 114, 49, 58, 117, 54), 4, 4),
	IN_CORE(box(51, 114, 55, 58, 117, 60), 4, 0),
	RELICS(new AABB(16.5D, 3D, 38.5D, 102.5D, 10D, 134.5D), 4, 5);

	/** The four sections of the terminals; where two meet, the first counts. */
	private static final AABB[] SECTIONS = {box(90, 105, 32, 111, 158, 123), box(16, 105, 122, 111, 158, 143), box(-3, 106, 48, 19, 158, 142), box(-3, 106, 30, 91, 158, 50)};
	private static final AABB INSIDE_CORE = box(42, 106, 54, 68, 155, 119);
	/** The Wither King's place is below this. */
	private static final double DEEP = 45D;
	/** Seconds that it says all are there. */
	private static final float SHOWN = 1.5F, FLASH = 0.3F;
	private static final float WIDTH = 230F, HEIGHT = 38F, GAP = 6F;
	private static final int GREEN = 0xFF7CE07C, WHITE = 0xFFFFFFFF, BLUE = 0xFF6F9CE6, EMPTY = 0x40FFFFFF;

	private final AABB place;
	private final int most, to;
	private final Set<String> here = new HashSet<>();
	private long full;

	private static @Nullable Leaps now;
	private static int team;
	private static long last;

	Leaps(AABB place, int most, int to) {
		this.place = place;
		this.most = most;
		this.to = to;
	}

	private static AABB box(int x, int y, int z, int x2, int y2, int z2) {
		return new AABB(x, y, z, x2, y2, z2);
	}

	static void clear() {
		now = null;
		last = 0L;
		for (Leaps one : values()) {
			one.here.clear();
			one.full = 0L;
		}
	}

	/** Whether someone there has come to where the team goes on from this place. */
	private boolean isThere(Vec3 position) {
		if (this == IN_CORE) return INSIDE_CORE.contains(position);
		if (this == RELICS) return position.y <= DEEP;
		for (int i = 0; i < SECTIONS.length; i++) if (SECTIONS[i].contains(position)) return i + 1 == to;
		return false;
	}

	static void tick(Minecraft minecraft) {
		now = null;
		if (!ModConfig.leaps || minecraft.player == null || minecraft.level == null || !Splits.isSeven()) return;
		for (Leaps one : values()) {
			if (!one.place.contains(minecraft.player.position()) || one.full != 0L && ago(one.full) >= SHOWN) continue;
			now = one;
			break;
		}
		if (now == null) return;
		team = 0;
		int before = now.here.size();
		for (DungeonTexts.Mate mate : DungeonTexts.team()) {
			if (mate.self()) continue;
			team++;
			if (now.here.contains(mate.name()) || minecraft.level.players().stream().noneMatch(other -> other.getGameProfile().name().equals(mate.name()) && now.isThere(other.position()))) continue;
			now.here.add(mate.name());
			last = System.nanoTime();
		}
		if (now.full != 0L) return;
		if (team > 0 && now.here.size() >= now.all()) {
			now.full = System.nanoTime();
			Sounds.alert(Sounds.Cue.ALERT_ALL_LEAPED, HudPart.ROOM);
		} else if (now.here.size() > before) {
			Sounds.alert(Sounds.Cue.ALERT_LEAPED, HudPart.ROOM);
		}
	}

	private int all() {
		return Math.min(team, most);
	}

	private static float ago(long time) {
		return time == 0L ? Float.MAX_VALUE : (System.nanoTime() - time) / 1e9F;
	}

	static boolean isShown() {
		return now != null && now.all() > 0;
	}

	/** Ends at the given height. */
	static void draw(GuiGraphicsExtractor graphics, int middle, int bottom) {
		if (now == null) return;
		draw(graphics, middle, bottom - GameHud.px(GAP), Math.min(now.here.size(), now.all()), now.all(), 1F - Math.clamp(ago(last) / FLASH, 0F, 1F));
	}

	private static void draw(GuiGraphicsExtractor graphics, int middle, int bottom, int here, int all, float flash) {
		int half = GameHud.px(WIDTH) / 2, left = middle - half, right = middle + half, top = bottom - GameHud.px(HEIGHT), side = Math.max(1, GameHud.px(2F)), color = here >= all ? GREEN : BLUE;
		graphics.fill(left, top, right, bottom, ARGB.srgbLerp(flash * 0.6F, 0xB0000000, WHITE));
		graphics.fill(left, top, left + side, bottom, color);
		graphics.fill(right - side, top, right, bottom, color);
		String text = here >= all ? "ALL LEAPED" : "LEAPED " + here + "/" + all;
		GameHud.text(text, left + GameHud.px(14F), top + GameHud.px(26F), 20F, here >= all ? GREEN : WHITE);
		int size = GameHud.px(12F), step = GameHud.px(17F), x = right - GameHud.px(12F) - all * step + (step - size);
		for (int i = 0; i < all; i++) graphics.fill(x + i * step, top + (bottom - top - size) / 2, x + i * step + size, top + (bottom - top + size) / 2, i < here ? color : EMPTY);
	}

	/** For the recorder and the tests. */
	static String details() {
		return now == null ? "" : now + " " + now.here.size() + "/" + now.all();
	}
}
