package com.csgomodel;

import com.csgomodel.gltf.GltfModel;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;

/** What the third person model and the first person arms share: weapons, textures and handing triangles to the game. Render thread only. */
final class Parts {
	/** Something that does not bend: drawn at one place and rotation. */
	record Weapon(List<Part> parts, Matrix4f fromGrip) {}

	record Part(int[] indices, float[] uv, float[] positions, float[] normals, Identifier texture) {}

	/** Measured on the model. */
	private static final Vector3f TASER_MUZZLE = new Vector3f(0.125F, 0F, 0.005F);

	private static Assets.@Nullable All preparedFor;
	private static final Map<Kind, Gear> gear = new EnumMap<>(Kind.class);

	/** The textures made so far: several skins have some pictures in common. */
	private static final Map<Assets.Source, Identifier> registered = new IdentityHashMap<>();
	/** Read in the background a few at a time, and handed to the graphics card for a short while in each tick. */
	private static final ExecutorService reader = Executors.newFixedThreadPool(3, task -> {
		Thread thread = new Thread(task, "CSHUD pictures");
		thread.setDaemon(true);
		return thread;
	});
	private static final Queue<Runnable> arrived = new ConcurrentLinkedQueue<>();
	private static final long HANDING = 6_000_000L;
	private static final int GREY_POINT = 0xFF808080;
	/** By the texture with the colours, for those that have a relief too. */
	private static final Map<Identifier, Material> surfaces = new HashMap<>();
	/** What is drawn now is in the own hands, as seen from the eyes. */
	static boolean inHand;

	/** Reads the colours and the relief once more. */
	interface Pictures {
		NativeImage[][] read() throws Exception;
	}

	/** How something with a relief is drawn; the way for shader packs is made when it is first needed. */
	private static final class Material {
		private final RenderType usual;
		private final Surface.Look look;
		private final Pictures pictures;
		private @Nullable Lit lit;
		private boolean asked, gone;

		private Material(RenderType usual, Surface.Look look, Pictures pictures) {
			this.usual = usual;
			this.look = look;
			this.pictures = pictures;
		}

		/** Null until it is ready. */
		private @Nullable Lit lit(Identifier colour) {
			if (asked) return lit;
			asked = true;
			reader.execute(() -> {
				try {
					NativeImage[][] read = pictures.read();
					Lit.Baked baked = Lit.bake(read[0], read[1], look);
					arrived.add(() -> {
						lit = baked.register(colour);
						if (gone) lit.release();
					});
				} catch (Exception | OutOfMemoryError e) {
					CsgoModelClient.LOGGER.warn("[cshud] cannot make {} for shader packs, it stays plain", colour, e);
				}
			});
			return null;
		}

		private void drop() {
			gone = true;
			if (lit != null) lit.release();
		}
	}

	private Parts() {}

	private static Gear gear(Kind kind, Assets.All assets) {
		if (preparedFor != assets) {
			gear.clear();
			preparedFor = assets;
		}
		return gear.computeIfAbsent(kind, k -> new Gear(assets.weapons().get(k), k));
	}

	/** The weapon at rest. */
	static Weapon weapon(Kind kind, Assets.All assets) {
		return gear(kind, assets).still;
	}

	/** The weapon with its own parts (a bolt, the blade of the butterfly) where the motion of the arms has them. */
	static Weapon weapon(Kind kind, Assets.All assets, SkeletonPose holder) {
		return gear(kind, assets).posed(holder);
	}

	/** The own ones: one for each hand, as CS2's first person has them in the hands: it has no motions for the view from outside that this mod could use. */
	static void drawPair(Kind kind, Assets.All assets, ItemStack held, Matrix4f right, Matrix4f left, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int alpha, int outline) {
		Gear gear = gear(kind, assets);
		if (gear.pair == null) gear.pair = gear.pair(assets.arms().model());
		draw(Finish.on(gear.pair.right, held), right, poseStack, collector, light, overlay, alpha, outline);
		draw(Finish.on(gear.pair.left, held), left, poseStack, collector, light, overlay, alpha, outline);
	}

