package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The dungeon's map from the hotbar once more as CS2's radar: rooms, doors, marks and players where that map has them.
 * Nothing is looked up in the world, so rooms the map does not show yet are not here either.
 */
final class Radar {
	/** A filled part of the map, in its pixels. */
	private record Part(float left, float top, float right, float bottom, int color) {}

	private enum Mark { WHITE, GREEN, RED, UNKNOWN }

	private record Sign(float x, float y, Mark mark) {}

	/** Where a team mate was drawn last. */
	private static final class Place {
		private float x, y, turn;
	}

	private static final int SIZE = 128, ROOMS = 6;
	/** Of CS2's square radar, for a screen 1080 high. */
	static final float PANEL = 290F, MARGIN = 10F;
	private static final int BACK = 0xA0000000, BORDER = 0xFFFFFFFF, EDGE = 0xFFB9C0C8, WHITE = 0xFFFFFFFF, GREEN = 0xFF7CE07C, RED = 0xFFFF5A4D;
	/** Colours of the map which are not only those of a room: the question mark and the doors to open with a key. */
	private static final int BLACK = 119, UNKNOWN_ROOM = 85;
	private static final int LEAST_MARK = 5;
	/** CS2 has 11 pixels; larger, as the face is in it, and the colour of the class around that. */
	private static final float DOT = 20F, OWN_DOT = 23F, FRAME = 2F;
	/** How fast the others move to their new place, per second, and from how far away (in the map's pixels) they jump. */
	private static final float FOLLOW = 8F, JUMP = 30F;

	private static List<Part> parts = List.of(), edges = List.of();
	private static List<Sign> signs = List.of();
	private static @Nullable List<MapDecoration> markers;
	private static int room, startX, startY;
	private static final List<Place> places = new ArrayList<>();
	private static long lastFrame;

	private Radar() {}

	static void clear() {
		markers = null;
		places.clear();
	}

	static boolean isShown() {
		return markers != null && ModConfig.map && !Safety.disabled(Safety.Feature.MAP);
	}

	/** @param size of a room, and where the first one is, as {@link RoomState} has found them */
	static void look(byte[] colors, List<MapDecoration> markers, int size, int x, int y) {
		room = size;
		startX = x;
		startY = y;
		List<Part> parts = new ArrayList<>(), edges = new ArrayList<>();
		List<Sign> signs = new ArrayList<>();
		int gap = RoomState.BETWEEN, step = room + gap;
		boolean[] seen = new boolean[ROOMS * ROOMS];
		for (int at = 0; at < ROOMS * ROOMS; at++) {
			int column = at % ROOMS, row = at / ROOMS, color = RoomState.corner(colors, column, row);
			if (color == 0) continue;
			int left = startX + column * step, top = startY + row * step;
			boolean right = RoomState.joined(colors, column, row, 1, 0, color), below = RoomState.joined(colors, column, row, 0, 1, color);
			boolean leftOpen = column > 0 && RoomState.joined(colors, column - 1, row, 1, 0, color), topOpen = row > 0 && RoomState.joined(colors, column, row - 1, 0, 1, color);
			int fill = fill(color);
			parts.add(new Part(left, top, left + room, top + room, fill));
			if (right) parts.add(new Part(left + room, top, left + step, top + room, fill));
			else door(parts, colors, left + room, top, true);
			if (below) parts.add(new Part(left, top + room, left + room, top + step, fill));
			else door(parts, colors, left, top + room, false);
			boolean square = right && below && RoomState.joined(colors, column + 1, row, 0, 1, color) && RoomState.joined(colors, column, row + 1, 1, 0, color);
			if (square) parts.add(new Part(left + room, top + room, left + step, top + step, fill));
			// the outline, which goes on over the spaces inside a room
			boolean above = topOpen && right && RoomState.joined(colors, column + 1, row - 1, 0, 1, color);
			boolean beside = leftOpen && below && RoomState.joined(colors, column - 1, row + 1, 1, 0, color);
			if (!topOpen) edges.add(new Part(left, top, left + room, top, EDGE));
			if (!below) edges.add(new Part(left, top + room, left + room, top + room, EDGE));
			if (!leftOpen) edges.add(new Part(left, top, left, top + room, EDGE));
			if (!right) edges.add(new Part(left + room, top, left + room, top + room, EDGE));
			if (right && !above) edges.add(new Part(left + room, top, left + step, top, EDGE));
			if (right && !square) edges.add(new Part(left + room, top + room, left + step, top + room, EDGE));
			if (below && !beside) edges.add(new Part(left, top + room, left, top + step, EDGE));
			if (below && !square) edges.add(new Part(left + room, top + room, left + room, top + step, EDGE));
			if (!seen[at]) sign(signs, colors, column, row, color, seen);
		}
		Radar.parts = parts;
		Radar.edges = edges;
		Radar.signs = signs;
		Radar.markers = markers;
	}

