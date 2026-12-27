package com.csgomodel;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostChainConfig;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * CS2's colours over the finished picture of the world and below the display: paler while the team gets ready, red and
 * then black for a moment after dying. Never brighter than the world is. Kept apart from the game's own effects: these
 * would let the game drop all resource packs if one failed.
 */
public final class WorldColours {
	/** The tables, by the name of their file. */
	enum Look {
		FREEZE, DEATH;

		private volatile int @Nullable [] colours;

		/** On the loading thread. */
		void set(NativeImage image) {
			if (image.getWidth() == WIDTH && image.getHeight() == HEIGHT) colours = image.getPixels();
			else CsgoModelClient.LOGGER.warn("[cshud] the table of colours {} has another size and is not used", this);
		}
	}

	/** The texture is asked for under textures/effect. */
	private static final Identifier TABLE = Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "textures/effect/dynamic_colours.png");
	private static final String CHAIN = """
			{"targets": {"swap": {}}, "passes": [
				{"vertex_shader": "minecraft:core/screenquad", "fragment_shader": "cshud:post/colours", "output": "swap", "inputs": [
					{"sampler_name": "In", "target": "minecraft:main"},
					{"sampler_name": "Table", "location": "cshud:dynamic_colours", "width": 1024, "height": 32, "bilinear": true}]},
				{"vertex_shader": "minecraft:core/screenquad", "fragment_shader": "minecraft:post/blit", "output": "minecraft:main",
					"inputs": [{"sampler_name": "In", "target": "swap"}],
					"uniforms": {"BlitConfig": [{"name": "ColorModulate", "type": "vec4", "value": [1.0, 1.0, 1.0, 1.0]}]}}]}
			""";
	private static final int WIDTH = 1024, HEIGHT = 32, STEPS = 64;

	private static @Nullable DynamicTexture table;
	private static @Nullable PostChain chain;
	/** What the table on the graphics card has in it. */
	private static int shown = -1;

	private WorldColours() {}

	/** The world is drawn, the display is not yet. */
	public static void apply(RenderTarget target, GraphicsResourceAllocator allocator) {
		if (Safety.disabled(Safety.Feature.COLOURS) || !CsgoModelClient.isActive()) return;
		try {
			Look look = Look.DEATH;
			int share = Math.round(Death.red() * STEPS), dark = Math.round(Death.dark() * STEPS);
			if (look.colours == null || share <= 0 && dark <= 0) {
				look = Look.FREEZE;
				share = Math.round(RoundStart.colours() * STEPS);
				dark = 0;
			}
			if (look.colours == null || share <= 0 && dark <= 0) return;
			prepare(look, share, dark);
			chain.process(target, allocator);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.COLOURS, e);
		}
	}

	private static void prepare(Look look, int share, int dark) throws Exception {
		if (table == null) {
			table = new DynamicTexture(TABLE::toString, WIDTH, HEIGHT, false);
			Minecraft.getInstance().getTextureManager().register(TABLE, table);
		}
		int wanted = look.ordinal() << 16 | share << 8 | dark;
		if (shown != wanted) {
			fill(table.getPixels(), look.colours, share / (float) STEPS, 1F - dark / (float) STEPS);
			table.upload();
			shown = wanted;
		}
		if (chain == null) {
			Projection projection = new Projection();
			projection.setupOrtho(0.1F, 1000F, 1F, 1F, false);
			PostChainConfig config = PostChainConfig.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(CHAIN)).getOrThrow();
			chain = PostChain.load(config, Minecraft.getInstance().getTextureManager(), LevelTargetBundle.MAIN_TARGETS,
					Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "colours"), projection, new ProjectionMatrixBuffer("cshud colours"));
		}
	}

	/** From every colour as it is (share 0) to CS2's (1), and all of it down to black (light 0). */
	private static void fill(NativeImage image, int[] colours, float share, float light) {
		for (int y = 0; y < HEIGHT; y++) {
			for (int x = 0; x < WIDTH; x++) {
				int to = colours[y * WIDTH + x];
				image.setPixel(x, y, 0xFF000000 | mix(x % 32, to >> 16, share, light) << 16 | mix(y, to >> 8, share, light) << 8 | mix(x / 32, to, share, light));
			}
		}
	}

	private static int mix(int step, int to, float share, float light) {
		float from = step * 255F / 31F;
		return Math.round((from + ((to & 255) - from) * share) * light);
	}
}
