package net.mido.drillmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Drill screen: fuel slot + 27 storage slots (+ 5 reserved ore slots on the Smart Drill).
 * Buttons: 0 = start/stop, 1..10 = ore toggles, 11..16 = directions, 30 = Auto mine bot on/off.
 */
public class DrillMenu extends AbstractContainerMenu {
	public static final int DIRECTION_BASE = 11;
	public static final int BOT_BUTTON = 30;
	public static final int WIDTH_BUTTON = 70;
	public static final int LIMIT_BUTTON = 60;   // block limit on/off
	public static final int JUNK_BUTTON = 61;    // junk: delete / drop
	public static final int SAVE_BUTTON = 62;    // blocks save mode (Bridge Builder)
	public static final int STYLE_BASE = 40;   // 40..43 = bridge styles
	public static final Direction[] DIRECTIONS = {
			Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN};

	private final ContainerData data;
	private final DrillBlockEntity be;
	private final boolean smart;
	private final boolean bridge;

	/** Client side. */
	public DrillMenu(int containerId, Inventory playerInventory, BlockPos pos) {
		this(containerId, playerInventory, new SimpleContainer(DrillBlockEntity.SIZE), new SimpleContainerData(14), null,
				playerInventory.player.level().getBlockState(pos).getBlock() instanceof DrillBlock d && d.smart,
				playerInventory.player.level().getBlockState(pos).getBlock() instanceof DrillBlock e && e.bridge);
	}

	/** Server side. */
	public DrillMenu(int containerId, Inventory playerInventory, Container container, ContainerData data, DrillBlockEntity be) {
		this(containerId, playerInventory, container, data, be, be.isSmart(), be.isBridge());
	}

