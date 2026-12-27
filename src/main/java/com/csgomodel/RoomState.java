package com.csgomodel;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * Whether the room the own player stands in is cleared, from the mark the dungeon's map in the hotbar has on it. Only
 * what the map shows is read; nothing is known about rooms it does not show. When in doubt the room counts as unknown.
 */
final class RoomState {
	/** NOT_ASKED: the entrance, the fairy's room and a puzzle that failed, where there is nothing to clear. MINIBOSS, PUZZLE, BLOOD: the yellow room, a puzzle and the Watcher's room, not cleared yet. */
	enum State { UNKNOWN, NOT_ASKED, NOT_CLEARED, MINIBOSS, PUZZLE, BLOOD, CLEARED }

	private static final int SIZE = 128;
	/** Rooms are at most 6 by 6, 32 blocks each, and begin at this place in the world. */
	static final int ROOMS = 6, BLOCKS = 32, WORLD_START = -200;
	/** Between two rooms on the map. */
	static final int BETWEEN = 4;
	/** Colours of the map. The mark for all secrets is the green of the entrance, the one for a failed puzzle the red of the blood room. */
	static final int NOTHING = 0, ENTRANCE = 30, FAIRY = 82, NORMAL = 63, BLOOD = 18, MINIBOSS = 74, PUZZLE_ROOM = 66, TRAP = 62;
	static final int WHITE_MARK = 34, GREEN_MARK = 30, RED_MARK = 18;
	/** Fewer pixels than this are not a mark. */
	private static final int LEAST_MARK = 5;
	private static final int INTERVAL_TICKS = 4;

	private static State state = State.UNKNOWN;
	private static String details = "";
	private static @Nullable ClientLevel level;
	private static @Nullable MapId map;
	/** The number the dungeon's map has had so far, for when a bow was in the hand from the start. Taken only with an entrance on it. */
	private static final MapId USUAL_MAP = new MapId(1024);
	/** The last map that was one, and its markers: it stays while there is an arrow in its place, or an empty map. */
	private static byte @Nullable [] colors;
	private static List<MapDecoration> markers = List.of();
	/** Whether the marker was once where the own player is. */
	private static boolean agreed;
	private static String source = "";
	private static int untilLook;
	/** Of the map now: pixels of a room, and where the first one is. 0 until the entrance was found. */
	private static int room, startX, startY, entrance;
	/** The colour of the room the player is in. */
	private static int kind;
	/** The first square of the room the player is in, -1 if it is not known, and since when. */
	private static int inside = -1;
	private static long insideSince;
	/** The same, of the last room that was seen not cleared, until the player is in another one. */
	private static int uncleared = -1;
	/** When the room the player is in was cleared with them in it; 0: it was not. */
	private static long clearedAt;

