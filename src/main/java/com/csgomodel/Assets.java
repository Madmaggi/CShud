package com.csgomodel;

import com.csgomodel.gltf.GltfLoader;
import com.csgomodel.gltf.GltfModel;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The models, read from a folder on this computer ({@link ModConfig#assetFolder()}): they are Valve's and are not part
 * of the mod. Read once, in the background, when the game starts. Without them everything stays vanilla.
 */
final class Assets {
	/**
	 * A model and its images by file name: the colours, and with {@link #detail} the relief to a colour if there is one.
	 * Only where they are: read when they are needed for the first time ({@link Parts#textures}), as they are most of the memory.
	 */
	record Loaded(GltfModel model, Map<String, Source> images) {}

	/** A picture that has not been read. The same one for all that share it. */
	static final class Source {
		private final Path file;
		private final boolean opaque;
		private final int largest;

		private Source(Path file, boolean opaque, int largest) {
			this.file = file;
			this.opaque = opaque;
			this.largest = largest;
		}

		/** With its smaller versions, from any thread. */
		NativeImage[] read() throws IOException {
			return levels(file, opaque, largest);
		}

		@Override
		public String toString() {
			return file.toString();
		}
	}

	/** What someone looks like, on the skeleton of {@link All#body}. */
	record Skin(String name, Loaded body, Loaded arms, @Nullable Eyes eyes) {}

	/** body and arms come from the same file: the skeleton and its motions, for all skins. There is at least one skin. */
	record All(Loaded body, Loaded arms, Map<Kind, Loaded> weapons, List<Skin> skins) {}

	/** CS2's five terrorists of the Phoenix group that everybody has. */
	private static final int PHOENIX = 5;
	/** Pictures larger than this are made smaller for what is only seen from outside. */
	private static final int LARGEST_OUTSIDE = 1024;

	/** In the name of the picture with the charge of the Zeus, which is clear around them. */
	private static final String SIGNS = "numerals";

	enum State {
		MISSING("no folder"), INCOMPLETE("files are missing"), LOADING("loading"), READY("loaded"), FAILED("could not be read"), MEMORY("not enough memory");

		final String text;

		State(String text) {
			this.text = text;
		}
	}

	/** Without these there are no models at all. */
	private static final List<String> NEEDED = List.of("sas", "karambit", "ak47");

	private static volatile State state = State.MISSING;
	private static volatile @Nullable All all;
	private static volatile Map<String, NativeImage> effects = Map.of();

	private Assets() {}

	static @Nullable All get() {
		return all;
	}

	static State state() {
		return state;
	}

	/** Whether the user has to do something before there can be models. */
	static boolean isMissing() {
		return state != State.READY && state != State.LOADING;
	}

	/** The folders that are needed and not there. */
	static List<String> lacking() {
		Path folder = ModConfig.assetFolder();
		return NEEDED.stream().filter(name -> !Files.isRegularFile(folder.resolve(name).resolve(name + ".glb"))).toList();
	}

	/** Folders from an older version have only the first two weapons. */
	static boolean has(Kind kind) {
		All now = all;
		return now != null && now.weapons().containsKey(kind);
	}

	/** Pictures for the muzzle flash; empty without them. */
	static Map<String, NativeImage> effects() {
		return effects;
	}

	static void loadInBackground() {
		if (state == State.LOADING || state == State.READY) return;
		Path folder = ModConfig.assetFolder();
		if (!Files.isDirectory(folder)) {
			state = State.MISSING;
			CsgoModelClient.LOGGER.warn("[cshud] no model folder at {}, everything stays vanilla", folder);
			return;
		}
		if (!lacking().isEmpty()) {
			state = State.INCOMPLETE;
			CsgoModelClient.LOGGER.warn("[cshud] no {} at {}, everything stays vanilla", lacking(), folder);
			return;
		}
		state = State.LOADING;
		Safety.again(Safety.Feature.ASSETS);
		Thread thread = new Thread(() -> {
			try {
				long start = System.nanoTime();
				Map<Kind, Loaded> weapons = new EnumMap<>(Kind.class);
				for (Kind kind : Kind.values()) {
					boolean needed = kind == Kind.KARAMBIT || kind == Kind.AK;
					if (needed || Files.isDirectory(folder.resolve(kind.model))) {
						weapons.put(kind, load(folder, kind.model, mesh -> kind == Kind.C4 || kind == Kind.TASER || !mesh.contains("body_hd"), animation -> false, true));
					} else {
						CsgoModelClient.LOGGER.warn("[cshud] no {} at {}, the usual weapon is shown instead", kind.model, folder);
					}
				}
				boolean older = !Files.isDirectory(folder.resolve("phoenix_1"));
				Loaded body = load(folder, "sas", mesh -> mesh.contains("thirdperson"), animation -> animation.contains("/world/") || animation.contains("/celebrate/"), older);
				Loaded arms = load(folder, "sas", mesh -> mesh.contains("firstperson"), animation -> animation.contains("/viewmodel/"), older);
				List<Skin> skins = older ? List.of(new Skin("sas", body, arms, null)) : loadPhoenix(folder, body.model(), arms.model());
				if (older) CsgoModelClient.LOGGER.warn("[cshud] no phoenix_1 at {}, everybody is the one of the older versions", folder);
				all = new All(body, arms, weapons, skins);
				CsgoModelClient.LOGGER.info("[cshud] models loaded in {} ms ({} + {} animations, {} skins)", (System.nanoTime() - start) / 1_000_000,
						all.body().model().animations().size(), all.arms().model().animations().size(), skins.size());
			} catch (Exception | OutOfMemoryError e) {
				state = e instanceof OutOfMemoryError ? State.MEMORY : State.FAILED;
				Safety.fail(Safety.Feature.ASSETS, e);
				return;
			}
			try {
				loadEffects(folder.resolve("effects"));
				for (WorldColours.Look look : WorldColours.Look.values()) loadColours(look, folder.resolve("effects").resolve(look.name().toLowerCase(Locale.ROOT) + ".png"));
				loadHudPictures(folder.resolve("hud"));
				Minecraft.getInstance().execute(Finish::prepare);
				Sounds.load(folder);
				Lettering.load(folder.resolve("fonts"));
			} finally {
				state = State.READY;
			}
		}, "CSHUD loader");
		thread.setDaemon(true);
		thread.start();
	}

	private static List<Skin> loadPhoenix(Path folder, GltfModel body, GltfModel arms) throws IOException {
		List<Skin> skins = new ArrayList<>();
		Map<String, Source> outside = new HashMap<>(), near = new HashMap<>(); // several have the same gloves and trousers
		for (int i = 1; i <= PHOENIX; i++) {
			String name = "phoenix_" + i;
			Eyes.Opened opened = Eyes.open(read(folder, name, mesh -> mesh.contains("thirdperson"), animation -> false), i - 1);
			GltfModel ownBody = opened.model();
			GltfModel ownArms = read(folder, name, mesh -> mesh.contains("firstperson"), animation -> false);
			skins.add(new Skin(name, new Loaded(Dressing.on(body, ownBody), images(folder.resolve(name), ownBody, outside, LARGEST_OUTSIDE)),
					new Loaded(Dressing.on(arms, ownArms), images(folder.resolve(name), ownArms, near, Integer.MAX_VALUE)), opened.eyes()));
		}
		return List.copyOf(skins);
	}

	private static void loadEffects(Path folder) {
		Map<String, NativeImage> found = new HashMap<>();
		for (String name : Flash.PICTURES) {
			Path file = folder.resolve(name + ".png");
			try (InputStream in = Files.newInputStream(file)) {
				found.put(name, NativeImage.read(in));
			} catch (IOException e) {
				CsgoModelClient.LOGGER.warn("[cshud] no picture at {}, no muzzle flash", file);
				return;
			}
		}
		Path pistol = folder.resolve(Flash.PISTOL + ".png");
		if (Files.exists(pistol)) {
			try (InputStream in = Files.newInputStream(pistol)) {
				found.put(Flash.PISTOL, NativeImage.read(in));
			} catch (IOException e) {
				CsgoModelClient.LOGGER.warn("[cshud] cannot read {}", pistol);
			}
		}
		effects = found;
	}

	private static void loadColours(WorldColours.Look look, Path file) {
		try (InputStream in = Files.newInputStream(file); NativeImage image = NativeImage.read(in)) {
			look.set(image);
		} catch (IOException e) {
			CsgoModelClient.LOGGER.warn("[cshud] no colours at {}, the world keeps its own", file);
		}
	}

	private static void loadHudPictures(Path folder) {
		for (String name : GameHud.PICTURES) {
			Path file = folder.resolve(name + ".png");
			try (InputStream in = Files.newInputStream(file)) {
				GameHud.setPicture(name, NativeImage.read(in));
			} catch (IOException e) {
				CsgoModelClient.LOGGER.warn("[cshud] no picture for the HUD at {}", file);
			}
		}
	}

	private static Loaded load(Path folder, String name, Predicate<String> meshes, Predicate<String> animations, boolean withImages) throws IOException {
		GltfModel model = read(folder, name, meshes, animations);
		return new Loaded(model, withImages ? images(folder.resolve(name), model, new HashMap<>(), Integer.MAX_VALUE) : Map.of());
	}

	private static GltfModel read(Path folder, String name, Predicate<String> meshes, Predicate<String> animations) throws IOException {
		return GltfLoader.load(Files.readAllBytes(folder.resolve(name).resolve(name + ".glb")), name, meshes, animations);
	}

	/** The name of the picture with the relief that belongs to a picture with colours (tools/prepare_surfaces.py). */
	static String detail(String colour) {
		return colour.substring(0, colour.lastIndexOf('.')) + "_detail.png";
	}

	/** @param known those found before, by file name: the same picture is used again */
	private static Map<String, Source> images(Path own, GltfModel model, Map<String, Source> known, int largest) throws IOException {
		Map<String, Source> images = new HashMap<>();
		for (GltfModel.Primitive primitive : model.primitives()) {
			String file = primitive.material() >= 0 ? model.materialImages().get(primitive.material()) : null;
			if (file == null || images.containsKey(file)) continue;
			Path colours = own.resolve(Path.of(file).getFileName()), relief = own.resolve(detail(colours.getFileName().toString()));
			if (!known.containsKey(file) && !Files.isRegularFile(colours)) throw new NoSuchFileException(colours.toString());
			boolean detailed = Files.exists(relief);
			images.put(file, known.computeIfAbsent(file, key -> new Source(colours, !detailed && !colours.toString().contains(SIGNS), largest))); // without a relief, alpha holds other data
			if (detailed) images.put(detail(file), known.computeIfAbsent(detail(file), key -> new Source(relief, false, largest)));
		}
		return images;
	}

	/** The colours and the relief of a knife with a finish on it (tools/prepare_skins.py), from any thread. */
	static NativeImage[][] finish(Kind knife, String name) throws IOException {
		Path folder = ModConfig.assetFolder().resolve(knife.model).resolve("skins");
		return new NativeImage[][]{levels(folder.resolve(name + ".png"), false, Integer.MAX_VALUE), levels(folder.resolve(detail(name + ".png")), false, Integer.MAX_VALUE)};
	}

	/** The picture, not larger than allowed, and each time half of it until one side is a single point. */
	private static NativeImage[] levels(Path file, boolean opaque, int largest) throws IOException {
		NativeImage image;
		try (InputStream in = Files.newInputStream(file)) {
			image = NativeImage.read(in);
		}
		if (opaque) {
			long at = image.getPointer();
			for (int i = 0, count = image.getWidth() * image.getHeight(); i < count; i++) MemoryUtil.memPutByte(at + 4L * i + 3L, (byte) 0xFF);
		}
		while (Math.max(image.getWidth(), image.getHeight()) > largest) {
			NativeImage large = image;
			image = half(large);
			large.close();
		}
		List<NativeImage> levels = new ArrayList<>(List.of(image));
		while (image.getWidth() > 1 && image.getHeight() > 1) levels.add(image = half(image));
		return levels.toArray(NativeImage[]::new);
	}

	/** A picture and smaller versions of it, together so many. */
	static NativeImage[] smaller(NativeImage image, int count) {
		NativeImage[] levels = new NativeImage[count];
		levels[0] = image;
		for (int i = 1; i < count; i++) levels[i] = half(levels[i - 1]);
		return levels;
	}

	/** In the memory of the pictures itself: copies of them would be more than everything else that the mod needs. */
	private static NativeImage half(NativeImage large) {
		NativeImage out = new NativeImage(large.getWidth() / 2, large.getHeight() / 2, false);
		long from = large.getPointer(), to = out.getPointer(), below = 4L * large.getWidth();
		for (int y = 0; y < out.getHeight(); y++) {
			long at = from + 2L * y * below;
			for (int x = 0; x < out.getWidth(); x++, at += 8L, to += 4L) {
				int a = MemoryUtil.memGetInt(at), b = MemoryUtil.memGetInt(at + 4L), c = MemoryUtil.memGetInt(at + below), d = MemoryUtil.memGetInt(at + below + 4L), pixel = 0;
				for (int shift = 0; shift < 32; shift += 8) pixel |= ((a >> shift & 255) + (b >> shift & 255) + (c >> shift & 255) + (d >> shift & 255) + 2) / 4 << shift;
				MemoryUtil.memPutInt(to, pixel);
			}
		}
		return out;
	}
}