	private DrillMenu(int containerId, Inventory playerInventory, Container container, ContainerData data, DrillBlockEntity be, boolean smart, boolean bridge) {
		super(DrillMod.DRILL_MENU, containerId);
		this.data = data;
		this.be = be;
		this.smart = smart;
		this.bridge = bridge;
		addDataSlots(data);

		int storageY = smart ? 90 : 54;
		int invY = smart ? 157 : 121;

		// row 0: fuel slot at the left
		addSlot(new Slot(container, DrillBlockEntity.FUEL_SLOT, 8, 18) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return FuelUtil.burnTicks(stack) > 0;
			}
		});
		// storage: 3 rows
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(container, c + r * 9, 8 + c * 18, storageY + r * 18));
			}
		}
		// Smart Drill: 5 reserved ore slots. Only the drill fills them, so they stay free for their ore.
		if (smart) {
			for (int i = 0; i < DrillBlockEntity.ORE_SLOTS; i++) {
				addSlot(new Slot(container, DrillBlockEntity.ORE_BASE + i, 8 + i * 18, 54) {
					@Override
					public boolean mayPlace(ItemStack stack) {
						return false;
					}
				});
			}
			// two special slots: Heart of the Sea (water) and Magma Cream / Lava Bucket (lava)
			addSlot(new Slot(container, DrillBlockEntity.WATER_SLOT, 134, 54) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return DrillBlockEntity.isWaterItem(stack);
				}

				@Override
				public int getMaxStackSize() {
					return 1;
				}
			});
			addSlot(new Slot(container, DrillBlockEntity.LAVA_SLOT, 152, 54) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return DrillBlockEntity.isLavaItem(stack);
				}

				@Override
				public int getMaxStackSize() {
					return 1;
				}
			});
			// a row of 9 slots for enchanted books (Silk Touch, Fortune, Efficiency, Unbreaking...)
			for (int i = 0; i < DrillBlockEntity.BOOK_SLOTS; i++) {
				addSlot(new Slot(container, DrillBlockEntity.BOOK_BASE + i, 8 + i * 18, 72) {
					@Override
					public boolean mayPlace(ItemStack stack) {
						return stack.is(net.minecraft.world.item.Items.ENCHANTED_BOOK);
					}

					@Override
					public int getMaxStackSize() {
						return 1;
					}
				});
			}
		}
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				addSlot(new Slot(playerInventory, c + r * 9 + 9, 8 + c * 18, invY + r * 18));
			}
		}
		for (int c = 0; c < 9; c++) {
			addSlot(new Slot(playerInventory, c, 8 + c * 18, invY + 58));
		}
	}

	public boolean smartLayout() { return smart; }
	public boolean bridgeLayout() { return bridge; }
	public int style() { return data.get(11); }
	public int width() { return data.get(12); }
	public boolean blockLimit() { return (data.get(13) & 1) != 0; }
	public boolean dropJunk() { return (data.get(13) & 2) != 0; }
	public boolean saveMode() { return (data.get(13) & 4) != 0; }
	public int mode() { return data.get(0); }
	public int fuelPercent() { return data.get(1); }
	public int status() { return data.get(2); }
	public int oreMask() { return data.get(3); }
	public boolean linked() { return data.get(4) == 1; }
	public Direction facing() { return Direction.from3DDataValue(data.get(7)); }
	public boolean bot() { return data.get(10) == 1; }

	/** Which reserved slot (0..4) holds this ore, or -1. */
	public int slotOfOre(int ore) {
		for (int k = 0; k < DrillBlockEntity.ORE_SLOTS; k++) {
			int packed = k < 3 ? data.get(8) : data.get(9);
			int shift = 4 * (k < 3 ? k : k - 3);
			if (((packed >> shift) & 15) - 1 == ore) {
				return k;
			}
		}
		return -1;
	}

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
		} else if (id == BOT_BUTTON && d.isSmart()) {
			d.botMode = !d.botMode;
			d.target = null;
			d.setChanged();
		} else if (id == LIMIT_BUTTON && (d.isSmart() || d.isBridge())) {
			d.blockLimit = !d.blockLimit;
			d.setChanged();
		} else if (id == SAVE_BUTTON && d.isBridge()) {
			d.saveMode = !d.saveMode;
			d.setChanged();
		} else if (id == JUNK_BUTTON && (d.isSmart() || d.isBridge())) {
			d.dropJunk = !d.dropJunk;
			d.setChanged();
		} else if (id == WIDTH_BUTTON) {
			if (d.isBridge()) {
				d.bridgeWidth = (d.bridgeWidth + 1) % 3;
				d.setChanged();
			}
		} else if (id >= STYLE_BASE && id < STYLE_BASE + BridgeStyle.values().length) {
			if (d.isBridge()) {
				d.style = id - STYLE_BASE;
				d.setChanged();
			}
		} else if (id >= DIRECTION_BASE && id < DIRECTION_BASE + DIRECTIONS.length
				&& !(d.isBridge() && DIRECTIONS[id - DIRECTION_BASE].getAxis() == Direction.Axis.Y)) {
			Level lvl = d.getLevel();
			BlockPos p = d.getBlockPos();
			if (lvl != null && lvl.getBlockState(p).getBlock() instanceof DrillBlock) {
				lvl.setBlock(p, lvl.getBlockState(p).setValue(DrillBlock.FACING, DIRECTIONS[id - DIRECTION_BASE]), 3);
				d.target = null;
				d.setChanged();
			}
		} else if (id >= 1 && id <= DrillMod.ORES.size() && d.isSmart()) {
			d.toggleOre(id - 1);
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
			int invStart = smart ? 44 : 28;
			if (index < invStart) {
				if (!moveItemStackTo(stack, invStart, invStart + 36, true)) {
					return ItemStack.EMPTY;
				}
			} else {
				boolean special = smart && ((stack.is(net.minecraft.world.item.Items.ENCHANTED_BOOK) && moveItemStackTo(stack, 35, 44, false))
						|| (DrillBlockEntity.isWaterItem(stack) && moveItemStackTo(stack, 33, 34, false))
						|| (DrillBlockEntity.isLavaItem(stack) && moveItemStackTo(stack, 34, 35, false)));
				boolean fueled = !special && FuelUtil.burnTicks(stack) > 0 && moveItemStackTo(stack, 0, 1, false);
				if (!special && !fueled && !moveItemStackTo(stack, 1, 28, false)) {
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
