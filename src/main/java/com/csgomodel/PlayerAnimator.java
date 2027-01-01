package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chooses the motion from what a player does, the own one or one of the team; each has its own. Everything is only read: position, pose, arm swing and item use.
 * The legs follow the direction of movement relative to the view; attacks move only the upper body.
 */
final class PlayerAnimator {
	/** How the arms are held. */
	enum Stance {
		KNIFE("knife"), RIFLE("rifle"), PISTOL("pistol");

		private final String suffix;

		Stance(String suffix) {
			this.suffix = suffix;
		}
	}

	/** Clockwise from forward, seen from above. */
	private static final String[] DIRECTIONS = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
	private static final float FADE = 0.15F;
	/** The time may go back by a part of a tick between two draws; only more than this is a new clock. */
	private static final float CLOCK_RESET = 0.5F;
	/** Blocks per second. */
	private static final float MOVING = 0.4F, RUNNING = 3.0F;
	/** Speeds the clips are made for (CS2: 250, 130 and 85 units per second). */
	private static final float RUN_SPEED = 6.35F, WALK_SPEED = 3.3F, CROUCH_SPEED = 2.16F;
	private static final float SPEED_SMOOTHING = 10F;
	/** In the air for less than this (stairs, a step down) is not a jump. */
	private static final float AIR_GRACE = 0.1F;
	private static final float ATTACK_FADE_IN = 0.06F, ATTACK_FADE_OUT = 0.2F, ATTACK_LENGTH = 0.55F;
	private static final String THROW = "throw_overhand_grenade", PLANT = "planting";
	/** The next grenade is in the hand before the motion ends. */
	private static final float THROW_LENGTH = 0.8F, RELEASE = 0.1F;
	private static final float RECOIL_LENGTH = 0.15F, RECOIL_DEGREES = 4F;

	/** Taking a weapon out goes over into holding it for so long. */
	private static final float DRAW_FADE = 0.25F;

	private static final float JUMP_LENGTH = 0.4F;

	/** Standing, the feet stay on the ground until the player looks this far away from them (degrees), and then step around. */
	private static final float STEP_FROM = 32F, MOST_TWIST = 65F;
	private static final float STEP_RATE = 1.3F, STEP_END = 0.85F; // of CS2's motion, which only comes to rest after that
	/** Turning faster than this (degrees per second) the feet shuffle on the spot, until it is slower than the second. */
	private static final float SHUFFLE_FROM = 130F, SHUFFLE_UNTIL = 50F;

	/** How the own body gives way when it is hit; a little more than in CS2, as it is seen from farther away. */
	private static final float FLINCH_STRENGTH = 1.6F, FLINCH_PAUSE = 0.25F;

	/** Motions of the whole body. A ghost lies this long. */
	static final List<String> DEATHS = List.of("death_chest_a", "death_chest_b", "death_gut_a", "death_gut_b");
	private static final float LYING = 1.5F;
	/** By then the server has laid down a body, which falls instead of the ghost (FallenBody). */
	private static final float BODY_COMES = 0.2F;
	private static final List<String> CELEBRATIONS = List.of("celebrate_goggles_idle01", "celebrate_goggles_idle02", "celebrate_goggles_idle03",
			"celebrate_goggles_idle04", "celebrate_goggles_idle05", "celebrate_rouchard_idle03", "celebrate_rouchard_idle04",
			"celebrate_wet_sox_idle01", "celebrate_wet_sox_idle03", "celebrate_ricksaw_start");
	/** This one falls from the sky; only from where it lands. */
	private static final String LANDS = "celebrate_ricksaw_start";
	private static final float LANDED = 1.4F;
	/** It waits this long for the player to stand still and be seen from outside. */
	private static final float CELEBRATE_WITHIN = 20F;

	private final Map<String, ClipSampler> clips;
	private final boolean[] upperBody;
	private final SkeletonPose from;
	private final SkeletonPose target;
	private final SkeletonPose attackPose;
	private final SkeletonPose shown;
	private final boolean[] lowerBody;
	private final int root;

	private int playerId = Integer.MIN_VALUE;
	private String clip = "";
	private float clipTime;
	private float fadeStart = -1F;
	private float lastNow;
	private float velocityX, velocityZ;
	private float airTime;
	private final AttackReader attacks = new AttackReader();
	private final OtherAttacks otherAttacks = new OtherAttacks();
	private float attackStart = -10F;
	private boolean secondSwing;
	private boolean throwing, planting;
	private float shotAt = -10F;