	/** The colours of the map's rooms, made to look like CS2's maps. */
	private static int fill(int color) {
		return switch (color) {
			case RoomState.ENTRANCE -> 0xFF3F7A45;
			case RoomState.NORMAL -> 0xFF59616A;
			case RoomState.BLOOD -> 0xFF8F2626;
			case RoomState.MINIBOSS -> 0xFFA08A2E;
			case RoomState.PUZZLE_ROOM -> 0xFF6B4596;
			case RoomState.TRAP -> 0xFFA35A22;
			case RoomState.FAIRY -> 0xFFA85C8C;
			case UNKNOWN_ROOM -> 0xFF2B2F34;
			case BLACK -> 0xFF0C0C0C;
			default -> 0xFF43484E;
		};
	}

	/** What is drawn between two rooms that are not one. */
	private static void door(List<Part> parts, byte[] colors, int x, int y, boolean right) {
		int first = -1, last = -1, color = 0;
		for (int i = 0; i < room; i++) {
			int pixel = right ? RoomState.pixel(colors, x + 1, y + i) : RoomState.pixel(colors, x + i, y + 1);
			if (pixel == 0) continue;
			if (first < 0) first = i;
			last = i;
			color = pixel;
		}
		if (first < 0) return;
		int fill = fill(color), gap = RoomState.BETWEEN;
		parts.add(right ? new Part(x, y + first, x + gap, y + last + 1, fill) : new Part(x + first, y, x + last + 1, y + gap, fill));
	}

	/** The mark of a room, in its middle; marks reach into the space between two squares of the room. */
	private static void sign(List<Sign> signs, byte[] colors, int column, int row, int color, boolean[] seen) {
		int step = room + RoomState.BETWEEN;
		int[] count = new int[Mark.values().length];
		float[] x = new float[count.length], y = new float[count.length];
		for (int at : RoomState.squares(colors, column, row, color)) {
			seen[at] = true;
			int c = at % ROOMS, r = at / ROOMS, left = startX + c * step, top = startY + r * step;
			int wide = RoomState.joined(colors, c, r, 1, 0, color) ? step : room, tall = RoomState.joined(colors, c, r, 0, 1, color) ? step : room;
			for (int j = top; j < top + tall; j++) for (int i = left; i < left + wide; i++) {
				if (i >= left + room && j >= top + room) continue;
				int pixel = RoomState.pixel(colors, i, j);
				Mark mark = pixel == color ? null : pixel == RoomState.WHITE_MARK ? Mark.WHITE : pixel == RoomState.GREEN_MARK ? Mark.GREEN : pixel == RoomState.RED_MARK ? Mark.RED : pixel == BLACK ? Mark.UNKNOWN : null;
				if (mark == null) continue;
				count[mark.ordinal()]++;
				x[mark.ordinal()] += i + 0.5F;
				y[mark.ordinal()] += j + 0.5F;
			}
		}
		int most = 0;
		for (int i = 1; i < count.length; i++) if (count[i] > count[most]) most = i;
		if (count[most] >= LEAST_MARK) signs.add(new Sign(x[most] / count[most], y[most] / count[most], Mark.values()[most]));
	}

