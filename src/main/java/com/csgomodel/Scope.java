package com.csgomodel;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Looking through the scope of the AWP, as in CS2, while the use button is held: for items to which the user has given it
 * ({@link Loadout}), and only in dungeons. The button is only read, and what it does in the game goes on. The view gets narrower (never wider),
 * the camera stays where it is and turns as ever; the display makes place for the scope.
 */
public final class Scope {
	/** Degrees, as in the game's settings; the first step of the weapon in CS2 (m_nZoomFOV1). */
	private static final float FOV = 40F;
	/** Seconds, as m_flZoomTime of the weapon. */
	private static final float TIME = 0.05F;
	/** After a shot the eye leaves the scope until the next one can be fired: m_flCycleTime, 1.455 seconds. */
	private static final int BOLT_TICKS = 29;
	/** Blocks per tick from which on the lines blur. */
	private static final double MOVES = 0.02D;

	private static final AttackReader reader = new AttackReader();
	private static boolean aiming;
	private static long since;
	private static int shotAt = -BOLT_TICKS;
	/** How much the lines are blurred, 0 to 1. */
	private static float blur;

	private Scope() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (Safety.disabled(Safety.Feature.SCOPE)) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				Safety.fail(Safety.Feature.SCOPE, e);
			}
		});
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			aiming = false;
			since = 0L;
			return;
		}
		reader.update(player);
		Loadout.Choice choice = Loadout.of(player.getMainHandItem());
		boolean can = choice != null && choice.kind() == Kind.AWP && choice.scope() && CsgoModelClient.isActive() && FirstPersonModel.active() && GameHud.hasScope()
				&& minecraft.options.getCameraType().isFirstPerson() && minecraft.gui.screen() == null && !minecraft.gui.hud.isHidden()
				&& player.isAlive() && !player.isSpectator() && !player.isScoping();
		if (can && choice.left() && reader.clicked()) shotAt = player.tickCount;
		int sinceShot = player.tickCount - shotAt;
		boolean now = can && minecraft.options.keyUse.isDown() && (sinceShot < 0 || sinceShot >= BOLT_TICKS);
		blur += ((Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) > MOVES ? 1F : 0F) - blur) * 0.4F;
		if (now == aiming) return;
		aiming = now;
		since = System.nanoTime();
		Sounds.scope(now);
	}

	/** How far the eye is at the scope, 0 to 1. */
	static float share() {
		if (since == 0L || Safety.disabled(Safety.Feature.SCOPE)) return 0F;
		float done = Math.clamp((System.nanoTime() - since) / 1e9F / TIME, 0F, 1F);
		return aiming ? done : 1F - done;
	}

	/** The hands and the display are not shown. */
	public static boolean isSeen() {
		return share() > 0F;
	}

	/** @param fov what the game would use */
	public static float fov(float fov) {
		float share = share();
		return share == 0F || fov <= FOV ? fov : Mth.lerp(share, fov, FOV);
	}

	/** In place of the display. False: the display is drawn as ever. */
	public static boolean draw(GuiGraphicsExtractor graphics) {
		return isSeen() && GameHud.scope(graphics, share(), blur);
	}
}
