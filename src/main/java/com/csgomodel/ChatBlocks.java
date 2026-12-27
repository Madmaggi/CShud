package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The announcements in the chat: what the server puts in the middle with spaces, and what stands between two lines of
 * signs. Each gets one box, and its texts are in the middle of it: the server counts with the width of the game's own
 * letters. Only where they are drawn; the lines and their texts stay as they are.
 */
final class ChatBlocks {
	/**
	 * @param start where the text starts in place of the spaces in front, or -1: as it is
	 * @param right how far the box reaches, the same for the whole block; 0: nowhere
	 * @param rule a line of signs, which keeps the game's letters and so the width that the server gave it
	 */
	record Place(int start, int right, boolean rule) {}

	private record Row(FormattedCharSequence text, int time, int spaces, int indent, boolean blank, boolean rule, int gameMiddle, int width) {
		boolean centred() {
			return !blank && !rule && spaces >= LEAST_SPACES;
		}
	}

	/** Fewer spaces in front are only an indent. */
	private static final int LEAST_SPACES = 5;
	private static final int LEAST_RULE = 8;
	private static final String RULES = "\u25AC-=_\u2500\u2501\u2014";
	/** Ticks between two lines of one announcement, and the most lines between two rules. */
	private static final int TOGETHER = 20, MOST_BETWEEN = 25;
	/** Whole spaces do not hit the middle: a text that is off by no more than this belongs there. */
	private static final int NEARLY = 24;
	private static final FontDescription SPACE = new FontDescription.Resource(Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "space"));
	/** Its glyphs are 1, 2, 4 and so on wide. */
	private static final int FIRST_SPACE = 0xE000, WIDEST_SPACE = 8;

	private static Map<FormattedCharSequence, Place> places = Map.of();
	private static @Nullable FormattedCharSequence newest, oldest;
	private static @Nullable FontDescription font;
	private static int size, widest;

	private ChatBlocks() {}

	/**
	 * @param lines the newest first
	 * @param most the width of the chat
	 * @param look the letters that other lines are drawn with
	 */
	static Map<FormattedCharSequence, Place> of(List<GuiMessage.Line> lines, int most, FontDescription letters, UnaryOperator<FormattedCharSequence> look) {
		if (lines.isEmpty()) return Map.of();
		FormattedCharSequence first = lines.getFirst().content(), last = lines.getLast().content();
		if (first == newest && last == oldest && size == lines.size() && widest == most && letters.equals(font)) return places;
		List<Row> rows = new ArrayList<>();
		for (GuiMessage.Line line : lines.reversed()) rows.add(row(line, look));
		Map<FormattedCharSequence, Place> found = new IdentityHashMap<>();
		for (int from = 0, to; from < rows.size(); from = to) {
			to = from + 1;
			while (to < rows.size() && Math.abs(rows.get(to).time - rows.get(to - 1).time) <= TOGETHER) to++;
			burst(rows.subList(from, to), most, found);
		}
		for (Row row : rows) if (row.blank) found.putIfAbsent(row.text, new Place(-1, 0, false)); // nothing to put a strip behind
		places = found;
		newest = first;
		oldest = last;
		size = lines.size();
		widest = most;
		font = letters;
		return places;
	}

	private static Row row(GuiMessage.Line line, UnaryOperator<FormattedCharSequence> look) {
		StringBuilder text = new StringBuilder();
		line.content().accept((position, style, letter) -> {
			text.appendCodePoint(letter);
			return true;
		});
		String plain = text.toString().strip();
		int spaces = 0;
		while (spaces < text.length() && text.charAt(spaces) == ' ') spaces++;
		boolean rule = plain.length() >= LEAST_RULE && plain.chars().allMatch(letter -> RULES.indexOf(letter) >= 0);
		Font game = Minecraft.getInstance().font;
		int whole = game.width(line.content()), inside = game.width(from(line.content(), spaces));
		return new Row(line.content(), line.addedTime(), spaces, whole - inside, plain.isEmpty(), rule, whole - inside / 2, rule ? whole : game.width(from(look.apply(line.content()), spaces)));
	}

	/** Lines that came together. */
	private static void burst(List<Row> rows, int most, Map<FormattedCharSequence, Place> found) {
		boolean[] member = new boolean[rows.size()];
		int open = -1;
		for (int i = 0; i < rows.size(); i++) {
			member[i] |= rows.get(i).rule || rows.get(i).centred();
			if (!rows.get(i).rule) continue;
			if (open < 0 || i - open > MOST_BETWEEN) {
				open = i;
				continue;
			}
			for (int between = open; between < i; between++) member[between] = true;
			open = -1;
		}
		int from = -1, last = -1;
		for (int i = 0; i <= rows.size(); i++) {
			if (i < rows.size() && member[i]) {
				if (from < 0) from = i;
				last = i;
			} else if (from >= 0 && (i == rows.size() || !rows.get(i).blank)) { // empty lines only count between two others
				block(rows.subList(from, last + 1), most, found);
				from = -1;
			}
		}
	}

	private static void block(List<Row> rows, int most, Map<FormattedCharSequence, Place> found) {
		int rule = 0, sum = 0, centred = 0;
		for (Row row : rows) {
			if (row.rule) rule = Math.max(rule, row.width);
			if (!row.centred()) continue;
			sum += row.gameMiddle;
			centred++;
		}
		int middle = rule > 0 ? rule / 2 : centred > 0 ? sum / centred : 0;
		int[] starts = new int[rows.size()];
		int right = Math.max(rule, centred > 0 ? 2 * middle : 0);
		for (int i = 0; i < starts.length; i++) {
			Row row = rows.get(i);
			starts[i] = row.centred() ? Math.max(0, (Math.abs(row.gameMiddle - middle) <= NEARLY ? middle : row.gameMiddle) - row.width / 2) : -1;
			if (!row.rule && !row.blank) right = Math.max(right, row.width + (row.centred() ? starts[i] : row.indent));
		}
		for (int i = 0; i < starts.length; i++) found.put(rows.get(i).text, new Place(starts[i], Math.min(right, most), rows.get(i).rule));
	}

	/** Without the first letters. */
	private static FormattedCharSequence from(FormattedCharSequence text, int skipped) {
		return sink -> {
			int[] seen = {0};
			return text.accept((position, style, letter) -> seen[0]++ < skipped || sink.accept(position, style, letter));
		};
	}

	/** With this many pixels in place of the spaces in front. */
	static FormattedCharSequence startingAt(FormattedCharSequence text, int start) {
		return sink -> {
			int left = start;
			for (int power = WIDEST_SPACE; power >= 0; power--) {
				for (; left >= 1 << power; left -= 1 << power) if (!sink.accept(0, Style.EMPTY.withFont(SPACE), FIRST_SPACE + power)) return false;
			}
			boolean[] started = {false};
			return text.accept((position, style, letter) -> {
				started[0] |= letter != ' ';
				return !started[0] || sink.accept(position, style, letter);
			});
		};
	}
}
