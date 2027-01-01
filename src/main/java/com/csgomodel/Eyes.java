package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The eyes of the characters. Their pictures have only the white, as CS2's shader paints the iris where the eye looks.
 * Here a picture is made with both eyes looking each way, and the corners of the eyes get the place of the right one in it.
 * The lids move by the shapes that came with the model.
 */
final class Eyes {
	/** Hue (radians) and saturation that CS2's five Phoenix give to the brown of the iris. */
	private static final float[][] COLOURS = {{3.141F, 1F}, {0F, 1F}, {1.312F, 0.823F}, {3.141F, 1F}, {3.141F, 1F}};
	/** From the material: the radius of the ball, in metres. */
	private static final float BALL = 0.6F * 0.0254F;
	/** By eye: CS2's files do not tell what their sizes are measured in. */
	private static final float IRIS = 0.0061F, PUPIL = 0.0023F;
	/** Where the two eyes are in the picture of the head. */
	private static final float LEFT = 0.57F, RIGHT = 0.87F, TOP = 0.15F, BOTTOM = 0.36F;
	/** No corner of the visible part of an eye is farther from its middle. */
	private static final float NEAR = 0.0175F;

	/** Directions an eye can look in, and the size of its picture for each. */
	private static final int ACROSS = 9, DOWN = 7, WIDTH = 64, HEIGHT = 48, EDGE = 4, LEVELS = 4;
	private static final float STEP = 6F, UP_MOST = STEP * (DOWN / 2), SIDE_MOST = STEP * (ACROSS / 2);

	private static final float BLINK_EVERY = 3.7F, BLINK_LENGTH = 0.22F, GLANCE_EVERY = 1.6F;

	private final String picture;
	private final int face, eyes;
	private final GltfModel.Primitive shape;
	/** For each eye (the left one first): its middle, and its part of the picture as left, top, width, height. */
	private final Vector3f[] middle;
	private final float[][] area = new float[2][];
	private final float hue, saturation;
	private boolean ready;

	/** A model whose eyes are a part of their own, the last one. */
	record Opened(GltfModel model, @Nullable Eyes eyes) {}

	private Eyes(String picture, int face, int eyes, GltfModel.Primitive shape, Vector3f[] middle, int number) {
		this.picture = picture;
		this.face = face;
		this.eyes = eyes;
		this.shape = shape;
		this.middle = middle;
		hue = COLOURS[number][0];
		saturation = COLOURS[number][1];
		for (int side = 0; side < 2; side++) {
			float[] box = {1F, 1F, 0F, 0F};
			for (int v = 0; v < shape.vertexCount(); v++) {
				if (side(v) != side) continue;
				for (int k = 0; k < 2; k++) {
					box[k] = Math.min(box[k], shape.uv0()[v * 2 + k]);
					box[k + 2] = Math.max(box[k + 2], shape.uv0()[v * 2 + k]);
				}
			}
			box[2] -= box[0];
			box[3] -= box[1];
			area[side] = box;
		}
	}

	private int side(int v) {
		return shape.positions()[v * 3] > 0F ? 0 : 1;
	}

	/** @param number which of the five characters it is */
	static Opened open(GltfModel look, int number) {
		int left = look.findNode("eyeball_l"), right = look.findNode("eyeball_r");
		for (int i = 0; left >= 0 && right >= 0 && i < look.primitives().size(); i++) {
			GltfModel.Primitive p = look.primitives().get(i);
			String picture = p.material() < 0 ? null : look.materialImages().get(p.material());
			if (picture == null || !picture.contains("balaclava") || p.uv0() == null || p.normals() == null || p.joints0() == null) continue;
			Vector3f[] middle = {look.worldRestMatrix(left, new Matrix4f()).getTranslation(new Vector3f()), look.worldRestMatrix(right, new Matrix4f()).getTranslation(new Vector3f())};
			int[] rest = new int[p.indices().length];
			int others = 0;
			Map<Integer, Integer> kept = new TreeMap<>();
			List<Integer> corners = new ArrayList<>();
			for (int t = 0; t < p.indices().length; t += 3) {
				boolean eye = true;
				for (int k = 0; k < 3; k++) eye &= isEye(p, p.indices()[t + k], middle);
				for (int k = 0; k < 3; k++) {
					int v = p.indices()[t + k];
					if (eye) corners.add(v);
					else rest[others++] = v;
				}
			}
			if (corners.isEmpty()) break;
			for (int v : corners) kept.putIfAbsent(v, 0);
			int count = 0;
			for (Map.Entry<Integer, Integer> entry : kept.entrySet()) entry.setValue(count++);
			int[] from = kept.keySet().stream().mapToInt(Integer::intValue).toArray();
			List<GltfModel.Morph> morphs = new ArrayList<>();
			for (GltfModel.Morph morph : p.morphs()) morphs.add(new GltfModel.Morph(morph.name(), take(morph.moves(), from, 3)));
			GltfModel.Primitive shape = new GltfModel.Primitive(p.mesh(), p.meshName(), p.primitiveIndex(), p.material(), count, take(p.positions(), from, 3), take(p.normals(), from, 3), take(p.uv0(), from, 2),
					takeWhole(p.joints0(), from), take(p.weights0(), from, 4), corners.stream().mapToInt(kept::get).toArray(), List.copyOf(morphs));
			List<GltfModel.Primitive> parts = new ArrayList<>(look.primitives());
			parts.set(i, new GltfModel.Primitive(p.mesh(), p.meshName(), p.primitiveIndex(), p.material(), p.vertexCount(), p.positions(), p.normals(), p.uv0(), p.joints0(), p.weights0(), Arrays.copyOf(rest, others), p.morphs()));
			parts.add(shape);
			GltfModel model = new GltfModel(look.sourceName(), look.nodes(), look.sceneRoots(), List.copyOf(parts), look.skins(), look.animations(), look.materialNames(), look.materialImages());
			return new Opened(model, new Eyes(picture, i, parts.size() - 1, shape, middle, number));
		}
		CsgoModelClient.LOGGER.warn("[cshud] {}: no eyes found, they stay white", look.sourceName());
		return new Opened(look, null);
	}