	private static void draw(Weapon weapon, Matrix4f hand, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int alpha, int outline) {
		poseStack.pushPose();
		poseStack.mulPose(new Matrix4f(hand).mul(weapon.fromGrip()));
		for (Part part : weapon.parts()) draw(part, null, poseStack, collector, light, overlay, alpha, outline);
		poseStack.popPose();
	}

	/** Two weapons whose fromGrip leads to the bones of the hands. */
	private record Pair(Weapon right, Weapon left) {}

	/** Where shots leave, from the weapon's own bone: +X along the barrel. Null when the model of the arms does not say. */
	static @Nullable Vector3f muzzle(Kind kind, Assets.All assets) {
		if (kind == Kind.TASER) return new Vector3f(TASER_MUZZLE); // CS2 has no bone for it
		GltfModel holder = assets.arms().model();
		int bones = holder.findNode(kind.bones);
		int muzzle = below(holder, bones, "muzzle"), base = below(holder, bones, "weapon");
		if (muzzle < 0 || base < 0) return null;
		return holder.worldRestMatrix(base, new Matrix4f()).invert().mul(holder.worldRestMatrix(muzzle, new Matrix4f())).getTranslation(new Vector3f());
	}

	/** The node of this name somewhere below another one, or -1. */
	private static int below(GltfModel model, int top, String name) {
		if (top < 0) return -1;
		for (GltfModel.Node node : model.nodes()) {
			if (!name.equals(node.name())) continue;
			for (int n = node.parent(); n >= 0; n = model.nodes().get(n).parent()) if (n == top) return node.index();
		}
		return -1;
	}

	private static final class Gear {
		private final Kind kind;
		private final GltfModel model;
		private final List<Identifier> textures;
		private final SkeletonPose pose;
		private final Matrix4f[] world;
		private final CpuSkinner skinner;
		private final Matrix4f fromGrip;
		private final Weapon still;
		private @Nullable GltfModel boundTo;
		/** Pairs: a node here and the same one in the model of the arms. */
		private int[] bound = {};
		private @Nullable Pair pair;

		private Gear(Assets.Loaded loaded, Kind kind) {
			this.kind = kind;
			model = loaded.model();
			textures = textures(loaded, kind.model, kind == Kind.AK ? Surface.Look.WOOD : Surface.Look.WEAPON);
			pose = new SkeletonPose(model);
			world = matrices(model);
			skinner = new CpuSkinner(model);
			pose.computeWorld(world);
			// the weapon's "weapon" bone lies on the hand's "wpn" bone
			fromGrip = new Matrix4f(world[bone(model, "weapon")]).invert();
			still = shape();
		}

		private Weapon posed(SkeletonPose holder) {
			if (boundTo != holder.model()) {
				boundTo = holder.model();
				int top = boundTo.findNode(kind.bones), base = below(boundTo, top, "weapon");
				List<Integer> pairs = new ArrayList<>();
				for (GltfModel.Node node : model.nodes()) {
					int same = below(boundTo, base, node.name());
					if (same >= 0) {
						pairs.add(node.index());
						pairs.add(same);
					}
				}
				bound = pairs.stream().mapToInt(Integer::intValue).toArray();
			}
			if (bound.length == 0) return still;
			for (int i = 0; i < bound.length; i += 2) pose.copyNode(bound[i], holder, bound[i + 1]);
			pose.computeWorld(world);
			return shape();
		}

		private Pair pair(GltfModel arms) {
			int right = bone(arms, "hand_R"), left = bone(arms, "hand_L");
			Matrix4f[] world = matrices(arms);
			GltfModel.Animation idle = arms.animations().stream().filter(animation -> animation.name().endsWith("/" + kind.idle)).findFirst().orElseThrow();
			SkeletonPose holder = new SkeletonPose(arms);
			new ClipSampler(arms, idle, right, bone(arms, "wpn"), matrices(arms)).apply(0F, true, holder);
			holder.computeWorld(world);
			Weapon both = posed(holder);
			Matrix4f place = grip(world[right], holder).mul(both.fromGrip);
			return new Pair(new Weapon(only(both, "weapon_r"), new Matrix4f(world[right]).invert().mul(place)), new Weapon(only(both, "weapon_l"), new Matrix4f(world[left]).invert().mul(place)));
		}

