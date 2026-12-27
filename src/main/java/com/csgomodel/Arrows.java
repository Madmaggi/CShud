package com.csgomodel;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * A gun shoots no arrows: those of the own player are neither seen nor heard while the bow looks like one of CS2's guns. Only
 * what is drawn and played here; the arrows fly and hit as ever. Those of anyone else, the enemies too, stay. So does the
 * sound that tells of a hit.
 */
public final class Arrows {
	/** An arrow comes this near to the eyes of whoever shot it, and flies about where they look (cosine). */
	private static final double NEAR = 5D, AHEAD = 0.8D;
	/** The bow is heard this near to the own player. */
	private static final double BOW_NEAR = 3D;
	/** How far from the way of an arrow its hit is heard, and how many ticks it may be behind or ahead of the server's. */
	private static final double BESIDE = 2D, BEHIND = 2D, BEFORE = 3D;
	/** The arrow may come when another item is in the hand already, and be gone when its hit is heard. */
	private static final int SWITCH_TICKS = 10, GONE_TICKS = 10;

	private record Way(Vec3 from, Vec3 to, int gone) {}

	private static final Set<AbstractArrow> own = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Deque<Way> gone = new ArrayDeque<>();
	private static int ticks, gunHeld = -SWITCH_TICKS;

	private Arrows() {}

	static void register() {
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow && !(entity instanceof ThrownTrident)) guarded(() -> {
				if (isOwn(arrow)) own.add(arrow);
			});
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow && own.remove(arrow)) gone.add(way(arrow));
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> guarded(() -> {
			ticks++;
			if (minecraft.level == null) own.clear();
			while (!gone.isEmpty() && ticks - gone.peek().gone > GONE_TICKS) gone.remove();
			if (minecraft.player != null && holdsGun(minecraft.player)) gunHeld = ticks;
		}));
	}

	private static void guarded(Runnable work) {
		if (Safety.disabled(Safety.Feature.ARROWS)) return;
		try {
			work.run();
		} catch (Exception e) {
			Safety.fail(Safety.Feature.ARROWS, e);
		}
	}

	private static boolean isOn() {
		return ModConfig.hideArrows && !Safety.disabled(Safety.Feature.ARROWS);
	}

	private static boolean holdsGun(LocalPlayer player) {
		return isOn() && CsgoModelClient.areItemsActive() && Kind.of(player.getMainHandItem()) instanceof Kind kind && kind.gun;
	}

	/** The server usually tells who shot it. Where it does not, it is told by where the arrow appears and flies. */
	private static boolean isOwn(AbstractArrow arrow) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !holdsGun(player) && (!isOn() || ticks - gunHeld > SWITCH_TICKS)) return false;
		Entity owner = arrow.getOwner();
		if (owner != null) return owner == player;
		Vec3 flight = arrow.getDeltaMovement();
		return player.getEyePosition().distanceToSqr(arrow.position()) < NEAR * NEAR && isNearest(player, arrow.position())
				&& flight.lengthSqr() > 0.01D && flight.normalize().dot(player.getLookAngle()) > AHEAD;
	}

	private static boolean isNearest(LocalPlayer player, Vec3 place) {
		double distance = player.distanceToSqr(place);
		for (AbstractClientPlayer other : Minecraft.getInstance().level.players()) if (other != player && other.distanceToSqr(place) <= distance) return false;
		return true;
	}

	/** Neither drawn nor with a trail behind it. */
	public static boolean isHidden(Entity entity) {
		return entity instanceof AbstractArrow arrow && isOn() && own.contains(arrow);
	}

	/** The server lets a sound be heard. True if it is that of an own arrow, let go or hitting something. */
	public static boolean isSilent(double x, double y, double z, SoundEvent sound) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !isOn()) return false;
		try {
			Vec3 place = new Vec3(x, y, z);
			if (sound.location().equals(SoundEvents.ARROW_SHOOT.location())) return holdsGun(player) && player.distanceToSqr(place) < BOW_NEAR * BOW_NEAR && isNearest(player, place);
			if (!sound.location().equals(SoundEvents.ARROW_HIT.location())) return false;
			for (AbstractArrow arrow : own) if (isOn(way(arrow), place)) return true;
			for (Way way : gone) if (isOn(way, place)) return true;
		} catch (Exception e) {
			Safety.fail(Safety.Feature.ARROWS, e);
		}
		return false;
	}

	private static Way way(AbstractArrow arrow) {
		Vec3 flight = arrow.getDeltaMovement();
		return new Way(arrow.position().subtract(flight.scale(BEHIND)), arrow.position().add(flight.scale(BEFORE)), ticks);
	}

	private static boolean isOn(Way way, Vec3 place) {
		Vec3 along = way.to.subtract(way.from);
		double length = along.lengthSqr(), share = length == 0D ? 0D : Math.clamp(place.subtract(way.from).dot(along) / length, 0D, 1D);
		return way.from.add(along.scale(share)).distanceToSqr(place) < BESIDE * BESIDE;
	}
}
