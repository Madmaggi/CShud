package com.csgomodel;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CsgoModelClient implements ClientModInitializer {
	public static final String MOD_ID = "cshud";
	/** Where the keys of this mod are in the game's own settings for keys. */
	static final KeyMapping.Category KEYS = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "keys"));
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeClient() {
		ModConfig.load();
		ModCommands.register();
		Dungeon.register();
		Inspect.register();
		Sounds.register();
		Scope.register();
		Arrows.register();
		RoomState.register();
		GameHud.register();
		DungeonTexts.register();
		Death.register();
		Skins.register();
		Parts.register();
		TextRecorder.register();
		RunRecorder.register();
		SettingsScreen.register();
		Assets.loadInBackground();
		LOGGER.info("[cshud] client initialized (enabled={})", ModConfig.enabled);
	}

	/** Whether players and weapons may be CS2's now. */
	static boolean areModelsActive() {
		return isActive();
	}

	/** Whether the items in the own hand may be CS2's weapons now: also outside of dungeons, but only in SkyBlock. What is chosen for a class counts in dungeons only. */
	static boolean areItemsActive() {
		return ModConfig.enabled && Dungeon.isSkyBlock();
	}

	/** Whether the mod may change anything else now: switched on, and inside a dungeon. Everything it draws or plays must ask this. */
	public static boolean isActive() {
		return ModConfig.enabled && Dungeon.isInside();
	}
}
