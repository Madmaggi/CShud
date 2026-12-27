package com.csgomodel;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Notices when another player swings or shoots, from what the server lets everybody see: the arm, and an item in use. */
final class OtherAttacks {
	/** What happened while nobody looked is over. */
	private static final int OLD_TICKS = 10;
	/** A bow let go earlier than this does not shoot. */
	private static final int SHORTEST_DRAW = 3;

	private int lastUpdate = -OLD_TICKS;
	private boolean wasUsing, swung, shot;
	private int usedFor;
	/** Each swing has one of its own. */
	private LivingEntity.@Nullable SwingDescription lastSwing;

	void update(AbstractClientPlayer player) {
		LivingEntity.SwingDescription swing = player.getCurrentSwing();
		swung = swing != null && swing != lastSwing;
		lastSwing = swing;
		boolean using = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
		shot = wasUsing && !using && usedFor >= SHORTEST_DRAW;
		usedFor = using ? player.getTicksUsingItem() : 0;
		wasUsing = using;
		int since = player.tickCount - lastUpdate;
		lastUpdate = player.tickCount;
		if (since < 0 || since >= OLD_TICKS) swung = shot = false;
	}

	boolean attacked(Kind kind, ItemStack held) {
		if (kind == Kind.C4) return false; // the menu: nobody sees whether it was opened
		if (kind == Kind.GLOCK) return shot;
		return swung || kind == Kind.AK && !Kind.isTerminator(held) && shot;
	}
}