		/** The triangles that hang on one bone, or on one below or above it with the same ending. */
		private List<Part> only(Weapon weapon, String bone) {
			String ending = bone.substring(bone.lastIndexOf('_'));
			List<Part> parts = new ArrayList<>();
			for (int i = 0; i < weapon.parts.size(); i++) {
				Part part = weapon.parts.get(i);
				GltfModel.Primitive source = skinner.outputs().get(i).source;
				int[] joints = model.skins().getFirst().joints();
				int[] kept = new int[part.indices.length];
				int count = 0;
				for (int t = 0; t < part.indices.length; t += 3) {
					if (!model.nodes().get(joints[heaviest(source, part.indices[t])]).name().endsWith(ending)) continue;
					for (int k = 0; k < 3; k++) kept[count++] = part.indices[t + k];
				}
				parts.add(new Part(Arrays.copyOf(kept, count), part.uv, part.positions, part.normals, part.texture));
			}
			return parts;
		}

		private static int heaviest(GltfModel.Primitive source, int vertex) {
			int best = 0;
			for (int k = 1; k < 4; k++) if (source.weights0()[vertex * 4 + k] > source.weights0()[vertex * 4 + best]) best = k;
			return source.joints0()[vertex * 4 + best];
		}

		private Weapon shape() {
			skinner.skin(world);
			List<Part> parts = new ArrayList<>();
			for (int i = 0; i < textures.size(); i++) {
				CpuSkinner.SkinnedPrimitive p = skinner.outputs().get(i);
				if (model.materialNames().get(p.source.material()).equals("sticker_gaps")) continue; // only for stickers
				parts.add(new Part(p.source.indices(), p.source.uv0(), p.positions.clone(), p.normals.clone(), textures.get(i)));
			}
			return new Weapon(parts, fromGrip);
		}
	}

	/** The skinned mesh as it is now: it is drawn later in the frame, when the arrays may already hold another pose. */
	static void drawSkinned(CpuSkinner skinner, List<Identifier> textures, @Nullable Fire fire, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int alpha, int outline) {
		for (int i = 0; i < textures.size(); i++) {
			CpuSkinner.SkinnedPrimitive p = skinner.outputs().get(i);
			draw(new Part(p.source.indices(), p.uv, p.positions.clone(), p.normals.clone(), textures.get(i)), fire, poseStack, collector, light, overlay, alpha, outline);
		}
	}

	/** @param fire where it is before the weapon is put into the hand */
	static void drawWeapon(Weapon weapon, Matrix4f hand, SkeletonPose pose, @Nullable Fire fire, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int alpha, int outline) {
		poseStack.pushPose();
		Matrix4f place = grip(hand, pose).mul(weapon.fromGrip());
		poseStack.mulPose(place);
		Fire near = fire == null ? null : fire.moved(new Matrix4f(place).invert());
		for (Part part : weapon.parts()) draw(part, near, poseStack, collector, light, overlay, alpha, outline);
		poseStack.popPose();
	}

	/** The light of a shot, which only {@link Surface} can draw. */
	record Fire(Vector3f place, Vector3f colour) {
		private static final float REACH = 0.25F;

		private Fire moved(Matrix4f to) {
			return new Fire(to.transformPosition(new Vector3f(place)), colour);
		}

		/** What is left of white: the shader turns it round, so that white means no light. */
		private int on(Part part, int v) {
			float[] p = part.positions(), n = part.normals();
			float x = place.x - p[v * 3], y = place.y - p[v * 3 + 1], z = place.z - p[v * 3 + 2];
			float far = (float) Math.sqrt(x * x + y * y + z * z) + 1E-4F;
			float facing = Math.max(0F, (x * n[v * 3] + y * n[v * 3 + 1] + z * n[v * 3 + 2]) / far);
			float strength = (0.3F + 0.7F * facing) / (1F + far * far / (REACH * REACH));
			return 0xFF000000 | left(colour.x * strength) << 16 | left(colour.y * strength) << 8 | left(colour.z * strength);
		}

		private static int left(float light) {
			return 255 - Math.round(255F * Math.min(1F, light));
		}
	}

