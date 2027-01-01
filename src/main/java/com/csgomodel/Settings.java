package com.csgomodel;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** What the screen for the settings ({@link SettingsScreen}) has, tab by tab. The values are those of {@link ModConfig}. */
final class Settings {
	/** One line: a choice between named values, or a number from 0 to 100. */
	static final class Option {
		final String name, help;
		/** Always beside the name, between two warning signs; empty: none. */
		String warning = "";
		/** It cannot be turned on as long as there are no models. */
		private boolean model;
		/** Shown only with the CS2 UI. */
		private boolean ui;
		/** Heard when the number was changed, to know how loud it is. */
		Sounds.Cue sample = Sounds.Cue.MENU_PICK;
		/** The names of the values; none for a number. */
		final @Nullable List<String> choices;
		private final IntSupplier get;
		private final IntConsumer set;
		/** The value before the file is read. */
		private final int initial;

		private Option warn(String text) {
			warning = text;
			return this;
		}

		private Option model() {
			model = true;
			return this;
		}

		private Option needsUi() {
			ui = true;
			return this;
		}

		boolean isShown() {
			return !ui || isUiOn();
		}

		private Option sample(Sounds.Cue cue) {
			sample = cue;
			return this;
		}

		boolean isLocked() {
			return model && Assets.isMissing();
		}

		private Option(String name, String help, @Nullable List<String> choices, IntSupplier get, IntConsumer set) {
			this.name = name;
			this.help = help;
			this.choices = choices;
			this.get = get;
			this.set = set;
			this.initial = get.getAsInt();
		}

		/** Negative: not one of the choices, but several of them. */
		int value() {
			return isLocked() ? 0 : get.getAsInt();
		}

		void set(int value) {
			if (!isLocked()) set.accept(value);
		}

		void reset() {
			set.accept(initial);
		}
	}

	/** @param open for one with a screen of its own instead of options, which the help then tells about; model: that needs the models; stays: never folded; ui: shown only with the CS2 UI */
	record Section(String name, List<Option> options, String help, @Nullable Runnable open, boolean model, boolean stays, boolean ui) {
		private Section(String name, List<Option> options) {
			this(name, options, "", null, false);
		}

		private Section(String name, List<Option> options, String help, @Nullable Runnable open, boolean model) {
			this(name, options, help, open, model, false, false);
		}

		/** Never folded. */
		private Section staying() {
			return new Section(name, options, help, open, model, true, ui);
		}

		private Section whileUi() {
			return new Section(name, options, help, open, model, stays, true);
		}

		/** Whether it can be folded. */
		boolean folds() {
			return open == null && !stays;
		}

		boolean isShown() {
			return !ui || isUiOn();
		}

		List<Option> shownOptions() {
			return options.stream().filter(Option::isShown).toList();
		}

		boolean isLocked() {
			return model && Assets.isMissing();
		}
	}

	/** @param together all sections may be unfolded at the same time, and are at first; else one at a time */
	record Tab(String name, boolean together, List<Section> sections) {
		List<Section> shownSections() {
			return sections.stream().filter(Section::isShown).toList();
		}
	}

	private static boolean isUiOn() {
		return ModConfig.enabled && ModConfig.hud;
	}

	private static final String GREY = " A grey area in Hypixel's rules.";
	private static final List<String> OFF_ON = CsScreen.OFF_ON;

	/** These are on the screen of the items. */
	static final Option SWAY = onOff("Weapon sway", "Arms and weapons sway a little as you walk, as in CS2", () -> ModConfig.sway, on -> ModConfig.sway = on);
	static final Option ARROWS = onOff("Hide arrows", "Your own arrows and their sounds are hidden while your bow is a CS2 gun", () -> ModConfig.hideArrows, on -> ModConfig.hideArrows = on);
	static final Option TRACERS = onOff("Bullet tracers", "Your shots leave a thin line of light for a moment, as in CS2", () -> ModConfig.tracers, on -> ModConfig.tracers = on);

	/** What needs them says so in place of its help while there are none. */
	static final String NO_MODELS = "Not available: there are no CS2 models in the folder csmodels.";

