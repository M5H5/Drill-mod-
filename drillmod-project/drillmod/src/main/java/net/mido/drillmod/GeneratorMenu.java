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

/** Generator screen: fuel, axe, pickaxe, shovel + a 9 slot output buffer. Button 0 = switch on/off. */
public class GeneratorMenu extends AbstractContainerMenu {
	private final ContainerData data;
	private final GeneratorBlockEntity be;

	/** Client side. */
	public GeneratorMenu(int containerId, Inventory playerInventory, BlockPos pos) {
		this(containerId, playerInventory, new SimpleContainer(GeneratorBlockEntity.SIZE), new SimpleContainerData(7), null);
	}

	/** Server side. */
	public GeneratorMenu(int containerId, Inventory playerInventory, Container container, ContainerData data, GeneratorBlockEntity be) {
		super(DrillMod.GENERATOR_MENU, containerId);
		this.data = data;
		this.be = be;
		addDataSlots(data);

		addSlot(new Slot(container, GeneratorBlockEntity.FUEL, 8, 18) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return FuelUtil.burnTicks(stack) > 0;
			}
		});
		addSlot(new ToolSlot(container, GeneratorBlockEntity.AXE, 26, 18, 1));
		addSlot(new ToolSlot(container, GeneratorBlockEntity.PICK, 44, 18, 2));
		addSlot(new ToolSlot(container, GeneratorBlockEntity.SHOVEL, 62, 18, 3));
		for (int i = 0; i < GeneratorBlockEntity.OUT_SLOTS; i++) {
			addSlot(new Slot(container, GeneratorBlockEntity.OUT_BASE + i, 8 + i * 18, 54) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return false; // output only
				}
			});
		}
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(playerInventory, c + r * 9 + 9, 8 + c * 18, 85 + r * 18));
			}
		}
		for (int c = 0; c < 9; c++) {
			addSlot(new Slot(playerInventory, c, 8 + c * 18, 143));
		}
	}

	private static class ToolSlot extends Slot {
		private final int kind;

		ToolSlot(Container container, int index, int x, int y, int kind) {
			super(container, index, x, y);
			this.kind = kind;
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return GeneratorTasks.toolKind(stack) == kind;
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}
	}

	public boolean enabled() { return data.get(0) == 1; }
	public int fuelPercent() { return data.get(1); }
	public int status() { return data.get(2); }
	public int progress() { return data.get(3); }
	public int itemIndex() { return data.get(4); }
	public int styleIndex() { return data.get(5); }
	public boolean linked() { return data.get(6) == 1; }

	@Override
	public boolean clickMenuButton(Player player, int id) {
		if (be == null || id != 0) {
			return false;
		}
		be.enabled = !be.enabled;
		be.setChanged();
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
			if (index < 13) {
				if (!moveItemStackTo(stack, 13, 49, true)) {
					return ItemStack.EMPTY;
				}
			} else {
				int kind = GeneratorTasks.toolKind(stack);
				boolean moved = false;
				if (kind > 0) {
					moved = moveItemStackTo(stack, kind, kind + 1, false);
				} else if (FuelUtil.burnTicks(stack) > 0) {
					moved = moveItemStackTo(stack, 0, 1, false);
				}
				if (!moved) {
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