	/** Where the weapon's own bone is. */
	static Matrix4f grip(Matrix4f hand, SkeletonPose pose) {
		return new Matrix4f(hand).translate(pose.gripPosition).rotate(pose.gripRotation);
	}

	/** @param outline colour of the game's glowing effect, 0 without it */
	private static void draw(Part part, @Nullable Fire fire, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int alpha, int outline) {
		Material material = alpha < 0xFF || !ModConfig.surfaces ? null : surfaces.get(part.texture());
		Lit lit = material != null && ShaderPacks.inUse() && ShaderPacks.takesLit() ? material.lit(part.texture()) : null;
		if (lit != null) {
			RenderType type = lit.type();
			submit(inHand && lit.mirrors() ? Finer.of(part) : part, lit, poseStack, collector, type, light, overlay);
			if (outline != 0 && type.outline().isPresent()) submit(part, null, poseStack, collector, type.outline().get(), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, outline);
			return;
		}
		RenderType surface = material == null ? null : material.usual;
		RenderType type = alpha < 0xFF ? RenderTypes.entityTranslucentCullItemTarget(part.texture()) : surface != null && Surface.works() && !ShaderPacks.inUse() ? surface : RenderTypes.entityCutout(part.texture());
		submit(part, type == surface ? fire : null, poseStack, collector, type, light, overlay, alpha << 24 | 0xFFFFFF);
		if (outline != 0 && type.outline().isPresent()) { // as the game does it for its own models
			submit(part, null, poseStack, collector, type.outline().get(), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, outline);
		}
	}

	private static void submit(Part part, @Nullable Fire fire, PoseStack poseStack, SubmitNodeCollector collector, RenderType type, int light, int overlay, int color) {
		collector.submitCustomGeometry(poseStack, type,
				(pose, buffer) -> {
					int[] indices = part.indices();
					for (int t = 0; t < indices.length; t += 3) { // the pipeline takes quads: the last corner twice
						for (int k = 0; k < 4; k++) {
							int v = indices[t + Math.min(k, 2)];
							vertex(part, v, pose, buffer, light, overlay, fire == null ? color : fire.on(part, v));
						}
					}
				});
	}

