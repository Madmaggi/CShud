package com.csgomodel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Notices when the own player swings or shoots. Only reads the player; each user has its own and asks once per frame or tick.
 * Swings are noted where they begin (LocalPlayerMixin), not taken from the arm's progress: other mods change its speed or hide it.
 */
public final class AttackReader {
	/** While the button is held on a block the game asks for a swing every tick; it starts one after half of the last (6 ticks). */
	private static final int SWING_TICKS = 3;
	/** The three arrows of one shot come together; the fastest shots are 4 ticks apart. */
	private static final int ARROW_TICKS = 2;
	/** The sound of a shot arrives this long after the click at most. */
	private static final int ANSWER_TICKS = 20;

	/** The game is working on the attack or the use button now. */
	private static boolean attacking;
	private static int swings, attacks, uses;
	private static int lastSwingTick, lastAttackTick, lastUseTick, lastArrowTick;
	/** The server lets the shots of the Terminator be heard, so these and not the clicks are shown. */
	private static boolean arrowsHeard;

	/** How long the arm is seen throwing. */
	private static final int THROW_TICKS = 15;
	private static int throwsMade, lastThrowTick, lastThrowSlot;
	private static @Nullable Kind lastThrown;

	private static int rounds, lastShotTick;

	/**
	 * The automatic guns are seen and heard firing as in CS2, whatever the item itself does and when: on and on while the use button
	 * is held, and once for a click of the attack button. Time in nanoseconds, as their shots are less than two ticks apart.
	 */
	private static int autoShots, autoSlot = -1, presses, shownPresses, shownUses;
	private static @Nullable Kind autoKind;
	private static long autoShot;

	/** CS2's motion for planting the bomb; more clicks do not start it anew. */
	static final int PLANT_TICKS = 80;
	private static int plants, lastPlantTick;
	private static boolean planting;

	/** A bow let go earlier than this does not shoot. */
	private static final int SHORTEST_DRAW = 3;

	private int seenThrows, seenRounds, seenPlants, seenAutoShots;
	private boolean autoFired;
	private boolean threw, round, planted;
	private int seenSwings, seenAttacks, seenUses;
	private boolean wasUsing;
	private boolean wasCharged;
	/** What happened while nobody asked (the model was not seen) is over. */
	private static final int OLD_TICKS = 10;
	private int lastUpdate = -OLD_TICKS;
	private int usedFor, usedSlot;
	private boolean swung, attacked, used;
	private boolean released, shot;

	/** Around the game's own handling of the attack button (MinecraftMixin). */
	public static void attacking(boolean now) {
		attacking = now;
	}

	/** The attack button was pressed, once for each time and not while it is held. */
	public static void notePress() {
		presses++;
	}

	/** The game handles the use button: a click, or every 4 ticks while it is held. */
	public static void noteUse(LocalPlayer player) {
		lastUseTick = player.tickCount;
		uses++;
		ItemStack held = player.getMainHandItem();
		if (!arrowsHeard && Kind.isTerminator(held)) shoot(player, true);
		if (plays(held, true)) plant(player, held);
	}

	/** Whether a click with this button is shown for the item. */
	static boolean plays(ItemStack held, boolean right) {
		Loadout.Choice choice = Loadout.of(held);
		return choice == null || choice.kind() == null || (right ? choice.right() : choice.left());
	}

	private static void plant(LocalPlayer player, ItemStack held) {
		if (Kind.of(held) != Kind.C4 || planting && within(player, lastPlantTick, PLANT_TICKS)) return;
		planting = true;
		lastPlantTick = player.tickCount;
		plants++;
	}

	/** The game makes the own player swing the main hand. */
	public static void noteSwing(LocalPlayer player) {
		if (attacking && !within(player, lastAttackTick, SWING_TICKS)) {
			lastAttackTick = player.tickCount;
			attacks++;
			ItemStack held = player.getMainHandItem();
			if (!arrowsHeard && Kind.isTerminator(held)) shoot(player, false);
			if (Loadout.of(held) != null && plays(held, false)) plant(player, held); // by itself only the use button plants
		}
		if (within(player, lastSwingTick, SWING_TICKS)) return;
		lastSwingTick = player.tickCount;
		swings++;
	}

	/** The Terminator has shot. */
	private static void shoot(LocalPlayer player, boolean right) {
		if (!plays(player.getMainHandItem(), right)) return;
		if (player.tickCount == lastShotTick) return;
		rounds++;
		lastShotTick = player.tickCount;
	}

	/** Whether the automatic gun in the hand fires now. Any reader may ask first, the others then see the same shots. */
	private static void fire(LocalPlayer player) {
		ItemStack held = player.getMainHandItem();
		Kind kind = Kind.of(held);
		int slot = player.getInventory().getSelectedSlot();
		boolean same = kind == autoKind && slot == autoSlot, pressed = same && presses != shownPresses;
		boolean clicked = same && uses != shownUses && within(player, lastUseTick, 2); // also one that is over before the next picture
		autoKind = kind;
		autoSlot = slot;
		shownPresses = presses;
		shownUses = uses;
		if (kind == null || !kind.isAutomatic()) return;
		if (!(pressed && plays(held, false)) && !((clicked || Minecraft.getInstance().options.keyUse.isDown()) && plays(held, true))) return;
		long now = System.nanoTime(), cycle = (long) (kind.cycle() * 1E9F), since = now - autoShot;
		if (since < cycle) return;
		autoShots++;
		autoShot = since < 2L * cycle ? autoShot + cycle : now; // pictures come a little late; that does not add up
	}