	private static boolean isEye(GltfModel.Primitive p, int v, Vector3f[] middle) {
		float u = p.uv0()[v * 2], w = p.uv0()[v * 2 + 1], x = p.positions()[v * 3];
		return u > LEFT && u < RIGHT && w > TOP && w < BOTTOM && middle[x > 0F ? 0 : 1].distance(x, p.positions()[v * 3 + 1], p.positions()[v * 3 + 2]) < NEAR;
	}

	private static float[] take(float[] all, int[] from, int each) {
		float[] out = new float[from.length * each];
		for (int i = 0; i < from.length; i++) System.arraycopy(all, from[i] * each, out, i * each, each);
		return out;
	}

	private static int[] takeWhole(int[] all, int[] from) {
		int[] out = new int[from.length * 4];
		for (int i = 0; i < from.length; i++) System.arraycopy(all, from[i] * 4, out, i * 4, 4);
		return out;
	}

	/** Has the picture made; until then the eyes are white. */
	void prepare(Assets.Loaded loaded, List<Identifier> textures) {
		Assets.Source colours = loaded.images().get(picture), relief = loaded.images().get(Assets.detail(picture));
		if (relief == null) return; // a folder from an older version: its pictures are made for another way of drawing
		Identifier id = textures.get(eyes).withSuffix("_eyes"), detail = id.withSuffix("_detail");
		Parts.later(() -> {
			NativeImage[][] made = paint(colours, relief);
			return () -> {
				var manager = Minecraft.getInstance().getTextureManager();
				manager.register(id, new Surface.Picture(id, made[0]));
				manager.register(detail, new Surface.Picture(detail, made[1]));
				Parts.surface(id, detail, Surface.Look.SKIN, () -> paint(colours, relief));
				textures.set(eyes, id);
				ready = true;
			};
		}, "the eyes of " + picture);
	}

	/**
	 * Before the skin is laid over the bones.
	 * @param look where the player looks, in the directions of the model; null: straight ahead from the head
	 * @param closed 0 for open eyes and 1 for closed ones
	 */
	void apply(CpuSkinner skinner, Matrix4f[] world, int head, @Nullable Vector3f look, int who, float now, float closed) {
		float side = 0F, up = 0F;
		if (look != null) {
			Vector3f to = skinner.fromBone(eyes, head, world).invert().transformDirection(new Vector3f(look)).normalize();
			side = (float) Math.toDegrees(Math.atan2(to.x, to.z));
			up = (float) Math.toDegrees(Math.asin(Math.clamp(to.y, -1F, 1F)));
			if (random(who, (int) Math.floor(now / GLANCE_EVERY), 1) > 0.7F) side += (random(who, (int) Math.floor(now / GLANCE_EVERY), 2) > 0.5F ? 1F : -1F) * STEP;
		}
		int column = Math.round(Mth.clamp(side, -SIDE_MOST, SIDE_MOST) / STEP) + ACROSS / 2, row = DOWN / 2 - Math.round(Mth.clamp(up, -UP_MOST, UP_MOST) / STEP);
		closed = Math.max(closed, blink(who, now));
		float[] weights = lids((DOWN / 2 - row) * STEP);
		for (int part : new int[]{face, eyes}) skinner.outputs().get(part).bend(Map.of("look_up_eye", weights[0] * (1F - closed), "look_down_eye", weights[1] * (1F - closed), "blink_eyes", closed));

		if (!ready) return;
		float[] uv = new float[shape.uv0().length]; // it is drawn later in the frame, when somebody else may have looked elsewhere
		for (int v = 0; v < shape.vertexCount(); v++) {
			float[] box = area[side(v)];
			uv[v * 2] = ((column * 2 + side(v)) * WIDTH + EDGE + (shape.uv0()[v * 2] - box[0]) / box[2] * (WIDTH - 2 * EDGE)) / (ACROSS * 2 * WIDTH);
			uv[v * 2 + 1] = (row * HEIGHT + EDGE + (shape.uv0()[v * 2 + 1] - box[1]) / box[3] * (HEIGHT - 2 * EDGE)) / (DOWN * HEIGHT);
		}
		skinner.outputs().get(eyes).uv = uv;
	}

