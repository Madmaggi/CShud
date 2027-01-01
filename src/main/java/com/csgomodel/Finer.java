package com.csgomodel;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** A mesh with its long edges halved, for what is worked out at the corners only: a blade has few of them. The shape stays exactly the same. */
final class Finer {
	/** Edges longer than this are halved, in metres. Told by the length alone, so that both sides of an edge always agree and no gaps appear. */
	private static final float LONG = 0.012F;
	private static final int TIMES = 3;
	private static final int MOST = 14_000;

	/** By the array with the triangles, which stays the same however the parts of a weapon move. */
	private static final Map<int[], Finer> made = new WeakHashMap<>();

	private final int[] indices;
	/** Pairs: a new corner lies between these two. */
	private final int[] between;
	private final float[] uv;

	private Finer(int[] indices, int[] between, float[] uv) {
		this.indices = indices;
		this.between = between;
		this.uv = uv;
	}

	static Parts.Part of(Parts.Part part) {
		Finer finer = made.get(part.indices());
		if (finer == null) made.put(part.indices(), finer = make(part));
		if (finer.between.length == 0) return part;
		return new Parts.Part(finer.indices, finer.uv, finer.grown(part.positions(), 3), finer.grown(part.normals(), 3), part.texture());
	}

	private float[] grown(float[] values, int size) {
		float[] all = Arrays.copyOf(values, values.length + between.length / 2 * size);
		int at = values.length;
		for (int i = 0; i < between.length; i += 2) {
			for (int k = 0; k < size; k++) all[at++] = (all[between[i] * size + k] + all[between[i + 1] * size + k]) / 2F;
		}
		return all;
	}

	private static Finer make(Parts.Part part) {
		int[] indices = part.indices();
		int first = part.positions().length / 3, corners = first;
		float[] positions = part.positions();
		int[] between = {};
		for (int time = 0; time < TIMES; time++) {
			Map<Long, Integer> halves = new HashMap<>();
			for (int t = 0; t < indices.length; t += 3) {
				for (int k = 0; k < 3; k++) {
					int a = indices[t + k], b = indices[t + (k + 1) % 3];
					if (isLong(positions, a, b)) halves.putIfAbsent(key(a, b), corners + halves.size());
				}
			}
			if (halves.isEmpty() || corners + halves.size() > MOST) break;
			int[] added = new int[halves.size() * 2];
			for (Map.Entry<Long, Integer> half : halves.entrySet()) {
				int at = (half.getValue() - corners) * 2;
				added[at] = (int) (half.getKey() >> 32);
				added[at + 1] = half.getKey().intValue();
			}
			int[] smaller = new int[indices.length * 4];
			int count = 0;
			for (int t = 0; t < indices.length; t += 3) count = split(indices, t, halves, smaller, count);
			indices = Arrays.copyOf(smaller, count);
			int had = between.length;
			between = Arrays.copyOf(between, had + added.length);
			System.arraycopy(added, 0, between, had, added.length);
			corners += halves.size();
			positions = new Finer(indices, between, part.uv()).grown(part.positions(), 3);
		}
		return new Finer(indices, between, new Finer(indices, between, part.uv()).grown(part.uv(), 2));
	}

	/** The way round stays as it was. */
	private static int split(int[] from, int t, Map<Long, Integer> halves, int[] to, int count) {
		int[] c = {from[t], from[t + 1], from[t + 2]}, m = new int[3];
		int halved = 0;
		for (int k = 0; k < 3; k++) {
			m[k] = halves.getOrDefault(key(c[k], c[(k + 1) % 3]), -1);
			if (m[k] >= 0) halved++;
		}
		if (halved == 0) return add(to, count, c[0], c[1], c[2]);
		if (halved == 3) {
			count = add(to, count, c[0], m[0], m[2]);
			count = add(to, count, m[0], c[1], m[1]);
			count = add(to, count, m[2], m[1], c[2]);
			return add(to, count, m[0], m[1], m[2]);
		}
		for (int k = 0; k < 3; k++) {
			int a = c[k], b = c[(k + 1) % 3], d = c[(k + 2) % 3], ab = m[k], bd = m[(k + 1) % 3];
			if (halved == 1 && ab >= 0) {
				count = add(to, count, a, ab, d);
				return add(to, count, ab, b, d);
			}
			if (halved == 2 && ab >= 0 && bd >= 0) {
				count = add(to, count, ab, b, bd);
				count = add(to, count, a, ab, bd);
				return add(to, count, a, bd, d);
			}
		}
		throw new IllegalStateException();
	}

	private static int add(int[] to, int count, int a, int b, int c) {
		to[count] = a;
		to[count + 1] = b;
		to[count + 2] = c;
		return count + 3;
	}

	private static long key(int a, int b) {
		return (long) Math.min(a, b) << 32 | Math.max(a, b);
	}

	private static boolean isLong(float[] p, int a, int b) {
		float x = p[a * 3] - p[b * 3], y = p[a * 3 + 1] - p[b * 3 + 1], z = p[a * 3 + 2] - p[b * 3 + 2];
		return x * x + y * y + z * z > LONG * LONG;
	}
}
