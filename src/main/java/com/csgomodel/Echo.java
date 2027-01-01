package com.csgomodel;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.sound.sampled.AudioFormat;
import java.util.Locale;

/**
 * What a room gives back of a shot, as CS2 does it (sounds/graphs/reverb_*): concrete rooms of three sizes answer once and,
 * much weaker, once more; a warehouse stands for halls and rings. In the open nothing comes back. Only for the own guns,
 * and only what is heard here: nothing behind a wall is looked at.
 */
final class Echo {
	/** Milliseconds, then what is left of the sound the first time and each time after that, and the highest pitch in it (Hz). */
	enum Room {
		/** reverb_17_smallconcrete */
		SMALL(75F, 0F, -24F, 8939F),
		/** reverb_18_mediumconcrete */
		MEDIUM(90F, 0F, -22.7F, 3278F),
		/** reverb_19_largeconcrete, which answers with -12 dB; most rooms of a dungeon are of this size, and it could not be heard */
		LARGE(150F, -5F, -30F, 5084F),
		/** reverb_10_warehouse, a Freeverb */
		HALL(0F, 0F, 0F, 0F);

		private final float delay, first, again, highest;

		Room(float delay, float first, float again, float highest) {
			this.delay = delay;
			this.first = first;
			this.again = again;
			this.highest = highest;
		}

		String ending() {
			return MARK + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Ends the name of a sound, followed by the room. */
	static final String MARK = "_echo_";
	/** Blocks that are looked at, and the mean distance of the walls and the ceiling up to which a room is small, and so on. */
	private static final double FAR = 64D, SMALL = 6D, MEDIUM = 11D, LARGE = 24D;
	/** CS2 holds everything that comes back down, to -23.9 dB over 0.3 seconds. That was lost behind the shots here, so it is a little more. */
	private static final double LOUDEST = -18D, OVER = 0.3D;
	/** reverb_10_warehouse */
	private static final float SIZE = 0.623F, DAMP = 0.06F, WIDTH = 0.486F;
	/** Freeverb's lengths, for 44100 Hz. */
	private static final int[] COMBS = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617}, PASSES = {556, 441, 341, 225};
	private static final int SPREAD = 23;
	/** Seconds after the sound itself. */
	private static final float HALL_TAIL = 1.6F, ROOM_TAIL = 0.35F;

	private Echo() {}

	/** The room around the eyes; null in the open. */
	static Room around(LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		double sum = 0D;
		int open = 0, rays = 0;
		for (int i = 0; i < 8; i++, rays++) {
			double distance = free(player, eye, i * Math.PI / 4D, 0.15D);
			sum += distance;
			if (distance >= FAR) open++;
		}
		for (int i = 0; i < 4; i++, rays++) {
			double distance = free(player, eye, (i + 0.5D) * Math.PI / 2D, 0.9D);
			sum += distance;
			if (distance >= FAR) open++;
		}
		double up = free(player, eye, 0D, Math.PI / 2D);
		sum += up;
		rays++;
		if (up >= FAR) open++;
		if (open * 2 > rays) return null;
		double mean = sum / rays;
		return mean < SMALL ? Room.SMALL : mean < MEDIUM ? Room.MEDIUM : mean < LARGE ? Room.LARGE : Room.HALL;
	}

	private static double free(LocalPlayer player, Vec3 eye, double turn, double up) {
		Vec3 end = eye.add(Math.cos(turn) * Math.cos(up) * FAR, Math.sin(up) * FAR, Math.sin(turn) * Math.cos(up) * FAR);
		HitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? FAR : hit.getLocation().distanceTo(eye);
	}

