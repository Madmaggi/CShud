package com.csgomodel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The arms and the weapon sway a little with the steps, as in CS2, where the view itself stays still. It has nothing to
 * do with the game's "View Bobbing": that goes on moving the view if the user has it on, but not these arms. Only
 * drawing: the camera and the crosshair are not touched. CS2 computes its sway in its code, so these numbers are made
 * to look like it.
 */
public final class Sway {
	/** Seconds from one side to the other and back at full speed: two steps. */
	private static final float CYCLE = 0.95F;
	/** In blocks at the hands, at full speed: to each side, up and down, and how much lower they are held. */
	private static final float SIDE = 0.011F, UP = 0.006F, LOWER = 0.006F;
	/** Degrees to each side. */
	private static final float ROLL = 0.7F;
	/** What the game's own measure of walking ends at: it is reached by walking, and being faster does not shake more. */
	private static final float FULL = 0.1F;
	/** Of the cycle's speed, when hardly moving. */
	private static final float SLOWEST = 0.5F;
	private static final float LONGEST_FRAME = 0.1F;

	private static float phase, lastNow;
	/** What the game is about to bob, and how it was before. */
	private static @Nullable PoseStack bobbed;
	private static PoseStack.@Nullable Pose still;

	private Sway() {}

	/** The game bobs this now, the world or the hands. */
	public static void beforeBobbing(PoseStack poseStack) {
		bobbed = poseStack;
		still = poseStack.last().copy();
	}

	/** Without the game's bobbing, if it did that to this one. */
	static void undoBobbing(PoseStack poseStack) {
		if (poseStack == bobbed && still != null) poseStack.last().set(still);
		bobbed = null;
		still = null;
	}

	/** @param now in seconds */
	static void apply(LocalPlayer player, float partialTick, float now, PoseStack poseStack) {
		float strength = Mth.clamp(player.avatarState().getInterpolatedBob(partialTick) / FULL, 0F, 1F);
		float passed = Mth.clamp(now - lastNow, 0F, LONGEST_FRAME);
		lastNow = now;
		if (strength < 0.01F) { // too little to see
			phase = 0F; // the next walk begins in the middle
			return;
		}
		phase = (phase + passed / CYCLE * Mth.lerp(strength, SLOWEST, 1F)) % 1F;
		float side = (float) Math.sin(phase * 2D * Math.PI), up = (float) Math.sin(phase * 4D * Math.PI);
		poseStack.translate(side * SIDE * strength, (up * UP - LOWER) * strength, 0F);
		poseStack.mulPose(Axis.ZP.rotationDegrees(-side * ROLL * strength));
	}
}
