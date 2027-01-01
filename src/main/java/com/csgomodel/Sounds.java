package com.csgomodel;

import com.mojang.blaze3d.audio.SoundBuffer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Sounds of what the own player does, heard only here. Those of the knife and the gun are added, and sounds from the
 * server stay as they are, as they may belong to someone else; only the arrows of the own Terminator give way to the gun, steps of the team to CS2's (MateSteps), and the sound of the own player being hit. The own steps are made on this side, so CS2's take
 * their place. Read from the "sounds" folder next to the models. Everything but loading runs on the client thread.
 */
public final class Sounds {
	/**
	 * Volume at the full setting, and the files (one is picked at random). A shot at the default setting is about as loud as the game's bow.
	 * For what is heard over and over also CS2's pitch and how far it strays from it each time; the AK, the M4A4 and the Zeus, which do not stray there, do a little.
	 */
	enum Cue {
		KNIFE_DRAW(0.6F, "knife_draw"),
		KNIFE_SWING(1F, 1.01F, -0.06F, 0.06F, "knife_swing_1", "knife_swing_2"),
		GUN_DRAW(0.9F, "gun_draw"),
		GUN_SHOT(1F, 1F, -0.015F, 0.015F, "gun_shot_1", "gun_shot_2", "gun_shot_3"),
		/** Louder in its files than the AK, so that both are heard the same. */
		AWP_DRAW(0.9F, "awp_draw"),
		AWP_SHOT(0.7F, 1F, -0.03F, 0.03F, "awp_shot_1", "awp_shot_2"),
		AWP_BOLT_BACK(0.6F, "awp_bolt_back"),
		AWP_BOLT_FORWARD(0.6F, "awp_bolt_forward"),
		AWP_ZOOM_IN(0.8F, "awp_zoom_in"), AWP_ZOOM_OUT(0.8F, "awp_zoom_out"),
		BUTTERFLY_DRAW(0.5F, "butterfly_draw"),
		SPIN_1(0.6F, "butterfly_spin_1a"), SPIN_1_BACK(0.6F, "butterfly_spin_1b"),
		SPIN_2(0.6F, "butterfly_spin_2a"), SPIN_2_BACK(0.6F, "butterfly_spin_2b"),
		SPIN_3(0.6F, "butterfly_spin_3a"), SPIN_3_BACK(0.6F, "butterfly_spin_3b"),
		GLOCK_DRAW(0.6F, "glock_draw"), GLOCK_SHOT(1F, 0.9F, -0.03F, 0F, "glock_shot"),
		DEAGLE_DRAW(0.9F, "deagle_draw"), DEAGLE_SHOT(0.9F, 1F, -0.03F, 0.03F, "deagle_shot_1", "deagle_shot_2"),
		M4A4_DRAW(0.6F, "m4a4_draw"), M4A4_SHOT(0.95F, 1.1F, -0.015F, 0.015F, "m4a4_shot_1", "m4a4_shot_2", "m4a4_shot_3", "m4a4_shot_4"),
		MP9_DRAW(0.9F, "mp9_draw"), MP9_SHOT(0.85F, 1F, -0.03F, 0.03F, "mp9_shot_1", "mp9_shot_2", "mp9_shot_3", "mp9_shot_4"),
		TASER_DRAW(1F, "taser_draw"), TASER_SHOT(0.75F, 1F, -0.015F, 0.015F, "taser_shot"),
		BOWIE_DRAW(1F, "bowie_draw"), PUSH_DRAW(1F, "push_draw"), SKELETON_DRAW(1F, "skeleton_draw"), KUKRI_DRAW(1F, "kukri_draw"), TALON_DRAW(1F, "talon_draw"),
		PUSH_SWING(0.5F, "push_swing_1", "push_swing_2", "push_swing_3"),
		C4_DRAW(0.7F, "c4_draw"), C4_INITIATE(0.7F, "c4_initiate"), C4_PLANT(0.6F, "c4_plant"),
		C4_KEY(0.4F, "c4_key_1", "c4_key_2", "c4_key_3", "c4_key_4", "c4_key_5", "c4_key_6", "c4_key_7"),
		SMOKE_DRAW(0.5F, "smoke_draw"), SMOKE_THROW(1F, "smoke_throw"),
		FLASHBANG_DRAW(1F, "flashbang_draw"), FLASHBANG_THROW(1F, "flashbang_throw"),
		HE_DRAW(0.75F, "hegrenade_draw"), HE_THROW(1F, "hegrenade_throw"),
		VICTORY(0.6F, "victory"), DEFEAT(0.6F, "defeat"),
		/** Somebody else, or the own player, is ready. */
		BUY(0.8F, "buy"), PICK_UP(1F, "pick_up"),
		COUNT(0.9F, "count"),
		/** The voice of the Phoenix. */
		DEATH(0.8F, "death_1", "death_2", "death_3", "death_4", "death_5"),
		/** Hit with and without armour, and the flesh that is heard with the latter. */
		HURT_ARMOR(1F, "hurt_armor_1", "hurt_armor_2", "hurt_armor_3", "hurt_armor_4", "hurt_armor_5", "hurt_armor_6", "hurt_armor_7", "hurt_armor_8"),
		HURT_BODY(1F, "hurt_body_1", "hurt_body_2", "hurt_body_3", "hurt_body_4", "hurt_body_5"),
		HURT_FLESH(1F, "hurt_flesh_1", "hurt_flesh_2", "hurt_flesh_3", "hurt_flesh_4"),
		LETS_GO(0.8F, "lets_go_1", "lets_go_2", "lets_go_3", "lets_go_4", "lets_go_5", "lets_go_6", "lets_go_7", "lets_go_8", "lets_go_9"),
		START_MUSIC(0.4F, "start_1", "start_2"),
		/** With what is told on the screen. The dragon's is heard every second, the first of the leaps for everyone who comes. */
		ALERT_SCORE(0.7F, "alert_score"), ALERT_MOBS(0.8F, "alert_mobs"), ALERT_ENRAGED(1F, "alert_enraged"),
		ALERT_DRAGON(0.6F, "alert_dragon"), ALERT_DRAGON_NOW(0.8F, "alert_dragon_now"),
		ALERT_LEAPED(0.6F, "alert_leaped"), ALERT_ALL_LEAPED(0.7F, "alert_all_leaped"),
		ALERT_COMPLETE(0.7F, "alert_complete"), ALERT_MIMIC(0.7F, "alert_mimic"), ALERT_KEY(0.8F, "alert_key"),
		/** A mask or Phoenix keeps the player alive, and can do so again. */
		ALERT_SAVED(0.9F, "alert_saved"), ALERT_READY(0.6F, "alert_ready"),
		/** In the settings: another tab, a list of values, one of them, and the mouse over something. */
		MENU_TAB(0.6F, "menu_tab"), MENU_OPEN(0.6F, "menu_open"), MENU_PICK(0.8F, "menu_pick"), MENU_HOVER(0.4F, "menu_hover"), MENU_SHOW(0.7F, "menu_show");