	/** How far the shapes for looking up and down are used. */
	private static float[] lids(float up) {
		return new float[]{Math.max(0F, up) / UP_MOST, Math.max(0F, -up) / UP_MOST};
	}

	static float blink(int who, float now) {
		int turn = (int) Math.floor(now / BLINK_EVERY);
		float t = (now - turn * BLINK_EVERY - random(who, turn, 0) * (BLINK_EVERY - BLINK_LENGTH)) / BLINK_LENGTH;
		return t < 0F || t > 1F ? 0F : Math.clamp(Math.min(t / 0.3F, (1F - t) / 0.45F), 0F, 1F);
	}

	private static float random(int who, int turn, int what) {
		int h = Mth.murmurHash3Mixer(who * 31 + turn * 0x9E3779B9 + what * 7919);
		return (h >>> 8) / (float) (1 << 24);
	}

	/** Colours and relief of both eyes for each direction, from any thread. */
	private NativeImage[][] paint(Assets.Source colours, Assets.Source relief) throws Exception {
		NativeImage[] white = colours.read(), rough = relief.read();
		NativeImage out = new NativeImage(ACROSS * 2 * WIDTH, DOWN * HEIGHT, false), detail = new NativeImage(ACROSS * 2 * WIDTH, DOWN * HEIGHT, false);
		float[] at = new float[3];
		int[] iris = iris(hue, saturation);
		for (int row = 0; row < DOWN; row++) {
			float up = (DOWN / 2 - row) * STEP;
			float[] bent = CpuSkinner.bent(shape, Map.of("look_up_eye", lids(up)[0], "look_down_eye", lids(up)[1]));
			for (int side = 0; side < 2; side++) {
				for (int y = 0; y < HEIGHT; y++) {
					for (int x = 0; x < WIDTH; x++) {
						float u = area[side][0] + (x + 0.5F - EDGE) / (WIDTH - 2 * EDGE) * area[side][2], v = area[side][1] + (y + 0.5F - EDGE) / (HEIGHT - 2 * EDGE) * area[side][3];
						int below = sample(white[0], u, v), more = sample(rough[0], u, v);
						place(bent, side, u, v, at);
						Vector3f from = new Vector3f(at[0], at[1], at[2]).sub(middle[side]).normalize();
						float ball = Mth.clamp(((below & 0xFF) - 105F) / 45F, 0F, 1F); // skin has little blue
						ball = ball * ball * (3F - 2F * ball);
						for (int column = 0; column < ACROSS; column++) {
							float turn = (float) Math.toRadians((column - ACROSS / 2) * STEP), lift = (float) Math.toRadians(up);
							Vector3f to = new Vector3f((float) (Math.sin(turn) * Math.cos(lift)), (float) Math.sin(lift), (float) (Math.cos(turn) * Math.cos(lift)));
							int px = (column * 2 + side) * WIDTH + x, py = row * HEIGHT + y;
							out.setPixel(px, py, eye(below, ball, from, to, iris));
							int wet = 0xFF000000 & more | 0x7F7F00 | 0x26;
							detail.setPixel(px, py, mix(more, wet, ball));
						}
					}
				}
			}
		}
		for (NativeImage image : white) image.close();
		for (NativeImage image : rough) image.close();
		return new NativeImage[][]{Assets.smaller(out, LEVELS), Assets.smaller(detail, LEVELS)};
	}

