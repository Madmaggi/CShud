package com.csgomodel;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * CS2's paint on the own knives, chosen for each item in {@link WeaponScreen}. Only the pictures of what is chosen are read, in the background when they
 * are first needed; until then, and without them, the knife is as it is. Render thread only.
 */
enum Finish {
	NONE("Vanilla"), FADE("Fade"), DOPPLER("Doppler"), MARBLE("Marble Fade"), TIGER("Tiger Tooth"), WEB("Crimson Web");

	/** As CS2 calls it. */
	final String title;

	Finish(String title) {
		this.title = title;
	}

	/** The colours and the relief of one knife. */
	private static final class Paint {
		private final Finish finish;
		private final CompletableFuture<NativeImage[][]> reading;
		private @Nullable Identifier colour, relief;
		private boolean done;

		private Paint(Kind knife, Finish finish) {
			this.finish = finish;
			String name = finish.name().toLowerCase(Locale.ROOT);
			reading = CompletableFuture.supplyAsync(() -> {
				try {
					return Assets.finish(knife, name);
				} catch (Exception e) {
					throw new CompletionException(e);
				}
			});
		}

		private @Nullable Identifier colour(Kind knife) {
			if (done || !reading.isDone()) return colour;
			done = true;
			try {
				NativeImage[][] images = reading.join();
				String name = "dynamic/" + knife.model + "/" + finish.name().toLowerCase(Locale.ROOT);
				colour = register(name, images[0]);
				relief = register(name + "_detail", images[1]);
				Parts.surface(colour, relief, finish == FADE || finish == DOPPLER || finish == MARBLE ? Surface.Look.PEARL : Surface.Look.PAINT, () -> Assets.finish(knife, finish.name().toLowerCase(Locale.ROOT)));
				CsgoModelClient.LOGGER.info("[cshud] {}: {}", knife.title, finish.title);
			} catch (RuntimeException e) {
				CsgoModelClient.LOGGER.warn("[cshud] {} has no {} in the model folder, it stays plain", knife.title, finish.title, e.getCause());
			}
			return colour;
		}

		private static Identifier register(String name, NativeImage[] image) {
			Identifier id = Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, name);
			Minecraft.getInstance().getTextureManager().register(id, new Surface.Picture(id, image));
			return id;
		}

		private void drop() {
			if (!done) {
				reading.thenAccept(images -> {
					for (NativeImage[] levels : images) for (NativeImage level : levels) level.close();
				});
				return;
			}
			TextureManager textures = Minecraft.getInstance().getTextureManager();
			if (colour != null) {
				Parts.surface(colour, null, Surface.Look.PAINT, null);
				textures.release(colour);
			}
			if (relief != null) textures.release(relief);
		}
	}

	private static final Map<String, Paint> paints = new HashMap<>();

	/** Has the pictures for the list of the user read before they are seen. */
	static void prepare() {
		for (Loadout.Choice choice : Loadout.all()) if (choice.isKnife() && Assets.has(choice.kind())) choice.finish().colour(choice.kind());
	}

	/** The weapon as the own player has it. */
	static Parts.Weapon on(Parts.Weapon weapon, ItemStack held) {
		Loadout.Choice choice = Loadout.of(held);
		Identifier colour = choice != null && choice.isKnife() ? choice.finish().colour(choice.kind()) : null;
		if (colour == null) return weapon;
		return new Parts.Weapon(weapon.parts().stream().map(part -> new Parts.Part(part.indices(), part.uv(), part.positions(), part.normals(), colour)).toList(), weapon.fromGrip());
	}

	private @Nullable Identifier colour(Kind knife) {
		if (this == NONE) return null;
		Paint paint = paints.get(key(knife));
		if (paint == null) {
			List<String> wanted = Loadout.all().stream().filter(Loadout.Choice::isKnife).map(choice -> choice.finish().key(choice.kind())).toList();
			paints.entrySet().removeIf(old -> {
				if (wanted.contains(old.getKey())) return false;
				old.getValue().drop();
				return true;
			});
			paints.put(key(knife), paint = new Paint(knife, this));
		}
		return paint.colour(knife);
	}

	private String key(Kind knife) {
		return knife + " " + this;
	}
}
