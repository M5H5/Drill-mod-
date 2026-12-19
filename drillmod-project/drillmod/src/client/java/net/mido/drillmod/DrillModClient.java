package net.mido.drillmod;

import net.minecraft.client.gui.screens.MenuScreens;

import net.fabricmc.api.ClientModInitializer;

public class DrillModClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		MenuScreens.register(DrillMod.DRILL_MENU, DrillScreen::new);
		MenuScreens.register(DrillMod.LINKED_CHEST_MENU, LinkedChestScreen::new);
		MenuScreens.register(DrillMod.GENERATOR_MENU, GeneratorScreen::new);
	}
}
