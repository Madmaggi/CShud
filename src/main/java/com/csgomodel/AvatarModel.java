package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Draws the own player as the model while the mod is active: third person and the player shown in the inventory. If the
 * user wants it, the other players of the team too, wherever the game draws them.
 * Only drawing: hitbox, eye height, camera and movement are the game's. Used by LivingEntityRendererMixin, on the render thread.
 */
public final class AvatarModel {
	private static Assets.@Nullable All preparedFor;
	/** Of the own player, and of the others by their id. */
	private static PlayerAnimator animator;
	private static final Map<UUID, PlayerAnimator> others = new HashMap<>();
	private static @Nullable ClientLevel level;
	private static Map<String, ClipSampler> clips;
	private static int root;
	private static Matrix4f[] world;
	private static int spine1, spine3, head, rightHand, leftHand;
	private static boolean[] belowSpine1, belowSpine3, belowHead;
	private static Quaternionf rightItem, leftItem;
	private static String loggedClip = "";

	private AvatarModel() {}

	public static boolean shouldReplace(AvatarRenderState state) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && state.id == player.getId() && ModConfig.avatar && CsgoModelClient.areModelsActive()
				&& Assets.get() != null && !Safety.disabled(Safety.Feature.THIRD_PERSON);
	}

	/**
	 * Whether this is someone else of the team, to be drawn as the model. Only real people whom the player list names (made
	 * up players have ids of another version than 4); who cannot be told, is invisible or a spectator stays as the game has it.
	 */
	public static boolean shouldReplaceMate(AvatarRenderState state) {
		if (!ModConfig.team || state.isInvisible || state.isSpectator || !CsgoModelClient.areModelsActive() || Assets.get() == null || Safety.disabled(Safety.Feature.TEAM)) return false;
		return mate(state) != null;
	}

	private static @Nullable AbstractClientPlayer mate(AvatarRenderState state) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || !(level.getEntity(state.id) instanceof AbstractClientPlayer player) || player instanceof LocalPlayer) return null;
		return player.getUUID().version() == 4 && Skins.isMate(player.getGameProfile().name()) ? player : null;
	}

	public static void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (state.isInvisible && state.isInvisibleToPlayer) return;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		Assets.All assets = Assets.get();
		prepare(assets);
		draw(player, animator, Kind.inHand(player), Skins.body(Skins.own(assets)), state, poseStack, collector);
	}

	public static void submitMate(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		AbstractClientPlayer player = mate(state);
		if (player == null) return;
		Assets.All assets = Assets.get();
		prepare(assets);
		if (level != player.level()) {
			level = Minecraft.getInstance().level;
			others.clear();
		}
		String name = player.getGameProfile().name();
		PlayerAnimator own = others.computeIfAbsent(player.getUUID(), id -> new PlayerAnimator(assets.body().model(), clips, root, belowSpine1));
		draw(player, own, Kind.of(player.getMainHandItem(), DungeonTexts.isMage(name)), Skins.body(Skins.of(name, assets)), state, poseStack, collector);
	}

	private static void draw(AbstractClientPlayer player, PlayerAnimator animator, @Nullable Kind kind, Skins.Worn look, AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean own = player instanceof LocalPlayer, menu = own && minecraft.gui.screen() instanceof AbstractContainerScreen<?>;

		// from the game's own partial tick: the inventory builds its state with another one
		float now = (player.tickCount + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 20F;
		boolean prone = state.isFallFlying || state.swimAmount > 0F;
		boolean sleeping = state.hasPose(Pose.SLEEPING);
		boolean bodyApart = prone || sleeping || player.isPassenger() || menu;
		float view = state.bodyRot + state.yRot;
		boolean firstPerson = own && minecraft.options.getCameraType().isFirstPerson();
		boolean gun = kind != null && kind.gun;

		animator.update(player, kind, view, now, !bodyApart && !firstPerson).computeWorld(world);
		boolean whole = animator.isWhole();
		float yaw = bodyApart ? state.bodyRot : animator.yaw(view); // as in CS, the body faces where the player aims
		if (own && !animator.clip().equals(loggedClip)) {
			loggedClip = animator.clip();
			CsgoModelClient.LOGGER.debug("[cshud] motion {}", loggedClip);
		}
		if (!sleeping && !whole) {
			if (!bodyApart) { // the feet stay where they stand, and the body turns above them
				float feet = animator.feet();
				Matrix4f around = new Matrix4f().rotateY((float) Math.toRadians(feet));
				for (Matrix4f bone : world) around.mul(bone, bone);
				turn(spine1, belowSpine1, Axis.YP.rotationDegrees(-feet / 2F));
				turn(spine3, belowSpine3, Axis.YP.rotationDegrees(-feet / 2F));
			}
			float pitch = prone ? 0F : Mth.clamp(state.xRot, -80F, 80F);
			float thrown = animator.recoil(now);
			turn(spine1, belowSpine1, Axis.XP.rotationDegrees(pitch * 0.35F));
			turn(spine3, belowSpine3, Axis.XP.rotationDegrees(pitch * 0.35F - thrown));
			turn(head, belowHead, Axis.YP.rotationDegrees(bodyApart ? -state.yRot : 0F).mul(Axis.XP.rotationDegrees(pitch * 0.3F)));
		}
		if (look.eyes() != null) {
			Vector3f to = whole || prone || sleeping ? null : new Vector3f(0F, 0F, 1F).rotateX((float) Math.toRadians(state.xRot)).rotateY(bodyApart ? (float) Math.toRadians(-state.yRot) : 0F);
			look.eyes().apply(look.skinner(), world, head, to, player.getId(), now, sleeping || animator.isFallen(now) ? 1F : 0F);
		}
		look.skinner().skin(world);

		int alpha = state.isInvisible ? 0x26 : 0xFF; // as vanilla: a faint own body when invisible
		int light = state.lightCoords;
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0F);
		poseStack.pushPose();
		placeBody(state, poseStack, yaw, sleeping, whole);
		Vector3f muzzle = gun && !state.isSpectator && !whole && !state.isInvisible && !menu ? Parts.muzzle(kind, preparedFor) : null;
		Parts.Fire fire = muzzle == null ? null : Flash.fire(kind, animator.sinceShot(now), Parts.grip(world[rightHand], animator.shown()), muzzle);
		Parts.drawSkinned(look.skinner(), look.textures(), fire, poseStack, collector, light, overlay, alpha, state.outlineColor);
		if (!state.isSpectator && !whole) { // nothing in the hands then
			boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
			if (kind == Kind.PUSH) Parts.drawPair(kind, preparedFor, player.getMainHandItem(), world[rightHand], world[leftHand], poseStack, collector, light, overlay, alpha, state.outlineColor);
			else if (kind != null && !animator.thrown(now)) Parts.drawWeapon(own ? Finish.on(Parts.weapon(kind, preparedFor), player.getMainHandItem()) : Parts.weapon(kind, preparedFor), world[rightHand], animator.shown(), fire, poseStack, collector, light, overlay, alpha, state.outlineColor);
			if (muzzle != null) {
				Flash.draw(kind, false, animator.sinceShot(now), animator.shots(), Parts.grip(world[rightHand], animator.shown()), muzzle, minecraft.gameRenderer.mainCamera().rotation(), poseStack, collector, light);
			}
			// everything else stays the Minecraft item, in the right hand as the motions need it
			if (kind == null) drawItem(rightHanded ? state.rightHandItemState : state.leftHandItemState, rightHand, rightItem, Hold.of(player.getMainHandItem()), poseStack, collector, light, state.outlineColor);
			if (!gun && kind != Kind.PUSH) drawItem(rightHanded ? state.leftHandItemState : state.rightHandItemState, leftHand, leftItem, null, poseStack, collector, light, state.outlineColor);
		}
		poseStack.popPose();
	}

	/** Turns a bone and everything below it around the bone's own position, in model directions. */
	private static void turn(int bone, boolean[] below, Quaternionf rotation) {
		Matrix4f m = world[bone];
		Matrix4f around = new Matrix4f().rotateAround(rotation, m.m30(), m.m31(), m.m32());
		for (int i = 0; i < below.length; i++) if (below[i]) around.mul(world[i], world[i]);
	}

	/** What LivingEntityRenderer.submit and AvatarRenderer do for the vanilla model, for a model whose front is +Z instead of -Z. */
	private static void placeBody(AvatarRenderState state, PoseStack poseStack, float yaw, boolean sleeping, boolean whole) {
		if (state.isCrouching) poseStack.translate(0F, state.scale * 2F / 16F, 0F); // vanilla lowers its own crouching model
		Direction bed = sleeping ? state.bedOrientation : null;
		if (bed != null) {
			float offset = state.eyeHeight - 0.1F;
			poseStack.translate(-bed.getStepX() * offset, 0F, -bed.getStepZ() * offset);
		}
		poseStack.scale(state.scale, state.scale, state.scale);
		if (sleeping) {
			float angle = bed == null ? state.bodyRot : switch (bed) {
				case SOUTH -> 90F;
				case NORTH -> 270F;
				case EAST -> 180F;
				default -> 0F;
			};
			poseStack.mulPose(Axis.YP.rotationDegrees(angle));
			poseStack.mulPose(Axis.ZP.rotationDegrees(90F));
			poseStack.mulPose(Axis.YP.rotationDegrees(90F));
			return;
		}
		poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
		if (whole) return;
		if (state.deathTime > 0F) {
			float fall = Math.min(1F, Mth.sqrt(Math.max(0F, (state.deathTime - 1F) / 20F * 1.6F)));
			poseStack.mulPose(Axis.ZP.rotationDegrees(-fall * 90F));
		} else if (state.isFallFlying) {
			if (!state.isAutoSpinAttack) poseStack.mulPose(Axis.XP.rotationDegrees(state.fallFlyingScale() * (90F + state.xRot)));
			if (state.shouldApplyFlyingYRot) poseStack.mulPose(Axis.YP.rotation(state.flyingYRot));
		} else if (state.swimAmount > 0F) {
			poseStack.mulPose(Axis.XP.rotationDegrees(state.swimAmount * (state.isInWater ? 90F + state.xRot : 90F)));
			if (state.isVisuallySwimming) poseStack.translate(0F, -1F, -0.3F);
		}
	}

	private static void drawItem(ItemStackRenderState item, int hand, Quaternionf correction, @Nullable Hold hold, PoseStack poseStack, SubmitNodeCollector collector, int light, int outline) {
		if (item.isEmpty()) return;
		Vector3f at = world[hand].getTranslation(new Vector3f());
		poseStack.pushPose();
		poseStack.translate(at.x, at.y, at.z);
		poseStack.mulPose(world[hand].getUnnormalizedRotation(new Quaternionf()).normalize().mul(correction));
		poseStack.translate(0F, 1F / 16F, -1.5F / 16F); // from the wrist into the palm
		if (hold != null) {
			poseStack.translate(hold.x / 16F, hold.y / 16F, hold.z / 16F);
			poseStack.mulPose(new Quaternionf().rotationXYZ((float) Math.toRadians(hold.turnX), (float) Math.toRadians(hold.turnY), (float) Math.toRadians(hold.turnZ)));
			poseStack.scale(hold.size, hold.size, hold.size);
		}
		item.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, outline);
		poseStack.popPose();
	}

	/** Once per loaded set of models: skeleton, motions and textures. */
	private static void prepare(Assets.All assets) {
		if (preparedFor == assets) return;
		GltfModel model = assets.body().model();
		spine1 = Parts.bone(model, "spine_1");
		spine3 = Parts.bone(model, "spine_3");
		head = Parts.bone(model, "head_0");
		rightHand = Parts.bone(model, "hand_R");
		leftHand = Parts.bone(model, "hand_L");
		belowSpine1 = below(model, spine1);
		belowSpine3 = below(model, spine3);
		belowHead = below(model, head);
		rightItem = itemCorrection(model, rightHand, Parts.bone(model, "arm_lower_R"));
		leftItem = itemCorrection(model, leftHand, Parts.bone(model, "arm_lower_L"));
		world = Parts.matrices(model);
		clips = PlayerAnimator.clips(model, rightHand, Parts.bone(model, "wpn"));
		root = Parts.bone(model, "root_motion");
		animator = new PlayerAnimator(model, clips, root, belowSpine1);
		others.clear();
		preparedFor = assets;
		GltfModel look = Skins.own(assets).body().model();
		CsgoModelClient.LOGGER.info("[cshud] third person model ready: {} parts, {} vertices", look.primitives().size(),
				look.primitives().stream().mapToInt(GltfModel.Primitive::vertexCount).sum());
	}

	/** The bone itself and all bones below it. */
	private static boolean[] below(GltfModel model, int bone) {
		boolean[] out = new boolean[model.nodes().size()];
		for (int i = 0; i < out.length; i++) {
			for (int n = i; n >= 0 && !out[i]; n = model.nodes().get(n).parent()) out[i] = n == bone;
		}
		return out;
	}

	/** From the hand bone to the frame vanilla draws held items in: +Z up the arm, +Y forward with the arm hanging down. */
	private static Quaternionf itemCorrection(GltfModel model, int hand, int forearm) {
		Matrix4f handRest = model.worldRestMatrix(hand, new Matrix4f());
		Vector3f z = model.worldRestMatrix(forearm, new Matrix4f()).getTranslation(new Vector3f()).sub(handRest.getTranslation(new Vector3f())).normalize();
		Vector3f y = new Vector3f(0F, 0F, 1F);
		y.fma(-y.dot(z), z).normalize();
		Vector3f x = new Vector3f(y).cross(z).normalize();
		return handRest.getUnnormalizedRotation(new Quaternionf()).normalize().conjugate()
				.mul(new Quaternionf().setFromNormalized(new Matrix3f(x, y, z))).normalize();
	}
}
