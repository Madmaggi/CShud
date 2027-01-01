package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * The own arms with a knife, a gun or a grenade (see Kind) in first person, while the mod is active. Every other item, and the
 * other hand, stays vanilla. Only drawing: the camera, the field of view and the crosshair are not touched, and nothing
 * the game does not show is shown. Used by ItemInHandRendererMixin, on the render thread.
 */
public final class FirstPersonModel {
	/**
	 * The motions are made for a vertical field of view of about 54 degrees (CS: 68 across at 4:3), the game draws hands
	 * with 70. This much wider and higher they take as much of the screen as in CS, which is also more than vanilla's items.
	 */
	private static final float SIZE = 1.38F;
	/** How far up from the middle the view of the hands goes, at a distance of one: half of the game's 70 degrees. */
	private static final float VIEW = (float) Math.tan(Math.toRadians(35D));
	private static final float FADE = 0.08F;
	/** The time may go back by a part of a tick between two draws; only more than this is a new clock. */
	private static final float CLOCK_RESET = 0.5F;

	private static Assets.@Nullable All preparedFor;
	private static Matrix4f[] world;
	private static int hand;
	private static Map<String, ClipSampler> clips;
	/** Where each weapon is held while it is idle: how far to the right of the middle, at a distance of one. */
	private static final Map<Kind, Float> grips = new EnumMap<>(Kind.class);
	private static SkeletonPose from;
	private static SkeletonPose target;
	private static SkeletonPose shown;

	private static final AttackReader attacks = new AttackReader();
	private static String clip = "";
	private static float clipStart;
	private static float fadeStart = -10F;
	private static float lastNow;
	private static int playerId = Integer.MIN_VALUE;
	private static int slot = -1;
	private static @Nullable Item item;
	private static @Nullable Kind kind;
	private static int attack;
	private static float shotAt = -10F;
	private static int shots;
	/** A shot of which Tracer does not know yet. */
	private static boolean fired;
	private static int inspectStart;

	private FirstPersonModel() {}

	public static boolean active() {
		return CsgoModelClient.areItemsActive() && Assets.get() != null && !Safety.disabled(Safety.Feature.FIRST_PERSON);
	}

	/** Outside first person vanilla draws no hands, but another mod (Speaki's F5 view) may ask for them: not while this model is shown. */
	public static boolean hidesHands() {
		return ModConfig.avatar && CsgoModelClient.areModelsActive() && Assets.get() != null && !Minecraft.getInstance().options.getCameraType().isFirstPerson();
	}

	/** Whether this item is drawn as a knife or a gun. */
	public static boolean replaces(ItemStack stack) {
		return Kind.of(stack) != null;
	}

	/** Whether the main hand is seen with a knife or a gun: not while a bow in the other hand is drawn, or through a spyglass (as vanilla). */
	public static boolean shows(LocalPlayer player) {
		if (player.isScoping() || Kind.inHand(player) == null) return false;
		return !(player.isUsingItem() && player.getUsedItemHand() == InteractionHand.OFF_HAND && Kind.isBow(player.getUseItem()));
	}

	/** Whether something is held that takes both hands. */
	public static boolean needsBothHands(ItemStack held) {
		Kind kind = Kind.of(held);
		return kind != null && kind.needsBothHands();
	}