	/** What was in the hand at the last look, and the motion of taking it out. */
	private @Nullable Kind held;
	private @Nullable Item heldItem;
	private int heldSlot;
	private boolean known;
	private float drawnAt = -10F;
	private int shots;

	private float jumpedAt = -10F;
	private boolean wasOnGround;
	private String jump = "";

	private float feet, lastView, turnSpeed, stepTime, shuffleTime, shuffling;
	private @Nullable String step;
	private boolean shuffle;
	private String shuffleClip = "";

	private int lastHurt;
	private float flinchAt = -10F;
	private String flinch = "";

	private @Nullable String whole;
	private float wholeStart, wholeYaw;
	private boolean dying, wasDead, celebrated, sawDeath;

	/** @param clips the motions of the model, see {@link #clips}: the same for everybody */
	PlayerAnimator(GltfModel model, Map<String, ClipSampler> clips, int root, boolean[] upperBody) {
		this.clips = clips;
		this.upperBody = upperBody;
		this.root = root;
		lowerBody = new boolean[upperBody.length];
		for (int i = 0; i < lowerBody.length; i++) lowerBody[i] = !upperBody[i];
		for (Stance stance : Stance.values()) {
			if (stance == Stance.PISTOL && !Assets.has(Kind.GLOCK)) continue; // a folder from an older version
			for (String base : new String[]{"idle", "idle_crouch", "inair_stand"}) require(base + "_" + stance.suffix);
			for (String move : new String[]{"run", "walk", "crouch"}) {
				for (String direction : DIRECTIONS) require(move + "_" + direction + "_" + stance.suffix);
			}
		}
		require("frontswing_knife");
		require("frontswing_b_knife");
		from = new SkeletonPose(model);
		target = new SkeletonPose(model);
		attackPose = new SkeletonPose(model);
		shown = new SkeletonPose(model);
	}

	static Map<String, ClipSampler> clips(GltfModel model, int hand, int weapon) {
		Map<String, ClipSampler> clips = new HashMap<>();
		Matrix4f[] scratch = Parts.matrices(model);
		for (GltfModel.Animation animation : model.animations()) {
			String name = animation.name().substring(animation.name().lastIndexOf('/') + 1);
			clips.put(name, new ClipSampler(model, animation, hand, weapon, scratch));
		}
		return clips;
	}

	private void require(String name) {
		if (!clips.containsKey(name)) throw new IllegalStateException("animation missing in the model folder: " + name);
	}

	/** The clip shown now. */
	String clip() {
		return clip;
	}