	/** What goes on without a click. Any reader may ask first. */
	private static void goOn(LocalPlayer player) {
		if (planting && Kind.of(player.getMainHandItem()) != Kind.C4) planting = false;
	}

	/** The own player has used an item of the main hand; the stack is as it was before. */
	public static void noteThrow(Player player, ItemStack stack) {
		Kind kind = Kind.of(stack);
		if (kind == null || !kind.thrown && !Kind.isThrown(stack) || !plays(stack, true)) return;
		throwsMade++;
		if (!kind.thrown) return;
		lastThrown = kind;
		lastThrowTick = player.tickCount;
		lastThrowSlot = player.getInventory().getSelectedSlot();
	}

	/** The grenade whose throw is still seen in the selected slot, or null. */
	static @Nullable Kind throwing(LocalPlayer player) {
		return lastThrown != null && lastThrowSlot == player.getInventory().getSelectedSlot() && within(player, lastThrowTick, THROW_TICKS) ? lastThrown : null;
	}

	/** An arrow is heard where the own player stands. True if it is from the own Terminator, as far as one can tell. */
	static boolean noteArrow(LocalPlayer player) {
		if (!Kind.isTerminator(player.getMainHandItem()) || Kind.of(player.getMainHandItem()) == null) return false;
		var options = Minecraft.getInstance().options;
		boolean clicked = within(player, lastUseTick, ANSWER_TICKS) || within(player, lastAttackTick, ANSWER_TICKS);
		if (!clicked && !options.keyUse.isDown() && !options.keyAttack.isDown()) return false;
		boolean right = age(player, lastUseTick) <= age(player, lastAttackTick);
		if (!plays(player.getMainHandItem(), right)) return false; // the bow is heard as ever
		if (within(player, lastArrowTick, ARROW_TICKS)) return true;
		lastArrowTick = player.tickCount;
		if (arrowsHeard) shoot(player, right);
		arrowsHeard = true; // the first was already shown at the click
		return true;
	}

	/** A button was clicked in this tick or the last. */
	static boolean hasClicked(LocalPlayer player) {
		return within(player, lastUseTick, 2) || within(player, lastAttackTick, 2);
	}

	private static boolean within(LocalPlayer player, int tick, int ticks) {
		int since = player.tickCount - tick;
		return since >= 0 && since < ticks;
	}

	/** The clock starts anew after a death. */
	private static int age(LocalPlayer player, int tick) {
		int since = player.tickCount - tick;
		return since < 0 ? Integer.MAX_VALUE : since;
	}

	void update(LocalPlayer player) {
		fire(player);
		goOn(player);
		autoFired = autoShots != seenAutoShots;
		seenAutoShots = autoShots;
		swung = swings != seenSwings;
		seenSwings = swings;
		attacked = attacks != seenAttacks;
		seenAttacks = attacks;
		threw = throwsMade != seenThrows;
		seenThrows = throwsMade;
		used = uses != seenUses;
		seenUses = uses;
		round = rounds != seenRounds;
		seenRounds = rounds;
		planted = plants != seenPlants;
		seenPlants = plants;
		ItemStack held = player.getMainHandItem();
		boolean using = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
		boolean charged = CrossbowItem.isCharged(held);
		// a crossbow is loaded by using it and shoots when it is no longer charged
		released = held.getItem() instanceof CrossbowItem ? wasCharged && !charged : wasUsing && !using;
		int slot = player.getInventory().getSelectedSlot();
		shot = released && usedFor >= SHORTEST_DRAW && usedSlot == slot;
		usedFor = using ? player.getTicksUsingItem() : 0;
		usedSlot = slot;
		wasUsing = using;
		wasCharged = charged;
		int since = player.tickCount - lastUpdate;
		lastUpdate = player.tickCount;
		if (since < 0 || since >= OLD_TICKS) swung = attacked = used = threw = round = planted = released = shot = autoFired = false;
	}

	/** The weapon was swung or fired since the last update. */
	boolean attacked(Kind kind, ItemStack held) {
		if (kind.isAutomatic()) return autoFired;
		Loadout.Choice choice = Loadout.of(held);
		if (choice != null && choice.kind() == kind) return chosen(choice, kind, held);
		if (kind == Kind.AWP) return attacked; // the use button is for its scope
		if (kind.thrown) return threw;
		if (kind == Kind.C4) return planted;
		if (kind == Kind.GLOCK) return shot;
		if (kind != Kind.AK) return swung;
		if (Kind.isTerminator(held)) return round;
		return swung || released;
	}

	/** For a weapon that the user has given to the item: the buttons that are on. */
	private boolean chosen(Loadout.Choice choice, Kind kind, ItemStack held) {
		if (kind == Kind.C4) return planted;
		if (Kind.isTerminator(held)) return round;
		boolean right = held.getItem() instanceof CrossbowItem ? released : Kind.isBow(held) ? shot : Kind.isThrown(held) ? threw : used;
		return choice.left() && attacked || choice.right() && right && !(kind == Kind.AWP && choice.scope()); // that button is for the scope then
	}

	/** The attack button made the player swing since the last update. */
	boolean clicked() {
		return attacked;
	}

	/** The use button was handled since the last update. */
	boolean used() {
		return used;
	}
}