		private final float volume, pitch, lower, higher;
		private final String[] files;
		private int last = -1;

		Cue(float volume, String... files) {
			this(volume, 1F, 0F, 0F, files);
		}

		Cue(float volume, float pitch, float lower, float higher, String... files) {
			this.volume = volume;
			this.pitch = pitch;
			this.lower = lower;
			this.higher = higher;
			this.files = files;
		}

		/** The guns, but not the AWP: its files ring by themselves, and CS2 adds nothing (reverb_wet). */
		private boolean echoes() {
			return switch (this) {
				case GUN_SHOT, GLOCK_SHOT, DEAGLE_SHOT, M4A4_SHOT, MP9_SHOT, TASER_SHOT -> true;
				default -> false;
			};
		}

		private float nextPitch() {
			return pitch + lower + (higher - lower) * RANDOM.nextFloat();
		}

		/** Not the same twice in a row, if there are more. */
		private String nextFile() {
			last = last < 0 || files.length == 1 ? RANDOM.nextInt(files.length) : (last + 1 + RANDOM.nextInt(files.length - 1)) % files.length;
			return files[last];
		}

		/** With what the user has set for sounds of this kind; a weapon's own volume comes on top. */
		private float loud() {
			return volume * (name().startsWith("MENU") ? 100 : name().startsWith("ALERT") ? ModConfig.alertVolume : name().startsWith("HURT") ? ModConfig.stepVolume
					: ordinal() >= VICTORY.ordinal() ? ModConfig.effectVolume : 100) / 100F;
		}
	}

	private record Clip(AudioFormat format, byte[] data) {}

