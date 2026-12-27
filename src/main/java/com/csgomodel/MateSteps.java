package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The steps of the others in the team as CS2's. Only a step that the server has sent is given another sound: when and
 * where one is heard, and how far away at most, stays the server's decision, and nothing is added. Client thread only.
 */
public final class MateSteps {
	/** The place on this screen is a little behind the one the server took the sound from. */
	private static final double NEAR = 3D;
	/** CS2 does not let two steps of one player overlap (block_duration). */
	private static final long APART = 150L;
	/** From CS2's distance_volume_mapping_curve: metres, volume. A step beside the ear is quieter than one a little away. */
	private static final float[][] VOLUMES = {{1.26F, 0.45F}, {2.96F, 1F}, {10.22F, 0.489F}, {27.81F, 0.03F}, {27.94F, 0F}};
	/** Of CS2's sound the place is this much above the feet (position_offset). */
	private static final double ABOVE = 0.5D;
	/** occlusion_intensity */
	private static final float BEHIND_WALL = 1F - 0.375F;

	private static final RandomSource RANDOM = RandomSource.create();
	private static final Map<UUID, Long> last = new HashMap<>();
	private static @Nullable ClientLevel level;

	private MateSteps() {}

	/** The server lets a sound be heard. True if it is a step of someone in the team; CS2's is then heard instead. */
	public static boolean replace(double x, double y, double z, SoundEvent sound, SoundSource source) {
		if (source != SoundSource.PLAYERS || !ModConfig.teamSteps || Safety.disabled(Safety.Feature.SOUND)) return false;
		try {
			Footsteps.Ground ground = Footsteps.of(sound);
			LocalPlayer own = Minecraft.getInstance().player;
			if (ground == null || own == null || !Sounds.hasSteps(ground)) return false;
			AbstractClientPlayer mate = whose(own, x, y, z);
			if (mate == null) return false;
			if (level != own.level()) {
				level = Minecraft.getInstance().level;
				last.clear();
				CsgoModelClient.LOGGER.info("[cshud] steps of the team arrive from the server: {}", sound.location());
			}
			long now = System.nanoTime() / 1_000_000L;
			Long before = last.get(mate.getUUID());
			if (before != null && now - before < APART) return true;
			last.put(mate.getUUID(), now);
			// the game gives dirt the sounds of gravel
			if (ground == Footsteps.Ground.DIRT && own.level().getBlockState(BlockPos.containing(x, y - 0.2D, z)).is(Blocks.GRAVEL)) ground = Footsteps.Ground.GRAVEL;
			Vec3 ear = own.getEyePosition(), foot = new Vec3(x, y + ABOVE, z);
			boolean wall = own.level().clip(new ClipContext(ear, foot, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, own)).getType() != HitResult.Type.MISS;
			Sounds.mateStep(ground, volume((float) ear.distanceTo(foot)) * (wall ? BEHIND_WALL : 1F), pitch(ground, RANDOM.nextFloat()), foot, wall);
			return true;
		} catch (Exception e) {
			Safety.fail(Safety.Feature.SOUND, e);
			return false;
		}
	}

	/** Whoever is closest must be of the team (as for the models): the steps of made up players stay. */
	private static @Nullable AbstractClientPlayer whose(LocalPlayer own, double x, double y, double z) {
		AbstractClientPlayer closest = null;
		double distance = NEAR * NEAR;
		for (AbstractClientPlayer player : Minecraft.getInstance().level.players()) {
			double d = player.distanceToSqr(x, y, z);
			if (player == own || d > distance) continue;
			distance = d;
			closest = player;
		}
		return closest != null && closest.getUUID().version() == 4 && Skins.isMate(closest.getGameProfile().name()) ? closest : null;
	}

	static float volume(float metres) {
		if (metres <= VOLUMES[0][0]) return VOLUMES[0][1];
		for (int i = 1; i < VOLUMES.length; i++) {
			float[] a = VOLUMES[i - 1], b = VOLUMES[i];
			if (metres <= b[0]) return a[1] + (b[1] - a[1]) * (metres - a[0]) / (b[0] - a[0]);
		}
		return 0F;
	}

	/** pitch, pitch_random_min and _max of T_(material).StepLeft */
	private static float pitch(Footsteps.Ground ground, float random) {
		return switch (ground) {
			case CONCRETE -> 1.1F;
			case MUD -> 1F;
			case GRASS -> 0.9F + 0.2F * random;
			case GRAVEL -> 0.93F + 0.14F * random;
			case SAND -> 0.93F + 0.07F * random;
			default -> 0.93F + 0.08F * random;
		};
	}
}