	/** One point of an eye that looks in the direction to; from: where the point is, seen from the middle of the ball. */
	private static int eye(int below, float ball, Vector3f from, Vector3f to, int[] iris) {
		if (ball <= 0F) return below;
		Vector3f side = new Vector3f(0F, 1F, 0F).cross(to).normalize(), above = new Vector3f(to).cross(side);
		float right = from.dot(side) * BALL, up = from.dot(above) * BALL, far = Mth.sqrt(right * right + up * up);
		// the lid throws a shadow on the ball, and the picture of the white is paler than CS2 shows it
		float lit = 0.80F * (1F - 0.35F * Math.clamp((from.y * BALL - 0.0005F) / 0.0055F, 0F, 1F));
		int r = (int) ((below >> 16 & 0xFF) * lit), g = (int) ((below >> 8 & 0xFF) * lit), b = (int) ((below & 0xFF) * lit);
		int white = 0xBF000000 | r << 16 | g << 8 | b;
		if (from.dot(to) < 0F) return mix(below, white, ball);

		float ring = far / IRIS, angle = (float) Math.atan2(up, right);
		float threads = 0.5F + 0.25F * Mth.sin(angle * 23F + 3F * ring) + 0.25F * Mth.sin(angle * 41F - 2F * ring);
		float bright = Mth.lerp(Math.clamp((ring - 0.4F) / 0.6F, 0F, 1F), 1.15F, 0.75F) * (0.78F + 0.32F * threads);
		bright *= 1F - 0.65F * smooth(0.78F, 1F, ring); // the dark ring around it
		bright *= lit / 0.80F * (1F + 0.35F * Math.clamp(-up / IRIS, -0.3F, 1F)); // light from above comes out below
		int colour = 0xBF000000;
		for (int k = 0; k < 3; k++) colour |= Math.clamp((int) (iris[k] * bright), 0, 255) << 16 - 8 * k;
		colour = mix(0xBF0A0807, colour, smooth(PUPIL - 0.0004F, PUPIL + 0.0004F, far));
		float spark = Mth.sqrt(Mth.square(right - 0.0017F) + Mth.square(up - 0.0021F));
		colour = mix(0xBFE8EEF4, colour, smooth(0.0006F, 0.0013F, spark));
		return mix(below, mix(colour, white, smooth(IRIS - 0.0004F, IRIS + 0.0004F, far)), ball);
	}

	private static float smooth(float from, float to, float x) {
		float t = Math.clamp((x - from) / (to - from), 0F, 1F);
		return t * t * (3F - 2F * t);
	}

	/** CS2's light brown, turned as the material says. */
	private static int[] iris(float hue, float saturation) {
		return hue == 0F ? new int[]{150, 98, 52} : hue < 2F ? new int[]{(int) (96 / saturation), 128, 84} : new int[]{92, 132, 168};
	}

	/** Where a point of the picture is on the model: from the triangle around it, or the nearest one. */
	private void place(float[] positions, int side, float u, float v, float[] out) {
		float best = Float.NEGATIVE_INFINITY;
		int[] corners = shape.indices();
		float[] uv = shape.uv0();
		for (int t = 0; t < corners.length; t += 3) {
			int a = corners[t], b = corners[t + 1], c = corners[t + 2];
			if (side(a) != side) continue;
			float bx = uv[b * 2] - uv[a * 2], by = uv[b * 2 + 1] - uv[a * 2 + 1], cx = uv[c * 2] - uv[a * 2], cy = uv[c * 2 + 1] - uv[a * 2 + 1];
			float all = bx * cy - by * cx;
			if (Math.abs(all) < 1E-9F) continue;
			float x = u - uv[a * 2], y = v - uv[a * 2 + 1], wb = (x * cy - y * cx) / all, wc = (bx * y - by * x) / all, least = Math.min(1F - wb - wc, Math.min(wb, wc));
			if (least <= best) continue;
			best = least;
			for (int k = 0; k < 3; k++) out[k] = positions[a * 3 + k] * (1F - wb - wc) + positions[b * 3 + k] * wb + positions[c * 3 + k] * wc;
		}
	}

	private static int sample(NativeImage image, float u, float v) {
		float x = Math.clamp(u * image.getWidth() - 0.5F, 0F, image.getWidth() - 1.001F), y = Math.clamp(v * image.getHeight() - 0.5F, 0F, image.getHeight() - 1.001F);
		int px = (int) x, py = (int) y;
		return mix(mix(image.getPixel(px, py), image.getPixel(px + 1, py), x - px), mix(image.getPixel(px, py + 1), image.getPixel(px + 1, py + 1), x - px), y - py);
	}

	private static int mix(int a, int b, float t) {
		int out = 0;
		for (int shift = 0; shift < 32; shift += 8) out |= Math.round((a >>> shift & 0xFF) + ((b >>> shift & 0xFF) - (a >>> shift & 0xFF)) * t) << shift;
		return out;
	}
}
