package com.csgomodel;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The light and the smoke at the muzzle after a shot, with the pictures, sizes, colours and times of CS2's
 * weapon_muzzle_flash_assaultrifle_vent_fp (AK-47), weapon_muzzle_flash_pistol_main2 and _core2 (Glock-18) and weapon_muzzle_flash_huntingrifle_main2, or _main for the view from
 * outside, with sparks4 (AWP). The Desert Eagle has that of the Glock-18, the M4A4 and the MP9 that of the AK-47, and the Zeus x27 one made for this mod. Lights up only the one who fires, and is over after a third of a second. Render thread only.
 */
final class Flash {
	static final List<String> PICTURES = List.of("flash", "glow", "smoke_0", "smoke_1", "smoke_2", "smoke_3");
	/** Without it the Glock has the one of the others. */
	static final String PISTOL = "flash_pistol";
	private static final float UNIT = 0.0254F; // CS2's, in metres
	private static final float SMOKE_LIFE = 0.2F;
	/** The lights add up to plain white here, without CS2's handling of what is brighter than the screen. */
	private static final float GLOW = 0.16F;
	static final float LONGEST = 0.35F;

	private static final Map<String, Identifier> textures = new HashMap<>();
	private static Map<String, NativeImage> preparedFor = Map.of();

	/** One picture of the flash, and how far it is from the eyes. */
	private record Piece(float away, RenderType type, SubmitNodeCollector.CustomGeometryRenderer shape) {}

	/** Each hides what is drawn after it and farther away, even where it can be seen through: so the farthest goes first. */
	private static final List<Piece> pieces = new ArrayList<>();

	private Flash() {}

	/**
	 * @param ownView seen from the own eyes
	 * @param age    seconds since the shot; 0 in the first picture that shows it
	 * @param shot   its number: each looks a little different
	 * @param grip   the weapon's place, +X along the barrel
	 * @param facing how the camera is turned in the space of poseStack, whose middle are the eyes
	 */
	static void draw(Kind kind, boolean ownView, float age, int shot, Matrix4f grip, Vector3f muzzle, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		if (age < 0F || age >= LONGEST || !prepare()) return;
		Random random = new Random(shot * 31L + kind.ordinal());
		pieces.clear();
		poseStack.pushPose();
		poseStack.mulPose(new Matrix4f(grip).translate(muzzle));
		if (kind == Kind.AWP) awp(ownView, age, random, facing, poseStack, collector);
		else if (kind == Kind.TASER) taser(age, random, facing, poseStack, collector);
		else if (kind.isPistol()) glock(age, random, facing, poseStack, collector);
		else ak(age, random, facing, poseStack, collector);
		if (kind != Kind.TASER) smoke(age, random, facing, poseStack, collector, light);
		pieces.sort(Comparator.comparingDouble(piece -> -piece.away));
		int place = 1; // after the weapon
		for (Piece piece : pieces) collector.order(place++).submitCustomGeometry(poseStack, piece.type, piece.shape);
		pieces.clear();
		poseStack.popPose();
	}

	/** What it does to the weapon and the one who holds it, a little longer than it is seen itself. Null: nothing. */
	static Parts.@Nullable Fire fire(Kind kind, float age, Matrix4f grip, @Nullable Vector3f muzzle) {
		float left = 1F - age / (kind == Kind.TASER ? 0.12F : 0.06F);
		if (muzzle == null || age < 0F || left <= 0F) return null;
		Vector3f colour = kind == Kind.TASER ? new Vector3f(0.25F, 0.5F, 1F) : new Vector3f(1F, 0.6F, 0.28F).mul(kind.isPistol() ? 0.8F : 1F);
		return new Parts.Fire(grip.transformPosition(new Vector3f(muzzle)), colour.mul(left));
	}

	/**
	 * A ball of fire with depth: an orange haze that goes on ahead of the muzzle, puffs of fire around the barrel's line at
	 * different distances, and a bright heart. CS2 has its cross and eight glows, four times as bright as they are; what is
	 * brighter than the screen makes the haze there. With the picture of the pistol's fire it looks much the same.
	 */
	private static void ak(float age, Random random, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		float turn = (float) Math.toRadians(between(random, -15F, 15F)), radius = between(random, 3F, 6F), alpha = between(random, 0.745F, 0.9F);
		float left = 1F - age / 0.03F;
		if (left <= 0F) return;
		String fire = textures.containsKey(PISTOL) ? PISTOL : "flash";
		for (int i = 0; i < 4; i++) light("glow", 1F + 4F * i, 9F - 1.2F * i, 0F, 0.8F, 0.4F, 0.17F, 0.3F * left, facing, poseStack, collector);
		for (int i = 0; i < 8; i++) {
			float along = i / 7F, out = 1.6F * (1F - 0.5F * along);
			Vector3f middle = new Vector3f(12F * along, between(random, -out, out), between(random, -out, out));
			light(fire, middle, between(along, 6F, 3.5F) * between(random, 0.8F, 1.2F), random.nextFloat() * (float) Math.PI * 2F, 1F, between(along, 0.85F, 0.6F), between(along, 0.6F, 0.35F), 0.75F * left, facing, poseStack, collector);
		}
		light("flash", 0.5F, radius, turn, 1F, 0.9F, 0.7F, 0.7F * alpha * left, facing, poseStack, collector);
		for (int i = 0; i < 2; i++) light("glow", 1F + 3F * i, 2.6F - 0.8F * i, 0F, 1F, 0.85F, 0.45F, left, facing, poseStack, collector);
	}

