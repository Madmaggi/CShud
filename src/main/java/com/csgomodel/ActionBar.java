package com.csgomodel;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Health, mana and the secrets of the room out of the text SkyBlock keeps sending for above the hotbar. Read as it arrives (ClientPacketListenerMixin),
 * because other mods take these parts out of it before it is shown. The text itself is left alone.
 */
public final class ActionBar {
	record Amount(long now, long most) {
		float share() {
			return most <= 0 ? 0F : Math.clamp((float) now / most, 0F, 1F);
		}
	}

	/** The second sign of each is Hypixel's own, used with its resource pack. */
	private static final Pattern HEALTH = Pattern.compile("([\\d,]+)/([\\d,]+)\\s*(?:[\\u2764\\uE010]|HP\\b|Health\\b)", Pattern.CASE_INSENSITIVE);
	private static final Pattern MANA = Pattern.compile("([\\d,]+)/([\\d,]+)\\s*(?:[\\u270E\\uE003]|Mana\\b)", Pattern.CASE_INSENSITIVE);
	private static final Pattern SECRETS = Pattern.compile("(\\d+)/(\\d+)\\s*Secrets?\\b", Pattern.CASE_INSENSITIVE);
	/** The text comes about every second; for a moment it can also say something else in place of one of them. */
	private static final long VALID_NANOS = 10_000_000_000L;

	private static @Nullable Amount health;
	private static @Nullable Amount mana;
	private static @Nullable Amount secrets;
	private static long healthRead;
	private static long manaRead;
	private static long secretsRead;

	private ActionBar() {}

	/** May be called from the network thread as well, where the game only passes the packet on. */
	public static void read(Component text) {
		if (!Minecraft.getInstance().isSameThread() || Safety.disabled(Safety.Feature.HUD)) return;
		try {
			String plain = ChatFormatting.stripFormatting(text.getString());
			Amount found = find(SECRETS, plain);
			if (found != null) {
				secrets = found;
				secretsRead = System.nanoTime();
			}
			boolean secretsMissing = found == null;
			found = find(HEALTH, plain);
			if (found != null) {
				if (secretsMissing) secrets = null; // the usual text without them: a room that has none
				health = found;
				healthRead = System.nanoTime();
			}
			found = find(MANA, plain);
			if (found != null) {
				mana = found;
				manaRead = System.nanoTime();
			}
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
		}
	}

	private static @Nullable Amount find(Pattern pattern, String text) {
		Matcher matcher = pattern.matcher(text);
		return matcher.find() ? new Amount(number(matcher.group(1)), number(matcher.group(2))) : null;
	}

	private static long number(String text) {
		String digits = text.replace(",", "");
		return digits.isEmpty() || digits.length() > 18 ? 0 : Long.parseLong(digits);
	}

	/** Null if nothing was read lately. */
	static @Nullable Amount health() {
		return System.nanoTime() - healthRead < VALID_NANOS ? health : null;
	}

	static @Nullable Amount secrets() {
		return System.nanoTime() - secretsRead < VALID_NANOS ? secrets : null;
	}

	static @Nullable Amount mana() {
		return System.nanoTime() - manaRead < VALID_NANOS ? mana : null;
	}
}
