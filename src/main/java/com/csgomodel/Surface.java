package com.csgomodel;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.OptionalDouble;

/**
 * How the surface of a model is drawn: with the relief, the roughness and the crevices of CS2's materials, where the
 * game's own way for creatures knows only a colour. What is drawn and where stays the same. Render thread only.
 */
final class Surface {
	private static final int SHARPER_AT_AN_ANGLE = 8;

	/** What is drawn. WOOD is a weapon with varnished wood, PEARL a paint whose colours turn with the angle. */
	enum Look {
		BODY, SKIN, FACE, WEAPON, WOOD, GLASS, PAINT, PEARL;

		private final RenderPipeline pipeline = pipeline(name());
	}

	/**
	 * As the game's ENTITY_CUTOUT, with one more picture. Not registered with the game: that would let it drop all
	 * resource packs if this one did not work.
	 */
	private static RenderPipeline pipeline(String look) {
		return RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
				.withLocation(id("pipeline/surface_" + look.toLowerCase(Locale.ROOT)))
				.withShaderDefine(look)
				.withVertexShader(id("core/surface"))
				.withFragmentShader(id("core/surface"))
				.withBindGroupLayout(BindGroupLayouts.SAMPLER1)
				.withBindGroupLayout(BindGroupLayout.builder().withUniform("DetailSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
				.withCull(false)
				.withColorTargetState(ColorTargetState.DEFAULT)
				.build();
	}

	private static @Nullable Boolean works;
	private static @Nullable GpuSampler sampler;

	private Surface() {}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, path);
	}

	/** Whether this computer can draw it; else the game's own way is used. */
	static boolean works() {
		if (works == null) {
			try {
				works = true;
				for (Look look : Look.values()) works &= RenderSystem.getCompiledPipelineNullable(look.pipeline) != null;
			} catch (RuntimeException e) {
				CsgoModelClient.LOGGER.warn("[cshud] surfaces", e);
				works = false;
			}
			if (works) CsgoModelClient.LOGGER.info("[cshud] surfaces ready");
			else CsgoModelClient.LOGGER.warn("[cshud] surfaces with relief cannot be drawn here, the models stay plain");
		}
		return works;
	}

	static RenderType type(Identifier colour, Identifier detail, Look look) {
		return RenderType.create("cshud_surface", RenderSetup.builder(look.pipeline)
				.withTexture("Sampler0", colour)
				.withTexture("DetailSampler", detail)
				.useLightmap()
				.useOverlay()
				.setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
				.createRenderSetup());
	}

	/** Smooth, and with smaller versions for the distance; the game's own textures are made for hard squares. */
	static final class Picture extends AbstractTexture {
		/** @param levels each half as large as the one before; closed here, the graphics card keeps its own copy */
		Picture(Identifier name, NativeImage[] levels) {
			GpuDevice device = RenderSystem.getDevice();
			texture = device.createTexture(name::toString, 5, GpuFormat.RGBA8_UNORM, levels[0].getWidth(), levels[0].getHeight(), 1, levels.length);
			for (int i = 0; i < levels.length; i++) {
				device.createCommandEncoder().writeToTexture(texture, levels[i], i, 0, 0, 0);
				levels[i].close();
			}
			textureView = device.createTextureView(texture);
			if (Surface.sampler == null) {
				Surface.sampler = device.createSampler(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.LINEAR, FilterMode.LINEAR,
						Math.min(SHARPER_AT_AN_ANGLE, device.getDeviceInfo().limits().maxAnisotropy()), OptionalDouble.empty());
			}
			sampler = Surface.sampler;
		}
	}
}
