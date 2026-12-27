package com.csgomodel;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.component.ItemLore;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What can save the player from dying: in the display's colour, green and a little larger while it is
 * worn or out, and grey and crossed out with the seconds left and a bar that fills up from when it has saved the player until it can again.
 * The server only tells when one of them did; from then on the time is counted here.
 */
enum Masks {
	SPIRIT("mask_spirit", 30F, 3F, "spirit mask", "saved"),
	BONZO("mask_bonzo", 180F, 3F, "bonzos mask", "saved"),
	PHOENIX("mask_phoenix", 60F, 4F, "phoenix", "saved you");

	/** The description of a mask says how long it takes for this player. */
	private static final Pattern COOLDOWN = Pattern.compile("\\bcooldown\\W+(\\d{1,4})\\s*s\\b", Pattern.CASE_INSENSITIVE);
	private static final float SIZE = 42F, GAP = 12F, NUMBER = 25F, SAFE = 30F;
	private static final int GREEN = 0xFF7CE07C, GREY = 0xFF8A9097, RED = 0xFFFF5A4D;
	/** Worn: how large, how much larger on the way there, and how long that takes. */
	private static final float WORN_SCALE = 1.15F, WORN_JUMP = 0.3F, WORN_TIME = 0.4F;
	/** While it keeps the player alive: how large, and how long that takes; then how long until it is grey, and the line. */
	private static final float SAVING_SCALE = 1.5F, GROW = 0.12F, SHRINK = 0.3F, SLASH = 0.25F;
	/** Being back: it moves three times. */
	private static final float PULSES = 1.5F;

	private final String picture;
	/** Seconds until it can be used again, and for which nothing can harm the player. */
	private final float usual, effect;
	/** What the server says when it was used. */
	private final String[] saved;
	/** When it was used last, 0: not in this run; and how long it takes from then. */
	private long since;
	private float cooldown;
	/** It was told that it can be used again. */
	private boolean back;
	private boolean worn;
	private long wornSince;

	Masks(String picture, float usual, float effect, String... saved) {
		this.picture = picture;
		this.usual = usual;
		this.effect = effect;
		this.saved = saved;
	}

	static void clear() {
		for (Masks mask : values()) mask.since = 0L;
	}

	/** A line of the chat, without its colours. */
	static void read(String line) {
		for (Masks mask : values()) {
			if (!Words.has(line, mask.saved) || !Words.has(line, "your")) continue;
			if (mask.age() > 1F) Sounds.alert(Sounds.Cue.ALERT_SAVED, HudPart.MASKS);
			mask.since = System.nanoTime();
			mask.back = false;
			if (mask == PHOENIX) Pet.isOut("Phoenix");
			mask.cooldown = mask != PHOENIX && mask.isWorn() ? written(mask.usual) : mask.usual;
		}
	}

	static void tick() {
		for (Masks mask : values()) {
			if (mask.back || mask.since == 0L || mask.ready() < 1F) continue;
			mask.back = true;
			Sounds.alert(Sounds.Cue.ALERT_READY, HudPart.MASKS);
		}
	}

	/** What the mask on the head says, or the usual time. */
	private static float written(float usual) {
		var player = Minecraft.getInstance().player;
		if (player == null) return usual;
		for (Component line : player.getItemBySlot(EquipmentSlot.HEAD).getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
			Matcher matcher = COOLDOWN.matcher(ChatFormatting.stripFormatting(line.getString()).strip());
			if (matcher.find()) return Math.max(1F, Integer.parseInt(matcher.group(1)));
		}
		return usual;
	}

	/** Seconds since it was used; without end when it was not. */
	private float age() {
		return since == 0L ? Float.POSITIVE_INFINITY : (System.nanoTime() - since) / 1e9F;
	}

	/** How much of the time has passed, 1 when it can be used. */
	private float ready() {
		return since == 0L ? 1F : Math.min(1F, age() / cooldown);
	}

	/** On the head, or as a pet. */
	private boolean isWorn() {
		if (this == PHOENIX) return Pet.isPhoenix();
		var player = Minecraft.getInstance().player;
		SkyBlockItem head = player == null ? null : SkyBlockItem.of(player.getItemBySlot(EquipmentSlot.HEAD));
		return head != null && head.id().startsWith(name() + "_MASK"); // skins and the like come after it
	}

	private void look() {
		if (worn == isWorn()) return;
		worn = !worn;
		wornSince = System.nanoTime();
	}

	private static float smooth(float x) {
		x = Math.clamp(x, 0F, 1F);
		return x * x * (3F - 2F * x);
	}

	private float wornTime() {
		return wornSince == 0L ? Float.POSITIVE_INFINITY : (System.nanoTime() - wornSince) / 1e9F;
	}

