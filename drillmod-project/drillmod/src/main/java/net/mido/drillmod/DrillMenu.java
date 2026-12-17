package net.mido.drillmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Drill screen: fuel slot + 27 storage slots. Buttons: 0 = start/stop, 1..10 = ore toggles. */
public class DrillMenu extends AbstractContainerMenu {
	private final ContainerData data;
	private final DrillBlockEntity be;

	/** Client side. */
	public DrillMenu(int containerId, Inventory playerInventory, BlockPos pos) {
		this(containerId, playerInventory, new SimpleContainer(DrillBlockEntity.SIZE), new SimpleContainerData(7), null);
	}

	/** Server side. */
	public DrillMenu(int containerId, Inventory playerInventory, Container container, ContainerData data, DrillBlockEntity be) {
		super(DrillMod.DRILL_MENU, containerId);
		this.data = data;
		this.be = be;
		addDataSlots(data);

		// control row: fuel slot at the left
		addSlot(new Slot(container, DrillBlockEntity.FUEL_SLOT, 8, 18) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return FuelUtil.burnTicks(stack) > 0;
			}
		});
		// storage: 3 rows
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(container, c + r * 9, 8 + c * 18, 36 + r * 18));
			}
		}
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(playerInventory, c + r * 9 + 9, 8 + c * 18, 103 + r * 18));
			}
		}
		for (int c = 0; c < 9; c++) {
			addSlot(new Slot(playerInventory, c, 8 + c * 18, 161));
		}
	}

	public int mode() { return data.get(0); }
	public int fuelPercent() { return data.get(1); }
	public int status() { return data.get(2); }
	public int oreMask() { return data.get(3); }
	public boolean linked() { return data.get(4) == 1; }
	public boolean isSmart() { return data.get(6) == 1; }

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (be == null) {
			return false;
		}
		DrillBlockEntity d = be.resolve();
		if (id == 0) {
			if (d.mode == DrillBlockEntity.MODE_IDLE) {
				d.startMining();
			} else {
				d.stopInPlace(); // stops right where it is, does NOT return
			}
		} else if (id >= 1 && id <= DrillMod.ORES.size() && d.isSmart()) {
			d.oreMask ^= 1 << (id - 1);
			d.target = null;
			d.setChanged();
		}
		return true;
	}

	@Override
	public boolean stillValid(Player player) {
		if (be == null) {
			return true;
		}
		DrillBlockEntity d = be.resolve();
		BlockPos p = d.getBlockPos();
		return !d.isRemoved() && player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= 64.0;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		ItemStack result = ItemStack.EMPTY;
		Slot slot = this.slots.get(index);
		if (slot != null && slot.hasItem()) {
			ItemStack stack = slot.getItem();
			result = stack.copy();
			if (index < 28) {
				if (!moveItemStackTo(stack, 28, 64, true)) {
					return ItemStack.EMPTY;
				}
			} else {
				boolean fueled = FuelUtil.burnTicks(stack) > 0 && moveItemStackTo(stack, 0, 1, false);
				if (!fueled && !moveItemStackTo(stack, 1, 28, false)) {
					return ItemStack.EMPTY;
				}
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
