package com.csgomodel;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lines of the chat by the words that matter instead of the whole sentence, so that a sign, a capital letter or some other
 * word that the server changes one day does no harm. What players write never counts: they could write anything.
 */
final class Words {
	/** Such as [BOSS] The Watcher: with what is said after it. */
	private static final Pattern SPOKEN = Pattern.compile("^\\W*(?:BOSS|NPC)]\\s*([^:]{1,40}):\\s*(.*)$", Pattern.CASE_INSENSITIVE);
	/** Party > [MVP+] Name: and the like, or a name with ranks, levels and signs around it, and what is written after it. */
	private static final Pattern TALK = Pattern.compile("^(?:(?:Party|Guild|Officer|Co-?op|Friend|From|To)\\b.*?|(?:\\[[^]]*]\\s*|[^\\w\\s\\[]\\s*)*\\w{1,16}(?:\\s*\\[[^]]*])*\\s*):\\s", Pattern.CASE_INSENSITIVE);

	private Words() {}

	/** Small letters and digits with one space between the words and around them all. */
	private static String plain(String line) {
		return " " + line.toLowerCase(Locale.ROOT).replaceAll("['\u2019]", "").replaceAll("[^a-z0-9]+", " ").strip() + " ";
	}

	private static boolean contains(String line, String... all) {
		String plain = plain(line);
		for (String words : all) if (!plain.contains(" " + words + " ")) return false;
		return true;
	}

	/** Whether a player has written this line. */
	static boolean isTalk(String line) {
		return !SPOKEN.matcher(line).find() && TALK.matcher(line).find();
	}

	/** Whether the server says all of these, in any order; small letters, without signs and apostrophes. */
	static boolean has(String line, String... all) {
		return contains(line, all) && !isTalk(line);
	}

	/** Whether it is the first thing the server says in the line, whatever signs are in front. */
	static boolean starts(String line, String words) {
		return plain(line).startsWith(" " + words + " ") && !isTalk(line);
	}

	/** What a boss or another of the server's characters says, or null when it is not this one. */
	static @Nullable String says(String line, String who) {
		Matcher matcher = SPOKEN.matcher(line);
		return matcher.find() && contains(matcher.group(1), who.toLowerCase(Locale.ROOT)) ? matcher.group(2) : null;
	}

	static boolean says(String line, String who, String... all) {
		String said = says(line, who);
		return said != null && contains(said, all);
	}

	// ---- what several parts want to know

	/** The run has started: the first is said in every one, the second only to those who are alone in their class. */
	static boolean isStart(String line) {
		return isMap(line) || has(line, "stats are doubled");
	}

	/** Mort gives the map, which is when the run starts. */
	static boolean isMap(String line) {
		return says(line, "mort", "found", "map");
	}

	/** The colour that a part of a text has, however the server has written it, or the given one. */
	static int colour(Component text, String part, int usual) {
		StringBuilder plain = new StringBuilder();
		List<Integer> colours = new ArrayList<>();
		text.visit((style, piece) -> {
			Integer colour = style.getColor() == null ? null : style.getColor().getValue();
			for (int i = 0; i < piece.length(); i++) {
				if (piece.charAt(i) == ChatFormatting.PREFIX_CODE && i + 1 < piece.length()) {
					ChatFormatting code = ChatFormatting.getByCode(piece.charAt(++i));
					Style coloured = code == null || code == ChatFormatting.RESET ? Style.EMPTY : Style.EMPTY.applyFormat(code);
					if (code == ChatFormatting.RESET || coloured.getColor() != null) colour = coloured.getColor() == null ? null : coloured.getColor().getValue();
					continue;
				}
				plain.append(piece.charAt(i));
				colours.add(colour);
			}
			return Optional.empty();
		}, Style.EMPTY);
		int at = plain.indexOf(part);
		return at < 0 || part.isEmpty() || colours.get(at) == null ? usual : 0xFF000000 | colours.get(at);
	}

	static boolean isBloodDoor(String line) {
		return has(line, "blood door", "opened");
	}

	static boolean isWatcher(String line) {
		return says(line, "watcher") != null;
	}

	/** The Watcher has nothing left. */
	static boolean isWatcherDone(String line) {
		return says(line, "watcher", "proven yourself") || says(line, "watcher", "you may pass");
	}

	/** Goldor is there, and with him the terminals of floor 7. */
	static boolean isTerminals(String line) {
		return says(line, "goldor", "trespass");
	}

	/** Storm speaks for the first time: Maxor is dead. */
	static boolean isStormBegin(String line) {
		return says(line, "storm", "pathetic", "maxor");
	}

	/** Storm is dead, and the terminals are next. */
	static boolean isStormDead(String line) {
		return says(line, "storm", "stood no chance");
	}

	/** All terminals are done. */
	static boolean isCore(String line) {
		return has(line, "core entrance", "opening");
	}

	/** The Wither King greets the team, with "You... again?" or only "Ohh?". His name is shown scrambled, so it does not count here. */
	static boolean isKing(String line) {
		Matcher matcher = SPOKEN.matcher(line);
		return matcher.find() && (contains(matcher.group(2), "you again") || plain(matcher.group(2)).equals(" ohh "));
	}

	/** The Wither King says so when a dragon has died where it counts; after any other death it comes back. */
	static boolean isDragonCounted(String line) {
		Matcher matcher = SPOKEN.matcher(line);
		return matcher.find() && (contains(matcher.group(2), "oh this one hurts") || contains(matcher.group(2), "i have more of those") || contains(matcher.group(2), "my soul is disposable"));
	}

	/** The boss of the floor is defeated. */
	static boolean isWon(String line) {
		return starts(line, "defeated");
	}

	/** Ends every run. */
	static boolean isEnd(String line) {
		return has(line, "extra stats");
	}
}