	/** The game has few channels for streamed sounds and needs some for music: a new sound ends the oldest of ours. */
	private static final int MOST_AT_ONCE = 3;
	/** Weapons are played as short sounds, of which there can be many, so that nothing cuts off a shot; the guns of the Terminator overlap the most. */
	private static final int MOST_WEAPONS_AT_ONCE = 16, MOST_ECHOES_AT_ONCE = 8;
	/** Steps are counted apart, so that running does not cut off a shot. */
	private static final int MOST_STEPS_AT_ONCE = 3, MOST_MATE_STEPS_AT_ONCE = 12;
	/** At the full setting; at the default one a step is about twice as loud as the game's (the files are all made equally loud). */
	private static final float STEP_VOLUME = 0.5F;
	/** With a lot of speed the game steps up to every tick, which would only be noise. Sprinting takes about 6. */
	private static final int STEP_TICKS = 3;
	/** When the hand works the bolt in the motion of the AWP's shot. */
	private static final int BOLT_BACK_TICKS = 11, BOLT_FORWARD_TICKS = 17;
	/** When the code is typed in the motion of planting the bomb, and when CS2's bomb is planted. */
	private static final int INITIATE_TICKS = 2, PLANTED_TICKS = 64;
	private static final List<Integer> KEY_TICKS = List.of(13, 19, 25, 29, 33, 39, 43);
	/** Blocks from the own player within which an arrow can be the own one. */
	private static final double ARROW_NEAR = 3D;
	/** CS2 plays no second one within this time (block_duration), and at most three at once, here two parts each. */
	private static final long HURT_APART = 100_000_000L;
	private static final int MOST_HURTS_AT_ONCE = 6;
	private static final float FLESH_PITCH = 1.3F;
	/** The server's place of the own player is a little behind. */
	private static final double HURT_NEAR = 2D;
	/** In the air at least this long to be heard landing: every jump, but not walking down stairs or a single block. */
	private static final int LANDING_AIR_TICKS = 5;
	/** Landings vary this much in pitch either way, as in CS2. */
	private static final float LANDING_PITCH = 0.06F;

	private static volatile @Nullable Map<String, Clip> clips;
	private static volatile Map<Footsteps.Ground, List<String>> steps = Map.of();
	private static volatile Map<Footsteps.Ground, List<String>> landings = Map.of();
	private static final RandomSource RANDOM = RandomSource.create();
	private static final Deque<SoundInstance> playing = new ArrayDeque<>();
	private static final Deque<SoundInstance> echoes = new ArrayDeque<>();
	private static final Deque<SoundInstance> playingSteps = new ArrayDeque<>();
	private static final Deque<SoundInstance> mateSteps = new ArrayDeque<>();
	/** Ends the name of a step as it sounds through a wall. */
	private static final String BEHIND_WALL = "_wall";
	private static final AttackReader attacks = new AttackReader();
	/** For the automatic guns, whose shots do not wait for the next tick. */
	private static final AttackReader automatic = new AttackReader();
	private static int slot = -1;
	private static @Nullable Item item;
	private static @Nullable Kind kind;
	private static int sinceShot = Integer.MAX_VALUE;
	private static int inspectStart;
	private static boolean inspectBack;
	private static final Deque<SoundInstance> music = new ArrayDeque<>();
	private static final Deque<SoundInstance> starting = new ArrayDeque<>(), menu = new ArrayDeque<>();
	private static int lastStepTick;
	private static @Nullable String lastStep;
	private static int airTicks;
	private static final Deque<SoundInstance> hurts = new ArrayDeque<>();
	private static long lastHurt;