	static void draw(GuiGraphicsExtractor graphics) {
		List<MapDecoration> markers = Radar.markers;
		LocalPlayer player = Minecraft.getInstance().player;
		if (markers == null || player == null) return;
		float scale = GameHud.px(PANEL) / (float) SIZE;
		int left = GameHud.px(MARGIN), top = left;
		panel(graphics);
		for (Part part : parts) {
			graphics.fill(left + Math.round(part.left * scale), top + Math.round(part.top * scale), left + Math.round(part.right * scale), top + Math.round(part.bottom * scale), part.color);
		}
		int thick = Math.max(1, GameHud.px(1.5F));
		for (Part edge : edges) {
			int x = left + Math.round(edge.left * scale), y = top + Math.round(edge.top * scale);
			boolean flat = edge.top == edge.bottom;
			graphics.fill(x, y, flat ? left + Math.round(edge.right * scale) + thick : x + thick, flat ? y + thick : top + Math.round(edge.bottom * scale) + thick, edge.color);
		}
		for (Sign sign : signs) {
			int x = left + Math.round(sign.x * scale), y = top + Math.round(sign.y * scale);
			switch (sign.mark) {
				case WHITE -> GameHud.picture("solved", x + GameHud.px(10F), y, 18F, WHITE, false);
				case GREEN -> GameHud.picture("solved", x + GameHud.px(10F), y, 18F, GREEN, false);
				case RED -> GameHud.picture("failed", x + GameHud.px(10F), y, 20F, RED, false);
				case UNKNOWN -> GameHud.text("?", x - GameHud.textWidth("?", 22F) / 2, y + GameHud.px(8F), 22F, 0xFFA0A6AC);
			}
		}
		graphics.nextStratum();
		players(graphics, markers, player, left, top, scale);
	}

	/** What everything is drawn on. */
	static void panel(GuiGraphicsExtractor graphics) {
		int left = GameHud.px(MARGIN), top = left, size = GameHud.px(PANEL), line = Math.max(1, GameHud.px(1F));
		graphics.fill(left, top, left + size, top + size, BACK);
		graphics.fill(left, top, left + size, top + line, BORDER);
		graphics.fill(left, top + size - line, left + size, top + size, BORDER);
		graphics.fill(left, top, left + line, top + size, BORDER);
		graphics.fill(left + size - line, top, left + size, top + size, BORDER);
	}

	/** Some rooms, to place the map outside of a run. */
	static void sample(GuiGraphicsExtractor graphics) {
		int left = GameHud.px(MARGIN), size = GameHud.px(PANEL), line = Math.max(1, GameHud.px(1F)), cell = size / 6, room = cell * 4 / 5;
		graphics.fill(left, left, left + size, left + size, BORDER);
		graphics.fill(left + line, left + line, left + size - line, left + size - line, 0xFF1E2328);
		int[][] rooms = {{1, 0, 0xFF3C7A3C}, {1, 1, 0xFF7A5A3C}, {2, 1, 0xFF7A5A3C}, {2, 2, 0xFF7A5A3C}, {3, 2, 0xFF8C3CA0}, {4, 2, 0xFF7A5A3C}, {4, 3, 0xFF7A5A3C}, {2, 3, 0xFFB43C3C}, {4, 4, 0xFFC8B43C}, {0, 1, 0xFF7A5A3C}};
		for (int[] one : rooms) {
			int x = left + cell / 2 + one[0] * cell, y = left + cell / 2 + one[1] * cell;
			graphics.fill(x, y, x + room, y + room, one[2]);
		}
		GameHud.picture("solved", left + cell / 2 + cell + room / 2 + GameHud.px(10F), left + cell / 2 + cell + room / 2, 18F, GREEN, false);
		player(graphics, left + cell / 2F + 2.4F * cell, left + cell / 2F + 1.4F * cell, 40F, null, OWN_DOT);
	}

