package net.mido.drillmod;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;

public class DrillMod implements ModInitializer {
	public static final String ID = "drillmod";

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ID, path);
	}

	/** An ore the Smart Drill can hunt. */
	public record Ore(String name, Predicate<BlockState> test) { }

	public static final List<Ore> ORES = List.of(
			new Ore("Coal", s -> s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE)),
			new Ore("Iron", s -> s.is(BlockTags.IRON_ORES)),
			new Ore("Copper", s -> s.is(BlockTags.COPPER_ORES)),
			new Ore("Gold", s -> s.is(BlockTags.GOLD_ORES)),
			new Ore("Redstone", s -> s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_REDSTONE_ORE)),
			new Ore("Lapis", s -> s.is(Blocks.LAPIS_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE)),
			new Ore("Diamond", s -> s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE)),
			new Ore("Emerald", s -> s.is(Blocks.EMERALD_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE)),
			new Ore("Quartz", s -> s.is(Blocks.NETHER_QUARTZ_ORE)),
			new Ore("Ancient Debris", s -> s.is(Blocks.ANCIENT_DEBRIS)));

	// ---- keys
	public static final ResourceKey<Block> DRILL_KEY = ResourceKey.create(Registries.BLOCK, id("drill"));
	public static final ResourceKey<Block> SMART_DRILL_KEY = ResourceKey.create(Registries.BLOCK, id("smart_drill"));
	public static final ResourceKey<Block> BRIDGE_KEY = ResourceKey.create(Registries.BLOCK, id("bridge_builder"));
	public static final ResourceKey<Block> GENERATOR_KEY = ResourceKey.create(Registries.BLOCK, id("generator"));
	public static final ResourceKey<Block> LINKED_CHEST_KEY = ResourceKey.create(Registries.BLOCK, id("linked_chest"));
	public static final ResourceKey<CreativeModeTab> TAB_KEY = ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("main"));
	public static final ResourceKey<Item> WAND_KEY = ResourceKey.create(Registries.ITEM, id("smart_wand"));

	// ---- blocks
	public static final Block DRILL = new DrillBlock(BlockBehaviour.Properties.of().strength(4.0f).sound(SoundType.METAL).setId(DRILL_KEY), false);
	public static final Block SMART_DRILL = new DrillBlock(BlockBehaviour.Properties.of().strength(5.0f).sound(SoundType.NETHERITE_BLOCK).setId(SMART_DRILL_KEY), true);
	public static final Block BRIDGE_BUILDER = new DrillBlock(BlockBehaviour.Properties.of().strength(5.0f).sound(SoundType.METAL).setId(BRIDGE_KEY), false, true);
	public static final Block GENERATOR = new GeneratorBlock(BlockBehaviour.Properties.of().strength(5.0f).sound(SoundType.METAL).noOcclusion().setId(GENERATOR_KEY));
	public static final Block LINKED_CHEST = new LinkedChestBlock(BlockBehaviour.Properties.of().strength(2.5f).sound(SoundType.WOOD).lightLevel(s -> 6).setId(LINKED_CHEST_KEY));

	// ---- items
	public static final Item DRILL_ITEM = new BlockItem(DRILL, new Item.Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, DRILL_KEY.identifier())));
	public static final Item SMART_DRILL_ITEM = new BlockItem(SMART_DRILL, new Item.Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, SMART_DRILL_KEY.identifier())));
	public static final Item BRIDGE_ITEM = new BlockItem(BRIDGE_BUILDER, new Item.Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, BRIDGE_KEY.identifier())));
	public static final Item GENERATOR_ITEM = new BlockItem(GENERATOR, new Item.Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, GENERATOR_KEY.identifier())));
	public static final Item SMART_WAND = new SmartWandItem(new Item.Properties().stacksTo(1).setId(WAND_KEY));

	// ---- block entities / menus
	public static final BlockEntityType<DrillBlockEntity> DRILL_BE = FabricBlockEntityTypeBuilder.create(DrillBlockEntity::new, DRILL, SMART_DRILL, BRIDGE_BUILDER).build();
	public static final BlockEntityType<LinkedChestBlockEntity> LINKED_CHEST_BE = FabricBlockEntityTypeBuilder.create(LinkedChestBlockEntity::new, LINKED_CHEST).build();
	public static final BlockEntityType<GeneratorBlockEntity> GENERATOR_BE = FabricBlockEntityTypeBuilder.create(GeneratorBlockEntity::new, GENERATOR).build();
	public static final MenuType<GeneratorMenu> GENERATOR_MENU = new ExtendedMenuType<>(GeneratorMenu::new, BlockPos.STREAM_CODEC.cast());
	public static final MenuType<DrillMenu> DRILL_MENU = new ExtendedMenuType<>(DrillMenu::new, BlockPos.STREAM_CODEC.cast());
	public static final MenuType<LinkedChestMenu> LINKED_CHEST_MENU = new ExtendedMenuType<>(LinkedChestMenu::new, BlockPos.STREAM_CODEC.cast());

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.BLOCK, DRILL_KEY, DRILL);
		Registry.register(BuiltInRegistries.BLOCK, SMART_DRILL_KEY, SMART_DRILL);
		Registry.register(BuiltInRegistries.BLOCK, BRIDGE_KEY, BRIDGE_BUILDER);
		Registry.register(BuiltInRegistries.BLOCK, GENERATOR_KEY, GENERATOR);
		Registry.register(BuiltInRegistries.BLOCK, LINKED_CHEST_KEY, LINKED_CHEST);
		Registry.register(BuiltInRegistries.ITEM, DRILL_KEY.identifier(), DRILL_ITEM);
		Registry.register(BuiltInRegistries.ITEM, SMART_DRILL_KEY.identifier(), SMART_DRILL_ITEM);
		Registry.register(BuiltInRegistries.ITEM, BRIDGE_KEY.identifier(), BRIDGE_ITEM);
		Registry.register(BuiltInRegistries.ITEM, GENERATOR_KEY.identifier(), GENERATOR_ITEM);
		Registry.register(BuiltInRegistries.ITEM, WAND_KEY, SMART_WAND);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("drill"), DRILL_BE);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("linked_chest"), LINKED_CHEST_BE);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("generator"), GENERATOR_BE);
		Registry.register(BuiltInRegistries.MENU, id("drill"), DRILL_MENU);
		Registry.register(BuiltInRegistries.MENU, id("linked_chest"), LINKED_CHEST_MENU);
		Registry.register(BuiltInRegistries.MENU, id("generator"), GENERATOR_MENU);

		// One creative tab with everything this mod adds.
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TAB_KEY, FabricCreativeModeTab.builder()
				.title(Component.literal("Drill Mod"))
				.icon(() -> new ItemStack(SMART_DRILL_ITEM))
				.displayItems((context, entries) -> {
					entries.accept(DRILL_ITEM);
					entries.accept(SMART_DRILL_ITEM);
					entries.accept(BRIDGE_ITEM);
					entries.accept(GENERATOR_ITEM);
					entries.accept(SMART_WAND);
				})
				.build());

		// The wand must act BEFORE the block's own right-click (chests would otherwise just open).
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player.getItemInHand(hand).getItem() instanceof SmartWandItem) {
				return SmartWandItem.interact(player, level, hit.getBlockPos());
			}
			return net.minecraft.world.InteractionResult.PASS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SmartWandItem.forget(handler.getPlayer().getUUID()));
	}
}