	/**
	 * The pose at time now (seconds). viewYaw is where the player looks. Asking twice for the same time gives the same pose.
	 * @param outside seen in the world from outside, and not in the inventory
	 */
	SkeletonPose update(AbstractClientPlayer player, @Nullable Kind kind, float viewYaw, float now, boolean outside) {
		Stance stance = kind != null && kind.isPistol() ? Stance.PISTOL : kind != null && kind.gun ? Stance.RIFLE : Stance.KNIFE;
		if (player.getId() != playerId || now < lastNow - CLOCK_RESET) { // another world, or respawned
			playerId = player.getId();
			clip = "";
			velocityX = velocityZ = airTime = 0F;
			attackStart = shotAt = fadeStart = jumpedAt = flinchAt = drawnAt = -10F;
			known = false;
			feet = turnSpeed = 0F;
			lastView = viewYaw;
			step = whole = null;
			dying = wasDead = false;
			lastHurt = player.hurtTime;
			lastNow = now;
		}
		if (now - lastNow > CLOCK_RESET) { // was not seen for a while: whatever happened then is over
			feet = turnSpeed = 0F;
			lastView = viewYaw;
			step = null;
			known = false;
			lastHurt = player.hurtTime;
		}
		float dt = Math.clamp(now - lastNow, 0F, 0.1F);
		lastNow = Math.max(now, lastNow);

		float w = 1F - (float) Math.exp(-dt * SPEED_SMOOTHING);
		velocityX += ((float) (player.getX() - player.xo) * 20F - velocityX) * w;
		velocityZ += ((float) (player.getZ() - player.zo) * 20F - velocityZ) * w;
		float speed = Mth.sqrt(velocityX * velocityX + velocityZ * velocityZ);
		boolean inAir = !player.onGround() && !player.getAbilities().flying && !player.isInWater() && !player.isPassenger() && !player.onClimbable();
		airTime = inAir ? airTime + dt : 0F;
		if (inAir && wasOnGround && player.getY() - player.yo > 0.1D) {
			String direction = speed < MOVING ? "stand" : DIRECTIONS[2 * Math.floorMod(Math.round(relative(viewYaw) / 90F), 4)];
			jump = "jump_" + direction + "_" + stance.suffix;
			jumpedAt = clips.containsKey(jump) ? now : -10F;
		}
		wasOnGround = player.onGround();

		boolean attacked = readAttacks(player, kind, now), taken = takesOut(player, kind) && !attacked;
		if (wholeBody(player, viewYaw, speed, attacked, now, outside)) return shown;

		String wanted = inAir && now - jumpedAt < JUMP_LENGTH && !player.isPassenger() && !player.isFallFlying() ? jump : choose(player, stance, viewYaw, speed);
		if (!wanted.equals(clip)) {
			boolean stillMoving = clip.length() > 3 && wanted.length() > 3 && clip.substring(0, 3).equals(wanted.substring(0, 3));
			if (!clip.isEmpty()) fade(now);
			clip = wanted;
			if (!stillMoving) clipTime = 0F; // turning while running goes on in step
		}
		clipTime += dt * rate(clip, speed);
		clips.get(clip).apply(clipTime, !clip.startsWith("inair") && !clip.startsWith("jump"), target);
		moveFeet(viewYaw, dt, stance, outside && wanted.startsWith("idle") && !player.isPassenger() && !planting);

		if (planting && kind != Kind.C4) { // put away
			planting = false;
			attackStart = -10F;
			fade(now);
		}
		takeOut(kind, taken, now);
		float attack = now - attackStart;
		float length = throwing ? THROW_LENGTH : planting ? clips.get(PLANT).duration() : ATTACK_LENGTH;
		if (attack < length && stance == Stance.KNIFE) {
			attackPose.copyFrom(target);
			clips.get(throwing ? THROW : planting ? PLANT : secondSwing ? "frontswing_b_knife" : "frontswing_knife").apply(attack, false, attackPose);
			float weight = Math.min(1F, Math.min(attack / ATTACK_FADE_IN, (length - attack) / ATTACK_FADE_OUT));
			boolean kneels = planting && speed < MOVING && airTime == 0F && !player.isPassenger();
			target.mix(attackPose, weight, kneels ? null : upperBody);
		}

		giveWay(player, stance, now);
		show(now);
		return shown;
	}

	/** Whether something else has come into the hand since the last look. */
	private boolean takesOut(AbstractClientPlayer player, @Nullable Kind kind) {
		Item item = player.getMainHandItem().getItem(); // not the whole stack: servers rewrite its data all the time
		int slot = player instanceof LocalPlayer own ? own.getInventory().getSelectedSlot() : 0;
		boolean other = known && (kind != held || slot != heldSlot || item != heldItem && !player.getMainHandItem().isEmpty());
		known = true;
		held = kind;
		heldItem = item;
		heldSlot = slot;
		return other;
	}

	/** CS2's motion of taking out this weapon, with the upper body only. */
	private void takeOut(@Nullable Kind kind, boolean taken, float now) {
		ClipSampler draw = kind == null ? null : clips.get(kind.draw);
		if (draw == null) {
			drawnAt = -10F;
			return;
		}
		if (taken) {
			fade(now);
			drawnAt = now;
			attackStart = -10F;
		}
		float time = now - drawnAt;
		if (time < 0F || time >= draw.duration()) return;
		attackPose.copyFrom(target);
		draw.apply(time, false, attackPose);
		if (taken) { // it does not turn out of the way the last one was held
			from.gripPosition.set(attackPose.gripPosition);
			from.gripRotation.set(attackPose.gripRotation);
		}
		target.mix(attackPose, Math.min(1F, (draw.duration() - time) / DRAW_FADE), upperBody);
	}

	private void show(float now) {
		float faded = (now - fadeStart) / FADE;
		if (faded < 1F) {
			shown.copyFrom(from);
			shown.mix(target, Math.max(faded, 0F), null);
		} else {
			shown.copyFrom(target);
		}
	}

