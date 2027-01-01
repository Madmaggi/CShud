package com.csgomodel;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The materials of {@link Surface} for the shader packs of Iris, which draw everything their own way and know only a colour for each point and corner.
 * So the crevices and the relief are put into the picture, and what metal mirrors into the colours of the corners. The pack then adds its light
 * and shadows. Handed over as triangles: of quads, which the game uses, Iris makes flat faces.
 */
final class Lit {
	/** Pictures are up to this much brighter than what they show, as the colour of a corner can only make them darker. */
	private static final float BRIGHTEST = 2F;
	/** Packs show metal darker than the game does. */
	private static final float GAIN = 1.25F;
	/** What even the darkest side of the room gives to metal. */
	private static final float AROUND = 0.1F;
	/** How much of the relief can be seen, as if light always came from above the picture. */
	private static final float RELIEF = 0.35F;
	/** What the light of a room adds to dark things that are not metal. */
	private static final float SHEEN = 0.45F;
	/** Packs make sides that look away from the sun dark, but metal shows what it mirrors and not what falls on it: so they are told that it looks up. */
	private static final float UPWARDS_METAL = 0.85F;
	/** The rest a little, for the same reason: the own hands would be nearly black. */
	private static final float UPWARDS = 0.25F;
	/** Points of the small map that tells how a corner mirrors. */
	private static final int COARSE = 256;

	private static final RenderPipeline PIPELINE = pipeline();

	private final RenderType type;
	private final Identifier picture;
	private final int width, height;
	private final byte[] metal, rough;
	private final float brighter;
	private final boolean mirrors;

	private Lit(Identifier picture, Baked baked) {
		this.picture = picture;
		type = type(picture);
		width = baked.width;
		height = baked.height;
		metal = baked.metal;
		rough = baked.rough;
		brighter = baked.brighter;
		int much = 0;
		for (byte m : metal) if ((m & 0xFF) > 0x40) much++;
		mirrors = much > metal.length / 20;
	}