	/** What comes back alone, without the sound itself: 16 bit with two channels, at half the rate, as little above 10 kHz is left. */
	static byte[] of(byte[] data, AudioFormat format, Room room) {
		int channels = format.getChannels(), frames = data.length / format.getFrameSize() / 2;
		float rate = format.getSampleRate() / 2F;
		int length = frames + (int) (rate * (room == Room.HALL ? HALL_TAIL : ROOM_TAIL));
		float[][] in = new float[2][length], out = new float[2][];
		for (int i = 0; i < frames; i++) {
			for (int c = 0; c < 2; c++) {
				int from = Math.min(c, channels - 1);
				in[c][i] = (sample(data, (2 * i) * channels + from) + sample(data, (2 * i + 1) * channels + from)) / 65536F;
			}
		}
		if (room == Room.HALL) ring(in, out, rate);
		else for (int c = 0; c < 2; c++) out[c] = answer(in[c], room, rate);
		return write(out, loudness(out, rate));
	}

	private static short sample(byte[] data, int index) {
		return (short) (data[2 * index] & 0xFF | data[2 * index + 1] << 8);
	}

	private static float[] answer(float[] in, Room room, float rate) {
		int delay = Math.round(room.delay * rate / 1000F);
		float first = gain(room.first), again = gain(room.again), follow = 1F - (float) Math.exp(-2D * Math.PI * room.highest / rate), one = 0F, two = 0F;
		float[] line = new float[in.length], out = new float[in.length];
		for (int i = 0; i < in.length; i++) {
			float back = i >= delay ? line[i - delay] : 0F;
			one += (back - one) * follow; // two in a row, 12 dB for each octave
			two += (one - two) * follow;
			line[i] = in[i] + two * again;
			out[i] = two * first;
		}
		return out;
	}

	private static void ring(float[][] in, float[][] out, float rate) {
		float scale = rate / 44100F, feedback = SIZE * 0.28F + 0.7F, damp = DAMP * 0.4F;
		int length = in[0].length;
		float[][] wet = new float[2][length];
		for (int c = 0; c < 2; c++) {
			for (int comb : COMBS) {
				float[] line = new float[Math.round((comb + c * SPREAD) * scale)];
				float store = 0F;
				for (int i = 0, at = 0; i < length; i++) {
					float back = line[at];
					store = back * (1F - damp) + store * damp;
					line[at] = (in[0][i] + in[1][i]) * 0.015F + store * feedback;
					wet[c][i] += back;
					if (++at == line.length) at = 0;
				}
			}
			for (int pass : PASSES) {
				float[] line = new float[Math.round((pass + c * SPREAD) * scale)];
				for (int i = 0, at = 0; i < length; i++) {
					float back = line[at], now = wet[c][i];
					line[at] = now + back * 0.5F;
					wet[c][i] = back - now;
					if (++at == line.length) at = 0;
				}
			}
		}
		float own = WIDTH / 2F + 0.5F, other = (1F - WIDTH) / 2F;
		int fade = (int) (rate * 0.3F);
		for (int c = 0; c < 2; c++) {
			out[c] = new float[length];
			for (int i = 0; i < length; i++) out[c][i] = (wet[c][i] * own + wet[1 - c][i] * other) * 3F * Math.min(1F, (length - i) / (float) fade);
		}
	}

	private static float gain(float decibel) {
		return (float) Math.pow(10D, decibel / 20D);
	}

	/** By how much it must be turned down. */
	private static float loudness(float[][] out, float rate) {
		int window = Math.min(out[0].length, (int) (rate * OVER));
		double sum = 0D, most = 1E-12D;
		for (int i = 0; i < out[0].length; i++) {
			sum += out[0][i] * out[0][i] + out[1][i] * out[1][i];
			if (i >= window) sum -= out[0][i - window] * out[0][i - window] + out[1][i - window] * out[1][i - window];
			most = Math.max(most, sum / (2D * window));
		}
		return (float) Math.min(1D, Math.pow(10D, LOUDEST / 20D) / Math.sqrt(most));
	}

	private static byte[] write(float[][] out, float gain) {
		byte[] data = new byte[out[0].length * 4];
		for (int i = 0; i < out[0].length; i++) {
			for (int c = 0; c < 2; c++) {
				int value = Math.round(Math.clamp(out[c][i] * gain, -1F, 1F) * 32767F);
				data[4 * i + 2 * c] = (byte) value;
				data[4 * i + 2 * c + 1] = (byte) (value >> 8);
			}
		}
		return data;
	}
}