	private RoomState() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (Safety.disabled(Safety.Feature.ROOM)) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				state = State.UNKNOWN;
				Safety.fail(Safety.Feature.ROOM, e);
			}
		});
	}

	static State now() {
		return state;
	}

	/** The room the player is in, -1 if it is not known. */
	static int room() {
		return inside;
	}

	/** A puzzle or the yellow room. */
	static boolean isSpecial() {
		return kind == PUZZLE_ROOM || kind == MINIBOSS;
	}

	/** Seconds since the player came into this room. */
	static float stayed() {
		return (System.nanoTime() - insideSince) / 1e9F;
	}

	/** When the room was cleared while the player was in it, 0 for one that was cleared before. */
	static long clearedAt() {
		return clearedAt;
	}

	/** For the recorder. */
	static String details() {
		return state + " " + details;
	}

	/** For the recorder: what is in the map's place, and whether it can be read. */
	static String mapDetails() {
		return source;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != level) {
			level = minecraft.level;
			map = null;
			colors = null;
			markers = List.of();
			agreed = false;
			source = "";
			room = 0;
			inside = uncleared = -1;
			clearedAt = 0;
			Radar.clear();
			state = State.UNKNOWN;
			details = "";
			untilLook = 0;
		}
		if (level == null || minecraft.player == null || --untilLook > 0) return;
		untilLook = INTERVAL_TICKS;
		boolean rooms = Dungeon.isInside() && !Bosses.haveBegun();
		state = rooms ? look(minecraft.player) : State.UNKNOWN;
		if (state == State.CLEARED) {
			if (uncleared == inside) clearedAt = System.nanoTime();
			uncleared = -1;
		} else if (state != State.UNKNOWN) {
			uncleared = state == State.NOT_ASKED ? -1 : inside;
			clearedAt = 0;
		}
		if (!rooms) Radar.clear();
	}

	private static State look(LocalPlayer player) {
		ItemStack stack = player.getInventory().getItem(8);
		MapId held = stack.is(Items.FILLED_MAP) ? stack.get(DataComponents.MAP_ID) : null;
		boolean found = held != null && take(held) || map != null && !map.equals(held) && take(map) || map == null && take(USUAL_MAP);
		source = BuiltInRegistries.ITEM.getKey(stack.getItem()) + (held == null ? "" : " " + held.id()) + (found ? ", read from " + map.id() : colors == null ? ", no map yet" : ", the last one is kept");
		byte[] colors = RoomState.colors;
		if (colors == null) return unknown("no map with an entrance");
		radar(colors);

		int column = Mth.floor((player.getX() - WORLD_START) / BLOCKS), row = Mth.floor((player.getZ() - WORLD_START) / BLOCKS);
		if (column < 0 || column >= ROOMS || row < 0 || row >= ROOMS) return unknown("outside the rooms");
		if (!agreed && !agrees(column, row)) return unknown("the marker is elsewhere");
		return read(colors, column, row);
	}

	/** Whether this is a map of the dungeon now; if so it is the one to read. */
	private static boolean take(MapId id) {
		MapItemSavedData data = level.getMapData(id);
		if (data == null || (room == 0 ? !findRooms(data.colors) : data.colors[entrance] != ENTRANCE)) return false;
		map = id;
		colors = data.colors.clone();
		List<MapDecoration> now = new ArrayList<>();
		for (MapDecoration marker : data.getDecorations()) now.add(marker);
		if (!now.isEmpty()) markers = now; // the own one is always there
		return true;
	}

	private static void radar(byte[] colors) {
		if (Safety.disabled(Safety.Feature.MAP)) return;
		try {
			Radar.look(colors, markers, room, startX, startY);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.MAP, e);
		}
	}

	private static State unknown(String why) {
		details = why;
		return State.UNKNOWN;
	}

	/** The entrance is the first room on the map, and all others are in step with it. */
	private static boolean findRooms(byte[] colors) {
		for (int i = 0; i < colors.length; i++) {
			if (colors[i] != ENTRANCE) continue;
			int length = 1, end = i / SIZE * SIZE + SIZE;
			while (i + length < end && colors[i + length] == ENTRANCE) length++;
			if (length == 16 || length == 18) {
				int step = length + BETWEEN;
				startX = i % SIZE % step;
				startY = i / SIZE % step;
				// the small floors do not begin at the edge
				if (startX == 0) startX = step;
				if (startY == 0) startY = step;
				room = length;
				entrance = i;
				return true;
			}
			i += length - 1;
		}
		return false;
	}

	/** The map has a marker where the own player is. It lags behind, but not by more than a room. */
	private static boolean agrees(int column, int row) {
		int step = room + BETWEEN;
		for (MapDecoration marker : markers) {
			if (!marker.type().equals(MapDecorationTypes.FRAME)) continue;
			float x = (marker.x() + SIZE) / 2F - (startX + column * step + room / 2F), y = (marker.y() + SIZE) / 2F - (startY + row * step + room / 2F);
			return agreed = Math.abs(x) <= step * 1.5F && Math.abs(y) <= step * 1.5F;
		}
		return true;
	}

	private static State read(byte[] colors, int column, int row) {
		int color = kind = corner(colors, column, row);
		details = "colour " + color + " at " + column + "," + row + " start " + startX + "," + startY + " size " + room;
		if (color == ENTRANCE || color == FAIRY) {
			enter(row * ROOMS + column);
			return State.NOT_ASKED;
		}
		if (color != NORMAL && color != BLOOD && color != MINIBOSS && color != PUZZLE_ROOM && color != TRAP) return State.UNKNOWN; // not on the map yet

		// a room can be made of up to four squares, and only one of them has the mark
		int white = 0, green = 0, red = 0;
		List<Integer> squares = squares(colors, column, row, color);
		enter(Collections.min(squares));
		for (int at : squares) {
			int c = at % ROOMS, r = at / ROOMS;
			boolean right = joined(colors, c, r, 1, 0, color), below = joined(colors, c, r, 0, 1, color);
			int left = startX + c * (room + BETWEEN), top = startY + r * (room + BETWEEN);
			// the space in between only where it belongs to the room: elsewhere there are doors, also green and red ones
			for (int y = top; y < top + room + (below ? BETWEEN : 0); y++) {
				for (int x = left; x < left + room + (right ? BETWEEN : 0); x++) {
					if (x >= left + room && y >= top + room) continue;
					int pixel = pixel(colors, x, y);
					if (pixel == color) continue;
					if (pixel == WHITE_MARK) white++;
					else if (pixel == GREEN_MARK) green++;
					else if (pixel == RED_MARK) red++;
				}
			}
		}
		details += " marks " + white + "," + green + "," + red;
		if (white >= LEAST_MARK || green >= LEAST_MARK) return State.CLEARED;
		if (color == BLOOD) return State.BLOOD;
		if (color == MINIBOSS) return State.MINIBOSS;
		if (red >= LEAST_MARK) return State.NOT_ASKED;
		return color == PUZZLE_ROOM ? State.PUZZLE : State.NOT_CLEARED;
	}

	private static void enter(int first) {
		if (inside == first) return;
		inside = first;
		insideSince = System.nanoTime();
		clearedAt = 0;
	}

	/** All squares of the room that has this one, by row * ROOMS + column. */
	static List<Integer> squares(byte[] colors, int column, int row, int color) {
		List<Integer> found = new ArrayList<>();
		boolean[] seen = new boolean[ROOMS * ROOMS];
		Deque<Integer> open = new ArrayDeque<>();
		add(open, seen, column, row);
		while (!open.isEmpty()) {
			int at = open.remove(), c = at % ROOMS, r = at / ROOMS;
			found.add(at);
			if (joined(colors, c, r, 1, 0, color)) add(open, seen, c + 1, r);
			if (joined(colors, c, r, 0, 1, color)) add(open, seen, c, r + 1);
			if (c > 0 && joined(colors, c - 1, r, 1, 0, color)) add(open, seen, c - 1, r);
			if (r > 0 && joined(colors, c, r - 1, 0, 1, color)) add(open, seen, c, r - 1);
		}
		return found;
	}

	private static void add(Deque<Integer> open, boolean[] seen, int column, int row) {
		int at = row * ROOMS + column;
		if (seen[at]) return;
		seen[at] = true;
		open.add(at);
	}

	/** Whether the next square to the right or below is the same room: then the space between is filled up to the corner, where a door never is. */
	static boolean joined(byte[] colors, int column, int row, int right, int down, int color) {
		if (column + right >= ROOMS || row + down >= ROOMS || corner(colors, column + right, row + down) != color) return false;
		int x = startX + column * (room + BETWEEN), y = startY + row * (room + BETWEEN);
		return pixel(colors, x + right * (room + 1), y + down * (room + 1)) == color;
	}

	static int corner(byte[] colors, int column, int row) {
		return pixel(colors, startX + column * (room + BETWEEN), startY + row * (room + BETWEEN));
	}

	static int pixel(byte[] colors, int x, int y) {
		return x < 0 || y < 0 || x >= SIZE || y >= SIZE ? NOTHING : colors[y * SIZE + x];
	}
}