	/** Small: a short row of lights with a brighter middle, over at once. */
	private static void glock(float age, Random random, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		String picture = textures.containsKey(PISTOL) ? PISTOL : "flash";
		float left = 1F - age / 0.025F;
		if (left <= 0F) return;
		for (int i = 0; i < 6; i++) {
			float along = i / 5F, tint = random.nextFloat();
			light(picture, 7F * along, 5.5F - 2.5F * along, random.nextFloat() * (float) Math.PI * 2F, between(tint, 0.78F, 0.85F), between(tint, 0.51F, 0.85F), between(tint, 0.31F, 0.85F),
					between(random, 0.7F, 0.78F) * left * 0.5F, facing, poseStack, collector);
		}
		for (int i = 0; i < 4; i++) {
			float along = i / 3F;
			light(picture, 1.5F + 4F * along, 3F - 2F * along, random.nextFloat() * (float) Math.PI * 2F, 0.66F, 0.6F, 0.54F, between(random, 0.27F, 0.35F) * left, facing, poseStack, collector);
		}
		light("glow", 2F, 5F, 0F, 0.93F, 0.6F, 0.35F, GLOW * left, facing, poseStack, collector);
	}

	/** Blue sparks that jump a little way ahead. */
	private static void taser(float age, Random random, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		float left = 1F - age / 0.12F;
		if (left > 0F) {
			light("glow", 1F, 7F, 0F, 0.25F, 0.5F, 1F, 0.5F * left, facing, poseStack, collector);
			light("glow", 1F, 2.5F, 0F, 0.7F, 0.85F, 1F, left, facing, poseStack, collector);
		}
		for (int i = 0; i < 12; i++) {
			float life = between(random, 0.05F, 0.2F);
			Vector3f speed = new Vector3f(between(random, 60F, 260F), between(random, -90F, 90F), between(random, -90F, 90F));
			if (age < life) spark(age, speed, 300F, between(random, 0.01F, 0.03F), 0.2F, 0.55F, 0.8F, 1F, facing, poseStack, collector);
		}
	}

	private static float between(float part, float from, float to) {
		return from + (to - from) * part;
	}

	/** A row of lights along the way of the bullet, large at the muzzle and small at the end. CS2's own view has a smaller one than others see. */
	private static void awp(boolean ownView, float age, Random random, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		for (int i = 0; i < 8; i++) {
			float along = i / 7F, turn = random.nextFloat() * (float) Math.PI * 2F, alpha = between(random, 0.275F, 0.353F) * (ownView ? 1F : 0.8F);
			float left = 1F - age / (0.025F - 0.0075F * along);
			if (left > 0F) {
				if (ownView) light("flash", 1F + 12F * along, 9F - 6F * along, turn, 1F, 0.85F, 0.73F, alpha * left, facing, poseStack, collector);
				else light("flash", 1F + 29F * along, 15F - 14F * along, turn, 1F, 0.85F, 0.73F, alpha * left, facing, poseStack, collector);
			}
			left = 1F - age / 0.024F;
			if (left > 0F) light("glow", 1F + 25F * along, 22F - 16F * along, 0F, 0.93F, 0.6F, 0.35F, between(random, 0.7F, 0.78F) * GLOW * (1F - 0.75F * along) * left, facing, poseStack, collector);
		}
		for (int i = 0; i < 10; i++) {
			float chance = random.nextFloat(), life = 0.025F + 0.325F * chance * chance; // most are short
			Vector3f speed = new Vector3f(between(random, 200F, 401F), between(random, -300F, 300F), between(random, -300F, 300F));
			float radius = between(random, 0.25F, 0.75F) * 0.5F, trail = between(random, 0.009F, 0.036F);
			if (age < life) spark(age, speed, 800F, trail, radius, 1F, 0.95F, 0.5F, facing, poseStack, collector);
		}
	}

