package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;

public class LinkedChestBlockEntity extends BlockEntity implements ExtendedMenuProvider<BlockPos>, net.minecraft.world.Container {
	public static final int SIZE = 27;

	public SimpleContainer inventory = new SimpleContainer(SIZE);
	public BlockPos drillPos;
	public Direction chestFacing = Direction.NORTH;

	public LinkedChestBlockEntity(BlockPos pos, BlockState state) {
		super(DrillMod.LINKED_CHEST_BE, pos, state);
	}

	public DrillBlockEntity drill() {
		if (drillPos != null && level != null && level.getBlockEntity(drillPos) instanceof DrillBlockEntity d) {
			return d.resolve();
		}
		return null;
	}

	/** Turns a normal single chest into a linked chest for the drill at drillPos. */
	public static void convert(ServerLevel level, BlockPos chestPos, BlockPos drillPos) {
		BlockState old = level.getBlockState(chestPos);
		Direction facing = old.getValue(BlockStateProperties.HORIZONTAL_FACING);
		List<ItemStack> items = new ArrayList<>();
		if (level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
			for (int i = 0; i < SIZE; i++) {
				items.add(chest.getItem(i).copy());
				chest.setItem(i, ItemStack.EMPTY);
			}
		}
		boolean forBridge = level.getBlockEntity(drillPos) instanceof DrillBlockEntity target && target.isBridge();
		level.setBlock(chestPos, DrillMod.LINKED_CHEST.defaultBlockState().setValue(LinkedChestBlock.BRIDGE, forBridge), 3);
		if (level.getBlockEntity(chestPos) instanceof LinkedChestBlockEntity be) {
			be.chestFacing = facing;
			be.drillPos = drillPos.immutable();
			for (int i = 0; i < items.size(); i++) {
				be.inventory.setItem(i, items.get(i));
			}
			be.setChanged();
		}
	}

	/** Turns this back into a normal chest (keeping the items) and cuts the link. */
	public void revert(ServerLevel serverLevel) {
		BlockPos pos = worldPosition;
		DrillBlockEntity d = drill();
		if (d != null) {
			d.linkedChests.remove(pos);
			d.setChanged();
		}
		drillPos = null;
		List<ItemStack> items = new ArrayList<>();
		for (int i = 0; i < SIZE; i++) {
			items.add(inventory.getItem(i).copy());
			inventory.setItem(i, ItemStack.EMPTY);
		}
		serverLevel.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, chestFacing), 3);
		if (serverLevel.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
			for (int i = 0; i < items.size(); i++) {
				chest.setItem(i, items.get(i));
			}
		}
	}

	/** The drill's own inventory, so the chest screen can show and fill its fuel slot. */
	public net.minecraft.world.Container fuelContainer() {
		DrillBlockEntity d = drill();
		return d != null ? d.inventory : new SimpleContainer(DrillBlockEntity.SIZE);
	}

	// ---- Container: lets hoppers (and anything else) put items in and take items out
	@Override
	public int getContainerSize() {
		return inventory.getContainerSize();
	}

	@Override
	public boolean isEmpty() {
		return inventory.isEmpty();
	}

	@Override
	public ItemStack getItem(int slot) {
		return inventory.getItem(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int amount) {
		ItemStack result = inventory.removeItem(slot, amount);
		setChanged();
		return result;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		return inventory.removeItemNoUpdate(slot);
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		inventory.setItem(slot, stack);
		setChanged();
	}

	@Override
	public boolean stillValid(Player player) {
		return !isRemoved() && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0;
	}

	@Override
	public void clearContent() {
		inventory.clearContent();
	}

	public ContainerData data() {
		return new ContainerData() {
			@Override
			public int get(int i) {
				DrillBlockEntity d = drill();
				if (d == null) {
					return i == 0 ? -1 : 0;
				}
				return switch (i) {
					case 0 -> d.mode;
					case 1 -> d.useLinked ? 1 : 0;
					case 2 -> d.isBridge() ? 1 : 0;
					case 3 -> d.status;
					case 4 -> d.burnTotal > 0 ? d.burnTime * 100 / d.burnTotal : 0;
					default -> 0;
				};
			}

			@Override
			public void set(int i, int value) {
			}

			@Override
			public int getCount() {
				return 5;
			}
		};
	}

	@Override
	public Component getDisplayName() {
		return Component.literal("Linked Chest");
	}

	@Override
	public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
		return new LinkedChestMenu(containerId, playerInventory, inventory, fuelContainer(), data(), this);
	}

	@Override
	public BlockPos getScreenOpeningData(ServerPlayer player) {
		return worldPosition;
	}

	@Override
	public void saveAdditional(ValueOutput data) {
		super.saveAdditional(data);
		List<ItemStack> list = new ArrayList<>();
		for (int i = 0; i < SIZE; i++) {
			list.add(inventory.getItem(i));
		}
		data.store("items", ItemStack.OPTIONAL_CODEC.listOf(), list);
		data.store("chest_facing", Codec.INT, chestFacing.get3DDataValue());
		if (drillPos != null) {
			data.store("drill", BlockPos.CODEC, drillPos);
		}
	}

	@Override
	public void loadAdditional(ValueInput data) {
		super.loadAdditional(data);
		List<ItemStack> list = data.read("items", ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
		for (int i = 0; i < SIZE; i++) {
			inventory.setItem(i, i < list.size() ? list.get(i) : ItemStack.EMPTY);
		}
		chestFacing = Direction.from3DDataValue(data.read("chest_facing", Codec.INT).orElse(2));
		drillPos = data.read("drill", BlockPos.CODEC).orElse(null);
	}
}
