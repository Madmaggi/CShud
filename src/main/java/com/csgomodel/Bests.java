package com.csgomodel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The shortest time of each part of a run, for each floor, in config/cshud/bests.txt. Odin keeps such times as well,
 * also while its display is off: they are read, never written, and the shorter one of both counts.
 */
final class Bests {
	private static final String TEXT = """
			# Your best times for the parts of a run, in seconds. Written by the mod.
			# To forget one, close the game and delete its line. If Odin has a shorter one, that one counts.
			""";
	/** Odin's names without their colours, and the parts they are. The last one is the end of the fight, see below. */
	private static final Map<String, String> ODIN = Map.of("Blood Open", "BLOOD OPEN", "Blood Clear", "WATCHER", "Portal Entry", "PORTAL",
			"Maxor", "MAXOR", "Storm", "STORM", "Terminals", "TERMINALS", "Goldor", "GOLDOR", "Necron", "NECRON");
	private static final String ODINS_LAST = "Cleared";

	/** Such as "F7 PORTAL"; null until the file was read. */
	private static @Nullable Map<String, Float> own;

	private Bests() {}

	private static Path file() {
		return ModConfig.folder().resolve("bests.txt");
	}

	/** The best times of a floor before this run, in seconds, by the names of the parts. */
	static Map<String, Float> of(String floor) {
		Map<String, Float> best = odin(floor);
		own().forEach((name, seconds) -> {
			if (name.startsWith(floor + " ")) best.merge(name.substring(floor.length() + 1), seconds, Math::min);
		});
		return best;
	}

	static void done(String floor, String part, float seconds) {
		String key = floor + " " + part;
		Float before = own().get(key);
		if (before != null && before <= seconds) return;
		own().put(key, seconds);
		StringBuilder text = new StringBuilder(TEXT);
		own().forEach((name, time) -> text.append(String.format(Locale.ROOT, "%s = %.3f\n", name, time)));
		ModConfig.write("bests", text.toString());
	}

	private static Map<String, Float> own() {
		if (own != null) return own;
		own = new TreeMap<>();
		if (!Files.isRegularFile(file())) return own;
		try {
			for (String line : ModConfig.text(file()).lines().toList()) {
				int equals = line.indexOf('=');
				if (equals <= 0 || line.startsWith("#")) continue;
				try {
					float seconds = Float.parseFloat(line.substring(equals + 1).strip());
					if (seconds > 0F && Float.isFinite(seconds)) own.put(line.substring(0, equals).strip(), seconds);
				} catch (NumberFormatException e) {
					CsgoModelClient.LOGGER.warn("[cshud] bests.txt: not a time: {}", line);
				}
			}
		} catch (IOException e) {
			CsgoModelClient.LOGGER.error("[cshud] failed to read {}", file(), e);
		}
		return own;
	}

	/** Nothing of this may fail: the file is that of another mod, and may look different one day. */
	private static Map<String, Float> odin(String floor) {
		Map<String, Float> best = new HashMap<>();
		Path file = FabricLoader.getInstance().getConfigDir().resolve("odin").resolve("odin-config.json");
		if (!Files.isRegularFile(file)) return best;
		try {
			JsonArray modules = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
			for (JsonElement module : modules) {
				JsonObject splits = module.getAsJsonObject();
				if (!splits.has("name") || !splits.get("name").getAsString().equals("Splits")) continue;
				JsonObject times = splits.getAsJsonObject("settings").getAsJsonObject("Dungeon" + floor);
				if (times == null) return best;
				// the whole fight on two floors, the dragons on M7; elsewhere only the end of the fight
				String last = floor.endsWith("4") || floor.endsWith("5") ? "BOSS" : floor.equals("M7") ? "DRAGONS" : null;
				for (Map.Entry<String, JsonElement> time : times.entrySet()) {
					String name = time.getKey().replaceAll("\u00a7.", "");
					float seconds = time.getValue().getAsFloat();
					String part = name.equals(ODINS_LAST) ? last : ODIN.get(name);
					if (part != null && seconds > 0F) best.put(part, seconds);
				}
			}
		} catch (IOException | RuntimeException e) {
			CsgoModelClient.LOGGER.warn("[cshud] the times of Odin could not be read: {}", e.toString());
		}
		return best;
	}
}