	/** 0: not worn, 1: worn, and between them on the way. */
	private float wear() {
		float done = smooth(wornTime() / WORN_TIME);
		return worn ? done : 1F - done;
	}

	private boolean isSaving() {
		return age() < effect;
	}

	/** How far it has gone grey: from when it no longer keeps the player alive until it can be used again. */
	private float spent() {
		return ready() >= 1F || isSaving() ? 0F : smooth((age() - effect) / SHRINK);
	}

	private float scale() {
		float usual = 1F + (WORN_SCALE - 1F) * wear();
		if (worn && wornTime() < WORN_TIME) usual += WORN_JUMP * (float) Math.sin(Math.PI * wornTime() / WORN_TIME);
		if (isSaving()) return usual + (SAVING_SCALE - usual) * smooth(age() / GROW);
		if (ready() < 1F) return SAVING_SCALE + (1F - SAVING_SCALE) * spent();
		float back = since == 0L ? PULSES : age() - cooldown;
		return back >= PULSES ? usual : 1F + (usual - 1F) * smooth(back / WORN_TIME) + 0.3F * (float) Math.pow(Math.sin(back / PULSES * Math.PI * 3D), 2D);
	}

	private int color(int usual) {
		if (ModConfig.maskTime && ready() < 1F) return GREY; // while it keeps the player alive, what is left of the green is drawn over it
		return ARGB.srgbLerp(spent(), isSaving() || ready() < 1F ? GREEN : ARGB.srgbLerp(wear(), usual, GREEN), GREY);
	}

	/** All of them, ending at the given place on the right. */
	static void draw(GuiGraphicsExtractor graphics, int right, int centre, int color) {
		int wide = GameHud.px(SIZE), step = wide + GameHud.px(GAP), middle = right - wide / 2, y = centre - GameHud.px(3F), last = values().length - 1;
		for (boolean moving : new boolean[]{false, true}) { // the large ones reach over the others
			for (Masks mask : values()) {
				if (!moving) mask.look();
				if (mask.scale() != 1F == moving) mask.draw(graphics, middle - (last - mask.ordinal()) * step, y, wide, color);
			}
		}
		for (Masks mask : values()) {
			if (mask.ready() < 1F) GameHud.bar(middle - (last - mask.ordinal()) * step - wide / 2, centre + GameHud.px(23F), wide, GameHud.px(6F), mask.ready(), mask.isSaving() ? GREEN : GREY);
		}
	}

	private void draw(GuiGraphicsExtractor graphics, int x, int y, int wide, int usual) {
		int color = color(usual);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale());
		boolean there = GameHud.picture(picture, wide / 2, 0, SIZE, color, false) > 0;
		if (there && ModConfig.maskTime && isSaving()) { // the green sinks as the time runs out
			int w = GameHud.pictureWidth(picture, SIZE), h = GameHud.px(SIZE), gone = Math.round(h * age() / effect);
			GameHud.part(picture, wide / 2 - w, gone - h / 2, w, h - gone, 0F, (float) gone / h, 1F, (float) (h - gone) / h, GREEN);
		}
		if (there && spent() > 0F) { // crossed out from the lower left to the upper right
			float drawn = smooth((age() - effect) / SLASH);
			int half = Math.round(wide * 0.66F), to = Math.round(2 * half * drawn), thin = Math.max(1, GameHud.px(1.5F)), dark = thin + Math.max(1, GameHud.px(1.5F));
			graphics.pose().rotate((float) Math.toRadians(-45D));
			if (to > 0) {
				graphics.fill(-half, -dark, -half + to, dark, 0xC0000000);
				graphics.fill(-half, -thin, -half + to, thin, RED);
			}
		}
		graphics.pose().popMatrix();
		if (isSaving()) {
			if (!ModConfig.maskTime) return;
			String safe = String.format(Locale.ROOT, "%.1f", Math.ceil((effect - age()) * 10F) / 10F);
			GameHud.text(safe, x - GameHud.textWidth(safe, SAFE) / 2, y + GameHud.px(11F), SAFE, 0xFFFFFFFF);
			return;
		}
		if (ready() >= 1F) return;
		String left = Integer.toString((int) Math.ceil(cooldown - age())); // over it, in its usual size
		GameHud.text(left, x - GameHud.textWidth(left, NUMBER) / 2, y + GameHud.px(9F), NUMBER, ARGB.color(Math.round(255F * spent()), 0xFFFFFF));
	}

	/** For the recorder and the tests. */
	static String details() {
		StringBuilder text = new StringBuilder();
		for (Masks mask : values()) if (mask.isWorn()) text.append(text.isEmpty() ? "" : ", ").append(mask).append(" worn");
		for (Masks mask : values()) if (mask.ready() < 1F) text.append(text.isEmpty() ? "" : ", ").append(mask).append(' ').append(Math.round(mask.cooldown)).append(" seconds");
		return text.toString();
	}
}