	/** A line in the direction it flies in. */
	private static void spark(float age, Vector3f speed, float gravity, float trail, float radius, float r, float g, float b, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		Vector3f head = new Vector3f(speed).mul(age).add(1F, 0F, -gravity * age * age / 2F).mul(UNIT);
		Vector3f way = new Vector3f(speed).add(0F, 0F, -gravity * age);
		Vector3f tail = new Vector3f(way).mul(-Math.min(trail, age + 0.004F) * UNIT).add(head);
		int color = 0xFF000000 | Math.round(r * 255F) << 16 | Math.round(g * 255F) << 8 | Math.round(b * 255F);
		pieces.add(new Piece(away(head, facing, poseStack), RenderTypes.energySwirl(textures.get("glow"), 0F, 0F), (pose, buffer) -> {
			Vector3f from = pose.pose().transformPosition(new Vector3f(tail)), to = pose.pose().transformPosition(new Vector3f(head));
			Vector3f along = new Vector3f(to).sub(from).mul(0.5F), middle = new Vector3f(from).add(along);
			Vector3f side = new Vector3f(along).cross(new Vector3f(0F, 0F, 1F).rotate(facing));
			if (side.lengthSquared() < 1E-12F) return;
			side.normalize(radius * UNIT * pose.pose().getColumn(0, new Vector3f()).length());
			square(buffer, middle, along, side, color, LightCoordsUtil.FULL_BRIGHT);
		}));
	}

	private static float away(Vector3f place, Quaternionf facing, PoseStack poseStack) {
		return -poseStack.last().pose().transformPosition(new Vector3f(place)).dot(new Vector3f(0F, 0F, 1F).rotate(facing));
	}

	private static void smoke(float age, Random random, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		float gone = age / SMOKE_LIFE;
		if (gone >= 1F) return;
		for (int i = 0; i < 4; i++) {
			float turn = random.nextFloat() * (float) Math.PI * 2F, radius = between(random, 2F, 4F) * (1F + 2F * gone), speed = between(random, 100F, 120F);
			int alpha = Math.round(255F * 0.235F * Math.min(1F, (1F - gone) / 0.9F));
			quad(RenderTypes.entityTranslucent(textures.get("smoke_" + i)), new Vector3f(1F + speed * age * (1F - 0.5F * gone), 0F, 0F), radius, turn, alpha << 24 | 0xC8C8C8, light, facing, poseStack, collector);
		}
	}

	private static float between(Random random, float from, float to) {
		return from + (to - from) * random.nextFloat();
	}

	private static void light(String picture, float along, float radius, float turn, float r, float g, float b, float strength, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		light(picture, new Vector3f(along, 0F, 0F), radius, turn, r, g, b, strength, facing, poseStack, collector);
	}

	/** @param place from the muzzle: along the barrel and beside it */
	private static void light(String picture, Vector3f place, float radius, float turn, float r, float g, float b, float strength, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		int color = 0xFF000000 | Math.round(r * strength * 255F) << 16 | Math.round(g * strength * 255F) << 8 | Math.round(b * strength * 255F);
		quad(RenderTypes.energySwirl(textures.get(picture), 0F, 0F), place, radius, turn, color, LightCoordsUtil.FULL_BRIGHT, facing, poseStack, collector); // adds to what is behind
	}

	/** Turned to the camera. Lengths in CS2's units. */
	private static void quad(RenderType type, Vector3f place, float radius, float turn, int color, int light, Quaternionf facing, PoseStack poseStack, SubmitNodeCollector collector) {
		pieces.add(new Piece(away(new Vector3f(place).mul(UNIT), facing, poseStack), type, (pose, buffer) -> {
			Vector3f middle = pose.pose().transformPosition(new Vector3f(place).mul(UNIT));
			float size = radius * UNIT * pose.pose().getColumn(0, new Vector3f()).length();
			Vector3f right = new Vector3f((float) Math.cos(turn), (float) Math.sin(turn), 0F).mul(size).rotate(facing);
			Vector3f up = new Vector3f((float) -Math.sin(turn), (float) Math.cos(turn), 0F).mul(size).rotate(facing);
			square(buffer, middle, right, up, color, light);
		}));
	}

	private static void square(VertexConsumer buffer, Vector3f middle, Vector3f right, Vector3f up, int color, int light) {
		corner(buffer, middle, right, up, -1F, -1F, color, light);
		corner(buffer, middle, right, up, 1F, -1F, color, light);
		corner(buffer, middle, right, up, 1F, 1F, color, light);
		corner(buffer, middle, right, up, -1F, 1F, color, light);
	}

	private static void corner(VertexConsumer buffer, Vector3f middle, Vector3f right, Vector3f up, float x, float y, int color, int light) {
		buffer.addVertex(middle.x + right.x * x + up.x * y, middle.y + right.y * x + up.y * y, middle.z + right.z * x + up.z * y)
				.setColor(color).setUv(x * 0.5F + 0.5F, 0.5F - y * 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0F, 1F, 0F);
	}

	/** A soft spot of light; null without the pictures. */
	static @Nullable Identifier glow() {
		return prepare() ? textures.get("glow") : null;
	}

	/** False without the pictures. */
	private static boolean prepare() {
		Map<String, NativeImage> images = Assets.effects();
		if (images != preparedFor) {
			for (Map.Entry<String, NativeImage> image : images.entrySet()) {
				Identifier id = Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "dynamic/effects/" + image.getKey());
				Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image.getValue()));
				textures.put(image.getKey(), id);
			}
			preparedFor = images;
		}
		return textures.size() >= PICTURES.size();
	}
}
