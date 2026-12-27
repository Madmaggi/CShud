package com.csgomodel;

import org.jspecify.annotations.Nullable;

/** How CS2 flips the butterfly knife around the hand while it is looked at, for the sounds of that. */
final class Spin {
	/** @param back when it is flipped back (seconds) */
	record Motion(String clip, float back) {}

	private static final Motion[] MOTIONS = {new Motion("lookat01_butterfly", 2.7F), new Motion("lookat02_butterfly", 3.0F), new Motion("lookat03_butterfly", 3.4F)};

	private Spin() {}

	/** The one that uses this clip, or null. */
	static @Nullable Motion motion(@Nullable String clip) {
		for (Motion motion : MOTIONS) if (motion.clip().equals(clip)) return motion;
		return null;
	}

	static boolean isFirst(Motion motion) {
		return motion == MOTIONS[0];
	}

	static boolean isLast(Motion motion) {
		return motion == MOTIONS[MOTIONS.length - 1];
	}
}
