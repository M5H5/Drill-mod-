package net.mido.drillmod;

import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What the Generator robot does to make each block. Tool ids: 1 = axe, 2 = pickaxe, 3 = shovel. */
public final class GeneratorTasks {
	private GeneratorTasks() { }

	public record Task(String verb, int[] phases, int count, int baseTicks) { }

	private static final Set<Item> PLANKS = Set.of(Items.OAK_PLANKS, Items.SPRUCE_PLANKS, Items.BIRCH_PLANKS,
			Items.DARK_OAK_PLANKS, Items.CHERRY_PLANKS, Items.BAMBOO_PLANKS, Items.JUNGLE_PLANKS, Items.ACACIA_PLANKS);
	private static final Set<Item> LOGS = Set.of(Items.OAK_LOG, Items.BIRCH_LOG, Items.DARK_OAK_LOG, Items.CHERRY_LOG,
			Items.STRIPPED_BIRCH_LOG, Items.STRIPPED_CHERRY_LOG, Items.BAMBOO_BLOCK, Items.STRIPPED_BAMBOO_BLOCK, Items.SPRUCE_LOG);
	private static final Set<Item> FENCES = Set.of(Items.BIRCH_FENCE, Items.DARK_OAK_FENCE, Items.CHERRY_FENCE,
			Items.BAMBOO_FENCE, Items.OAK_FENCE);
	private static final Set<Item> DIGGING = Set.of(Items.COARSE_DIRT, Items.FERN, Items.GLASS_PANE);

	public static Task taskFor(Item item) {
		if (item == Items.TORCH) {
			return new Task("mines coal, chops logs, crafts sticks and torches", new int[] {2, 1}, 4, 220);
		}
		if (PLANKS.contains(item)) {
			return new Task("chops a tree and crafts planks", new int[] {1}, 4, 120);
		}
		if (LOGS.contains(item)) {
			return new Task("chops tree trunks", new int[] {1}, 2, 120);
		}
		if (FENCES.contains(item)) {
			return new Task("chops logs, crafts planks, sticks and fences", new int[] {1}, 3, 150);
		}
		if (DIGGING.contains(item)) {
			return new Task("digs and shapes it", new int[] {3}, 4, 100);
		}
		return new Task("mines stone and shapes blocks", new int[] {2}, 4, 140);
	}

	/** 1 = axe, 2 = pickaxe, 3 = shovel, 0 = not a tool. */
	public static int toolKind(ItemStack stack) {
		if (stack.isEmpty()) {
			return 0;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (path.endsWith("_axe")) return 1;
		if (path.endsWith("_pickaxe")) return 2;
		if (path.endsWith("_shovel")) return 3;
		return 0;
	}

	/** Better tools work faster (percent, wood = 100). */
	public static int toolSpeed(ItemStack stack) {
		if (stack.isEmpty()) {
			return 100;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (path.startsWith("wooden_")) return 100;
		if (path.startsWith("stone_")) return 140;
		if (path.startsWith("copper_")) return 150;
		if (path.startsWith("iron_")) return 180;
		if (path.startsWith("golden_")) return 200;
		if (path.startsWith("diamond_")) return 260;
		if (path.startsWith("netherite_")) return 300;
		return 150;
	}
}
