package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;

/**
 * The Generator robot: stays where it is placed and makes the blocks a linked Bridge Builder needs,
 * using fuel and an axe / pickaxe / shovel. Better fuel and better tools = faster.
 */
public class GeneratorBlockEntity extends BlockEntity implements ExtendedMenuProvider<BlockPos> {
	public static final int FUEL = 0, AXE = 1, PICK = 2, SHOVEL = 3, OUT_BASE = 4, OUT_SLOTS = 9, SIZE = 13;
	public static final int ST_IDLE = 0, ST_WORKING = 1, ST_NO_FUEL = 2, ST_NO_TOOL = 3, ST_NO_LINK = 4,
			ST_OUT_FULL = 5, ST_STOCKED = 6, ST_OFF = 7;
	private static final int STOCK_TARGET = 1_000_000;   // effectively: keep going until the storage is full

	public final SimpleContainer inventory = new SimpleContainer(SIZE);
	public boolean enabled;
	public BlockPos builderPos;
	public int burnTime;
	public int burnTotal;
	public int burnSpeed = 100;
	public int progress;
	public int required = 100;
	public int itemIndex = -1;
	public int status = ST_OFF;
	public int styleCache;
	private int deliverTimer;
	private boolean working;
	public java.util.Set<Long> forced = new java.util.HashSet<>();
	private int ticketTimer;

	public GeneratorBlockEntity(BlockPos pos, BlockState state) {
		super(DrillMod.GENERATOR_BE, pos, state);
	}

	// ------------------------------------------------------------ ticking

	public static void serverTick(Level level, BlockPos pos, BlockState state, GeneratorBlockEntity be) {
		if (level instanceof ServerLevel serverLevel) {
			be.tick(serverLevel, pos);
		}
	}

	private DrillBlockEntity builder(ServerLevel level) {
		if (builderPos == null || !level.hasChunkAt(builderPos)) {
			return null;
		}
		if (level.getBlockEntity(builderPos) instanceof DrillBlockEntity d && d.isBridge()) {
			return d.resolve();
		}
		return null;
	}

	private boolean hasTools(GeneratorTasks.Task task) {
		for (int p : task.phases()) {
			if (GeneratorTasks.toolKind(inventory.getItem(p)) != p) {
				return false;
			}
		}
		return true;
	}

	private void tick(ServerLevel level, BlockPos pos) {
		working = false;
		tickInner(level, pos);
		if (!working && !forced.isEmpty()) {
			ChunkKeeper.release(level, forced);   // not working: no need to keep its chunk loaded
		}
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		if (!forced.isEmpty() && level instanceof ServerLevel serverLevel) {
			try {
				ChunkKeeper.release(serverLevel, forced);
			} catch (RuntimeException ignored) {
				// shutting down
			}
		}
	}

	private void tickInner(ServerLevel level, BlockPos pos) {
		if (!enabled) {
			status = ST_OFF;
			progress = 0;
			animate(level, pos, 0, 0);
			return;
		}
		if (++deliverTimer >= 20) {
			deliverTimer = 0;
			deliver(level, pos);
		}
		if (builderPos == null) {
			status = ST_NO_LINK;
			progress = 0;
			animate(level, pos, 0, 0);
			return;
		}
		DrillBlockEntity builder = builder(level);
		if (builder != null) {
			styleCache = builder.style;
		}
		Item[] needed = BridgeStyle.byIndex(styleCache).needed();

		// Which block does the builder need most? (the one it has the least of)
		int best = -1;
		long bestStock = Long.MAX_VALUE;
		for (int i = 0; i < needed.length; i++) {
			if (!hasTools(GeneratorTasks.taskFor(needed[i]))) {
				continue;
			}
			long stock = bufferCount(needed[i]) + (builder != null ? builder.stockOf(level, needed[i]) : 0);
			if (stock < bestStock) {
				bestStock = stock;
				best = i;
			}
		}
		if (best < 0) {
			status = ST_NO_TOOL;
			progress = 0;
			animate(level, pos, 0, 0);
			return;
		}
		if (bestStock >= STOCK_TARGET) {
			status = ST_STOCKED;
			progress = 0;
			animate(level, pos, 0, 0);
			return;
		}
		Item target = needed[best];
		GeneratorTasks.Task task = GeneratorTasks.taskFor(target);
		if (best != itemIndex) {
			itemIndex = best;
			progress = 0;
		}
		if (burnTime <= 0) {
			ItemStack fuel = inventory.getItem(FUEL);
			int ticks = FuelUtil.burnTicks(fuel);
			if (ticks <= 0) {
				status = ST_NO_FUEL;
				animate(level, pos, 0, 0);
				return;
			}
			burnSpeed = FuelUtil.speedPercent(fuel);
			fuel.shrink(1);
			if (fuel.isEmpty()) {
				inventory.setItem(FUEL, ItemStack.EMPTY);
			}
			burnTime = ticks;
			burnTotal = ticks;
			setChanged();
		}
		if (!bufferHasRoom(target, task.count())) {
			status = ST_OUT_FULL;
			animate(level, pos, 0, 0);
			return;
		}
		burnTime--;
		working = true;
		status = ST_WORKING;
		// keep its own chunk loaded while it works (same trick as the drills)
		if (--ticketTimer <= 0) {
			ticketTimer = 10;
			ChunkKeeper.keep(level, forced, pos, 0);
			level.getChunkSource().addTicketWithRadius(TicketType.ENDER_PEARL, new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4), 2);
		}
		int toolPct = 1000;
		for (int p : task.phases()) {
			toolPct = Math.min(toolPct, GeneratorTasks.toolSpeed(inventory.getItem(p)));
		}
		required = Math.max(20, task.baseTicks() * 10000 / (Math.max(30, burnSpeed) * Math.max(50, toolPct)));
		progress++;
		int phases = task.phases().length;
		int phase = Math.min(phases - 1, progress * phases / required);
		animate(level, pos, task.phases()[phase], (progress / 5) % 4);

