package com.csgomodel;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A key of its own (left alt unless changed in the game's settings) shows CS2's motion for looking at the weapon in the
 * hand, in first person. A click of either button ends it; the click does what it always does.
 */
final class Inspect {
	private static final KeyMapping KEY = new KeyMapping("key.cshud.inspect", InputConstants.KEY_LALT, CsgoModelClient.KEYS);

	private static final AttackReader reader = new AttackReader();
	private static @Nullable String clip;
	private static @Nullable Kind kind;
	private static int startTick, ticks, turn, slot;

	private Inspect() {}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (Safety.disabled(Safety.Feature.FIRST_PERSON)) return;
			try {
				tick(minecraft);
			} catch (Exception e) {
				clip = null;
				Safety.fail(Safety.Feature.FIRST_PERSON, e);
			}
		});
	}

	private static List<String> motions(Kind kind) {
		return switch (kind) {
			case KARAMBIT -> List.of("lookat01_karambit");
			case BUTTERFLY -> List.of("lookat01_butterfly", "lookat02_butterfly", "lookat03_butterfly");
			case AK -> List.of("lookat01_ak", "lookat03_ak");
			case AWP -> List.of("lookat01_awp");
			case GLOCK -> List.of("lookat01_glock");
			case DEAGLE -> List.of("lookat01_deagle", "lookat02_deagle");
			case M4A4 -> List.of("lookat01_m4a4");
			case MP9 -> List.of("lookat01_mp9");
			case TASER -> List.of("lookat01_taser");
			case BOWIE -> List.of("lookat01_bowie");
			case PUSH -> List.of("lookat01_push");
			case SKELETON -> List.of("lookat01_skeleton", "lookat02_skeleton");
			case KUKRI -> List.of("lookat01_kukri");
			case TALON -> List.of("lookat01_talon", "lookat02_talon");
			case C4 -> List.of("lookat01_c4", "lookat02_c4");
			case SMOKE -> List.of("lookat01_smoke", "lookat02_smoke");
			case FLASHBANG -> List.of("lookat01_flashbang", "lookat02_flashbang");
			case HE -> List.of("lookat01_hegrenade", "lookat02_hegrenade");
		};
	}

	private static void tick(Minecraft minecraft) {
		boolean pressed = false;
		while (KEY.consumeClick()) pressed = true;
		LocalPlayer player = minecraft.player;
		if (player == null) {
			clip = null;
			return;
		}
		reader.update(player);
		Kind held = Kind.inHand(player);
		if (clip != null) {
			int since = player.tickCount - startTick;
			boolean clicked = minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown()
					|| reader.used() || reader.attacked(kind, player.getMainHandItem());
			if (clicked || held != kind || player.getInventory().getSelectedSlot() != slot || since < 0 || since >= ticks
					|| !FirstPersonModel.active() || !minecraft.options.getCameraType().isFirstPerson()) clip = null;
		}
		if (!pressed || clip != null || held == null || !FirstPersonModel.active() || !minecraft.options.getCameraType().isFirstPerson()
				|| minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown() || !FirstPersonModel.isIdle(held)) return;
		List<String> known = motions(held).stream().filter(name -> FirstPersonModel.length(name) > 0F).toList(); // none in a folder from an older version
		if (known.isEmpty()) return;
		clip = known.get(turn++ % known.size());
		kind = held;
		slot = player.getInventory().getSelectedSlot();
		startTick = player.tickCount;
		ticks = (int) (FirstPersonModel.length(clip) * 20F);
	}

	/** The motion now, or null. */
	static @Nullable String clip() {
		return clip;
	}

	/** On the clock of the player's ticks. */
	static int startTick() {
		return startTick;
	}
}
