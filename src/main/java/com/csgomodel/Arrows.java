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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A gun shoots no arrows: those of the own player are neither seen nor heard while the bow looks like one of CS2's guns. Only
 * what is drawn and played here; the arrows fly and hit as ever. Those of anyone else, the enemies too, stay. So does the
 * sound that tells of a hit.
 */
public final class Arrows {
	/** An arrow is first seen up to this far on its way (blocks), and flies about where its shooter looks (cosine), from about the eyes. */
	private static final double FIRST_SEEN = 14D, BACK = 3D, AHEAD = 0.75D, ASIDE = 2.5D;
	/** The view is where it was when the server took the shot, this many ticks ago at most. */
	private static final int SEEN_TICKS = 12;
	/** Its speed may come after the arrow itself; until then it is not known whose it is. */
	private static final int UNKNOWN_TICKS = 5;
	private static final double STANDING = 0.1D, UNKNOWN_NEAR = 6D;
	/** The button was held or clicked this many ticks ago at most. */
	private static final int SHOT_TICKS = 25;
	/** Whoever the server names as the shooter is about this near, or it is a wrong number. */
	private static final double OWNER_NEAR = 16D;
	/** The bow is heard this near to the own player. */
	private static final double BOW_NEAR = 3D;
	/** How far from the way of an arrow its hit is heard, and how many ticks it may be behind or ahead of the server's. */
	private static final double BESIDE = 2D, BEHIND = 2D, BEFORE = 3D;
	/** The arrow may come when another item is in the hand already, and be gone when its hit is heard. */
	private static final int SWITCH_TICKS = 10, GONE_TICKS = 10;

	private record Eye(Vec3 place, Vec3 look) {}

	/** An arrow of which it is not known yet whose it is. */
	private record Unknown(Vec3 from, int since) {}

	private record Way(Vec3 from, Vec3 to, int gone) {}

	private static final Set<AbstractArrow> own = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Deque<Way> gone = new ArrayDeque<>();
	private static final Map<AbstractArrow, Unknown> unknown = new IdentityHashMap<>();
	private static final Deque<Eye> eyes = new ArrayDeque<>();
	private static int ticks, gunHeld = -SWITCH_TICKS, buttonHeld = -SHOT_TICKS;

	private Arrows() {}

	static void register() {
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow && !(entity instanceof ThrownTrident)) guarded(() -> {
				if (Minecraft.getInstance().player == null || !isOn() || ticks - gunHeld > SWITCH_TICKS) return;
				unknown.put(arrow, new Unknown(arrow.position(), ticks));
				isOwn(arrow);
			});
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (!(entity instanceof AbstractArrow arrow)) return;
			unknown.remove(arrow);
			if (own.remove(arrow)) gone.add(way(arrow));
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> guarded(() -> {
			ticks++;
			LocalPlayer player = minecraft.player;
			if (minecraft.level == null || player == null) {
				own.clear();
				unknown.clear();
				eyes.clear();
				return;
			}
			eyes.addFirst(new Eye(player.getEyePosition(), player.getLookAngle()));
			if (eyes.size() > SEEN_TICKS) eyes.removeLast();
			if (minecraft.options.keyUse.isDown() || minecraft.options.keyAttack.isDown() || player.isUsingItem() || AttackReader.hasClicked(player)) buttonHeld = ticks;
			while (!gone.isEmpty() && ticks - gone.peek().gone > GONE_TICKS) gone.remove();
			if (holdsGun(player)) gunHeld = ticks;
			for (AbstractArrow arrow : List.copyOf(unknown.keySet())) isOwn(arrow);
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

	/**
	 * Whose it is, as soon as that can be told. Of the many arrows of one shot of the Terminator, Hypixel names the shooter
	 * of one or so; for the others it sends their own number, and their speed a little later. Those are told by their way:
	 * from the own eyes to where they look.
	 */
	private static boolean isOwn(AbstractArrow arrow) {
		if (own.contains(arrow)) return true;
		Unknown first = unknown.get(arrow);
		LocalPlayer player = Minecraft.getInstance().player;
		if (first == null || player == null) return false;
		Entity owner = arrow.getOwner();
		if (owner == player) return decide(arrow, true);
		if (owner != null && owner.position().distanceToSqr(first.from) < OWNER_NEAR * OWNER_NEAR) return decide(arrow, false);
		if (ticks - buttonHeld > SHOT_TICKS) return decide(arrow, false);
		Vec3 flight = arrow.getDeltaMovement();
		if (flight.lengthSqr() < STANDING * STANDING) flight = arrow.position().subtract(first.from);
		if (flight.lengthSqr() < STANDING * STANDING) {
			if (ticks - first.since > UNKNOWN_TICKS) return decide(arrow, false);
			return player.getEyePosition().distanceToSqr(first.from) < UNKNOWN_NEAR * UNKNOWN_NEAR;
		}
		flight = flight.normalize();
		double nearest = Double.MAX_VALUE;
		for (Eye eye : eyes) nearest = Math.min(nearest, aside(eye.place, eye.look, first.from, flight));
		nearest = Math.min(nearest, aside(player.getEyePosition(), player.getLookAngle(), first.from, flight));
		if (nearest > ASIDE) return decide(arrow, false);
		// someone who shoots the same way from nearer to it; many enemies are players too, but look elsewhere
		for (AbstractClientPlayer other : Minecraft.getInstance().level.players()) {
			if (other != player && aside(other.getEyePosition(), other.getLookAngle(), first.from, flight) < nearest) return decide(arrow, false);
		}
		return decide(arrow, true);
	}

	/** How far from the eyes the way of an arrow began, or the largest number if it cannot have begun there. */
	private static double aside(Vec3 eye, Vec3 look, Vec3 arrow, Vec3 flight) {
		Vec3 between = arrow.subtract(eye);
		double along = between.dot(flight);
		if (along < -BACK || along > FIRST_SEEN || look.dot(flight) < AHEAD) return Double.MAX_VALUE;
		return between.subtract(flight.scale(along)).length();
	}

	private static boolean decide(AbstractArrow arrow, boolean mine) {
		unknown.remove(arrow);
		if (mine) own.add(arrow);
		return mine;
	}

	private static boolean isNearest(LocalPlayer player, Vec3 place) {
		double distance = player.distanceToSqr(place);
		for (AbstractClientPlayer other : Minecraft.getInstance().level.players()) if (other != player && other.distanceToSqr(place) <= distance) return false;
		return true;
	}

	/** Neither drawn nor with a trail behind it. */
	public static boolean isHidden(Entity entity) {
		return entity instanceof AbstractArrow arrow && isOn() && isOwn(arrow);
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