	static final List<Tab> TABS = List.of(
			new Tab("Dungeon", false, List.of(
					new Section("Mod", List.of(
							main("CS2 UI", "Everything on the Dungeon tab, inside dungeons. Hides Minecraft's hearts, scoreboard, boss bars and titles.", () -> ModConfig.hud, on -> ModConfig.hud = on)
									.warn("Turn off the same HUD parts in other mods, or they show twice"),
							onOff("Mayor Paul score bonus (EZPZ)", "Turn this on while the perk is active. Adds 10 to the score.", () -> ModConfig.paul, on -> ModConfig.paul = on).needsUi())).staying(),
					new Section("HUD Editor", List.of(), "Every element: show, hide, move and resize", HudEditor::open, false).whileUi(),
					new Section("Alerts", List.of(
							onOff("Kill mobs", "Tells when the first mobs of the blood room can be killed. The time is an estimate.", () -> ModConfig.killMobs, on -> ModConfig.killMobs = on),
							onOff("300 score", "Tells once, with a sound, when the score reaches 300, and on floors 1 to 4 also at 270. The score is worked out by the mod.", () -> ModConfig.score300, on -> ModConfig.score300 = on),
							onOff("Mask invulnerability", "Seconds that nothing can harm you after a mask or Phoenix saved you, on its picture. Needs Masks & Phoenix.", () -> ModConfig.maskTime, on -> ModConfig.maskTime = on),
							onOff("Ultimate timer", "The seconds until you can use the ultimate of your class again, on the emblem.", () -> ModConfig.ultimate, on -> ModConfig.ultimate = on),
							volume("Alert sounds", "The sounds of messages on the HUD: score, kill mobs, room complete, keys, masks, dragons and so on.", () -> ModConfig.alertVolume, volume -> ModConfig.alertVolume = volume).sample(Sounds.Cue.ALERT_COMPLETE))).whileUi(),
					new Section("Floor 7", List.of(
							onOff("Damage ticks", "Below the clock: the time until Storm's pads and Goldor hurt again. Red when that is soon.", () -> ModConfig.damageTicks, on -> ModConfig.damageTicks = on),
							onOff("Storm timer", "Counts down to Storm's lightning, at the top. Switched off, only the numbers of the server are shown there.", () -> ModConfig.lightning, on -> ModConfig.lightning = on),
							onOff("Boss enraged", "Says it large at the top when Maxor or Storm is enraged, as the sign for the ultimates.", () -> ModConfig.enraged, on -> ModConfig.enraged = on),
							onOff("Boss timers", "Counts down to the next step of Maxor, Storm, the terminals and the relics, on the cards above the emblem.", () -> ModConfig.bossTimers, on -> ModConfig.bossTimers = on),
							onOff("Leap counter", "How many of your team have leaped to you.", () -> ModConfig.leaps, on -> ModConfig.leaps = on),
							onOff("M7 dragon", "Which dragon your class goes to, and the time until it is there, at the top and on the map.", () -> ModConfig.dragonAlert, on -> ModConfig.dragonAlert = on))).whileUi())),
			new Tab("Cosmetic", false, List.of(
					new Section(WeaponScreen.NAME, List.of(), "Items that look like CS2 weapons in your hands", WeaponScreen::open, true),
					new Section("Avatar", List.of(
							main("Your avatar", "You become a CS2 character, seen from outside.", () -> ModConfig.avatar, on -> ModConfig.avatar = on).model(),
							main("Teammate avatars", "Your team become CS2 characters, on your screen only. Hitboxes and name tags stay the same.", () -> ModConfig.team, on -> ModConfig.team = on).model()
									.warn("Lowers your FPS and may cause unexpected problems"),
							onOff("HD models", "Finer relief, shine and metal on CS2 weapons, gloves and characters. Off is faster.", () -> ModConfig.surfaces, on -> ModConfig.surfaces = on).model())),
					new Section("Effects", List.of(
							main("Run start & death effects", "Colors, sounds and banners before a run, at its start and at your death, and your fallen body as a CS2 character. The banners need CS2 UI.", () -> ModConfig.effects, on -> ModConfig.effects = on).model())),
					new Section("Volume", List.of(
							volume("Master volume", "How loud everything is, also the alerts. The other volumes are shares of this one, also those of the weapons in CS Items.", () -> ModConfig.sound ? ModConfig.soundVolume : 0, volume -> {
								ModConfig.soundVolume = volume;
								ModConfig.sound = true; // may be off by a command
							}),
							volume("Footsteps & hits", "Your steps and landings, those of your team, and being hit.", () -> ModConfig.stepVolume, volume -> ModConfig.stepVolume = volume).sample(Sounds.Cue.HURT_BODY),
							volume("Run start, end & death", "The countdown, the voices and the music.", () -> ModConfig.effectVolume, volume -> ModConfig.effectVolume = volume).sample(Sounds.Cue.COUNT),
							onOff("Room echo", "Your shots echo in rooms, as in CS2: more in halls, nothing in the open.", () -> ModConfig.echo, on -> ModConfig.echo = on).model(),
							onOff("Teammate footsteps", "Steps of your team sound like CS2. They are heard from as far as ever.", () -> ModConfig.teamSteps, on -> ModConfig.teamSteps = on).model(),
							onOff("Hit sounds", "Being hit sounds like CS2." + GREY, () -> ModConfig.hurtSound, on -> ModConfig.hurtSound = on).model())))));

	private Settings() {}

	/** Must come before the file is read, so that the values to go back to are known. */
	static void remember() {}

	private static Option onOff(String name, String help, BooleanSupplier get, Consumer<Boolean> set) {
		return new Option(name, help, OFF_ON, () -> get.getAsBoolean() ? 1 : 0, value -> set.accept(value == 1));
	}

	private static Option volume(String name, String help, IntSupplier get, IntConsumer set) {
		return new Option(name, help, null, get, set);
	}

	/** One of those the whole mod is there for: turned on while that is off, it is the only one of them that is on then. */
	private static Option main(String name, String help, BooleanSupplier get, Consumer<Boolean> set) {
		return onOff(name, help, () -> ModConfig.enabled && get.getAsBoolean(), on -> {
			if (on && !ModConfig.enabled) {
				ModConfig.enabled = true;
				ModConfig.hud = ModConfig.avatar = ModConfig.team = ModConfig.effects = false;
			}
			set.accept(on);
		});
	}
}