	/** poseStack: the view, with the game's own bobbing from walking and being hurt. */
	public static void submit(LocalPlayer player, float partialTick, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		Assets.All assets = Assets.get();
		prepare(assets);
		ItemStack held = player.getMainHandItem();
		Kind now = Kind.inHand(player);
		animate(player, held, now, (player.tickCount + partialTick) / 20F);
		shown.computeWorld(world);

		// the game gives the axes of the world here, Iris those of the view
		Quaternionf facing = poseStack.last().pose().getNormalizedRotation(new Quaternionf());
		poseStack.pushPose();
		if (ModConfig.sway) {
			Sway.undoBobbing(poseStack);
			Sway.apply(player, partialTick, (player.tickCount + partialTick) / 20F, poseStack);
		}
		// vanilla's hands trail a little behind the view
		float xBob = Mth.lerp(partialTick, player.xBobO, player.xBob);
		float yBob = Mth.lerp(partialTick, player.yBobO, player.yBob);
		poseStack.mulPose(Axis.XP.rotationDegrees((player.getViewXRot(partialTick) - xBob) * 0.1F));
		poseStack.mulPose(Axis.YP.rotationDegrees((player.getViewYRot(partialTick) - yBob) * 0.1F));
		resize(poseStack, now, Loadout.inHand(player).size() / 100F, player.getMainArm() == HumanoidArm.LEFT);
		poseStack.scale(player.getMainArm() == HumanoidArm.LEFT ? -SIZE : SIZE, SIZE, 1F);
		poseStack.mulPose(Axis.YP.rotationDegrees(180F)); // the model looks to +Z, the view to -Z
		Vector3f muzzle = now.gun ? Parts.muzzle(now, assets) : null;
		Parts.Fire fire = Flash.fire(now, lastNow - shotAt, Parts.grip(world[hand], shown), muzzle);
		if (!player.isInvisible()) { // as vanilla: only the item is seen then
			Skins.Worn look = Skins.arms(Skins.own(assets));
			look.skinner().skin(world);
			Parts.inHand = true;
			Parts.drawSkinned(look.skinner(), look.textures(), fire, poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0xFF, 0);
		}
		Parts.inHand = true;
		boolean flying = now.thrown && now.attacks.contains(clip); // CS2's motion starts as it leaves the hand, like the game's throw
		if (!flying) Parts.drawWeapon(Finish.on(Parts.weapon(now, assets, shown), held), world[hand], shown, fire, poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0xFF, 0);
		Parts.inHand = false;
		if (fired) {
			Matrix4f seen = new Matrix4f(poseStack.last().pose()).mul(Parts.grip(world[hand], shown));
			Tracer.fire(now, player, partialTick, muzzle == null ? null : seen.transformPosition(new Vector3f(muzzle)).rotate(facing.conjugate(new Quaternionf())));
		}
		fired = false;
		if (muzzle != null) Flash.draw(now, true, lastNow - shotAt, shots, Parts.grip(world[hand], shown), muzzle, facing, poseStack, collector, light);
		poseStack.popPose();
	}

	/** Towards the lower edge of the screen or away from it, straight below the hand with the weapon: it stays where it is from left to right. */
	private static void resize(PoseStack poseStack, Kind now, float size, boolean left) {
		if (size == 1F) return;
		float side = grips.computeIfAbsent(now, FirstPersonModel::side) * (left ? -1F : 1F);
		poseStack.mulPose(new Matrix4f().m00(size).m11(size).m20((size - 1F) * side).m21((1F - size) * VIEW));
	}

	/** Of the idle motion, not of the one shown now, so that the motions do not move it. */
	private static float side(Kind kind) {
		GltfModel model = preparedFor.arms().model();
		SkeletonPose pose = new SkeletonPose(model);
		Matrix4f[] bones = Parts.matrices(model);
		clips.get(kind.idle).apply(0F, true, pose);
		pose.computeWorld(bones);
		Vector3f grip = Parts.grip(bones[hand], pose).getTranslation(new Vector3f());
		if (kind == Kind.C4) grip.add(bones[Parts.bone(model, "hand_L")].getTranslation(new Vector3f())).mul(0.5F); // between the hands
		return -grip.x / grip.z * SIZE;
	}

	/** What the hands do while they are not drawn, so that it goes on where it should be. */
	public static void follow(LocalPlayer player, float partialTick) {
		prepare(Assets.get());
		Kind now = Kind.inHand(player);
		if (now == null) return;
		animate(player, player.getMainHandItem(), now, (player.tickCount + partialTick) / 20F);
		if (fired) Tracer.fire(now, player, partialTick, null);
		fired = false;
	}

