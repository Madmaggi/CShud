package com.csgomodel;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Where a Minecraft item sits in the right hand of the model seen from outside, and how large it is, by the sort of item.
 * Only drawing. The numbers are those the user found by trying. No size may be above 1: what others hold must not be easier to see.
 */
enum Hold {
	TOOLS(-0.5F, -0.25F, 0F, 0F, 0F, 0F, 0.25F),
	BOWS(0F, -0.5F, 0F, 0F, 0F, 0F, 0.39F),
	BLOCKS(-1F, -1F, 0F, 0F, 0F, 0F, 0.52F),
	OTHERS(-0.25F, -1F, -0.5F, -14F, 0F, -5F, 0.46F);

	/** To the side, to the front and up the arm (as it hangs down), in sixteenths of a block. */
	final float x, y, z;
	/** Degrees around the same three. */
	final float turnX, turnY, turnZ;
	final float size;

	Hold(float x, float y, float z, float turnX, float turnY, float turnZ, float size) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.turnX = turnX;
		this.turnY = turnY;
		this.turnZ = turnZ;
		this.size = size;
	}

	static Hold of(ItemStack item) {
		if (Kind.isBow(item)) return BOWS;
		if (item.is(ItemTags.SWORDS) || item.is(ItemTags.AXES) || item.is(ItemTags.PICKAXES) || item.is(ItemTags.SHOVELS) || item.is(ItemTags.HOES)
				|| item.is(Items.STICK) || item.is(Items.BLAZE_ROD) || item.is(Items.BONE) || item.getItem() instanceof FishingRodItem) return TOOLS; // these are drawn upright in the hand
		return item.getItem() instanceof BlockItem ? BLOCKS : OTHERS;
	}
}
