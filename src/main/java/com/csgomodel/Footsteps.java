package com.csgomodel;

import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** Which of CS2's step and landing sounds goes with a block, by the sound group the game gives the block. */
final class Footsteps {
	/** The names are those of the files: step_dirt_1.wav, land_dirt_1.wav and so on. */
	enum Ground { CONCRETE, TILE, DIRT, GRASS, GRAVEL, SAND, SNOW, WOOD, LADDER, METAL, GRATE, GLASS, CARPET, MUD }

	private static final Map<SoundType, Ground> GROUNDS = new IdentityHashMap<>();
	private static final Map<Identifier, Ground> BY_STEP = new HashMap<>();
	static {
		// some crops and the like borrow the steps of these
		BY_STEP.put(SoundType.WOOD.getStepSound().location(), Ground.WOOD);
		BY_STEP.put(SoundType.STONE.getStepSound().location(), Ground.CONCRETE);
		BY_STEP.put(SoundType.GRASS.getStepSound().location(), Ground.GRASS);
		put(Ground.CONCRETE, SoundType.STONE, SoundType.DEEPSLATE, SoundType.TUFF, SoundType.BASALT, SoundType.NETHERRACK,
				SoundType.NETHER_ORE, SoundType.NETHER_GOLD_ORE, SoundType.GILDED_BLACKSTONE, SoundType.ANCIENT_DEBRIS,
				SoundType.BONE_BLOCK, SoundType.CALCITE, SoundType.DRIPSTONE_BLOCK, SoundType.POINTED_DRIPSTONE,
				SoundType.LODESTONE, SoundType.MUD_BRICKS, SoundType.PACKED_MUD, SoundType.RESIN_BRICKS, SoundType.CINNABAR,
				SoundType.SULFUR, SoundType.CORAL_BLOCK);
		put(Ground.TILE, SoundType.POLISHED_DEEPSLATE, SoundType.DEEPSLATE_BRICKS, SoundType.DEEPSLATE_TILES,
				SoundType.POLISHED_TUFF, SoundType.TUFF_BRICKS, SoundType.NETHER_BRICKS, SoundType.DECORATED_POT);
		put(Ground.DIRT, SoundType.GRAVEL, SoundType.ROOTED_DIRT, SoundType.SOUL_SOIL); // the game's dirt has the sounds of gravel
		put(Ground.GRASS, SoundType.GRASS, SoundType.WET_GRASS, SoundType.LILY_PAD, SoundType.CROP, SoundType.HARD_CROP,
				SoundType.VINE, SoundType.NYLIUM, SoundType.ROOTS, SoundType.NETHER_SPROUTS, SoundType.MOSS, SoundType.PINK_PETALS,
				SoundType.LEAF_LITTER, SoundType.AZALEA, SoundType.FLOWERING_AZALEA, SoundType.AZALEA_LEAVES,
				SoundType.CHERRY_LEAVES, SoundType.BIG_DRIPLEAF, SoundType.SMALL_DRIPLEAF);
		put(Ground.GRAVEL, SoundType.SUSPICIOUS_GRAVEL);
		put(Ground.SAND, SoundType.SAND, SoundType.SUSPICIOUS_SAND, SoundType.SOUL_SAND);
		put(Ground.SNOW, SoundType.SNOW, SoundType.POWDER_SNOW);
		put(Ground.WOOD, SoundType.WOOD, SoundType.CHERRY_WOOD, SoundType.BAMBOO_WOOD, SoundType.NETHER_WOOD, SoundType.STEM,
				SoundType.BAMBOO, SoundType.SHELF, SoundType.CHISELED_BOOKSHELF, SoundType.MANGROVE_ROOTS, SoundType.CREAKING_HEART);
		put(Ground.LADDER, SoundType.LADDER, SoundType.SCAFFOLDING);
		put(Ground.METAL, SoundType.METAL, SoundType.IRON, SoundType.COPPER, SoundType.COPPER_BULB, SoundType.NETHERITE_BLOCK,
				SoundType.ANVIL, SoundType.LANTERN, SoundType.HEAVY_CORE, SoundType.VAULT, SoundType.TRIAL_SPAWNER);
		put(Ground.GRATE, SoundType.COPPER_GRATE, SoundType.CHAIN, SoundType.SPAWNER);
		put(Ground.GLASS, SoundType.GLASS, SoundType.AMETHYST, SoundType.AMETHYST_CLUSTER, SoundType.FROGLIGHT);
		put(Ground.CARPET, SoundType.WOOL, SoundType.MOSS_CARPET);
		put(Ground.MUD, SoundType.MUD, SoundType.MUDDY_MANGROVE_ROOTS);
	}

	private Footsteps() {}

	private static void put(Ground ground, SoundType... types) {
		for (SoundType type : types) {
			GROUNDS.put(type, ground);
			BY_STEP.putIfAbsent(type.getStepSound().location(), ground);
		}
	}

	/** From the sound of a step alone; null if it is none, or as below. */
	static @Nullable Ground of(SoundEvent step) {
		return BY_STEP.get(step.location());
	}

	/** Null for what CS2 has nothing like (slime, honey, sculk and so on): those keep the game's own sound. */
	static @Nullable Ground of(BlockState state) {
		return state.is(Blocks.GRAVEL) ? Ground.GRAVEL : GROUNDS.get(state.getSoundType());
	}
}