	/** The clip shown now. */
	static String clip() {
		return clip;
	}

	/** Held still or just taken out, so that nothing is cut off by looking at it. */
	static boolean isIdle(Kind held) {
		return held == kind && (clip.equals(held.idle) || clip.equals(held.draw));
	}

	/** Seconds; 0 for a motion that is not in the model folder. */
	static float length(String name) {
		ClipSampler found = clips == null ? null : clips.get(name);
		return found == null ? 0F : found.duration();
	}

	private static void animate(LocalPlayer player, ItemStack held, Kind next, float now) {
		if (player.getId() != playerId || now < lastNow - CLOCK_RESET) { // another world, or respawned
			playerId = player.getId();
			slot = -1;
			shotAt = -10F;
			lastNow = now;
		}
		now = Math.max(now, lastNow);
		lastNow = now;
		attacks.update(player);

		int selected = player.getInventory().getSelectedSlot();
		String inspect = Inspect.clip();
		if (selected != slot || held.getItem() != item && !held.isEmpty() || next != kind) { // not the whole stack: servers rewrite its data all the time
			slot = selected;
			item = held.getItem();
			kind = next;
			shotAt = -10F;
			play(kind.draw, now, false);
		} else if (attacks.attacked(kind, held)) {
			attack = kind.attacks.contains(clip) ? (attack + 1) % kind.attacks.size() : 0;
			play(kind.attacks.get(attack), now, true);
			if (kind.gun) {
				shotAt = now;
				shots++;
				fired = true;
			}
		} else if ((kind.thrown || kind == Kind.C4) && kind.attacks.contains(clip)) {
			if (now - clipStart >= clips.get(clip).duration() && !held.isEmpty()) play(kind.draw, now, false); // the next one
		} else if (inspect != null && inspectStart != Inspect.startTick()) {
			inspectStart = Inspect.startTick();
			play(inspect, now, true);
		} else if (!clip.equals(kind.idle) && (clip.startsWith("lookat") ? !clip.equals(inspect) : now - clipStart >= clips.get(clip).duration())) {
			play(kind.idle, now, true);
		}

		clips.get(clip).apply(now - clipStart, clip.equals(kind.idle), target);
		float faded = (now - fadeStart) / FADE;
		if (faded < 1F) {
			shown.copyFrom(from);
			shown.mix(target, faded, null);
		} else {
			shown.copyFrom(target);
		}
	}

	private static void play(String next, float now, boolean fade) {
		if (fade) from.copyFrom(shown);
		fadeStart = fade ? now : -10F;
		clip = next;
		clipStart = now;
	}

	/** Once per loaded set of models. */
	private static void prepare(Assets.All assets) {
		if (preparedFor == assets) return;
		GltfModel model = assets.arms().model();
		world = Parts.matrices(model);
		hand = Parts.bone(model, "hand_R");
		clips = new HashMap<>();
		grips.clear();
		for (GltfModel.Animation animation : model.animations()) {
			clips.put(animation.name().substring(animation.name().lastIndexOf('/') + 1), new ClipSampler(model, animation, hand, Parts.bone(model, "wpn"), Parts.matrices(model)));
		}
		for (Kind each : assets.weapons().keySet()) {
			require(each.draw);
			require(each.idle);
			each.attacks.forEach(FirstPersonModel::require);
		}
		from = new SkeletonPose(model);
		target = new SkeletonPose(model);
		shown = new SkeletonPose(model);
		slot = -1;
		preparedFor = assets;
		GltfModel look = Skins.own(assets).arms().model();
		CsgoModelClient.LOGGER.info("[cshud] first person arms ready: {} parts, {} vertices", look.primitives().size(),
				look.primitives().stream().mapToInt(GltfModel.Primitive::vertexCount).sum());
	}

	private static void require(String name) {
		if (!clips.containsKey(name)) throw new IllegalStateException("animation missing in the model folder: " + name);
	}
}