	private static void players(GuiGraphicsExtractor graphics, List<MapDecoration> markers, LocalPlayer player, int left, int top, float scale) {
		long now = System.nanoTime();
		float share = 1F - (float) Math.exp(-FOLLOW * Math.min(0.25F, (now - lastFrame) / 1e9F));
		lastFrame = now;
		List<MapDecoration> others = new ArrayList<>();
		for (MapDecoration marker : markers) if (!marker.type().equals(MapDecorationTypes.FRAME)) others.add(marker);
		List<DungeonTexts.Mate> mates = DungeonTexts.team().stream().filter(mate -> !mate.self() && !mate.dead()).toList();
		boolean known = mates.size() == others.size(); // the markers come in the order of the player list
		while (places.size() > others.size()) places.removeLast();
		for (int i = 0; i < others.size(); i++) {
			MapDecoration marker = others.get(i);
			float x = (marker.x() + SIZE) / 2F, y = (marker.y() + SIZE) / 2F, turn = marker.rot() * 360F / 16F;
			boolean fresh = i == places.size();
			if (fresh) places.add(new Place());
			Place place = places.get(i);
			if (fresh || Math.abs(x - place.x) + Math.abs(y - place.y) > JUMP) {
				place.x = x;
				place.y = y;
				place.turn = turn;
			}
			place.x += (x - place.x) * share;
			place.y += (y - place.y) * share;
			place.turn += Mth.wrapDegrees(turn - place.turn) * share;
			player(graphics, left + place.x * scale, top + place.y * scale, place.turn, known ? mates.get(i) : null, DOT);
		}
		int step = room + RoomState.BETWEEN;
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float x = startX + (float) (Mth.lerp(partial, player.xo, player.getX()) - RoomState.WORLD_START) / RoomState.BLOCKS * step;
		float y = startY + (float) (Mth.lerp(partial, player.zo, player.getZ()) - RoomState.WORLD_START) / RoomState.BLOCKS * step;
		own(graphics, left + Math.clamp(x, 0F, SIZE) * scale, top + Math.clamp(y, 0F, SIZE) * scale, player.getViewYRot(partial));
	}

	/** The player themself. */
	static void own(GuiGraphicsExtractor graphics, float x, float y, float turn) {
		DungeonTexts.Mate own = null;
		for (DungeonTexts.Mate mate : DungeonTexts.team()) if (mate.self()) own = mate;
		player(graphics, x, y, turn, own, OWN_DOT);
	}

	/**
	 * The face in the colour of the class, as in the bar at the top, with the arrow of CS2's dot in front.
	 * @param turn as the game counts it: 0 is south, which is down here
	 * @param mate null when it is not known who this is: only a dot then
	 */
	private static void player(GuiGraphicsExtractor graphics, float x, float y, float turn, DungeonTexts.@Nullable Mate mate, float size) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().pushMatrix();
		graphics.pose().rotate((float) Math.toRadians(turn + 180F));
		int away = -GameHud.px(size * (mate == null ? 0.75F : 0.75F + 0.17F * Math.abs((float) Math.sin(Math.toRadians(2F * turn))))); // the corners of the face are farther out
		GameHud.picture("map_arrow", GameHud.px(size * 0.65F), away, size * 1.3F, 0xFF000000, false);
		GameHud.picture("map_arrow", GameHud.px(size * 0.5F), away, size, WHITE, false);
		graphics.pose().popMatrix();
		int edge = size == OWN_DOT ? WHITE : 0xFF000000;
		if (mate == null) {
			GameHud.picture("map_dot", GameHud.px(size + 3F) / 2, 0, size + 3F, edge, false);
			GameHud.picture("map_dot", GameHud.px(size) / 2, 0, size, WHITE, false);
		} else {
			int wide = GameHud.px(size), from = -wide / 2, line = Math.max(1, GameHud.px(1F)), frame = Math.max(1, GameHud.px(FRAME));
			graphics.fill(from - line, from - line, from + wide + line, from + wide + line, edge);
			graphics.fill(from, from, from + wide, from + wide, TeamBar.classColor(mate.letter()));
			PlayerFaceExtractor.extractRenderState(graphics, mate.info().getSkin().body().texturePath(), from + frame, from + frame, wide - 2 * frame, true, false, WHITE);
		}
		graphics.pose().popMatrix();
	}
}