		if (progress >= required) {
			DrillBlockEntity.insert(inventory, OUT_BASE, SIZE, new ItemStack(target, task.count()));
			for (int p : task.phases()) {
				damageTool(p);
			}
			progress = 0;
			deliver(level, pos);
			setChanged();
		}
	}

	private void damageTool(int slot) {
		ItemStack tool = inventory.getItem(slot);
		if (tool.isDamageableItem()) {
			tool.setDamageValue(tool.getDamageValue() + 1);
			if (tool.getDamageValue() >= tool.getMaxDamage()) {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
	}

	/** The "crafting animation": the robot swings the tool it is using (the model changes with the block state). */
	private void animate(ServerLevel level, BlockPos pos, int tool, int frame) {
		BlockState s = getBlockState();
		if (s.getBlock() instanceof GeneratorBlock
				&& (s.getValue(GeneratorBlock.TOOL) != tool || s.getValue(GeneratorBlock.FRAME) != frame)) {
			level.setBlock(pos, s.setValue(GeneratorBlock.TOOL, tool).setValue(GeneratorBlock.FRAME, frame), 2);
		}
	}

	// ------------------------------------------------------------ output

	private int bufferCount(Item item) {
		int n = 0;
		for (int i = OUT_BASE; i < SIZE; i++) {
			if (inventory.getItem(i).is(item)) {
				n += inventory.getItem(i).getCount();
			}
		}
		return n;
	}

	private boolean bufferHasRoom(Item item, int count) {
		int room = 0;
		int max = new ItemStack(item).getMaxStackSize();
		for (int i = OUT_BASE; i < SIZE; i++) {
			ItemStack s = inventory.getItem(i);
			if (s.isEmpty()) {
				room += max;
			} else if (s.is(item)) {
				room += max - s.getCount();
			}
		}
		return room >= count;
	}

	/** Items go to the linked Bridge Builder (and its chests) first, then into any chest next to the robot. */
	private void deliver(ServerLevel level, BlockPos pos) {
		DrillBlockEntity builder = builder(level);
		for (int i = OUT_BASE; i < SIZE; i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			ItemStack rest = stack.copy();
			if (builder != null) {
				rest = builder.receive(level, rest);
			}
			if (!rest.isEmpty()) {
				for (Direction d : Direction.values()) {
					if (level.getBlockEntity(pos.relative(d)) instanceof Container c) {
						rest = DrillBlockEntity.insertAll(c, rest);
						if (rest.isEmpty()) {
							break;
						}
					}
				}
			}
			inventory.setItem(i, rest.isEmpty() ? ItemStack.EMPTY : rest);
		}
	}

	// ------------------------------------------------------------ menu / saving

	public ContainerData data() {
		return new ContainerData() {
			@Override
			public int get(int i) {
				return switch (i) {
					case 0 -> enabled ? 1 : 0;
					case 1 -> burnTotal > 0 ? burnTime * 100 / burnTotal : 0;
					case 2 -> status;
					case 3 -> required > 0 ? progress * 100 / required : 0;
					case 4 -> itemIndex;
					case 5 -> styleCache;
					case 6 -> builderPos != null ? 1 : 0;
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
		return new GeneratorMenu(containerId, playerInventory, inventory, data(), this);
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
		data.store("enabled", Codec.BOOL, enabled);
		data.store("burn_time", Codec.INT, burnTime);
		data.store("burn_total", Codec.INT, burnTotal);
		data.store("burn_speed", Codec.INT, burnSpeed);
		data.store("style_cache", Codec.INT, styleCache);
		data.store("forced", Codec.LONG.listOf(), new ArrayList<>(forced));
		if (builderPos != null) {
			data.store("builder", BlockPos.CODEC, builderPos);
		}
	}

	@Override
	public void loadAdditional(ValueInput data) {
		super.loadAdditional(data);
		List<ItemStack> list = data.read("items", ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
		for (int i = 0; i < SIZE; i++) {
			inventory.setItem(i, i < list.size() ? list.get(i) : ItemStack.EMPTY);
		}
		enabled = data.read("enabled", Codec.BOOL).orElse(false);
		burnTime = data.read("burn_time", Codec.INT).orElse(0);
		burnTotal = data.read("burn_total", Codec.INT).orElse(0);
		burnSpeed = data.read("burn_speed", Codec.INT).orElse(100);
		styleCache = data.read("style_cache", Codec.INT).orElse(0);
		forced = new java.util.HashSet<>(data.read("forced", Codec.LONG.listOf()).orElse(List.of()));
		builderPos = data.read("builder", BlockPos.CODEC).orElse(null);
	}
}
