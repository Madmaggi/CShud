package com.csgomodel;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Client-side commands, never sent to the server: /cshud opens the screen for the settings, /cshud gui that for the places
 * and sizes of the display, /csitem that for the weapons in first person. /cshud status shows the state, /cshud
 * on and off switch the mod, and the others switch single settings, also without the screen. /cshud check starts and stops
 * writing down the texts shown in a dungeon (TextRecorder), /cshud log the course of a run (RunRecorder), /cshud f7log what belongs to floor 7 (SevenRecorder), /cshud item tells
 * the id of what is held. /cshud dungeon exists only in the development client.
 */
final class ModCommands {
	private ModCommands() {}

	static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> {
			dispatcher.register(ClientCommands.literal("csitem").executes(context -> openItems(context.getSource())));
			var root = ClientCommands.literal("cshud")
				.executes(context -> open(SettingsScreen::first))
				.then(ClientCommands.literal("gui").executes(context -> open(() -> new HudEditor(false))))
				.then(ClientCommands.literal("status").executes(context -> showState(context.getSource())))
				.then(ClientCommands.literal("on").executes(context -> setEnabled(context.getSource(), true)))
				.then(ClientCommands.literal("off").executes(context -> setEnabled(context.getSource(), false)))
				.then(ClientCommands.literal("check").executes(context -> toggleCheck(context.getSource())))
				.then(ClientCommands.literal("log").executes(context -> toggleLog(context.getSource())))
				.then(ClientCommands.literal("f7log").executes(context -> toggleSeven(context.getSource())))
				.then(ClientCommands.literal("item").executes(context -> showItem(context.getSource())))
				.then(ClientCommands.literal("hud")
						.then(ClientCommands.literal("on").executes(context -> setHud(context.getSource(), true)))
						.then(ClientCommands.literal("off").executes(context -> setHud(context.getSource(), false))))
				.then(onOff("map", on -> ModConfig.map = on))
				.then(onOff("surface", on -> ModConfig.surfaces = on))
				.then(onOff("team", on -> ModConfig.team = on))
				.then(onOff("teamstep", on -> ModConfig.teamSteps = on))
				.then(onOff("hurtsound", on -> ModConfig.hurtSound = on))
				.then(onOff("scoreboard", on -> ModConfig.scoreboard = on))
				.then(onOff("splits", on -> ModConfig.splits = on))
				.then(onOff("killmobs", on -> ModConfig.killMobs = on))
				.then(onOff("score300", on -> ModConfig.score300 = on))
				.then(onOff("masks", on -> ModConfig.masks = on))
				.then(onOff("masktime", on -> ModConfig.maskTime = on))
				.then(onOff("bosstimers", on -> ModConfig.bossTimers = on))
				.then(onOff("enraged", on -> ModConfig.enraged = on))
				.then(onOff("lightning", on -> ModConfig.lightning = on))
				.then(onOff("dragonalert", on -> ModConfig.dragonAlert = on))
				.then(onOff("leaps", on -> ModConfig.leaps = on))
				.then(onOff("paul", on -> ModConfig.paul = on))
				.then(onOff("effects", on -> ModConfig.effects = on))
				.then(onOff("damageticks", on -> ModConfig.damageTicks = on))
				.then(ClientCommands.literal("sound")
						.then(ClientCommands.literal("on").executes(context -> setSound(context.getSource(), true, ModConfig.soundVolume)))
						.then(ClientCommands.literal("off").executes(context -> setSound(context.getSource(), false, ModConfig.soundVolume)))
						.then(ClientCommands.literal("volume").then(ClientCommands.argument("percent", IntegerArgumentType.integer(0, 100))
								.executes(context -> setSound(context.getSource(), ModConfig.sound, IntegerArgumentType.getInteger(context, "percent"))))));
			if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
				root.then(ClientCommands.literal("dungeon").executes(context -> {
					Dungeon.pretend = !Dungeon.pretend;
					return showState(context.getSource());
				}));
			}
			dispatcher.register(root);
		});
	}

	private static int open(Supplier<Screen> screen) {
		SettingsScreen.openSoon(screen);
		return Command.SINGLE_SUCCESS;
	}

	private static int openItems(FabricClientCommandSource source) {
		if (!Assets.isMissing()) return open(() -> new WeaponScreen(false));
		source.sendFeedback(Component.literal(WeaponScreen.NAME + ": " + Settings.NO_MODELS));
		return 0;
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> onOff(String name, Consumer<Boolean> setting) {
		var argument = ClientCommands.literal(name);
		for (boolean on : new boolean[]{true, false}) {
			argument.then(ClientCommands.literal(on ? "on" : "off").executes(context -> {
				setting.accept(on);
				CsgoModelClient.LOGGER.info("[cshud] {}", context.getInput());
				return saveAndShow(context.getSource());
			}));
		}
		return argument;
	}

	private static int setEnabled(FabricClientCommandSource source, boolean enabled) {
		ModConfig.enabled = enabled;
		CsgoModelClient.LOGGER.info("[cshud] enabled={}", enabled);
		return saveAndShow(source);
	}

	private static int setHud(FabricClientCommandSource source, boolean on) {
		ModConfig.hud = on;
		CsgoModelClient.LOGGER.info("[cshud] hud={}", on);
		return saveAndShow(source);
	}

	private static int setSound(FabricClientCommandSource source, boolean on, int volume) {
		ModConfig.sound = on;
		ModConfig.soundVolume = volume;
		CsgoModelClient.LOGGER.info("[cshud] sound={} volume={}", on, volume);
		return saveAndShow(source);
	}

	private static int toggleCheck(FabricClientCommandSource source) {
		boolean on = TextRecorder.toggle();
		source.sendFeedback(Component.literal(on
				? "Writing down the texts of dungeons now (enter it again to stop)"
				: "Stopped: " + TextRecorder.file()));
		return Command.SINGLE_SUCCESS;
	}

	private static int toggleLog(FabricClientCommandSource source) {
		boolean on = RunRecorder.toggle(source.getClient());
		source.sendFeedback(Component.literal(on
				? "Writing down the course of runs now (enter it again to stop)"
				: "Stopped: " + RunRecorder.file()));
		return Command.SINGLE_SUCCESS;
	}

	private static int toggleSeven(FabricClientCommandSource source) {
		boolean on = SevenRecorder.toggle();
		source.sendFeedback(Component.literal(on
				? "Writing down floor 7 (F7 and M7) from now on, until it is entered again or the game is closed"
				: "Stopped: " + SevenRecorder.file()));
		return Command.SINGLE_SUCCESS;
	}

	/** Which SkyBlock item is in the hand, as this mod tells them apart. */
	private static int showItem(FabricClientCommandSource source) {
		ItemStack held = source.getPlayer().getMainHandItem();
		SkyBlockItem item = SkyBlockItem.of(held);
		source.sendFeedback(Component.literal(item == null
				? held.isEmpty() ? "There is nothing in your hand" : "This is not an item of SkyBlock"
				: "ID: " + item.id() + " / Type: " + (item.type().isEmpty() ? "none" : item.type())
						+ " / Rarity: " + (item.rarity().isEmpty() ? "none" : item.rarity())));
		return Command.SINGLE_SUCCESS;
	}

	private static int saveAndShow(FabricClientCommandSource source) {
		if (!ModConfig.save()) source.sendError(Component.literal("The settings could not be saved (see the log)"));
		return showState(source);
	}

	private static int showState(FabricClientCommandSource source) {
		String floor = Dungeon.floor();
		source.sendFeedback(Component.literal("CSHUD: " + state(ModConfig.enabled)
				+ " / Dungeon: " + (floor != null ? floor : Dungeon.pretend ? "pretended" : "outside")
				+ " / Now: " + (CsgoModelClient.isActive() ? "active" : "not active")
				+ " / Models: " + Assets.state().text
				+ " / CS items: " + Arrays.stream(Loadout.Role.values()).mapToInt(role -> Loadout.items(role).size()).sum()
				+ " / Surface detail: " + state(ModConfig.surfaces)
				+ " / Sounds: " + (ModConfig.sound ? ModConfig.soundVolume + "%" : "off")
				+ " / CS2 UI: " + state(ModConfig.hud)
				+ " / Scoreboard: " + state(ModConfig.scoreboard)
				+ " / Run timers: " + state(ModConfig.splits)
				+ " / Kill mobs: " + state(ModConfig.killMobs)
				+ " / 300 score: " + state(ModConfig.score300)
				+ " / Masks: " + state(ModConfig.masks) + " / Mask invulnerability: " + state(ModConfig.maskTime)
				+ " / Boss timers: " + state(ModConfig.bossTimers) + " / Boss enraged: " + state(ModConfig.enraged) + " / Storm timer: " + state(ModConfig.lightning) + " / Damage ticks: " + state(ModConfig.damageTicks) + " / M7 dragon: " + state(ModConfig.dragonAlert) + " / Leaps: " + state(ModConfig.leaps)
				+ " / Mimic also from: " + OtherMods.details()
				+ " / Avatar: " + state(ModConfig.avatar) + " / Teammates: " + state(ModConfig.team)
				+ " / Teammate footsteps: " + state(ModConfig.teamSteps)
				+ " / Hit sounds: " + state(ModConfig.hurtSound)
				+ " / Run start & death effects: " + state(ModConfig.effects)));
		List<Safety.Feature> stopped = Arrays.stream(Safety.Feature.values()).filter(Safety::disabled).toList();
		if (!stopped.isEmpty()) source.sendError(Component.literal("Stopped after an error until the game is restarted: " + stopped));
		return Command.SINGLE_SUCCESS;
	}

	private static String state(boolean on) {
		return on ? "on" : "off";
	}
}