	private static void submit(Part part, Lit lit, PoseStack poseStack, SubmitNodeCollector collector, RenderType type, int light, int overlay) {
		boolean own = inHand; // drawn later in the frame
		collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> {
			Lit.Corners corners = lit.corners(part, pose, own);
			float[] p = part.positions(), n = corners.normals(), uv = part.uv();
			for (int v : part.indices()) {
				buffer.addVertex(pose, p[v * 3], p[v * 3 + 1], p[v * 3 + 2]).setColor(corners.colours()[v]).setUv(uv[v * 2], uv[v * 2 + 1]).setOverlay(overlay).setLight(light).setNormal(n[v * 3], n[v * 3 + 1], n[v * 3 + 2]);
			}
		});
	}

	private static void vertex(Part part, int v, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		float[] p = part.positions(), n = part.normals(), uv = part.uv();
		buffer.addVertex(pose, p[v * 3], p[v * 3 + 1], p[v * 3 + 2])
				.setColor(color)
				.setUv(uv[v * 2], uv[v * 2 + 1])
				.setOverlay(overlay)
				.setLight(light)
				.setNormal(pose, n[v * 3], n[v * 3 + 1], n[v * 3 + 2]);
	}

	/** For the texture of colours of a painted knife, one with a relief. Null: none any more. */
	static void surface(Identifier colour, @Nullable Identifier relief, Surface.Look look, @Nullable Pictures pictures) {
		Material old = relief == null ? surfaces.remove(colour) : surfaces.put(colour, new Material(Surface.type(colour, relief, look), look, pictures));
		if (old != null) old.drop();
	}

	static int bone(GltfModel model, String name) {
		int node = model.findNode(name);
		if (node < 0) throw new IllegalStateException(model.sourceName() + " has no bone " + name);
		return node;
	}

	static Matrix4f[] matrices(GltfModel model) {
		Matrix4f[] out = new Matrix4f[model.nodes().size()];
		for (int i = 0; i < out.length; i++) out[i] = new Matrix4f();
		return out;
	}

	/** A single grey point until the picture has been read. */
	private static void register(Identifier id, Assets.Source source) {
		TextureManager textures = Minecraft.getInstance().getTextureManager();
		NativeImage point = new NativeImage(1, 1, false);
		point.setPixel(0, 0, GREY_POINT);
		textures.register(id, new Surface.Picture(id, new NativeImage[]{point}));
		reader.execute(() -> {
			try {
				NativeImage[] levels = source.read();
				arrived.add(() -> textures.register(id, new Surface.Picture(id, levels)));
			} catch (Exception | OutOfMemoryError e) {
				CsgoModelClient.LOGGER.warn("[cshud] cannot read {}, it stays grey", source, e);
			}
		});
	}

	/** Makes something on another thread, and then runs what comes out of it on this one. */
	static void later(Callable<Runnable> work, String what) {
		reader.execute(() -> {
			try {
				arrived.add(work.call());
			} catch (Exception | OutOfMemoryError e) {
				CsgoModelClient.LOGGER.warn("[cshud] cannot make {}", what, e);
			}
		});
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			inHand = false; // if drawing them was broken off
			long start = System.nanoTime();
			try {
				for (Runnable next; System.nanoTime() - start < HANDING && (next = arrived.poll()) != null; ) next.run();
				Assets.All assets = Assets.get();
				if (assets != null && !Safety.disabled(Safety.Feature.FIRST_PERSON)) prepare(minecraft, assets);
			} catch (Exception e) {
				Safety.fail(Safety.Feature.FIRST_PERSON, e);
			}
		});
	}

	/** Has the pictures read before they are seen: one more each tick, of what the player has at hand and the team wears. */
	private static void prepare(Minecraft minecraft, Assets.All assets) {
		if (minecraft.player == null || !CsgoModelClient.areItemsActive()) return;
		Skins.arms(Skins.own(assets));
		if (ModConfig.avatar && CsgoModelClient.areModelsActive()) Skins.body(Skins.own(assets));
		if (ModConfig.team && CsgoModelClient.areModelsActive()) for (DungeonTexts.Mate mate : DungeonTexts.team()) if (!mate.self()) Skins.body(Skins.of(mate.name(), assets));
		Kind kind = Kind.of(minecraft.player.getInventory().getItem(minecraft.player.tickCount % Inventory.getSelectionSize()));
		if (kind != null) gear(kind, assets);
	}

	/** How many pictures are still on their way. For the tests. */
	static int waiting() {
		return arrived.size() + ((ThreadPoolExecutor) reader).getActiveCount() + ((ThreadPoolExecutor) reader).getQueue().size();
	}

	/** Pictures with skin and with glass are known by the names CS2 gives them. */
	private static Surface.Look look(String file, Surface.Look usual) {
		if (file.contains("balaclava")) return Surface.Look.FACE;
		if (file.startsWith("bare_arm")) return Surface.Look.SKIN;
		return file.startsWith("shared_scope") ? Surface.Look.GLASS : usual;
	}

	static List<Identifier> textures(Assets.Loaded loaded, String name, Surface.Look look) {
		Map<String, Identifier> byFile = new HashMap<>();
		for (Map.Entry<String, Assets.Source> image : loaded.images().entrySet()) {
			Identifier known = registered.get(image.getValue());
			if (known != null) {
				byFile.put(image.getKey(), known);
				continue;
			}
			Identifier id = Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "dynamic/" + name + "/" + image.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_"));
			register(id, image.getValue());
			registered.put(image.getValue(), id);
			byFile.put(image.getKey(), id);
		}
		byFile.forEach((file, colour) -> {
			Identifier relief = byFile.get(Assets.detail(file));
			if (relief != null) surfaces.computeIfAbsent(colour, key -> new Material(Surface.type(key, relief, look(file, look)), look(file, look),
					() -> new NativeImage[][]{loaded.images().get(file).read(), loaded.images().get(Assets.detail(file)).read()}));
		});
		List<Identifier> out = new ArrayList<>();
		for (GltfModel.Primitive p : loaded.model().primitives()) {
			String file = p.material() >= 0 ? loaded.model().materialImages().get(p.material()) : null;
			out.add(byFile.getOrDefault(file, MissingTextureAtlasSprite.getLocation()));
		}
		return out;
	}
}
