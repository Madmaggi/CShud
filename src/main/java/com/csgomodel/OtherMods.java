package com.csgomodel;

import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * What other dungeon mods in this game already know about the mimic. Some of them tell it to each other without the chat.
 * It is only read: nothing of theirs is changed and nothing is sent. A mod that is not there, or whose insides have
 * changed, is left out, and the chat and the own eyes remain.
 */
final class OtherMods {
	private interface Known {
		boolean mimicKilled() throws ReflectiveOperationException;
	}

	private static final class Source {
		private final String mod;
		private final Known known;
		/** Whether it has said no in this run: before that its yes may still be of the last one. */
		private boolean fresh;

		private Source(String mod, Known known) {
			this.mod = mod;
			this.known = known;
		}
	}

	private static List<Source> sources;

	private OtherMods() {}

	/** Not before the first dungeon, when all mods have long been started. */
	private static List<Source> sources() {
		if (sources == null) {
			sources = new ArrayList<>();
			add("odin", () -> getter("com.odtheking.odin.utils.skyblock.dungeon.DungeonUtils"));
			add("noammaddons", () -> getter("com.github.noamm9.utils.dungeons.map.handlers.ScoreTracker"));
			add("skyblocker", () -> field("de.hysky.skyblocker.skyblock.dungeon.DungeonScore"));
		}
		return sources;
	}

	private interface Finder {
		Known find() throws ReflectiveOperationException;
	}

	private static void add(String mod, Finder finder) {
		if (!FabricLoader.getInstance().isModLoaded(mod)) return;
		try {
			sources.add(new Source(mod, finder.find()));
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			leaveOut(mod, e);
		}
	}

	private static Known getter(String name) throws ReflectiveOperationException {
		Class<?> type = Class.forName(name);
		Object instance = type.getField("INSTANCE").get(null);
		Method method = type.getMethod("getMimicKilled");
		return () -> (boolean) method.invoke(instance);
	}

	private static Known field(String name) throws ReflectiveOperationException {
		Field field = Class.forName(name).getDeclaredField("mimicKilled");
		field.setAccessible(true);
		return () -> field.getBoolean(null);
	}

	private static void leaveOut(String mod, Throwable e) {
		CsgoModelClient.LOGGER.warn("[cshud] what {} knows about the mimic cannot be read, going on without it", mod, e);
	}

	static void newRun() {
		if (sources != null) for (Source source : sources) source.fresh = false;
	}

	/** Which of them has come to know in this run that the mimic is dead; null: none. */
	static @Nullable String mimicKilled() {
		String killed = null;
		for (Source source : List.copyOf(sources())) {
			try {
				boolean says = source.known.mimicKilled();
				if (!says) source.fresh = true;
				if (says && source.fresh && killed == null) killed = source.mod;
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				sources.remove(source);
				leaveOut(source.mod, e);
			}
		}
		return killed;
	}

	/** For /cshud status. */
	static String details() {
		if (sources == null) return "not looked for yet";
		return sources.isEmpty() ? "none" : String.join(", ", sources.stream().map(source -> source.mod).toList());
	}
}
