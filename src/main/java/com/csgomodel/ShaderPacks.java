package com.csgomodel;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Whether Iris draws the world with a shader pack now. It leaves out what is drawn in a way it does not know, so the models are then drawn as the game
 * draws its own. Asked through the interface Iris offers to other mods, which is not needed to build or run this one. Render thread only.
 */
final class ShaderPacks {
	private static final String API = "net.irisshaders.iris.api.v0.IrisApi";
	private static boolean takesLit;
	private static MethodHandle inUse = FabricLoader.getInstance().isModLoaded("iris") ? find() : null;

	private ShaderPacks() {}

	private static MethodHandle find() {
		try {
			Class<?> api = Class.forName(API);
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Object iris = lookup.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
			return lookup.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(iris);
		} catch (Throwable e) {
			CsgoModelClient.LOGGER.warn("[cshud] cannot ask Iris for its shader packs", e);
			return null;
		}
	}

	/**
	 * Has packs draw what comes through ours just as what comes through the game's pipeline: in the hand, in the world, in the shadow.
	 * The API of Iris can only name one way for all of these, and in 26.3 the game then stops with an error. So this is not from the API;
	 * should it be gone one day, models are plain with packs, as they were before.
	 */
	static void drawLike(RenderPipeline games, RenderPipeline ours) {
		if (inUse == null) return;
		try {
			MethodHandles.publicLookup().findStatic(Class.forName("net.irisshaders.iris.pipeline.IrisPipelines"), "copyPipeline", MethodType.methodType(void.class, RenderPipeline.class, RenderPipeline.class)).invoke(games, ours);
			takesLit = true;
		} catch (Throwable e) {
			CsgoModelClient.LOGGER.warn("[cshud] Iris does not take {}, models stay plain with its shader packs", ours.getLocation(), e);
		}
	}

	/** Whether packs can draw what {@link Lit} makes. */
	static boolean takesLit() {
		return takesLit;
	}

	static boolean inUse() {
		if (inUse == null) return false;
		try {
			return (boolean) inUse.invokeExact();
		} catch (Throwable e) {
			CsgoModelClient.LOGGER.warn("[cshud] cannot ask Iris for its shader packs", e);
			inUse = null;
			return false;
		}
	}
}