	private Sounds() {}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (Safety.disabled(Safety.Feature.SOUND)) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				Safety.fail(Safety.Feature.SOUND, e);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			if (Safety.disabled(Safety.Feature.SOUND)) return;
			try {
				frame();
			} catch (Exception e) {
				Safety.fail(Safety.Feature.SOUND, e);
			}
		});
	}

	/** Called on the loading thread. Without the files the mod is silent. */
	static void load(Path assetFolder) {
		Path folder = assetFolder.resolve("sounds");
		if (!Files.isDirectory(folder)) {
			CsgoModelClient.LOGGER.warn("[cshud] no sound folder at {}, no sounds are added", folder);
			return;
		}
		try {
			Map<String, Clip> loaded = new HashMap<>();
			for (Cue cue : Cue.values()) {
				for (String file : cue.files) {
					Path path = folder.resolve(file + ".wav");
					if (Files.exists(path)) loaded.put(file, read(path));
					else CsgoModelClient.LOGGER.warn("[cshud] no sound at {}", path);
				}
			}
			Map<Footsteps.Ground, List<String>> foundSteps = readGrounds(folder, "step", loaded);
			Map<Footsteps.Ground, List<String>> foundLandings = readGrounds(folder, "land", loaded);
			clips = loaded;
			steps = foundSteps;
			landings = foundLandings;
			CsgoModelClient.LOGGER.info("[cshud] {} sounds loaded", loaded.size());
		} catch (Exception e) {
			Safety.fail(Safety.Feature.SOUND, e);
		}
	}

	private static Clip read(Path file) throws Exception {
		try (AudioInputStream in = AudioSystem.getAudioInputStream(file.toFile())) {
			return new Clip(in.getFormat(), in.readAllBytes());
		}
	}

	/** As many files as there are of each: step_dirt_1.wav, step_dirt_2.wav and so on. */
	private static Map<Footsteps.Ground, List<String>> readGrounds(Path folder, String what, Map<String, Clip> loaded) throws Exception {
		Map<Footsteps.Ground, List<String>> found = new EnumMap<>(Footsteps.Ground.class);
		for (Footsteps.Ground ground : Footsteps.Ground.values()) {
			List<String> files = new ArrayList<>();
			while (true) {
				String file = what + "_" + ground.name().toLowerCase(Locale.ROOT) + "_" + (files.size() + 1);
				Path path = folder.resolve(file + ".wav");
				if (!Files.exists(path)) break;
				loaded.put(file, read(path));
				files.add(file);
			}
			if (!files.isEmpty()) found.put(ground, files);
			else CsgoModelClient.LOGGER.warn("[cshud] no {} sounds for {}, the game's are kept", what, ground);
		}
		return found;
	}

	private static boolean isOn() {
		return ModConfig.sound && CsgoModelClient.isActive() && Assets.get() != null && clips != null;
	}

	/** For the weapon in the own hand, which can be there outside of dungeons too. */
	private static boolean hasWeapons() {
		return ModConfig.sound && (CsgoModelClient.isActive() || CsgoModelClient.areItemsActive()) && Assets.get() != null && clips != null;
	}

	/** The game is about to play a step. True if that sound is ours to replace; it then stays silent. */
	public static boolean step(Entity entity, BlockState on) {
		if (Safety.disabled(Safety.Feature.SOUND) || entity != Minecraft.getInstance().player) return false;
		try {
			if (!isOn()) return false;
			Footsteps.Ground ground = Footsteps.of(on);
			List<String> files = ground == null ? null : steps.get(ground);
			if (files == null) return false;
			if (airTicks >= LANDING_AIR_TICKS && landings.containsKey(ground)) return true; // the landing itself is heard, see updateLanding
			int since = entity.tickCount - lastStepTick;
			if (since >= 0 && since < STEP_TICKS) return true;
			lastStepTick = entity.tickCount;
			playStep(files, 1F);
			return true;
		} catch (Exception e) {
			Safety.fail(Safety.Feature.SOUND, e);
			return false;
		}
	}

	private static void playStep(List<String> files, float pitch) {
		String file = files.get(RANDOM.nextInt(files.size()));
		if (file.equals(lastStep)) file = files.get((files.indexOf(file) + 1) % files.size()); // not the same twice in a row
		lastStep = file;
		play(file, STEP_VOLUME * ModConfig.stepVolume / 100F, pitch, playingSteps, MOST_STEPS_AT_ONCE);
	}

	static boolean hasSteps(Footsteps.Ground ground) {
		return isOn() && steps.containsKey(ground);
	}

	/** @param share of the loudest a step can be, which is that of the own ones */
	static void mateStep(Footsteps.Ground ground, float share, float pitch, Vec3 place, boolean wall) {
		List<String> files = steps.get(ground);
		String file = files.get(RANDOM.nextInt(files.size()));
		play(wall ? file + BEHIND_WALL : file, clips.get(file), STEP_VOLUME * share * ModConfig.stepVolume / 100F, pitch, place, true, mateSteps, MOST_MATE_STEPS_AT_ONCE);
	}

	/** The audio of a weapon, a step of the team or of being hit, for the game's store of short sounds, which asks once for each. Null: not ours. */
	public static @Nullable CompletableFuture<SoundBuffer> shortSound(Identifier location) {
		if (location.getNamespace().equals(CsgoModelClient.MOD_ID) && location.getPath().contains(Echo.MARK)) return echo(location.getPath());
		SoundBuffer buffer = buffer(location);
		return buffer == null ? null : CompletableFuture.completedFuture(buffer);
	}

	/** Worked out next to the game, which would stand still for a moment; it is heard a moment later the first time. */
	private static @Nullable CompletableFuture<SoundBuffer> echo(String path) {
		int mark = path.indexOf(Echo.MARK);
		Clip clip = clips == null ? null : clips.get(path.substring(path.lastIndexOf('/') + 1, mark));
		if (clip == null) return null;
		Echo.Room room = Echo.Room.valueOf(path.substring(mark + Echo.MARK.length()).replace(".ogg", "").toUpperCase(Locale.ROOT));
		AudioFormat format = new AudioFormat(clip.format.getSampleRate() / 2F, 16, 2, true, false);
		return CompletableFuture.supplyAsync(() -> {
			byte[] data;
			try {
				data = Echo.of(clip.data, clip.format, room);
			} catch (Exception e) {
				Safety.fail(Safety.Feature.SOUND, e);
				data = new byte[4]; // the game waits for something to play
			}
			return new SoundBuffer(BufferUtils.createByteBuffer(data.length).put(data).flip(), format);
		});
	}

	private static @Nullable SoundBuffer buffer(Identifier location) {
		if (!location.getNamespace().equals(CsgoModelClient.MOD_ID) || clips == null) return null;
		String name = location.getPath().substring(location.getPath().lastIndexOf('/') + 1).replace(".ogg", "");
		boolean wall = name.endsWith(BEHIND_WALL);
		Clip clip = clips.get(wall ? name.substring(0, name.length() - BEHIND_WALL.length()) : name);
		if (clip == null) return null;
		if (wall) clip = muffled(clip);
		return new SoundBuffer(BufferUtils.createByteBuffer(clip.data.length).put(clip.data).flip(), clip.format);
	}

	/** Without most of what is above 1 kHz. The files of steps are 16 bit with one channel. */
	private static Clip muffled(Clip clip) {
		if (clip.format.getSampleSizeInBits() != 16 || clip.format.getChannels() != 1 || clip.format.isBigEndian()) return clip;
		float follow = 1F - (float) Math.exp(-2D * Math.PI * 1000D / clip.format.getSampleRate()), value = 0F;
		byte[] out = new byte[clip.data.length];
		for (int i = 0; i + 1 < out.length; i += 2) {
			value += ((short) (clip.data[i] & 0xFF | clip.data[i + 1] << 8) - value) * follow;
			int sample = Math.round(value);
			out[i] = (byte) sample;
			out[i + 1] = (byte) (sample >> 8);
		}
		return new Clip(clip.format, out);
	}

	/** Lets the own player be heard landing after a jump or a fall, which the game does only for a fall that hurts. */
	private static void updateLanding(LocalPlayer player) {
		int before = airTicks;
		boolean falling = !player.onGround() && !player.isInWater() && !player.isInLava() && !player.onClimbable()
				&& !player.isPassenger() && !player.getAbilities().flying;
		airTicks = falling ? airTicks + 1 : 0;
		if (before < LANDING_AIR_TICKS || !player.onGround() || !isOn()) return;
		BlockState feet = player.level().getBlockState(player.blockPosition()); // a carpet or snow
		Footsteps.Ground ground = Footsteps.of(feet.is(BlockTags.INSIDE_STEP_SOUND_BLOCKS) || feet.is(BlockTags.COMBINATION_STEP_SOUND_BLOCKS)
				? feet : player.level().getBlockState(player.getOnPos()));
		List<String> files = ground == null ? null : landings.get(ground);
		if (files == null) return;
		lastStepTick = player.tickCount;
		playStep(files, 1F + (RANDOM.nextFloat() * 2F - 1F) * LANDING_PITCH);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			slot = -1;
			airTicks = 0;
			return;
		}
		updateLanding(player);
		attacks.update(player);
		if (!hasWeapons()) {
			slot = -1;
			return;
		}
		ItemStack held = player.getMainHandItem();
		Kind now = Kind.inHand(player);
		int selected = player.getInventory().getSelectedSlot();
		if (selected != slot || held.getItem() != item && !(held.isEmpty() && now != null) || now != kind) {
			slot = selected;
			item = held.getItem();
			kind = now;
			sinceShot = Integer.MAX_VALUE;
			if (now != null) play(switch (now) {
				case KARAMBIT -> Cue.KNIFE_DRAW;
				case BUTTERFLY -> Cue.BUTTERFLY_DRAW;
				case AK -> Cue.GUN_DRAW;
				case AWP -> Cue.AWP_DRAW;
				case GLOCK -> Cue.GLOCK_DRAW;
				case DEAGLE -> Cue.DEAGLE_DRAW;
				case M4A4 -> Cue.M4A4_DRAW;
				case MP9 -> Cue.MP9_DRAW;
				case TASER -> Cue.TASER_DRAW;
				case BOWIE -> Cue.BOWIE_DRAW;
				case PUSH -> Cue.PUSH_DRAW;
				case SKELETON -> Cue.SKELETON_DRAW;
				case KUKRI -> Cue.KUKRI_DRAW;
				case TALON -> Cue.TALON_DRAW;
				case C4 -> Cue.C4_DRAW;
				case SMOKE -> Cue.SMOKE_DRAW;
				case FLASHBANG -> Cue.FLASHBANG_DRAW;
				case HE -> Cue.HE_DRAW;
			});
		} else if (now != null && !now.isAutomatic() && attacks.attacked(now, held)) {
			sinceShot = 0;
			if (now != Kind.C4) play(attack(now)); // the bomb is heard on the way, see below
		} else if (now == Kind.AWP && sinceShot < BOLT_FORWARD_TICKS) {
			sinceShot++;
			if (sinceShot == BOLT_BACK_TICKS) play(Cue.AWP_BOLT_BACK);
			else if (sinceShot == BOLT_FORWARD_TICKS) play(Cue.AWP_BOLT_FORWARD);
		} else if (now == Kind.C4 && sinceShot < PLANTED_TICKS) {
			sinceShot++;
			if (sinceShot == INITIATE_TICKS) play(Cue.C4_INITIATE);
			else if (KEY_TICKS.contains(sinceShot)) play(Cue.C4_KEY);
			else if (sinceShot == PLANTED_TICKS) play(Cue.C4_PLANT);
		} else if (now == Kind.BUTTERFLY) {
			inspectButterfly(player);
		}
	}

	/** Each picture, so that the shots of an automatic gun are as even as they are seen. */
	private static void frame() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		automatic.update(player);
		if (kind == null || !kind.isAutomatic() || !hasWeapons() || Kind.inHand(player) != kind || player.getInventory().getSelectedSlot() != slot) return;
		if (automatic.attacked(kind, player.getMainHandItem())) play(attack(kind));
	}

	private static Cue attack(Kind kind) {
		return switch (kind) {
			case C4 -> Cue.C4_INITIATE;
			case GLOCK -> Cue.GLOCK_SHOT;
			case KARAMBIT, BUTTERFLY, BOWIE, SKELETON, KUKRI, TALON -> Cue.KNIFE_SWING;
			case PUSH -> Cue.PUSH_SWING;
			case DEAGLE -> Cue.DEAGLE_SHOT;
			case M4A4 -> Cue.M4A4_SHOT;
			case MP9 -> Cue.MP9_SHOT;
			case TASER -> Cue.TASER_SHOT;
			case AK -> Cue.GUN_SHOT;
			case AWP -> Cue.AWP_SHOT;
			case SMOKE -> Cue.SMOKE_THROW;
			case FLASHBANG -> Cue.FLASHBANG_THROW;
			case HE -> Cue.HE_THROW;
		};
	}

	/** While it is looked at, the butterfly knife is flipped around the hand and back. */
	private static void inspectButterfly(LocalPlayer player) {
		Spin.Motion motion = Spin.motion(Inspect.clip());
		if (motion == null) return;
		if (inspectStart != Inspect.startTick()) {
			inspectStart = Inspect.startTick();
			inspectBack = false;
			play(Spin.isFirst(motion) ? Cue.SPIN_1 : Spin.isLast(motion) ? Cue.SPIN_3 : Cue.SPIN_2);
		} else if (!inspectBack && player.tickCount - inspectStart >= motion.back() * 20F) {
			inspectBack = true;
			play(Spin.isFirst(motion) ? Cue.SPIN_1_BACK : Spin.isLast(motion) ? Cue.SPIN_3_BACK : Cue.SPIN_2_BACK);
		}
	}

	/** An arrow is let go somewhere. True if it is ours to replace; it then stays silent, and the gun is heard at the end of the tick. */
	public static boolean arrow(double x, double y, double z, SoundEvent sound) {
		if (sound != SoundEvents.ARROW_SHOOT && !sound.location().equals(SoundEvents.ARROW_SHOOT.location()) || Safety.disabled(Safety.Feature.SOUND)) return false;
		try {
			LocalPlayer player = Minecraft.getInstance().player;
			if (player == null || !CsgoModelClient.isActive() && !CsgoModelClient.areItemsActive() || Assets.get() == null || player.distanceToSqr(x, y, z) > ARROW_NEAR * ARROW_NEAR) return false;
			return AttackReader.noteArrow(player) && hasWeapons() && clips.containsKey("gun_shot_1");
		} catch (Exception e) {
			Safety.fail(Safety.Feature.SOUND, e);
			return false;
		}
	}

	/** The server lets a sound be heard. True if it is that of the own player being hit, which CS2's then replaces. */
	public static boolean hurt(double x, double y, double z, SoundEvent sound) {
		if (Safety.disabled(Safety.Feature.SOUND) || !sound.location().equals(SoundEvents.PLAYER_HURT.location())) return false;
		try {
			Minecraft minecraft = Minecraft.getInstance();
			LocalPlayer own = minecraft.player;
			if (own == null || minecraft.level == null) return false;
			double distance = own.distanceToSqr(x, y, z);
			if (distance > HURT_NEAR * HURT_NEAR) return false;
			// many enemies in a dungeon are players too, and are heard the same when they are hit
			for (AbstractClientPlayer other : minecraft.level.players()) if (other != own && other.distanceToSqr(x, y, z) <= distance) return false;
			return hurt(own);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.SOUND, e);
			return false;
		}
	}

	/** The game itself is about to let someone be heard who is hit. */
	public static boolean hurt(Entity entity, SoundEvent sound) {
		if (Safety.disabled(Safety.Feature.SOUND) || entity != Minecraft.getInstance().player || !sound.location().equals(SoundEvents.PLAYER_HURT.location())) return false;
		try {
			return hurt((LocalPlayer) entity);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.SOUND, e);
			return false;
		}
	}

	private static boolean hurt(LocalPlayer player) {
		if (!ModConfig.hurtSound || !isOn()) return false;
		boolean armor = !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
		Cue cue = armor ? Cue.HURT_ARMOR : Cue.HURT_BODY;
		if (!clips.containsKey(cue.files[0])) return false; // older assets
		long now = System.nanoTime();
		if (now - lastHurt < HURT_APART) return true;
		lastHurt = now;
		playHurt(cue, armor ? 1F : 0.99F + 0.02F * RANDOM.nextFloat());
		if (!armor && clips.containsKey(Cue.HURT_FLESH.files[0])) playHurt(Cue.HURT_FLESH, FLESH_PITCH);
		return true;
	}

	private static void playHurt(Cue cue, float pitch) {
		String file = cue.files[RANDOM.nextInt(cue.files.length)];
		play(file, clips.get(file), cue.loud(), pitch, null, true, hurts, MOST_HURTS_AT_ONCE);
	}

	/** The music for a won or a lost run. */
	static void end(Cue cue) {
		if (Safety.disabled(Safety.Feature.SOUND) || !isOn() || !GameHud.isOn() || !clips.containsKey(cue.files[0])) return;
		play(cue.files[0], cue.loud(), 1F, music, 1);
	}

	/** What belongs to the start of a run and to dying. Apart from the weapons, so that none cuts off the other. */
	static void start(Cue cue) {
		if (Safety.disabled(Safety.Feature.SOUND) || !isOn()) return;
		List<String> there = java.util.Arrays.stream(cue.files).filter(clips::containsKey).toList(); // older assets have fewer
		if (!there.isEmpty()) play(there.get(RANDOM.nextInt(there.size())), cue.loud(), 1F, starting, MOST_AT_ONCE);
	}

	/** What goes with a message; silent if the part of the display that shows it is hidden. */
	static void alert(Cue cue, HudPart part) {
		if (GameHud.isOn() && part.isShown()) start(cue);
	}

	static void scope(boolean in) {
		Cue cue = in ? Cue.AWP_ZOOM_IN : Cue.AWP_ZOOM_OUT;
		if (!Safety.disabled(Safety.Feature.SOUND) && isOn() && clips.containsKey(cue.files[0])) play(cue);
	}

	/** In the settings: how loud the weapon is with that volume. */
	static void sample(Kind kind, int volume) {
		menu(attack(kind), volume / 100F);
	}

	/** For the settings, also outside of a dungeon. */
	static void menu(Cue cue) {
		menu(cue, 1F);
	}

	private static void menu(Cue cue, float share) {
		if (Safety.disabled(Safety.Feature.SOUND) || !ModConfig.sound || clips == null || !clips.containsKey(cue.files[0])) return;
		float pitch = cue == Cue.MENU_TAB ? 1.2F : cue == Cue.MENU_HOVER ? 1.4F : 1F; // CS2's
		play(cue.files[0], clips.get(cue.files[0]), cue.loud() * share, pitch, null, true, menu, MOST_AT_ONCE);
	}

	static void startMusic() {
		if (Safety.disabled(Safety.Feature.SOUND) || !isOn()) return;
		String file = Cue.START_MUSIC.files[RANDOM.nextInt(Cue.START_MUSIC.files.length)];
		if (clips.containsKey(file)) play(file, Cue.START_MUSIC.loud(), 1F, music, 1);
	}

	/** Of the weapon in the own hand. */
	private static void play(Cue cue) {
		if (!clips.containsKey(cue.files[0])) return;
		String file = cue.nextFile();
		Clip clip = clips.get(file);
		LocalPlayer player = Minecraft.getInstance().player;
		float pitch = cue.nextPitch(), volume = cue.loud() * (player == null ? 1F : Loadout.inHand(player).volume() / 100F);
		play(file, clip, volume, pitch, null, true, playing, MOST_WEAPONS_AT_ONCE);
		if (!ModConfig.echo || !cue.echoes() || player == null || clip.format.getSampleSizeInBits() != 16 || clip.format.isBigEndian()) return;
		Echo.Room room = Echo.around(player);
		if (room != null) play(file + room.ending(), clip, volume, pitch, null, true, echoes, MOST_ECHOES_AT_ONCE);
	}

	private static void play(String file, float volume, float pitch, Deque<SoundInstance> playing, int most) {
		play(file, clips.get(file), volume, pitch, null, false, playing, most);
	}

	/** @param place in the world, or null for the own player's sounds; brief: as one of the game's short sounds, of which there can be many */
	private static void play(String file, Clip clip, float volume, float pitch, @Nullable Vec3 place, boolean brief, Deque<SoundInstance> playing, int most) {
		SoundManager manager = Minecraft.getInstance().getSoundManager();
		playing.removeIf(sound -> !manager.isActive(sound));
		while (playing.size() >= most) manager.stop(playing.removeFirst());
		SoundInstance sound = new LocalSound(file, clip, volume * ModConfig.soundVolume / 100F, pitch, place, brief);
		manager.play(sound);
		playing.addLast(sound);
	}

	/** With a place in the world (the volume then already fits the distance) or without, under the game's "Players" volume. The game asks for the audio through Fabric's getAudioStream. */
	private static final class LocalSound extends AbstractSoundInstance {
		private final Clip clip;
		private final boolean brief;

		LocalSound(String file, Clip clip, float volume, float pitch, @Nullable Vec3 place, boolean brief) {
			super(Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, file), SoundSource.PLAYERS, RANDOM);
			this.clip = clip;
			this.brief = brief;
			this.volume = volume;
			this.pitch = pitch;
			this.attenuation = SoundInstance.Attenuation.NONE;
			this.relative = place == null;
			if (place != null) {
				this.x = place.x;
				this.y = place.y;
				this.z = place.z;
			}
		}

		@Override
		public WeighedSoundEvents getOrResolve(SoundManager manager) {
			if (soundEvent != null) return soundEvent;
			sound = new Sound(identifier, ConstantFloat.of(1F), ConstantFloat.of(1F), 1, Sound.Type.FILE, !brief, false, 16);
			soundEvent = new WeighedSoundEvents(identifier, null); // no subtitle
			return soundEvent;
		}

		@Override
		public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary library, Identifier id, boolean looping) {
			return CompletableFuture.completedFuture(new ClipStream(clip));
		}
	}

	private static final class ClipStream implements AudioStream {
		private final Clip clip;
		private int position;

		ClipStream(Clip clip) {
			this.clip = clip;
		}

		@Override
		public AudioFormat getFormat() {
			return clip.format;
		}

		@Override
		public @Nullable ByteBuffer read(int expectedSize) throws IOException {
			int frame = clip.format.getFrameSize();
			int size = Math.min(expectedSize - expectedSize % frame, clip.data.length - position);
			if (size <= 0) return null;
			ByteBuffer buffer = BufferUtils.createByteBuffer(size).put(clip.data, position, size).flip();
			position += size;
			return buffer;
		}

		@Override
		public void close() {}
	}
}
