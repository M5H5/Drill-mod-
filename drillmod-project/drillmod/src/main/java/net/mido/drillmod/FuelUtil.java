package net.mido.drillmod;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** How long (in ticks) one item burns in a drill. Better fuel lasts longer, like a furnace. */
public final class FuelUtil {
	private FuelUtil() { }

	public static int burnTicks(ItemStack stack) {
		if (stack.isEmpty()) return 0;
		if (stack.is(Items.COAL_BLOCK)) return 16000;
		if (stack.is(Items.DRIED_KELP_BLOCK)) return 4000;
		if (stack.is(Items.BLAZE_ROD)) return 2400;
		if (stack.is(Items.COAL) || stack.is(Items.CHARCOAL)) return 1600;
		if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)) return 300;
		if (stack.is(Items.BAMBOO_BLOCK)) return 300;
		if (stack.is(Items.STICK)) return 100;
		if (stack.is(Items.BAMBOO)) return 50;
		return 0;
	}

	/** How fast the drill works on this fuel, in percent. Coal = 100 (normal). */
	public static int speedPercent(ItemStack stack) {
		if (stack.isEmpty()) return 100;
		if (stack.is(Items.COAL_BLOCK)) return 125;
		if (stack.is(Items.BLAZE_ROD)) return 115;
		if (stack.is(Items.COAL) || stack.is(Items.CHARCOAL)) return 100;
		if (stack.is(Items.DRIED_KELP_BLOCK)) return 85;
		if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS) || stack.is(Items.BAMBOO_BLOCK)) return 70;
		return 50; // sticks, bamboo
	}

	/** Fuel the drill may pull from its linked chests by itself (wood is excluded so it never burns bridge blocks). */
	public static boolean isChestFuel(ItemStack stack) {
		return burnTicks(stack) > 0 && speedPercent(stack) >= 85;
	}
}
