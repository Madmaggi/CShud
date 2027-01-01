package com.csgomodel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The line of light a bullet leaves for a moment, as CS2's weapon_tracers_assrifle and its kin: from the muzzle to where the own
 * player looked when the gun went off. Only a picture: the arrows fly their own way, and nothing is asked of the server. It ends
 * at blocks and never at a mob or a player, as that would tell of one that is not seen; those in front of it hide it. Only the
 * own shots in first person. Render thread only.
 */
final class Tracer {
	/** CS2's 20500 units. */
	private static final float SPEED = 520F, LONGEST = 30F;
	/** In CS2 it is seen in one or two pictures at close range; here never for less than this, in seconds, so that a slow computer shows it too. */
	private static final float LEAST_TIME = 0.05F, FADE = 0.02F;
	/** At this age it is drawn first, or nothing of it would have left the gun yet. */
	private static final float FIRST_AGE = 0.012F;
	private static final double RANGE = 60D;
	/** Automatic guns show one in so many shots. */
	private static final int EVERY = 3;
	/** It comes into view on this part of its way, which keeps it away from the muzzle. CS2 has 0.2 and 0.3, in smaller rooms. */
	private static final float UNSEEN = 0.1F, SEEN = 0.18F;
	private static final float[] STEPS = {UNSEEN, 0.11F, 0.125F, 0.15F, SEEN, 0.25F, 0.4F, 0.6F, 0.9F, 1F};
	/** Half of the width, for each block away: as thin near as far, like CS2's. The picture is soft, about half of it is seen. */
	private static final float CORE = 0.0036F, HALO = 0.008F;
	/** The view of the hands goes as wide as this. */
	private static final float HANDS = (float) Math.tan(Math.toRadians(35D));
	/** Where it comes from while the scope hides the gun, from the eyes. */
	private static final Vector3f BELOW = new Vector3f(0.12F, -0.25F, -0.8F);

	private record Line(Vec3 from, Vec3 to, boolean warm, long[] born) {}

	private static final List<Line> lines = new ArrayList<>();
	private static @Nullable Kind last;
	private static int shots;

	private Tracer() {}

	static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			if (lines.isEmpty()) return;
			try {
				draw(context.poseStack(), context.submitNodeCollector());
			} catch (Exception e) {
				lines.clear();
				Safety.fail(Safety.Feature.TRACER, e);
			}
		});
	}

	/**
	 * The gun went off.
	 *
	 * @param muzzle as the hands are seen: from the eyes, -Z ahead; null while they are not seen
	 */
	static void fire(Kind kind, LocalPlayer player, float partialTick, @Nullable Vector3f muzzle) {
		if (!ModConfig.tracers || Safety.disabled(Safety.Feature.TRACER) || kind == Kind.TASER) return;
		if (kind != last) shots = 0;
		last = kind;
		if (shots++ % (kind.isAutomatic() ? EVERY : 1) != 0) return;
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		Vector3f from = new Vector3f(muzzle == null ? BELOW : muzzle);
		float wide = (float) Math.tan(Math.toRadians(camera.getFov() / 2D)) / HANDS; // the world is seen with another field of view than the hands
		from.mul(wide, wide, 1F).rotate(camera.rotation());
		Vec3 eyes = camera.position(), far = eyes.add(player.getViewVector(partialTick).scale(RANGE));
		Vec3 to = player.level().clip(new ClipContext(eyes, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
		lines.add(new Line(eyes.add(from.x, from.y, from.z), to, !kind.isAutomatic(), new long[1]));
	}

	private static void draw(PoseStack poseStack, SubmitNodeCollector collector) {
		Identifier picture = Flash.glow();
		if (picture == null || Minecraft.getInstance().level == null) {
			lines.clear();
			return;
		}
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		float view = (float) Math.tan(Math.toRadians(camera.getFov() / 2D)) / HANDS;
		long now = System.nanoTime();
		lines.removeIf(line -> {
			if (line.born[0] == 0L) line.born[0] = now - (long) (FIRST_AGE * 1E9F);
			float age = (now - line.born[0]) / 1E9F;
			Vector3f from = line.from.subtract(camera.position()).toVector3f(), way = line.to.subtract(line.from).toVector3f();
			float length = way.length(), life = Math.max(length / SPEED, LEAST_TIME);
			if (age >= life || length < 1F) return true;
			float head = Math.min(1F, age * SPEED / length), tail = Math.max(0F, head - LONGEST / length), light = Math.min(1F, (life - age) / FADE);
			line(picture, from, way, tail, head, HALO * view, line.warm ? 0x50381C : 0x30302C, light, poseStack, collector);
			line(picture, from, way, tail, head, CORE * view, line.warm ? 0xFFEDB8 : 0xF0F0EC, light, poseStack, collector);
			return false;
		});
	}

	private static void line(Identifier picture, Vector3f from, Vector3f way, float tail, float head, float width, int colour, float light, PoseStack poseStack, SubmitNodeCollector collector) {
		if (head <= UNSEEN) return;
		collector.submitCustomGeometry(poseStack, RenderTypes.energySwirl(picture, 0F, 0F), (pose, buffer) -> { // adds to what is behind
			for (int i = 0; i + 1 < STEPS.length; i++) {
				float a = Math.clamp(STEPS[i], tail, head), b = Math.clamp(STEPS[i + 1], tail, head);
				if (b <= a) continue;
				edge(pose.pose(), buffer, from, way, a, width, shade(colour, light * seen(a)), false);
				edge(pose.pose(), buffer, from, way, b, width, shade(colour, light * seen(b)), true);
			}
		});
	}

	private static float seen(float part) {
		return Math.clamp((part - UNSEEN) / (SEEN - UNSEEN), 0F, 1F);
	}

	private static int shade(int colour, float light) {
		return 0xFF000000 | Math.round((colour >> 16 & 0xFF) * light) << 16 | Math.round((colour >> 8 & 0xFF) * light) << 8 | Math.round((colour & 0xFF) * light);
	}

	/** Two corners, across the line as it is seen from the eyes. */
	private static void edge(Matrix4f pose, VertexConsumer buffer, Vector3f from, Vector3f way, float part, float width, int colour, boolean back) {
		Vector3f middle = new Vector3f(way).mul(part).add(from), side = new Vector3f(way).cross(middle);
		if (side.lengthSquared() > 1E-12F) side.normalize(width * middle.length());
		for (int i = 0; i < 2; i++) {
			float s = i == 0 == back ? 1F : -1F;
			buffer.addVertex(pose, middle.x + side.x * s, middle.y + side.y * s, middle.z + side.z * s)
					.setColor(colour).setUv(0.5F, 0.5F + 0.5F * s).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(0F, 1F, 0F);
		}
	}
}
