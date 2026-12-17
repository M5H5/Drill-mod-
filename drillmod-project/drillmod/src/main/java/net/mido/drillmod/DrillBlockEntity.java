package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;

public class DrillBlockEntity extends BlockEntity implements ExtendedMenuProvider<BlockPos> {
	public static final int STORAGE = 27;
	public static final int FUEL_SLOT = 27;
	public static final int SIZE = 28;

	public static final int MODE_IDLE = 0, MODE_WORK = 1, MODE_RETURN = 2;
	public static final int ST_OK = 0, ST_NO_FUEL = 1, ST_FULL = 2, ST_LAVA = 3, ST_BLOCKED = 4,
			ST_NEEDS_BLOCKS = 5, ST_STOPPED = 6, ST_ARRIVED = 7;

	private static final int SCAN_RADIUS = 12;
	private static final Set<Item> FILLER = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE,
			Items.DEEPSLATE, Items.DIRT, Items.NETHERRACK, Items.ANDESITE, Items.DIORITE, Items.GRANITE,
			Items.TUFF, Items.BLACKSTONE, Items.COBBLED_DEEPSLATE);

	/** Shared with the block entity this drill moves into, so open screens keep working. */
	public SimpleContainer inventory = new SimpleContainer(SIZE);
	public int burnTime;
	public int burnTotal;
	public int mode = MODE_WORK;
	public int status = ST_OK;
	public int cooldown;
	public int oreMask;
	public BlockPos origin;
	public Direction originFacing = Direction.NORTH;
	public BlockPos linkedChest;
	public boolean useLinked = true;
	public BlockPos target;

	public boolean moved;
	public DrillBlockEntity movedTo;
	public boolean dropHandled;

	public DrillBlockEntity(BlockPos pos, BlockState state) {
		super(DrillMod.DRILL_BE, pos, state);
	}

	public boolean isSmart() {
		return getBlockState().getBlock() instanceof DrillBlock d && d.smart;
	}

	/** The block entity this drill currently lives in (it moves while digging). */
	public DrillBlockEntity resolve() {
		DrillBlockEntity b = this;
		while (b.movedTo != null) {
			b = b.movedTo;
		}
		return b;
	}

	// ------------------------------------------------------------ controls

	public void startMining() {
		mode = MODE_WORK;
		status = ST_OK;
		cooldown = 0;
		setChanged();
	}

	public void stopInPlace() {
		mode = MODE_IDLE;
		status = ST_STOPPED;
		setChanged();
	}

	public void returnToOrigin() {
		if (origin == null) {
			return;
		}
		mode = MODE_RETURN;
		status = ST_OK;
		target = null;
		cooldown = 0;
		setChanged();
	}

	// ------------------------------------------------------------ menu

	public ContainerData data() {
		return new ContainerData() {
			@Override
			public int get(int i) {
				DrillBlockEntity b = resolve();
				return switch (i) {
					case 0 -> b.mode;
					case 1 -> b.burnTotal > 0 ? b.burnTime * 100 / b.burnTotal : 0;
					case 2 -> b.status;
					case 3 -> b.oreMask;
					case 4 -> b.linkedChest != null ? 1 : 0;
					case 5 -> b.useLinked ? 1 : 0;
					case 6 -> b.isSmart() ? 1 : 0;
					default -> 0;
				};
			}

			@Override
			public void set(int i, int value) {
			}

			@Override
			public int getCount() {
				return 7;
			}
		};
	}

	@Override
	public Component getDisplayName() {
		return getBlockState().getBlock().getName();
	}

	@Override
	public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
		return new DrillMenu(containerId, playerInventory, inventory, data(), this);
	}

	@Override
	public BlockPos getScreenOpeningData(ServerPlayer player) {
		return worldPosition;
	}

	// ------------------------------------------------------------ saving

	@Override
	public void saveAdditional(ValueOutput data) {
		super.saveAdditional(data);
		List<ItemStack> list = new ArrayList<>();
		for (int i = 0; i < SIZE; i++) {
			list.add(inventory.getItem(i));
		}
		data.store("items", ItemStack.OPTIONAL_CODEC.listOf(), list);
		data.store("burn_time", Codec.INT, burnTime);
		data.store("burn_total", Codec.INT, burnTotal);
		data.store("mode", Codec.INT, mode);
		data.store("status", Codec.INT, status);
		data.store("ore_mask", Codec.INT, oreMask);
		data.store("use_linked", Codec.BOOL, useLinked);
		data.store("origin_facing", Codec.INT, originFacing.get3DDataValue());
		if (origin != null) {
			data.store("origin", BlockPos.CODEC, origin);
		}
		if (linkedChest != null) {
			data.store("linked_chest", BlockPos.CODEC, linkedChest);
		}
	}

	@Override
	public void loadAdditional(ValueInput data) {
		super.loadAdditional(data);
		List<ItemStack> list = data.read("items", ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
		for (int i = 0; i < SIZE; i++) {
			inventory.setItem(i, i < list.size() ? list.get(i) : ItemStack.EMPTY);
		}
		burnTime = data.read("burn_time", Codec.INT).orElse(0);
		burnTotal = data.read("burn_total", Codec.INT).orElse(0);
		mode = data.read("mode", Codec.INT).orElse(MODE_WORK);
		status = data.read("status", Codec.INT).orElse(ST_OK);
		oreMask = data.read("ore_mask", Codec.INT).orElse(0);
		useLinked = data.read("use_linked", Codec.BOOL).orElse(true);
		originFacing = Direction.from3DDataValue(data.read("origin_facing", Codec.INT).orElse(2));
		origin = data.read("origin", BlockPos.CODEC).orElse(null);
		linkedChest = data.read("linked_chest", BlockPos.CODEC).orElse(null);
	}

	private void copyFrom(DrillBlockEntity o) {
		inventory = o.inventory;
		burnTime = o.burnTime;
		burnTotal = o.burnTotal;
		mode = o.mode;
		status = o.status;
		cooldown = o.cooldown;
		oreMask = o.oreMask;
		origin = o.origin;
		originFacing = o.originFacing;
		linkedChest = o.linkedChest;
		useLinked = o.useLinked;
		target = o.target;
		dropHandled = false;
	}

	// ------------------------------------------------------------ ticking

	public static void serverTick(Level level, BlockPos pos, BlockState state, DrillBlockEntity be) {
		if (!(level instanceof ServerLevel serverLevel) || be.mode == MODE_IDLE || be.moved) {
			return;
		}
		if (be.burnTime <= 0) {
			ItemStack fuel = be.inventory.getItem(FUEL_SLOT);
			int ticks = FuelUtil.burnTicks(fuel);
			if (ticks > 0) {
				fuel.shrink(1);
				if (fuel.isEmpty()) {
					be.inventory.setItem(FUEL_SLOT, ItemStack.EMPTY);
				}
				be.burnTime = ticks;
				be.burnTotal = ticks;
				be.setChanged();
			} else {
				be.status = ST_NO_FUEL;
				return;
			}
		}
		be.burnTime--;
		if (be.status == ST_NO_FUEL) {
			be.status = ST_OK;
		}
		if (--be.cooldown > 0) {
			return;
		}
		be.cooldown = be.isSmart() ? 10 : 14;
		be.step(serverLevel, pos, state);
	}

	private void stopWith(int why) {
		mode = MODE_IDLE;
		status = why;
		setChanged();
	}

	private void step(ServerLevel level, BlockPos pos, BlockState state) {
		Direction facing = state.getValue(DrillBlock.FACING);

		if (mode == MODE_RETURN && origin != null && pos.equals(origin)) {
			mode = MODE_IDLE;
			status = ST_ARRIVED;
			level.setBlock(pos, state.setValue(DrillBlock.FACING, originFacing), 3);
			setChanged();
			return;
		}
		if (!hasFreeSpace(level)) {
			stopWith(ST_FULL);
			return;
		}

		Direction chosen = null;
		int failure = ST_BLOCKED;
		for (Direction d : candidateDirections(level, pos, facing)) {
			int result = check(level, pos, d);
			if (result == ST_OK) {
				chosen = d;
				break;
			}
			if (result == ST_LAVA || failure != ST_LAVA) {
				failure = result;
			}
		}
		if (chosen == null) {
			stopWith(failure);
			return;
		}
		if (isSmart() && chosen.getAxis().isHorizontal() && !ensureFloor(level, pos, chosen)) {
			stopWith(ST_NEEDS_BLOCKS);
			return;
		}
		mineSlice(level, pos, chosen);
		moveInto(level, pos, state, chosen);
	}

	// ------------------------------------------------------------ choosing where to go

	private List<Direction> candidateDirections(ServerLevel level, BlockPos pos, Direction facing) {
		List<Direction> list = new ArrayList<>();
		if (!isSmart()) {
			list.add(facing);
			return list;
		}
		if (mode == MODE_RETURN && origin != null) {
			addDirectionsToward(list, origin.subtract(pos));
			return list;
		}
		if (oreMask != 0) {
			BlockPos t = findTarget(level, pos);
			if (t != null) {
				addDirectionsToward(list, t.subtract(pos));
			}
		}
		if (!list.contains(facing)) {
			list.add(facing);
		}
		return list;
	}

	/** Adds the axes with a non-zero distance, the longest one first. */
	private static void addDirectionsToward(List<Direction> list, net.minecraft.core.Vec3i delta) {
		List<Direction> options = new ArrayList<>();
		if (delta.getX() != 0) options.add(delta.getX() > 0 ? Direction.EAST : Direction.WEST);
		if (delta.getY() != 0) options.add(delta.getY() > 0 ? Direction.UP : Direction.DOWN);
		if (delta.getZ() != 0) options.add(delta.getZ() > 0 ? Direction.SOUTH : Direction.NORTH);
		options.sort((a, b) -> Math.abs(component(delta, b)) - Math.abs(component(delta, a)));
		list.addAll(options);
	}

	private static int component(net.minecraft.core.Vec3i v, Direction d) {
		return switch (d.getAxis()) {
			case X -> v.getX();
			case Y -> v.getY();
			case Z -> v.getZ();
		};
	}

	private boolean matchesSelectedOre(BlockState s) {
		for (int i = 0; i < DrillMod.ORES.size(); i++) {
			if ((oreMask & (1 << i)) != 0 && DrillMod.ORES.get(i).test().test(s)) {
				return true;
			}
		}
		return false;
	}

	/** "X-ray": looks through the rock for the nearest selected ore. */
	private BlockPos findTarget(ServerLevel level, BlockPos pos) {
		if (target != null && level.hasChunkAt(target) && matchesSelectedOre(level.getBlockState(target))
				&& target.distSqr(pos) <= 28 * 28) {
			return target;
		}
		target = null;
		double best = Double.MAX_VALUE;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = -SCAN_RADIUS; x <= SCAN_RADIUS; x++) {
			for (int y = -SCAN_RADIUS; y <= SCAN_RADIUS; y++) {
				for (int z = -SCAN_RADIUS; z <= SCAN_RADIUS; z++) {
					m.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
					if (level.isOutsideBuildHeight(m) || !level.hasChunkAt(m)) {
						continue;
					}
					double dist = (double) x * x + (double) y * y + (double) z * z;
					if (dist < best && matchesSelectedOre(level.getBlockState(m))) {
						best = dist;
						target = m.immutable();
					}
				}
			}
		}
		return target;
	}

	// ------------------------------------------------------------ geometry & safety

	private static List<BlockPos> plane(BlockPos center, Direction dir, int half) {
		Direction u;
		Direction v;
		if (dir.getAxis() == Direction.Axis.X) {
			u = Direction.UP;
			v = Direction.SOUTH;
		} else if (dir.getAxis() == Direction.Axis.Y) {
			u = Direction.EAST;
			v = Direction.SOUTH;
		} else {
			u = Direction.UP;
			v = Direction.EAST;
		}
		List<BlockPos> cells = new ArrayList<>();
		for (int a = -half; a <= half; a++) {
			for (int b = -half; b <= half; b++) {
				cells.add(center.relative(u, a).relative(v, b));
			}
		}
		return cells;
	}

	/** Checks the 3x3 slice ahead and its surroundings. Never walks into lava. */
	private int check(ServerLevel level, BlockPos pos, Direction dir) {
		BlockPos front = pos.relative(dir);
		List<BlockPos> hazards = new ArrayList<>(plane(front, dir, 2));
		hazards.addAll(plane(front.relative(dir), dir, 1));
		for (BlockPos c : hazards) {
			if (level.isOutsideBuildHeight(c) || !level.hasChunkAt(c)) {
				return ST_BLOCKED;
			}
			if (level.getFluidState(c).is(FluidTags.LAVA)) {
				return ST_LAVA;
			}
		}
		for (BlockPos c : plane(front, dir, 1)) {
			BlockState s = level.getBlockState(c);
			if (s.isAir()) {
				continue;
			}
			if (s.getDestroySpeed(level, c) < 0 || s.hasBlockEntity()) {
				return ST_BLOCKED;
			}
		}
		return ST_OK;
	}

	// ------------------------------------------------------------ digging, bridging, moving

	private void mineSlice(ServerLevel level, BlockPos pos, Direction dir) {
		ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
		for (BlockPos c : plane(pos.relative(dir), dir, 1)) {
			BlockState s = level.getBlockState(c);
			if (s.isAir() || s.getBlock() instanceof LiquidBlock) {
				continue;
			}
			List<ItemStack> drops = Block.getDrops(s, level, c, level.getBlockEntity(c), null, tool);
			level.destroyBlock(c, false);
			for (ItemStack drop : drops) {
				ItemStack left = store(level, drop);
				if (!left.isEmpty()) {
					Block.popResource(level, c, left);
				}
			}
		}
	}

	/** If the tunnel floor has a hole, plug it with blocks the drill collected. */
	private boolean ensureFloor(ServerLevel level, BlockPos pos, Direction dir) {
		BlockPos front = pos.relative(dir);
		Direction side = dir.getClockWise();
		for (int a = -1; a <= 1; a++) {
			BlockPos floor = front.below(2).relative(side, a);
			if (!level.hasChunkAt(floor)) {
				return false;
			}
			BlockState s = level.getBlockState(floor);
			if (s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty()) {
				Block filler = takeFiller(level);
				if (filler == null) {
					return false;
				}
				level.setBlock(floor, filler.defaultBlockState(), 3);
			}
		}
		return true;
	}

	private Block takeFiller(ServerLevel level) {
		Block b = takeFiller(inventory, STORAGE);
		if (b == null && useLinked && linkedChest != null
				&& level.getBlockEntity(linkedChest) instanceof LinkedChestBlockEntity chest) {
			b = takeFiller(chest.inventory, LinkedChestBlockEntity.SIZE);
		}
		return b;
	}

	private static Block takeFiller(Container c, int slots) {
		for (int i = 0; i < slots; i++) {
			ItemStack s = c.getItem(i);
			if (!s.isEmpty() && FILLER.contains(s.getItem()) && s.getItem() instanceof BlockItem bi) {
				Block block = bi.getBlock();
				s.shrink(1);
				if (s.isEmpty()) {
					c.setItem(i, ItemStack.EMPTY);
				}
				return block;
			}
		}
		return null;
	}

	private void moveInto(ServerLevel level, BlockPos pos, BlockState state, Direction dir) {
		BlockPos front = pos.relative(dir);
		BlockState newState = state.setValue(DrillBlock.FACING, dir);
		level.setBlock(front, newState, 3);
		if (level.getBlockEntity(front) instanceof DrillBlockEntity next) {
			next.copyFrom(this);
			next.setChanged();
			if (linkedChest != null && level.getBlockEntity(linkedChest) instanceof LinkedChestBlockEntity chest) {
				chest.drillPos = front;
				chest.setChanged();
			}
			// Old block entity: hand everything over, then remove the old block without drops.
			this.movedTo = next;
			this.moved = true;
			this.inventory = new SimpleContainer(SIZE);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	// ------------------------------------------------------------ storage

	private static ItemStack insert(Container c, int slots, ItemStack stack) {
		for (int i = 0; i < slots && !stack.isEmpty(); i++) {
			ItemStack s = c.getItem(i);
			if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, stack)) {
				int room = s.getMaxStackSize() - s.getCount();
				int move = Math.min(room, stack.getCount());
				if (move > 0) {
					s.grow(move);
					stack.shrink(move);
				}
			}
		}
		for (int i = 0; i < slots && !stack.isEmpty(); i++) {
			if (c.getItem(i).isEmpty()) {
				int move = Math.min(stack.getMaxStackSize(), stack.getCount());
				c.setItem(i, stack.split(move));
			}
		}
		return stack;
	}

	/** Stores into the drill's own chest first, then the linked chest if allowed. Returns what did not fit. */
	private ItemStack store(ServerLevel level, ItemStack stack) {
		ItemStack rest = insert(inventory, STORAGE, stack.copy());
		if (!rest.isEmpty() && useLinked && linkedChest != null
				&& level.getBlockEntity(linkedChest) instanceof LinkedChestBlockEntity chest) {
			rest = insert(chest.inventory, LinkedChestBlockEntity.SIZE, rest);
		}
		return rest;
	}

	private boolean hasFreeSpace(ServerLevel level) {
		for (int i = 0; i < STORAGE; i++) {
			if (inventory.getItem(i).isEmpty()) {
				return true;
			}
		}
		if (useLinked && linkedChest != null && level.getBlockEntity(linkedChest) instanceof LinkedChestBlockEntity chest) {
			for (int i = 0; i < LinkedChestBlockEntity.SIZE; i++) {
				if (chest.inventory.getItem(i).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}
}
