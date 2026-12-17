package net.mido.drillmod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Linked chest: 27 slots + two control buttons. Buttons: 0 = return/start the drill, 1 = store toggle. */
public class LinkedChestMenu extends AbstractContainerMenu {
	private final ContainerData data;
	private final LinkedChestBlockEntity be;

	public LinkedChestMenu(int containerId, Inventory playerInventory, BlockPos pos) {
		this(containerId, playerInventory, new SimpleContainer(LinkedChestBlockEntity.SIZE), new SimpleContainerData(2), null);
	}

	public LinkedChestMenu(int containerId, Inventory playerInventory, Container container, ContainerData data, LinkedChestBlockEntity be) {
		super(DrillMod.LINKED_CHEST_MENU, containerId);
		this.data = data;
		this.be = be;
		addDataSlots(data);
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(container, c + r * 9, 8 + c * 18, 54 + r * 18));
			}
		}
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(playerInventory, c + r * 9 + 9, 8 + c * 18, 121 + r * 18));
			}
		}
		for (int c = 0; c < 9; c++) {
			addSlot(new Slot(playerInventory, c, 8 + c * 18, 179));
		}
	}

	public int drillMode() { return data.get(0); }
	public boolean storeHere() { return data.get(1) == 1; }

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (be == null || !(be.getLevel() instanceof ServerLevel)) {
			return false;
		}
		DrillBlockEntity d = be.drill();
		if (d == null) {
			return false;
		}
		if (id == 0) {
			if (d.mode == DrillBlockEntity.MODE_IDLE) {
				d.startMining();
			} else if (d.mode == DrillBlockEntity.MODE_WORK) {
				d.returnToOrigin();
			}
		} else if (id == 1) {
			d.useLinked = !d.useLinked;
			d.setChanged();
		}
		return true;
	}

	@Override
	public boolean stillValid(Player player) {
		if (be == null) {
			return true;
		}
		BlockPos p = be.getBlockPos();
		return !be.isRemoved() && player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= 64.0;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		ItemStack result = ItemStack.EMPTY;
		Slot slot = this.slots.get(index);
		if (slot != null && slot.hasItem()) {
			ItemStack stack = slot.getItem();
			result = stack.copy();
			if (index < 27) {
				if (!moveItemStackTo(stack, 27, 63, true)) {
					return ItemStack.EMPTY;
				}
			} else if (!moveItemStackTo(stack, 0, 27, false)) {
				return ItemStack.EMPTY;
			}
			if (stack.isEmpty()) {
				slot.setByPlayer(ItemStack.EMPTY);
			} else {
				slot.setChanged();
			}
		}
		return result;
	}
}
