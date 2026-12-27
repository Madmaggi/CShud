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
	private static final float FADE = 0.08F;
	/** The time may go back by a part of a tick between two draws; only more than this is a new clock. */
	private static final float CLOCK_RESET = 0.5F;

	private static Assets.@Nullable All preparedFor;
	private static Matrix4f[] world;
	private static int hand;
	private static Map<String, ClipSampler> clips;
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
	private static int inspectStart;
	private static final Quaternionf NOT_TURNED = new Quaternionf();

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
		poseStack.scale(player.getMainArm() == HumanoidArm.LEFT ? -SIZE : SIZE, SIZE, 1F);
		poseStack.mulPose(Axis.YP.rotationDegrees(180F)); // the model looks to +Z, the view to -Z
		if (!player.isInvisible()) { // as vanilla: only the item is seen then
			Skins.Worn look = Skins.arms(Skins.own(assets));
			look.skinner().skin(world);
			Parts.drawSkinned(look.skinner(), look.textures(), poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0xFF, 0);
		}
		boolean flying = now.thrown && now.attacks.contains(clip); // CS2's motion starts as it leaves the hand, like the game's throw
		if (!flying) Parts.drawWeapon(Finish.on(Parts.weapon(now, assets, shown), held), world[hand], shown, poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0xFF, 0);
		Vector3f muzzle = now.gun ? Parts.muzzle(now, assets) : null;
		if (muzzle != null) Flash.draw(now, true, lastNow - shotAt, shots, Parts.grip(world[hand], shown), muzzle, NOT_TURNED, poseStack, collector, light);
		poseStack.popPose();
	}

	/** What the hands do while they are not drawn, so that it goes on where it should be. */
	public static void follow(LocalPlayer player, float partialTick) {
		prepare(Assets.get());
		Kind now = Kind.inHand(player);
		if (now != null) animate(player, player.getMainHandItem(), now, (player.tickCount + partialTick) / 20F);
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
