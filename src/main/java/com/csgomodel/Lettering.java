package com.csgomodel;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Smooth Japanese text of any size for the settings: every text becomes a picture once and is kept until {@link #forget}.
 * The game cannot read the font CS2 uses for Japanese (it takes only TrueType outlines), Java can. Without that font,
 * which lies next to the models, it is one of the system's.
 */
final class Lettering {
	enum Weight { NORMAL, BOLD, TITLE }

	private record Look(String text, float size, Weight weight) {}

	private record Drawn(Identifier texture, int width, int height, int baseline) {}

	private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
	/** Of capital letters, which stand in the middle. */
	private static final float CAPITALS = 0.72F;
	private static final float SLANT = -0.2F;

	private static volatile Font normal = new Font(Font.SANS_SERIF, Font.PLAIN, 1), bold = new Font(Font.SANS_SERIF, Font.BOLD, 1);
	/** For letters and digits, as in the rest of the display. */
	private static volatile Font latin = bold;

	private static final Map<Look, Drawn> drawn = new HashMap<>();
	private static final Map<Look, List<String>> wrapped = new HashMap<>();
	private static int made;

	private Lettering() {}

	/** Called on the loading thread; also gets the slow first use of Java's text out of the way. */
	static void load(Path folder) {
		normal = read(folder.resolve("notosansjp-regular.ttf"), normal);
		bold = read(folder.resolve("notosansjp-bold.ttf"), bold);
		try (InputStream in = Lettering.class.getResourceAsStream("/assets/cshud/font/barlow_bold.ttf")) {
			latin = Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (Exception e) {
			CsgoModelClient.LOGGER.warn("[cshud] the font for the settings cannot be read", e);
		}
		for (Weight weight : Weight.values()) paint(new Look("設定 Aa1", 20F, weight));
	}

	private static Font read(Path file, Font otherwise) {
		if (!Files.isRegularFile(file)) {
			CsgoModelClient.LOGGER.warn("[cshud] no font at {}, the settings use one of the system", file);
			return otherwise;
		}
		try {
			return Font.createFont(Font.TRUETYPE_FONT, file.toFile());
		} catch (Exception e) {
			CsgoModelClient.LOGGER.warn("[cshud] the font {} cannot be read, the settings use one of the system", file, e);
			return otherwise;
		}
	}

	private static TextLayout layout(Look look) {
		Font base = (look.weight == Weight.NORMAL ? normal : bold).deriveFont(look.size), letters = latin.deriveFont(look.size);
		if (look.weight == Weight.TITLE) {
			AffineTransform slanted = AffineTransform.getShearInstance(SLANT, 0D);
			base = base.deriveFont(slanted);
			letters = letters.deriveFont(slanted);
		}
		AttributedString text = new AttributedString(look.text);
		text.addAttribute(TextAttribute.FONT, base);
		for (int i = 0; i < look.text.length(); i++) {
			if (look.text.charAt(i) < 0x250 && letters.canDisplay(look.text.charAt(i))) text.addAttribute(TextAttribute.FONT, letters, i, i + 1);
		}
		return new TextLayout(text.getIterator(), CONTEXT);
	}

	private static int widthOf(Look look, TextLayout layout) {
		return Math.max(1, (int) Math.ceil(layout.getAdvance() + (look.weight == Weight.TITLE ? look.size / 4F : 0F)));
	}

	private static BufferedImage paint(Look look) {
		TextLayout layout = layout(look);
		BufferedImage image = new BufferedImage(widthOf(look, layout), (int) Math.ceil(look.size * 1.6F), BufferedImage.TYPE_INT_ARGB);
		Graphics2D to = image.createGraphics();
		to.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		to.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		to.setColor(java.awt.Color.WHITE);
		layout.draw(to, 0F, baseline(look.size));
		to.dispose();
		return image;
	}

	private static int baseline(float size) {
		return Math.round(size * 1.15F);
	}

	private static Drawn drawn(Look look) {
		Drawn known = drawn.get(look);
		if (known != null) return known;
		BufferedImage image = paint(look);
		NativeImage copy = new NativeImage(image.getWidth(), image.getHeight(), false);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) copy.setPixel(x, y, image.getRGB(x, y) & 0xFF000000 | 0xFFFFFF); // the colour comes with drawing
		}
		Identifier id = Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "dynamic/text/" + made++);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, copy));
		known = new Drawn(id, image.getWidth(), image.getHeight(), baseline(look.size));
		drawn.put(look, known);
		return known;
	}

	/** @param size of the letters in pixels of the screen */
	static int width(String text, float size, Weight weight) {
		return text.isEmpty() ? 0 : drawn(new Look(text, size, weight)).width;
	}

	/** Its capital letters are in the middle. */
	static void draw(GuiGraphicsExtractor graphics, String text, int x, int middle, float size, Weight weight, int color) {
		if (text.isEmpty() || color >>> 24 == 0) return;
		Drawn drawn = drawn(new Look(text, size, weight));
		int y = middle + Math.round(size * CAPITALS / 2F) - drawn.baseline;
		graphics.blit(RenderPipelines.GUI_TEXTURED, drawn.texture, x, y, 0F, 0F, drawn.width, drawn.height, drawn.width, drawn.height, color);
	}

	/** In lines that are not wider than this. Japanese may break anywhere but in front of some signs, and within a word in Latin letters. */
	static List<String> lines(String text, float size, int widest) {
		return wrapped.computeIfAbsent(new Look(widest + ":" + text, size, Weight.NORMAL), key -> {
			List<String> lines = new ArrayList<>();
			String line = "";
			for (int i = 0; i < text.length(); i++) {
				String longer = line + text.charAt(i);
				if (!line.isBlank() && layout(new Look(longer, size, Weight.NORMAL)).getAdvance() > widest) {
					int cut = line.length();
					while (cut > 1 && ("、。）」ー".indexOf(longer.charAt(cut)) >= 0 || isLetter(longer.charAt(cut)) && isLetter(longer.charAt(cut - 1)))) cut--;
					if (cut <= 1) cut = line.length();
					lines.add(line.substring(0, cut).strip());
					longer = longer.substring(cut).stripLeading();
				}
				line = longer;
			}
			lines.add(line);
			return lines;
		});
	}

	private static boolean isLetter(char letter) {
		return letter > ' ' && letter < 0x250;
	}

	/** Not while something is drawn. */
	static void forget() {
		for (Drawn one : drawn.values()) Minecraft.getInstance().getTextureManager().release(one.texture);
		drawn.clear();
		wrapped.clear();
	}
}
