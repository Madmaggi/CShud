package com.csgomodel;

import java.util.EnumSet;
import java.util.Set;

/** A feature that throws is switched off until the game is restarted (logged once), and vanilla takes over. */
public final class Safety {
	public enum Feature { ASSETS, THIRD_PERSON, FIRST_PERSON, SOUND, HUD, ROOM, MAP, CHECK, START, DEATH, COLOURS, TEAM, SETTINGS, SCOPE, ARROWS, TRACER }

	private static final Set<Feature> DISABLED = EnumSet.noneOf(Feature.class);

	private Safety() {}

	public static synchronized boolean disabled(Feature feature) {
		return DISABLED.contains(feature);
	}

	/** What stopped it is gone, as after reading the models again. */
	static synchronized void again(Feature feature) {
		DISABLED.remove(feature);
	}

	public static synchronized void fail(Feature feature, Throwable t) {
		if (DISABLED.add(feature)) CsgoModelClient.LOGGER.error("[cshud] {} failed and was disabled (vanilla is used instead)", feature, t);
	}
}