	/** As the game's ENTITY_CUTOUT, but of triangles. */
	private static RenderPipeline pipeline() {
		return RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "pipeline/lit"))
				.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
				.withShaderDefine("ALPHA_CUTOUT", 0.1F)
				.withBindGroupLayout(BindGroupLayouts.SAMPLER1)
				.withCull(false)
				.withColorTargetState(ColorTargetState.DEFAULT)
				.build();
	}

	private static RenderType type(Identifier picture) {
		return RenderType.create("cshud_lit", RenderSetup.builder(PIPELINE)
				.withTexture("Sampler0", picture)
				.useLightmap()
				.useOverlay()
				.setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
				.createRenderSetup());
	}

	/** Before Iris reads a pack. */
	static void register() {
		ShaderPacks.drawLike(RenderPipelines.ENTITY_CUTOUT, PIPELINE);
	}

	RenderType type() {
		return type;
	}

	/** Whether enough of it is metal to be worth smaller triangles. */
	boolean mirrors() {
		return mirrors;
	}

	void release() {
		Minecraft.getInstance().getTextureManager().release(picture);
	}

	/** Made on another thread. */
	record Baked(NativeImage[] levels, int width, int height, byte[] metal, byte[] rough, float brighter) {
		Lit register(Identifier colour) {
			Identifier id = colour.withSuffix("_lit");
			Minecraft.getInstance().getTextureManager().register(id, new Surface.Picture(id, levels));
			return new Lit(id, this);
		}
	}

	/** The two pictures of a material as one. Both are used up: the first is written over, the second closed. */
	static Baked bake(NativeImage[] colours, NativeImage[] details, Surface.Look look) {
		int coarse = 0;
		while (coarse < colours.length - 1 && Math.max(colours[coarse].getWidth(), colours[coarse].getHeight()) > COARSE) coarse++;
		int width = colours[coarse].getWidth(), height = colours[coarse].getHeight();
		byte[] metals = new byte[width * height], roughs = new byte[width * height];
		float brighter = look == Surface.Look.GLASS ? BRIGHTEST : room(colours[coarse]);
		for (int level = 0; level < colours.length; level++) {
			NativeImage image = colours[level];
			int fitting = 0;
			while (fitting < details.length - 1 && details[fitting].getWidth() > image.getWidth()) fitting++;
			NativeImage detail = details[fitting];
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					int colour = image.getPixel(x, y), more = detail.getPixel(x * detail.getWidth() / image.getWidth(), y * detail.getHeight() / image.getHeight());
					float a = (colour >>> 24) / 255F, metal = Math.clamp((0.75F - a) * 4F, 0F, 1F), cloth = Math.clamp((a - 0.75F) * 4F, 0F, 1F);
					float r = (colour >> 16 & 0xFF) / 255F, g = (colour >> 8 & 0xFF) / 255F, b = (colour & 0xFF) / 255F;
					float rough = Math.clamp((more & 0xFF) / 255F, 0.12F, 1F), open = (more >>> 24) / 255F;
					float along = (more >> 16 & 0xFF) / 127.5F - 1F, up = (more >> 8 & 0xFF) / 127.5F - 1F;
					if (look == Surface.Look.GLASS) { // the coating of a lens
						metal = 1F;
						r = 0.30F;
						g = 0.27F;
						b = 0.41F;
						rough = 0.12F;
					}
					if (level == coarse) {
						metals[y * width + x] = (byte) Math.round(metal * 255F);
						roughs[y * width + x] = (byte) Math.round(rough * 255F);
					}
					float sheen = 0.04F * (1F - 0.75F * cloth) * (look == Surface.Look.BODY || look == Surface.Look.SKIN || look == Surface.Look.FACE ? 1.2F - rough : 1.5F) * SHEEN * (1F - metal);
					float shade = (0.2F + 0.8F * open) * (1F + RELIEF * Math.clamp(0.5F * along - up, -1F, 1F)) * brighter;
					r = (float) Math.sqrt(r * r + sheen) * shade;
					g = (float) Math.sqrt(g * g + sheen) * shade;
					b = (float) Math.sqrt(b * b + sheen) * shade;
					float most = Math.max(1F, Math.max(r, Math.max(g, b))); // so that colours stay what they are
					image.setPixel(x, y, 0xFF000000 | Math.round(r / most * 255F) << 16 | Math.round(g / most * 255F) << 8 | Math.round(b / most * 255F));
				}
			}
		}
		for (NativeImage detail : details) detail.close();
		return new Baked(colours, width, height, metals, roughs, brighter);
	}

	/** How much brighter a picture can be made before more than a few of its points are as bright as can be. */
	private static float room(NativeImage image) {
		int[] count = new int[256];
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int colour = image.getPixel(x, y);
				count[Math.max(colour >> 16 & 0xFF, Math.max(colour >> 8 & 0xFF, colour & 0xFF))]++;
			}
		}
		int bright = 255;
		for (int left = image.getWidth() * image.getHeight() / 20; bright > 1 && left >= count[bright]; bright--) left -= count[bright];
		return Math.min(BRIGHTEST, 255F / bright);
	}

	/** @param normals already turned as the pose turns them */
	record Corners(int[] colours, float[] normals) {}

	/** The colour of every corner: what is mirrored there, as {@link Surface} has it, where it is metal. */
	Corners corners(Parts.Part part, PoseStack.Pose pose, boolean inHand) {
		float[] p = part.positions(), n = part.normals(), uv = part.uv();
		int[] colours = new int[p.length / 3];
		float[] facing = new float[p.length];
		Matrix3f normals = pose.normal();
		Matrix4f toView = RenderSystem.getModelViewMatrixCopy().mul(pose.pose());
		Matrix3f turn = new Matrix3f(toView);
		Matrix3f toWorld = new Matrix3f().rotation(Minecraft.getInstance().gameRenderer.mainCamera().rotation());
		Vector3f place = new Vector3f(), normal = new Vector3f(), light = new Vector3f();
		Vector3f up = new Matrix3f(toWorld).mul(new Matrix3f().set(RenderSystem.getModelViewMatrixCopy())).transpose().transform(new Vector3f(0F, 1F, 0F)).normalize();
		float least = inHand ? UPWARDS : 0F;
		int plain = grey(1F / brighter);
		for (int v = 0; v < colours.length; v++) {
			int at = at(uv[v * 2 + 1], height) * width + at(uv[v * 2], width);
			float metal = metal(at);
			normals.transform(n[v * 3], n[v * 3 + 1], n[v * 3 + 2], normal).normalize().lerp(up, least + (UPWARDS_METAL - least) * metal).normalize();
			facing[v * 3] = normal.x;
			facing[v * 3 + 1] = normal.y;
			facing[v * 3 + 2] = normal.z;
			if (metal < 0.05F) {
				colours[v] = plain;
				continue;
			}
			float rough = (this.rough[at] & 0xFF) / 255F;
			toView.transformPosition(p[v * 3], p[v * 3 + 1], p[v * 3 + 2], place);
			turn.transform(n[v * 3], n[v * 3 + 1], n[v * 3 + 2], normal).normalize();
			if (place.lengthSquared() > 1E6F) place.set(0F, 0F, -1F); // the inventory is far away and without perspective
			place.normalize();
			if (normal.dot(place) > 0F) normal.negate();
			place.reflect(normal);
			toWorld.transform(place);
			room(place, rough, light);
			float less = 1F - 0.5F * rough;
			colours[v] = 0xFF000000 | mirrored(light.x * less, metal, brighter) << 16 | mirrored(light.y * less, metal, brighter) << 8 | mirrored(light.z * less, metal, brighter);
		}
		return new Corners(colours, facing);
	}

	private float metal(int at) {
		return (metal[at] & 0xFF) / 255F;
	}

	private static int at(float uv, int size) {
		return Math.min(size - 1, (int) ((uv - (float) Math.floor(uv)) * size));
	}

	private static int mirrored(float light, float metal, float brighter) {
		return Math.round(255F * Math.min(1F, (1F + ((float) Math.sqrt(light + AROUND) * GAIN - 1F) * metal) / brighter));
	}

	private static int grey(float bright) {
		int value = Math.round(255F * bright);
		return 0xFF000000 | value << 16 | value << 8 | value;
	}

	/** The room of surface.fsh. */
	private static void room(Vector3f r, float rough, Vector3f out) {
		float blur = rough * rough, soft = 0.04F + 0.9F * blur, sharp = Math.max(1F - 1.4F * blur, 0F);
		float low = 0.12F - 0.07F * sharp, high = 0.75F - 0.30F * sharp;
		float sky = low + (high - low) * step(-0.2F - 0.8F * rough, 0.3F + 0.7F * rough, r.y);
		// cos(5 * angle + 0.6), without the slow functions
		float flat = Math.max((float) Math.sqrt(r.x * r.x + r.z * r.z), 1E-6F), c = r.x / flat, s = r.z / flat, cc = c * c, ss = s * s;
		float five = 0.82534F * c * (16F * cc * cc - 20F * cc + 5F) - 0.56464F * s * (16F * ss * ss - 20F * ss + 5F);
		float window = step(0.35F - soft, 0.35F + soft, five) * step(-0.20F - soft, -0.10F + soft, r.y) * (1F - step(0.55F - soft, 0.62F + soft, r.y)) * 2F * sharp;
		float lamp = step(0.80F - 0.5F * soft, 0.85F + 0.5F * soft, r.y) * 2.2F * sharp;
		out.set(sky * 0.96F + window * 0.95F + lamp * 1.06F, sky + window + lamp, sky * 1.06F + window * 1.08F + lamp * 0.92F);
	}

	private static float step(float from, float to, float x) {
		float t = Math.clamp((x - from) / (to - from), 0F, 1F);
		return t * t * (3F - 2F * t);
	}
}