	/** Dying, and celebrating a won run. True while the whole body is taken by it. */
	private boolean wholeBody(AbstractClientPlayer player, float viewYaw, float speed, boolean attacked, float now, boolean outside) {
		boolean dead = player.isDeadOrDying(), ghost = player instanceof LocalPlayer && Death.sinceDeath() < 1F && Death.sinceDeath() > BODY_COMES && !Death.hasBody();
		if (dead && !wasDead || ghost && !sawDeath) begin(DEATHS, true, viewYaw, now);
		wasDead = dead;
		sawDeath = ghost;
		float won = Victory.sinceWon();
		if (won == Float.POSITIVE_INFINITY) celebrated = false;
		boolean still = speed < MOVING && player.onGround() && !player.isPassenger() && !player.isCrouching() && !player.isSleeping();
		if (!celebrated && outside && whole == null && won < CELEBRATE_WITHIN && still && !dead) {
			celebrated = true;
			begin(CELEBRATIONS, false, viewYaw, now);
		}
		if (whole == null) return false;
		ClipSampler motion = clips.get(whole);
		float skipped = whole.equals(LANDS) ? LANDED : 0F, time = now - wholeStart + skipped;
		boolean over = dying ? !dead && (time > motion.duration() + LYING || time > motion.duration() && speed > MOVING)
				: time >= motion.duration() || !still || attacked;
		if (over) {
			whole = null;
			dying = false;
			clip = "";
			fade(now);
			lastView = viewYaw;
			feet = turnSpeed = 0F;
			return false;
		}
		target.copyFrom(shown); // what the motion says nothing about
		motion.apply(time, false, target);
		show(now);
		return true;
	}

	private void begin(List<String> motions, boolean death, float viewYaw, float now) {
		List<String> known = motions.stream().filter(clips::containsKey).toList();
		if (known.isEmpty()) return; // a folder from an older version
		whole = known.get(ThreadLocalRandom.current().nextInt(known.size()));
		dying = death;
		wholeStart = now;
		wholeYaw = viewYaw;
		fade(now);
	}

	/** The body does as it likes: nothing in the hands, and it does not follow the view. */
	boolean isWhole() {
		return whole != null;
	}

	/** Lying dead. */
	boolean isFallen(float now) {
		return whole != null && dying && now - wholeStart > 0.6F;
	}

	String whole() {
		return whole == null ? "" : whole;
	}

	/** Where the body faces when the player looks to viewYaw. */
	float yaw(float viewYaw) {
		return whole != null ? wholeYaw : viewYaw;
	}

	/** Degrees to the left by which the feet are turned away from the view. */
	float feet() {
		float turned = step == null ? feet : feet + clips.get(step).turned(root, stepTime);
		return turned * (1F - shuffling);
	}

	/** Turning on the spot: the legs of the pose, and where the feet point. */
	private void moveFeet(float viewYaw, float dt, Stance stance, boolean standing) {
		float turned = Mth.wrapDegrees(viewYaw - lastView);
		lastView = viewYaw;
		if (dt > 0F) turnSpeed += (turned / dt - turnSpeed) * (1F - (float) Math.exp(-dt * 12F));
		String pose = clip.startsWith("idle_crouch") ? "_crouch_" : "_";
		if (!standing || !clips.containsKey("turn_left_45" + pose + stance.suffix)) {
			feet = feet() * (float) Math.exp(-dt * 14F);
			step = null;
			shuffle = false;
			shuffling = 0F;
			return;
		}
		feet += turned;
		float speed = Math.abs(turnSpeed);
		shuffle = speed > (shuffle ? SHUFFLE_UNTIL : SHUFFLE_FROM);
		if (shuffle) {
			boolean fast = speed > 135F;
			shuffleClip = "turn_" + (turnSpeed > 0F ? "right" : "left") + "_loop_" + (fast ? "180" : "90") + pose + stance.suffix;
			shuffleTime += dt * Math.clamp(speed / (fast ? 180F : 90F), 0.7F, 1.6F);
		}
		shuffling = Math.clamp(shuffling + (shuffle ? dt : -dt) / 0.12F, 0F, 1F);
		if (shuffling == 1F) {
			feet = 0F;
			step = null;
		}
		if (step != null) {
			stepTime += dt * STEP_RATE;
			if (stepTime >= STEP_END || !step.endsWith("45" + pose + stance.suffix)) {
				feet += clips.get(step).turned(root, stepTime);
				step = null;
			}
		}
		if (step == null && !shuffle && Math.abs(feet) > STEP_FROM) {
			step = "turn_" + (feet > 0F ? "right" : "left") + "_45" + pose + stance.suffix;
			stepTime = 0F;
		}
		float away = feet();
		if (shuffling == 0F && Math.abs(away) > MOST_TWIST) feet -= away - Math.copySign(MOST_TWIST, away); // dragged along
		if (step != null) legs(step, stepTime, false, 1F - shuffling);
		if (shuffling > 0F) legs(shuffleClip, shuffleTime, true, shuffling);
	}

	/** Only the legs of a clip; the way it turns the root is in feet(). */
	private void legs(String name, float time, boolean loop, float weight) {
		attackPose.copyFrom(target);
		clips.get(name).apply(time, loop, attackPose);
		attackPose.rotation[root].set(target.rotation[root]);
		attackPose.gripPosition.set(target.gripPosition);
		attackPose.gripRotation.set(target.gripRotation);
		target.mix(attackPose, weight, lowerBody);
	}

	/** The upper body is pushed by a hit, away from where it came from as far as the server has told. */
	private void giveWay(AbstractClientPlayer player, Stance stance, float now) {
		if (player.hurtTime > lastHurt && now - flinchAt > FLINCH_PAUSE) {
			float from = Mth.wrapDegrees(player.getHurtDir()); // 90 is from the front, 0 from the left
			String front = List.of("chest", "stomach", "head").get(ThreadLocalRandom.current().nextInt(3));
			String where = from == 0F || from > 45F && from < 135F ? front : Math.abs(from) <= 45F ? "chest_left" : from <= -45F && from > -135F ? "chest_rear" : "chest_right";
			flinch = "flinch_" + where + (stance == Stance.RIFLE ? "" : "_" + stance.suffix);
			if (clips.containsKey(flinch)) flinchAt = now;
		}
		lastHurt = player.hurtTime;
		if (now - flinchAt < 1F && now - flinchAt < clips.get(flinch).duration()) clips.get(flinch).add(now - flinchAt, FLINCH_STRENGTH, upperBody, target);
	}

	/** Which way the player moves, clockwise from the view. */
	private float relative(float viewYaw) {
		return (float) Math.toDegrees(Math.atan2(-velocityX, velocityZ)) - viewYaw;
	}

	/** The pose of the last update. */
	SkeletonPose shown() {
		return shown;
	}

	/** Degrees the upper body is thrown up by a shot (drawing only; the view is not touched). */
	float recoil(float now) {
		float t = (now - shotAt) / RECOIL_LENGTH;
		return t < 0F || t >= 1F ? 0F : RECOIL_DEGREES * (1F - t);
	}

	/** The hand is empty after a throw. */
	boolean thrown(float now) {
		float since = now - attackStart;
		return throwing && since >= RELEASE && since < THROW_LENGTH;
	}

	/** Seconds since the last shot. */
	float sinceShot(float now) {
		return now - shotAt;
	}

	int shots() {
		return shots;
	}

	private boolean readAttacks(AbstractClientPlayer player, @Nullable Kind kind, float now) {
		Kind used = kind == null ? Kind.KARAMBIT : kind; // with anything else in the hand it is a swing too
		boolean attacked;
		if (player instanceof LocalPlayer own) {
			attacks.update(own);
			attacked = attacks.attacked(used, player.getMainHandItem());
		} else {
			otherAttacks.update(player);
			attacked = otherAttacks.attacked(used, player.getMainHandItem());
		}
		if (!attacked) return false;
		if (now - drawnAt < 2F) fade(now);
		drawnAt = -10F;
		if (kind != null && kind.gun) {
			shotAt = now;
			shots++;
		} else {
			fade(now);
			secondSwing = now - attackStart < 1F && !secondSwing;
			attackStart = now;
			throwing = kind != null && kind.thrown && clips.containsKey(THROW);
			planting = kind == Kind.C4 && clips.containsKey(PLANT);
		}
		return true;
	}

	/** Blends from what is shown now. */
	private void fade(float now) {
		from.copyFrom(shown);
		fadeStart = now;
	}

	private String choose(AbstractClientPlayer player, Stance stance, float viewYaw, float speed) {
		String end = "_" + stance.suffix;
		if (player.isPassenger()) return "idle_crouch" + end;
		if (player.isFallFlying() || player.isVisuallySwimming() || airTime > AIR_GRACE) return "inair_stand" + end;
		boolean crouching = player.isCrouching();
		if (speed < MOVING || player.isDeadOrDying() || player.isSleeping()) return (crouching ? "idle_crouch" : "idle") + end;
		String direction = DIRECTIONS[Math.floorMod(Math.round(relative(viewYaw) / 45F), 8)];
		return (crouching ? "crouch_" : speed > RUNNING ? "run_" : "walk_") + direction + end;
	}

	private static float rate(String clip, float speed) {
		float made = clip.startsWith("run_") ? RUN_SPEED : clip.startsWith("walk_") ? WALK_SPEED : clip.startsWith("crouch_") ? CROUCH_SPEED : 0F;
		return made == 0F ? 1F : Math.clamp(speed / made, 0.6F, 2.5F);
	}
}
