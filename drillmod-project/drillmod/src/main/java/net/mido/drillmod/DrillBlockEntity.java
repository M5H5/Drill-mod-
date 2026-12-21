package net.mido.drillmod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import org.slf4j.Logger;

public class DrillBlockEntity extends BlockEntity implements ExtendedMenuProvider<BlockPos> {
	private static final Logger LOGGER = LogUtils.getLogger();

	public static final int STORAGE = 27;
	public static final int FUEL_SLOT = 27;
	public static final int ORE_BASE = 28;   // 5 reserved ore slots: 28..32
	public static final int ORE_SLOTS = 5;
	public static final int WATER_SLOT = 33;  // Smart Drill: Heart of the Sea
	public static final int LAVA_SLOT = 34;   // Smart Drill: Magma Cream / Lava Bucket
	public static final int BOOK_BASE = 35;   // Smart Drill: 9 slots for enchanted books
	public static final int BOOK_SLOTS = 9;
	public static final int SIZE = 44;
	public static final int MAX_CHESTS = 256;   // effectively unlimited

	public static final int MODE_IDLE = 0, MODE_WORK = 1, MODE_RETURN = 2;
	public static final int ST_OK = 0, ST_NO_FUEL = 1, ST_FULL = 2, ST_LAVA = 3, ST_BLOCKED = 4,
			ST_NEEDS_BLOCKS = 5, ST_STOPPED = 6, ST_ARRIVED = 7, ST_WATER = 8, ST_LOOP = 9, ST_LOADING = 10;

	private static final int SCAN_RADIUS = 64;
	private static final Set<Item> FILLER = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE,
			Items.DEEPSLATE, Items.DIRT, Items.NETHERRACK, Items.ANDESITE, Items.DIORITE, Items.GRANITE,
			Items.TUFF, Items.BLACKSTONE);

	/** Shared with the block entity this drill moves into, so open screens keep working. */
	public SimpleContainer inventory = new SimpleContainer(SIZE);
	public int burnTime;
	public int burnTotal;
	public int burnSpeed = 100;     // % speed of the fuel that is burning right now
	public int mode = MODE_IDLE;     // never starts by itself: press Start
	public int status = ST_OK;
	public int cooldown;
	public int oreMask;
	public int[] oreSlot = {-1, -1, -1, -1, -1};
	public boolean botMode;         // "Auto mine bot"
	public UUID owner;               // who placed it (gets problem messages)
	public boolean blockLimit = true; // keep only ~10 stacks of building blocks per chest
	public boolean dropJunk;         // false = junk vanishes, true = junk drops on the ground
	public boolean saveMode;         // Bridge Builder: use fewer blocks
	public List<BlockPos> generators = new ArrayList<>();   // linked Generator robots (as many as you like)
	public int lastTorchStep = -100;
	public long[] recent = new long[24];
	public int recentCount;
	public boolean noFuelNotified;
	public int bridgeClimb;
	public int loadWait;             // steps spent waiting for chunks ahead to load
	private ServerLevel workLevel;
	public BlockPos origin;
	public Direction originFacing = Direction.NORTH;
	public List<BlockPos> linkedChests = new ArrayList<>();
	public boolean useLinked = true;
	public BlockPos target;
	public Set<BlockPos> ignoredTargets = new HashSet<>();   // ores it could not reach

	// ore scanning (spread over many ticks so it never lags)
	public boolean scanning;
	public int scanDy;
	public BlockPos scanOrigin;
	public BlockPos scanBest;
	public long scanBestDist;
	public int scanRest;

	// staircase / spiral when digging up or down
	public int stairPhase;           // 0 = next move is sideways, 1 = next move is up/down
	public Direction spiralDir = Direction.NORTH;
	public int spiralCount;

	public int ticketTimer;
	public int effLevel;             // Efficiency from the books (faster)
	public int unbLevel;             // Unbreaking from the books (fuel lasts longer)
	public Set<Long> forced = new HashSet<>();   // chunks this machine keeps loaded
	public int style;                // Bridge Builder: which bridge look (BridgeStyle index)
	public int bridgeSteps;
	public int bridgeWidth;          // 0 = 3 wide, 1 = 5 wide, 2 = 7 wide
	public boolean moved;
	public DrillBlockEntity movedTo;
	public boolean dropHandled;

	public DrillBlockEntity(BlockPos pos, BlockState state) {
		super(DrillMod.DRILL_BE, pos, state);
	}

	/** Highest level of an enchantment found on the books in the book slots. */
	public int enchantLevel(ResourceKey<Enchantment> key) {
		int best = 0;
		for (int i = 0; i < BOOK_SLOTS; i++) {
			ItemEnchantments stored = inventory.getItem(BOOK_BASE + i).get(DataComponents.STORED_ENCHANTMENTS);
			if (stored == null) {
				continue;
			}
			for (Holder<Enchantment> h : stored.keySet()) {
				if (h.is(key)) {
					best = Math.max(best, stored.getLevel(h));
				}
			}
		}
		return best;
	}

	private void refreshEnchants() {
		effLevel = isSmart() ? enchantLevel(Enchantments.EFFICIENCY) : 0;
		unbLevel = isSmart() ? enchantLevel(Enchantments.UNBREAKING) : 0;
	}

	/** The pickaxe the drill "mines with": a diamond pickaxe carrying every enchantment from its books (Silk Touch, Fortune...). */
	private ItemStack miningTool() {
		ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
		if (!isSmart()) {
			return tool;
		}
		java.util.Map<Holder<Enchantment>, Integer> best = new java.util.HashMap<>();
		for (int i = 0; i < BOOK_SLOTS; i++) {
			ItemEnchantments stored = inventory.getItem(BOOK_BASE + i).get(DataComponents.STORED_ENCHANTMENTS);
			if (stored == null) {
				continue;
			}
			for (Holder<Enchantment> h : stored.keySet()) {
				best.merge(h, stored.getLevel(h), Math::max);
			}
		}
		for (java.util.Map.Entry<Holder<Enchantment>, Integer> e : best.entrySet()) {
			tool.enchant(e.getKey(), e.getValue());
		}
		return tool;
	}

	/** The item that lets the Smart Drill walk through water. */
	public static boolean isWaterItem(ItemStack s) {
		return s.is(Items.HEART_OF_THE_SEA);
	}

	/** The items that let the Smart Drill walk through lava. */
	public static boolean isLavaItem(ItemStack s) {
		return s.is(Items.MAGMA_CREAM) || s.is(Items.LAVA_BUCKET);
	}

	private boolean walksWater() {
		return isWaterItem(inventory.getItem(WATER_SLOT));
	}

	private boolean walksLava() {
		return isLavaItem(inventory.getItem(LAVA_SLOT));
	}

	/** How many water/lava cells around the next slice still need a real block (the rest are handled by the magic items). */
	private int plugsNeedingBlocks(ServerLevel level, List<BlockPos> plugs) {
		int n = 0;
		for (BlockPos c : plugs) {
			boolean lava = level.getFluidState(c).is(FluidTags.LAVA);
			if (lava ? !walksLava() : !walksWater()) {
				n++;
			}
		}
		return n;
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		if (!forced.isEmpty() && level instanceof ServerLevel serverLevel) {
			try {
				ChunkKeeper.release(serverLevel, forced);
			} catch (RuntimeException ignored) {
				// shutting down: nothing to do
			}
		}
	}

	public boolean isBridge() {
		return getBlockState().getBlock() instanceof DrillBlock d && d.bridge;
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
		scanning = false;
		setChanged();
	}

	public void returnToOrigin() {
		if (origin == null) {
			return;
		}
		mode = MODE_RETURN;
		status = ST_OK;
		target = null;
		scanning = false;
		cooldown = 0;
		setChanged();
	}

	/** Select / unselect an ore. Each selected ore gets its own reserved slot (max 5). */
	public void toggleOre(int ore) {
		for (int k = 0; k < ORE_SLOTS; k++) {
			if (oreSlot[k] == ore) {
				oreSlot[k] = -1;
				recomputeOreMask();
				return;
			}
		}
		int pick = -1;
		for (int k = 0; k < ORE_SLOTS; k++) {
			if (oreSlot[k] == -1) {
				if (inventory.getItem(ORE_BASE + k).isEmpty()) {
					pick = k;
					break;
				}
				if (pick == -1) {
					pick = k;
				}
			}
		}
		if (pick >= 0) {
			oreSlot[pick] = ore;
		}
		recomputeOreMask();
	}

	private void recomputeOreMask() {
		oreMask = 0;
		for (int k = 0; k < ORE_SLOTS; k++) {
			if (oreSlot[k] >= 0) {
				oreMask |= 1 << oreSlot[k];
			}
		}
		target = null;
		scanning = false;
		scanRest = 0;
		setChanged();
	}

	private int packSlots(int from, int to) {
		int v = 0;
		for (int k = from; k < to; k++) {
			v |= ((oreSlot[k] + 1) & 15) << (4 * (k - from));
		}
		return v;
	}

	/** What each ore drops (no silk touch). */
	private static boolean dropsOf(int ore, Item item) {
		if (ore >= 0 && ore < DrillMod.ORES.size() && item instanceof BlockItem bi
				&& DrillMod.ORES.get(ore).test().test(bi.getBlock().defaultBlockState())) {
			return true;   // Silk Touch: the ore block itself
		}
		return switch (ore) {
			case 0 -> item == Items.COAL;
			case 1 -> item == Items.RAW_IRON;
			case 2 -> item == Items.RAW_COPPER;
			case 3 -> item == Items.RAW_GOLD || item == Items.GOLD_NUGGET;
			case 4 -> item == Items.REDSTONE;
			case 5 -> item == Items.LAPIS_LAZULI;
			case 6 -> item == Items.DIAMOND;
			case 7 -> item == Items.EMERALD;
			case 8 -> item == Items.QUARTZ;
			case 9 -> item == Items.ANCIENT_DEBRIS;
			default -> false;
		};
	}

	/** Things a player put there on purpose: never broken (chests, furnaces..., torches, lanterns). */
	private static boolean isProtected(BlockState s) {
		return s.hasBlockEntity() || isTorch(s) || s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN);
	}

	private static boolean isTorch(BlockState s) {
		return s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_TORCH)
				|| s.is(Blocks.SOUL_WALL_TORCH) || s.is(Blocks.REDSTONE_TORCH) || s.is(Blocks.REDSTONE_WALL_TORCH);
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
					case 4 -> b.linkedChests.isEmpty() ? 0 : 1;
					case 5 -> b.useLinked ? 1 : 0;
					case 6 -> b.isSmart() ? 1 : 0;
					case 7 -> b.getBlockState().getValue(DrillBlock.FACING).get3DDataValue();
					case 8 -> b.packSlots(0, 3);
					case 9 -> b.packSlots(3, 5);
					case 10 -> b.botMode ? 1 : 0;
					case 11 -> b.style;
					case 12 -> b.bridgeWidth;
					case 13 -> (b.blockLimit ? 1 : 0) | (b.dropJunk ? 2 : 0) | (b.saveMode ? 4 : 0);
					default -> 0;
				};
			}

			@Override
			public void set(int i, int value) {
			}

			@Override
			public int getCount() {
				return 14;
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
		data.store("burn_speed", Codec.INT, burnSpeed);
		data.store("mode", Codec.INT, mode);
		data.store("status", Codec.INT, status);
		data.store("use_linked", Codec.BOOL, useLinked);
		data.store("bot_mode", Codec.BOOL, botMode);
		data.store("style", Codec.INT, style);
		data.store("bridge_width", Codec.INT, bridgeWidth);
		data.store("block_limit", Codec.BOOL, blockLimit);
		data.store("drop_junk", Codec.BOOL, dropJunk);
		data.store("save_mode", Codec.BOOL, saveMode);
		data.store("forced", Codec.LONG.listOf(), new ArrayList<>(forced));
		data.store("generators", BlockPos.CODEC.listOf(), generators);
		if (owner != null) {
			data.store("owner", Codec.STRING, owner.toString());
		}
		List<Integer> slots = new ArrayList<>();
		for (int k = 0; k < ORE_SLOTS; k++) {
			slots.add(oreSlot[k]);
		}
		data.store("ore_slots", Codec.INT.listOf(), slots);
		data.store("origin_facing", Codec.INT, originFacing.get3DDataValue());
		if (origin != null) {
			data.store("origin", BlockPos.CODEC, origin);
		}
		data.store("linked_chests", BlockPos.CODEC.listOf(), linkedChests);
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
		burnSpeed = data.read("burn_speed", Codec.INT).orElse(100);
		mode = data.read("mode", Codec.INT).orElse(MODE_IDLE);
		status = data.read("status", Codec.INT).orElse(ST_OK);
		useLinked = data.read("use_linked", Codec.BOOL).orElse(true);
		botMode = data.read("bot_mode", Codec.BOOL).orElse(false);
		style = data.read("style", Codec.INT).orElse(0);
		bridgeWidth = data.read("bridge_width", Codec.INT).orElse(0);
		blockLimit = data.read("block_limit", Codec.BOOL).orElse(true);
		dropJunk = data.read("drop_junk", Codec.BOOL).orElse(false);
		saveMode = data.read("save_mode", Codec.BOOL).orElse(false);
		forced = new HashSet<>(data.read("forced", Codec.LONG.listOf()).orElse(List.of()));
		generators = new ArrayList<>(data.read("generators", BlockPos.CODEC.listOf()).orElse(List.of()));
		data.read("generator", BlockPos.CODEC).ifPresent(p -> {
			if (!generators.contains(p)) {
				generators.add(p);
			}
		});
		owner = data.read("owner", Codec.STRING).map(UUID::fromString).orElse(null);
		List<Integer> slots = data.read("ore_slots", Codec.INT.listOf()).orElse(List.of());
		oreMask = 0;
		for (int k = 0; k < ORE_SLOTS; k++) {
			oreSlot[k] = k < slots.size() ? slots.get(k) : -1;
			if (oreSlot[k] >= 0) {
				oreMask |= 1 << oreSlot[k];
			}
		}
		originFacing = Direction.from3DDataValue(data.read("origin_facing", Codec.INT).orElse(2));
		origin = data.read("origin", BlockPos.CODEC).orElse(null);
		linkedChests = new ArrayList<>(data.read("linked_chests", BlockPos.CODEC.listOf()).orElse(List.of()));
		data.read("linked_chest", BlockPos.CODEC).ifPresent(p -> {
			if (!linkedChests.contains(p)) {
				linkedChests.add(p);
			}
		});
	}

	private void copyFrom(DrillBlockEntity o) {
		inventory = o.inventory;
		burnTime = o.burnTime;
		burnTotal = o.burnTotal;
		burnSpeed = o.burnSpeed;
		mode = o.mode;
		status = o.status;
		cooldown = o.cooldown;
		oreMask = o.oreMask;
		oreSlot = o.oreSlot;
		botMode = o.botMode;
		origin = o.origin;
		originFacing = o.originFacing;
		linkedChests = o.linkedChests;
		useLinked = o.useLinked;
		target = o.target;
		ignoredTargets = o.ignoredTargets;
		scanning = o.scanning;
		scanDy = o.scanDy;
		scanOrigin = o.scanOrigin;
		scanBest = o.scanBest;
		scanBestDist = o.scanBestDist;
		scanRest = o.scanRest;
		stairPhase = o.stairPhase;
		spiralDir = o.spiralDir;
		spiralCount = o.spiralCount;
		ticketTimer = o.ticketTimer;
		effLevel = o.effLevel;
		unbLevel = o.unbLevel;
		style = o.style;
		bridgeSteps = o.bridgeSteps;
		bridgeWidth = o.bridgeWidth;
		blockLimit = o.blockLimit;
		dropJunk = o.dropJunk;
		saveMode = o.saveMode;
		generators = o.generators;
		lastTorchStep = o.lastTorchStep;
		owner = o.owner;
		recent = o.recent;
		recentCount = o.recentCount;
		noFuelNotified = o.noFuelNotified;
		bridgeClimb = o.bridgeClimb;
		loadWait = o.loadWait;
		dropHandled = false;
	}

	// ------------------------------------------------------------ ticking

	public static void serverTick(Level level, BlockPos pos, BlockState state, DrillBlockEntity be) {
		if (!(level instanceof ServerLevel serverLevel) || be.moved) {
			return;
		}
		if (be.mode == MODE_IDLE) {
			if (!be.forced.isEmpty()) {
				ChunkKeeper.release(serverLevel, be.forced);
			}
			return;
		}
		be.workLevel = serverLevel;
		if (be.burnTime <= 0) {
			be.pullFuelFromChests(serverLevel);
			ItemStack fuel = be.inventory.getItem(FUEL_SLOT);
			int ticks = FuelUtil.burnTicks(fuel);
			if (ticks > 0) {
				be.burnSpeed = FuelUtil.speedPercent(fuel);
				be.noFuelNotified = false;
				fuel.shrink(1);
				if (fuel.isEmpty()) {
					be.inventory.setItem(FUEL_SLOT, ItemStack.EMPTY);
				}
				be.burnTime = ticks;
				be.burnTotal = ticks;
				be.setChanged();
			} else {
				be.status = ST_NO_FUEL;
				if (!be.forced.isEmpty()) {
					ChunkKeeper.release(serverLevel, be.forced);
				}
				if (!be.noFuelNotified) {
					be.noFuelNotified = true;
					be.notifyOwner("no fuel");
				}
				return;
			}
		}
		if (be.unbLevel <= 0 || serverLevel.getRandom().nextInt(be.unbLevel + 1) == 0) {
			be.burnTime--;   // Unbreaking books: the fuel burns slower
		}
		if (be.status == ST_NO_FUEL) {
			be.status = ST_OK;
		}
		// Keep the area around the drill loaded while it works (same trick as an ender pearl),
		// so you don't have to stand next to it.
		if (--be.ticketTimer <= 0) {
			be.ticketTimer = 10;
			ChunkKeeper.keep(serverLevel, be.forced, pos, 1);
			be.refreshEnchants();
			serverLevel.getChunkSource().addTicketWithRadius(TicketType.ENDER_PEARL, new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4), 2);
		}
		if (be.scanning) {
			be.scanTick(serverLevel);
		}
		if (--be.cooldown > 0) {
			return;
		}
		// Coal = normal speed. Better fuel is a bit faster, worse fuel is slower.
		int base = be.isSmart() ? 10 : 14;
		int speed = be.burnSpeed * (100 + 15 * be.effLevel) / 100;   // Efficiency books: +15% per level
		be.cooldown = Math.max(3, base * 100 / Math.max(30, speed));
		be.step(serverLevel, pos, state);
	}

	/** Fuel slot empty? Take one coal / charcoal / coal block / blaze rod / kelp block from the linked chests. */
	private void pullFuelFromChests(ServerLevel level) {
		if (!inventory.getItem(FUEL_SLOT).isEmpty()) {
			return;
		}
		for (LinkedChestBlockEntity chest : chests(level)) {
			for (int i = 0; i < LinkedChestBlockEntity.SIZE; i++) {
				ItemStack s = chest.inventory.getItem(i);
				if (!s.isEmpty() && FuelUtil.isChestFuel(s)) {
					inventory.setItem(FUEL_SLOT, s.split(1));
					if (s.isEmpty()) {
						chest.inventory.setItem(i, ItemStack.EMPTY);
					}
					return;
				}
			}
		}
	}

	private void stopWith(int why) {
		mode = MODE_IDLE;
		status = why;
		scanning = false;
		setChanged();
		if (why != ST_STOPPED && why != ST_ARRIVED) {
			notifyOwner(reasonText(why));
		}
	}

	private static String reasonText(int why) {
		return switch (why) {
			case ST_FULL -> "inventory full";
			case ST_LAVA -> "lava ahead";
			case ST_WATER -> "water ahead";
			case ST_BLOCKED -> "path blocked";
			case ST_NEEDS_BLOCKS -> "needs more building blocks";
			case ST_LOOP -> "stuck in a loop (going back and forth)";
			case ST_NO_FUEL -> "no fuel";
			default -> "stopped";
		};
	}

	/** Problem log: chat message to whoever placed it (if online) + the server log. */
	private void notifyOwner(String reason) {
		BlockPos p = worldPosition;
		String name = getBlockState().getBlock().getName().getString();
		LOGGER.warn("[DrillMod] {} at {} {} {} stopped: {}", name, p.getX(), p.getY(), p.getZ(), reason);
		if (owner != null && workLevel != null && workLevel.getServer() != null) {
			ServerPlayer player = workLevel.getServer().getPlayerList().getPlayer(owner);
			if (player != null) {
				player.sendSystemMessage(Component.literal("[Drill Mod] " + name + " at " + p.getX() + ", " + p.getY() + ", " + p.getZ()
						+ " stopped: " + reason));
			}
		}
	}

	private void recordPos(BlockPos p) {
		recent[recentCount % recent.length] = p.asLong();
		recentCount++;
	}

	/** True when the last 24 moves only visited a handful of positions (going back and forth). */
	private boolean isLooping() {
		if (recentCount < recent.length) {
			return false;
		}
		Set<Long> unique = new HashSet<>();
		for (long v : recent) {
			unique.add(v);
		}
		return unique.size() <= 4;
	}

	private void step(ServerLevel level, BlockPos pos, BlockState state) {
		Direction facing = state.getValue(DrillBlock.FACING);
		boolean smart = isSmart();

		if (isBridge()) {
			bridgeStep(level, pos, state);
			return;
		}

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

		// Auto mine bot: find the nearest selected ore, however far away.
		if (smart && botMode && oreMask != 0 && mode == MODE_WORK) {
			if (target != null && !(level.hasChunkAt(target) && matchesSelectedOre(level.getBlockState(target)))) {
				target = null;
			}
			if (target == null) {
				if (scanning) {
					return; // wait for the scan
				}
				if (scanRest > 0) {
					scanRest--; // nothing found nearby: keep digging forward for a while, then scan again
				} else {
					startScan(pos);
					return;
				}
			}
		}

		Direction chosen = null;
		Direction sealChoice = null;
		Direction throughChoice = null;
		boolean sealNow = false;
		boolean loading = false;
		int failure = ST_BLOCKED;
		for (Direction d : candidateDirections(pos, facing)) {
			int result = check(level, pos, d);
			if (result == ST_LOADING) {
				loading = true;
			}
			if (result != ST_OK) {
				failure = result;
				continue;
			}
			if (!smart) {
				// the plain drill is cautious: it stops at lava or water
				List<BlockPos> fluids = fluidCells(level, pos, d, true);
				if (fluids.isEmpty()) {
					chosen = d;
					break;
				}
				failure = anyLava(level, fluids) ? ST_LAVA : ST_WATER;
				continue;
			}
			List<BlockPos> plugs = fluidCells(level, pos, d, false);
			int needs = plugsNeedingBlocks(level, plugs);
			if (needs == 0) {
				chosen = d;
				sealNow = !plugs.isEmpty();   // the Heart of the Sea / lava item keeps it dry: no blocks needed
				break;
			}
			if (sealChoice == null && countFiller(level) >= needs) {
				sealChoice = d;
			} else if (sealChoice == null) {
				failure = ST_NEEDS_BLOCKS;
				if (throughChoice == null) {
					throughChoice = d; // no blocks to seal with: if nothing else works, go straight through
				}
			}
		}
		if (chosen == null) {
			chosen = sealChoice;
			if (chosen != null) {
				sealFluids(level, pos, chosen); // wall off lava/water with the drill's own blocks
			}
		}
		if (chosen != null && sealNow) {
			sealFluids(level, pos, chosen);
		}
		if (chosen == null && throughChoice != null) {
			chosen = throughChoice;
		}
		if (chosen == null && loading && loadWait < 400) {
			loadWait++; // the chunk ahead is still loading: wait, do not give up
			return;
		}
		if (chosen != null) {
			loadWait = 0;
		}
		if (failure == ST_LOADING) {
			failure = ST_BLOCKED;
		}
		if (chosen == null) {
			if (smart && botMode && mode == MODE_WORK && target != null && failure == ST_BLOCKED) {
				// This ore can't be reached (bedrock, a chest in the way...). Forget it and hunt another one.
				if (ignoredTargets.size() > 200) {
					ignoredTargets.clear();
				}
				ignoredTargets.add(target);
				target = null;
				return;
			}
			stopWith(failure);
			return;
		}
		if (smart && chosen.getAxis().isHorizontal() && chosen != throughChoice && !ensureFloor(level, pos, chosen)) {
			stopWith(ST_NEEDS_BLOCKS);
			return;
		}
		placeTorchBehind(level, pos, chosen, 1);
		if (smart) {
			stairPhase = chosen.getAxis() == Direction.Axis.Y ? 0 : 1;
		}
		mineSlice(level, pos, chosen);
		moveInto(level, pos, state, chosen);
	}

	// ------------------------------------------------------------ choosing where to go

	private List<Direction> candidateDirections(BlockPos pos, Direction facing) {
		List<Direction> list = baseCandidates(pos, facing);
		if (isSmart() && (botMode || mode == MODE_RETURN)) {
			// Escape routes: if the preferred way is blocked, try sideways/up instead of giving up.
			for (Direction d : new Direction[] {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
				if (!list.contains(d)) {
					list.add(d);
				}
			}
		}
		return list;
	}

	private List<Direction> baseCandidates(BlockPos pos, Direction facing) {
		List<Direction> list = new ArrayList<>();
		if (!isSmart()) {
			list.add(facing);
			return list;
		}
		Vec3i delta = null;
		if (mode == MODE_RETURN && origin != null) {
			delta = origin.subtract(pos);
		} else if (botMode && oreMask != 0 && target != null) {
			delta = target.subtract(pos);
		}
		if (delta == null) {
			list.add(facing);
			return list;
		}
		addDirectionsToward(list, delta);
		if (list.isEmpty()) {
			list.add(facing);
			return list;
		}
		Direction first = list.get(0);
		if (first.getAxis() == Direction.Axis.Y) {
			// Going up or down: dig a staircase (one step sideways, one step down), spiralling
			// when the target is straight below, so you can always walk in and out.
			Direction horizontal = stairHorizontal(delta, stairPhase == 0);
			List<Direction> staged = new ArrayList<>();
			if (stairPhase == 0) {
				staged.add(horizontal);
				staged.add(first);
			} else {
				staged.add(first);
				staged.add(horizontal);
			}
			for (Direction d : list) {
				if (!staged.contains(d)) {
					staged.add(d);
				}
			}
			return staged;
		}
		if (!list.contains(facing)) {
			list.add(facing);
		}
		return list;
	}

	private Direction stairHorizontal(Vec3i delta, boolean advance) {
		int ax = Math.abs(delta.getX());
		int az = Math.abs(delta.getZ());
		if (ax == 0 && az == 0) {
			if (!spiralDir.getAxis().isHorizontal()) {
				spiralDir = Direction.NORTH;
			}
			Direction d = spiralDir;
			if (advance) {
				spiralCount++;
				if (spiralCount % 2 == 0) {
					spiralDir = spiralDir.getClockWise();
				}
			}
			return d;
		}
		if (ax >= az) {
			return delta.getX() > 0 ? Direction.EAST : Direction.WEST;
		}
		return delta.getZ() > 0 ? Direction.SOUTH : Direction.NORTH;
	}

	/** Adds the axes with a non-zero distance, the longest first (up/down counts double so it starts descending early). */
	private static void addDirectionsToward(List<Direction> list, Vec3i delta) {
		List<Direction> options = new ArrayList<>();
		if (delta.getX() != 0) options.add(delta.getX() > 0 ? Direction.EAST : Direction.WEST);
		if (delta.getY() != 0) options.add(delta.getY() > 0 ? Direction.UP : Direction.DOWN);
		if (delta.getZ() != 0) options.add(delta.getZ() > 0 ? Direction.SOUTH : Direction.NORTH);
		options.sort((a, b) -> weight(delta, b) - weight(delta, a));
		list.addAll(options);
	}

	private static int weight(Vec3i v, Direction d) {
		return switch (d.getAxis()) {
			case X -> Math.abs(v.getX());
			case Y -> Math.abs(v.getY()) * 2;
			case Z -> Math.abs(v.getZ());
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

	// ------------------------------------------------------------ ore scanning (many ticks, no lag)

	private void startScan(BlockPos pos) {
		scanning = true;
		scanDy = 0;
		scanOrigin = pos;
		scanBest = null;
		scanBestDist = Long.MAX_VALUE;
	}

	/** Scans two layers (above and below) per tick, nearest layers first, and stops as soon as nothing closer can exist. */
	private void scanTick(ServerLevel level) {
		if (scanOrigin == null) {
			scanning = false;
			return;
		}
		int oy = scanOrigin.getY();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int sign = 1; sign >= -1; sign -= 2) {
			if (scanDy == 0 && sign == -1) {
				break;
			}
			int y = oy + sign * scanDy;
			int worldMin = level.dimensionType().minY();
			int worldMax = worldMin + level.dimensionType().height();
			if (level.isOutsideBuildHeight(y) || y < worldMin + 6 || y > worldMax - 7) {
				continue;
			}
			for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
				for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
					m.set(scanOrigin.getX() + dx, y, scanOrigin.getZ() + dz);
					if (!level.hasChunkAt(m)) {
						continue;
					}
					long dist = (long) dx * dx + (long) scanDy * scanDy + (long) dz * dz;
					if (dist < scanBestDist && !ignoredTargets.contains(m) && matchesSelectedOre(level.getBlockState(m))) {
						scanBestDist = dist;
						scanBest = m.immutable();
					}
				}
			}
		}
		boolean done = scanDy >= SCAN_RADIUS;
		if (scanBest != null && scanBestDist <= (long) (scanDy + 1) * (scanDy + 1)) {
			done = true;
		}
		scanDy++;
		if (done) {
			scanning = false;
			target = scanBest;
			if (scanBest == null) {
				scanRest = 40;
			}
			setChanged();
		}
	}

	// ------------------------------------------------------------ geometry & safety

	private static List<BlockPos> plane(BlockPos center, Direction dir, int half) {
		return plane(center, dir, half, half);
	}

	/** halfU = up/down reach, halfV = sideways reach (for horizontal digging). */
	private static List<BlockPos> plane(BlockPos center, Direction dir, int halfU, int halfV) {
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
		for (int a = -halfU; a <= halfU; a++) {
			for (int b = -halfV; b <= halfV; b++) {
				cells.add(center.relative(u, a).relative(v, b));
			}
		}
		return cells;
	}

	/** Can we dig into this slice at all? (unloaded chunk, world edge, unbreakable block, block with inventory, torch in the way) */
	private int check(ServerLevel level, BlockPos pos, Direction dir) {
		BlockPos front = pos.relative(dir);
		List<BlockPos> region = new ArrayList<>(plane(front, dir, 2));
		region.addAll(plane(front.relative(dir), dir, 1));
		for (BlockPos c : region) {
			if (level.isOutsideBuildHeight(c)) {
				return ST_BLOCKED;
			}
			if (!level.hasChunkAt(c)) {
				return ST_LOADING;
			}
		}
		if (nearWorldEdge(level, front)) {
			return ST_BLOCKED; // bedrock layers: can't be dug
		}
		if (isTorch(level.getBlockState(front))) {
			return ST_BLOCKED; // never break a torch that is in the way
		}
		for (BlockPos c : plane(front, dir, 1)) {
			BlockState s = level.getBlockState(c);
			if (s.isAir()) {
				continue;
			}
			if (s.getDestroySpeed(level, c) < 0) {
				return ST_BLOCKED;
			}
			if (isProtected(s) && c.equals(front)) {
				return ST_BLOCKED; // a chest etc. right in the way: go around it (it is never broken)
			}
		}
		return ST_OK;
	}

	/** Keep clear of the bedrock layers at the bottom/top of the world. */
	private static boolean nearWorldEdge(ServerLevel level, BlockPos c) {
		int minY = level.dimensionType().minY();
		int maxY = minY + level.dimensionType().height();
		return c.getY() - 2 < minY + 5 || c.getY() + 2 > maxY - 6;
	}

	/** Cells containing water or lava around the slice. Without includeSlice: only the walls/ceiling/floor and the cells ahead. */
	private List<BlockPos> fluidCells(ServerLevel level, BlockPos pos, Direction dir, boolean includeSlice) {
		BlockPos front = pos.relative(dir);
		Set<BlockPos> slice = new HashSet<>(plane(front, dir, 1));
		List<BlockPos> region = new ArrayList<>(plane(front, dir, 2));
		region.addAll(plane(front.relative(dir), dir, 1));
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos c : region) {
			if (!includeSlice && slice.contains(c)) {
				continue;
			}
			if (!level.getFluidState(c).isEmpty()) {
				out.add(c);
			}
		}
		return out;
	}

	private static boolean anyLava(ServerLevel level, List<BlockPos> cells) {
		for (BlockPos c : cells) {
			if (level.getFluidState(c).is(FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	/** Replace lava/water around the next slice with solid blocks so nothing can flow into the tunnel. */
	private void sealFluids(ServerLevel level, BlockPos pos, Direction dir) {
		for (BlockPos c : fluidCells(level, pos, dir, false)) {
			boolean lava = level.getFluidState(c).is(FluidTags.LAVA);
			if (lava ? walksLava() : walksWater()) {
				// magic: a block of conjured glass holds the water/lava back, no blocks used
				level.setBlock(c, Blocks.GLASS.defaultBlockState(), 3);
				continue;
			}
			Block filler = takeFiller(level);
			if (filler == null) {
				return;
			}
			level.setBlock(c, filler.defaultBlockState(), 3);
		}
	}

	// ------------------------------------------------------------ digging, bridging, moving

	private void mineSlice(ServerLevel level, BlockPos pos, Direction dir) {
		mineSlice(level, pos, dir, 1);
	}

	private void mineSlice(ServerLevel level, BlockPos pos, Direction dir, int hw) {
		ItemStack tool = miningTool();
		for (BlockPos c : plane(pos.relative(dir), dir, 1, hw)) {
			BlockState s = level.getBlockState(c);
			if (isProtected(s)) {
				continue; // never break chests, torches and other things a player placed
			}
			if (s.getBlock() instanceof LiquidBlock) {
				level.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
				continue;
			}
			if (s.isAir()) {
				continue;
			}
			List<ItemStack> drops = Block.getDrops(s, level, c, level.getBlockEntity(c), null, tool);
			level.destroyBlock(c, false);
			if (!level.getFluidState(c).isEmpty()) {
				level.setBlock(c, Blocks.AIR.defaultBlockState(), 3); // waterlogged blocks leave water behind
			}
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

	private void moveInto(ServerLevel level, BlockPos pos, BlockState state, Direction dir) {
		moveTo(level, pos, state, pos.relative(dir), dir);
	}

	private void moveTo(ServerLevel level, BlockPos pos, BlockState state, BlockPos front, Direction dir) {
		BlockState newState = state.setValue(DrillBlock.FACING, dir);
		level.setBlock(front, newState, 3);
		if (level.getBlockEntity(front) instanceof DrillBlockEntity next) {
			next.copyFrom(this);
			next.workLevel = level;
			next.forced = this.forced;
			this.forced = new HashSet<>();
			next.recordPos(front);
			if (next.isLooping()) {
				next.stopWith(ST_LOOP);
			}
			next.setChanged();
			for (BlockPos cp : linkedChests) {
				if (level.getBlockEntity(cp) instanceof LinkedChestBlockEntity chest) {
					chest.drillPos = front;
					chest.setChanged();
				}
			}
			for (BlockPos gp : generators) {
				if (level.getBlockEntity(gp) instanceof GeneratorBlockEntity gen) {
					gen.builderPos = front;
					gen.setChanged();
				}
			}
			// Old block entity: hand everything over, then remove the old block without drops.
			this.movedTo = next;
			this.moved = true;
			this.inventory = new SimpleContainer(SIZE);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	// ------------------------------------------------------------ bridge builder

	private static boolean isOpen(BlockState s) {
		return s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty();
	}

	private static Block blockOf(Item item) {
		return ((BlockItem) item).getBlock();
	}

	private int countItem(ServerLevel level, Item item) {
		int n = 0;
		for (int i = 0; i < STORAGE; i++) {
			ItemStack s = inventory.getItem(i);
			if (s.is(item)) {
				n += s.getCount();
			}
		}
		for (LinkedChestBlockEntity chest : chests(level)) {
			for (int i = 0; i < LinkedChestBlockEntity.SIZE; i++) {
				ItemStack s = chest.inventory.getItem(i);
				if (s.is(item)) {
					n += s.getCount();
				}
			}
		}
		return n;
	}

	private static boolean sliceHasSolid(ServerLevel level, BlockPos next, Direction dir, int hw) {
		for (BlockPos c : plane(next, dir, 1, hw)) {
			BlockState cs = level.getBlockState(c);
			if (!isOpen(cs) && !isTorch(cs)) {
				return true;
			}
		}
		return false;
	}

	private static boolean sliceHasFluid(ServerLevel level, BlockPos next, Direction dir, int hw) {
		List<BlockPos> cells = new ArrayList<>(plane(next, dir, 1, hw));
		cells.addAll(plane(next.relative(dir), dir, 1, hw));
		for (BlockPos c : cells) {
			if (!level.getFluidState(c).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static boolean regionHasLava(ServerLevel level, BlockPos next, Direction dir, int hw) {
		List<BlockPos> region = new ArrayList<>(plane(next, dir, 2, hw + 1));
		region.addAll(plane(next.relative(dir), dir, 1, hw));
		for (BlockPos c : region) {
			if (level.getFluidState(c).is(FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	private static boolean regionHasFluid(ServerLevel level, BlockPos next, Direction dir, int hw) {
		List<BlockPos> region = new ArrayList<>(plane(next, dir, 2, hw + 1));
		region.addAll(plane(next.relative(dir), dir, 1, hw));
		for (BlockPos c : region) {
			if (!level.getFluidState(c).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** The hull around the tunnel (1 block thick, all around) plus a cap in front of it. */
	private static List<BlockPos> hullCells(BlockPos next, Direction dir, int hw) {
		Set<BlockPos> inner = new HashSet<>(plane(next, dir, 1, hw));
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos c : plane(next, dir, 2, hw + 1)) {
			if (!inner.contains(c)) {
				out.add(c);
			}
		}
		out.addAll(plane(next.relative(dir), dir, 1, hw));
		return out;
	}

	/** Can the builder dig into this slice? (unloaded chunk, world edge, unbreakable block, block with inventory, torch in the way) */
	private int checkBridge(ServerLevel level, BlockPos next, Direction dir, int hw) {
		List<BlockPos> region = new ArrayList<>(plane(next, dir, 2, hw + 1));
		region.addAll(plane(next.relative(dir), dir, 1, hw));
		for (BlockPos c : region) {
			if (level.isOutsideBuildHeight(c)) {
				return ST_BLOCKED;
			}
			if (!level.hasChunkAt(c)) {
				return ST_LOADING;
			}
		}
		if (isTorch(level.getBlockState(next))) {
			return ST_BLOCKED;
		}
		for (BlockPos c : plane(next, dir, 1, hw)) {
			BlockState s = level.getBlockState(c);
			if (s.isAir()) {
				continue;
			}
			if (s.getDestroySpeed(level, c) < 0) {
				return ST_BLOCKED;
			}
			if (isProtected(s) && c.equals(next)) {
				return ST_BLOCKED;
			}
		}
		return ST_OK;
	}

	/**
	 * One step of the Bridge Builder:
	 *  - above water: builds a bridge on the surface (and steps down/up so the floor stays just above the water),
	 *  - inside water or when it breaks into water/lava: builds its own sealed tunnel,
	 *  - on land: digs straight and lays a bridge floor behind it.
	 */
	private void bridgeStep(ServerLevel level, BlockPos pos, BlockState state) {
		Direction dir = state.getValue(DrillBlock.FACING);
		if (!dir.getAxis().isHorizontal()) {
			stopWith(ST_BLOCKED);
			return;
		}
		BridgeStyle st = BridgeStyle.byIndex(style);
		int hw = Math.floorMod(bridgeWidth, 3) + 1;   // half width: 1, 2 or 3  (3, 5 or 7 blocks wide)
		BlockPos front = pos.relative(dir);

		// Is there open water below the column ahead? (look down from just above the builder)
		int waterY = Integer.MIN_VALUE;
		boolean water = false;
		boolean unloaded = false;
		for (int y = pos.getY() + 2; y >= pos.getY() - 48; y--) {
			BlockPos c = new BlockPos(front.getX(), y, front.getZ());
			if (level.isOutsideBuildHeight(c)) {
				break;
			}
			if (!level.hasChunkAt(c)) {
				unloaded = true;
				break;
			}
			if (!level.getFluidState(c).isEmpty()) {
				water = level.getFluidState(c).is(FluidTags.WATER);
				waterY = y;
				break;
			}
			BlockState s = level.getBlockState(c);
			if (s.isAir() || s.canBeReplaced()) {
				continue;
			}
			break;
		}
		if (unloaded && loadWait < 400) {
			loadWait++; // the chunk ahead is still loading: wait
			return;
		}
		boolean straight = st.straight();
		boolean aboveWater = !straight && water && waterY < pos.getY();
		int dy = 0;
		if (aboveWater) {
			// "Flying"? Go down a block at a time so the floor sits just above the water surface.
			dy = Integer.compare(waterY + 2, pos.getY());
		}
		BlockPos next = front.offset(0, dy, 0);
		// Mountain ahead? Climb over it with a rising bridge instead of tunnelling into it.
		if (!straight && !aboveWater && dy == 0 && sliceHasSolid(level, next, dir, hw) && !sliceHasFluid(level, next, dir, hw)) {
			if (bridgeClimb >= 64) {
				stopWith(ST_BLOCKED);
				return;
			}
			bridgeClimb++;
			dy = 1;
			next = front.above();
		} else if (dy != 0 || !sliceHasSolid(level, next, dir, hw)) {
			bridgeClimb = 0;
		}
		BlockPos behind = next.relative(dir.getOpposite());

		int result = checkBridge(level, next, dir, hw);
		if (result == ST_LOADING && loadWait < 400) {
			loadWait++;
			return;
		}
		if (result != ST_OK) {
			stopWith(result == ST_LOADING ? ST_BLOCKED : result);
			return;
		}
		loadWait = 0;
		// (No "inventory full" stop here: whatever it digs up is junk and gets deleted/dropped, so it never blocks the bridge.)

		boolean hull = !aboveWater && (sliceHasFluid(level, next, dir, hw) || regionHasLava(level, next, dir, hw));
		if (hull) {
			// Underwater (or lava): build a sealed tunnel with a 1-block wall around the passage.
			List<BlockPos> need = new ArrayList<>();
			int hwHull = saveMode ? 1 : hw;   // save mode: a narrow tunnel underwater
			for (BlockPos c : hullCells(next, dir, hwHull)) {
				if (isOpen(level.getBlockState(c))) {
					need.add(c);
				}
			}
			if (countItem(level, st.deck()) < need.size() + 2 * hwHull + 1) {
				stopWith(ST_NEEDS_BLOCKS);
				return;
			}
			Block wall = blockOf(st.deck());
			for (BlockPos c : need) {
				takeItem(level, st.deck());
				level.setBlock(c, wall.defaultBlockState(), 3);
			}
			mineSlice(level, behind, dir, hwHull);
			// the floor stays at the same height as on the bridge, so there is no step down inside tunnels
			if (!buildDeck(level, next, dir, st, hwHull)) {
				stopWith(ST_NEEDS_BLOCKS);
				return;
			}
			placeTorchBehind(level, pos, dir, 0);
		} else {
			mineSlice(level, behind, dir, hw);
			if (!buildDeck(level, next, dir, st, hw)) {
				stopWith(ST_NEEDS_BLOCKS);
				return;
			}
			buildRails(level, next, dir, st, hw);
			bridgeSteps++;
			lightUp(level, next, dir, hw);
			if (st.pillars() && bridgeSteps % (saveMode ? 12 : 4) == 0) {
				buildPillars(level, next, dir, st, hw);
			}
			if (bridgeSteps % (saveMode ? 16 : 8) == 0) {
				buildLamps(level, next, dir, st, hw);
			}
		}
		moveTo(level, pos, state, next, dir);
	}

	/** The walkway just under the builder. Returns false when the floor block ran out. */
	private boolean buildDeck(ServerLevel level, BlockPos next, Direction dir, BridgeStyle st, int hw) {
		Direction side = dir.getClockWise();
		RandomSource r = level.getRandom();
		for (int a = -hw; a <= hw; a++) {
			BlockPos cell = next.below().relative(side, a);
			if (!isOpen(level.getBlockState(cell))) {
				continue;
			}
			Item item = st.deck();
			if (st == BridgeStyle.MESSY && Math.abs(a) >= 1) {
				float roll = r.nextFloat();
				if (roll < 0.08f && Math.abs(a) == hw) {
					continue; // a hole in the planks at the edge
				}
				if (roll < 0.35f) {
					item = st.accent(); // patch of different boards
				}
			}
			if (!takeItem(level, item)) {
				item = st.deck();
				if (!takeItem(level, item)) {
					return false;
				}
			}
			level.setBlock(cell, blockOf(item).defaultBlockState(), 3);
		}
		return true;
	}

	private void buildRails(ServerLevel level, BlockPos next, Direction dir, BridgeStyle st, int hw) {
		Direction side = dir.getClockWise();
		RandomSource r = level.getRandom();
		for (int a = -hw; a <= hw; a += 2 * hw) {
			BlockPos cell = next.relative(side, a);
			if (!isOpen(level.getBlockState(cell))) {
				continue;
			}
			if (st == BridgeStyle.MESSY && r.nextFloat() > 0.65f) {
				continue;
			}
			if (st == BridgeStyle.ORGANIC && r.nextFloat() > 0.4f) {
				continue;
			}
			BlockState rail = blockOf(st.rail()).defaultBlockState();
			if (!rail.canSurvive(level, cell) || !takeItem(level, st.rail())) {
				continue;
			}
			level.setBlock(cell, Block.updateFromNeighbourShapes(rail, level, cell), 3);
		}
	}

	/** Support pillars down to the sea floor / ground (edges, plus the middle on wide bridges). */
	private void buildPillars(ServerLevel level, BlockPos next, Direction dir, BridgeStyle st, int hw) {
		Direction side = dir.getClockWise();
		RandomSource r = level.getRandom();
		int[] offsets = (hw >= 2 && !saveMode) ? new int[] {-hw, 0, hw} : new int[] {-hw, hw};
		for (int a : offsets) {
			BlockPos top = next.below(2).relative(side, a);
			BlockPos ground = top;
			boolean found = false;
			for (int i = 0; i < (saveMode ? 14 : 30); i++) {
				if (level.isOutsideBuildHeight(ground) || !level.hasChunkAt(ground)) {
					break;
				}
				if (!isOpen(level.getBlockState(ground))) {
					found = true;
					break;
				}
				ground = ground.below();
			}
			if (!found) {
				continue; // too deep: no pillar here
			}
			for (BlockPos p = top; p.getY() > ground.getY(); p = p.below()) {
				Item item = (st == BridgeStyle.ROYAL && r.nextFloat() < 0.25f) ? st.accent() : st.pillar();
				if (!takeItem(level, item)) {
					item = st.pillar();
					if (!takeItem(level, item)) {
						return;
					}
				}
				level.setBlock(p, blockOf(item).defaultBlockState(), 3);
			}
		}
	}

	/** A dark spot (a tunnel through a mountain, or night)? Put a torch on the railing. At most one every few blocks. */
	private void lightUp(ServerLevel level, BlockPos next, Direction dir, int hw) {
		if (bridgeSteps - lastTorchStep < 6 || level.getMaxLocalRawBrightness(next) >= 7) {
			return;
		}
		Direction side = dir.getClockWise();
		BlockState torch = Blocks.TORCH.defaultBlockState();
		for (int a = -hw; a <= hw; a += 2 * hw) {
			for (int up = 1; up >= 0; up--) {
				BlockPos cell = next.relative(side, a).above(up);
				if (isOpen(level.getBlockState(cell)) && torch.canSurvive(level, cell) && takeItem(level, Items.TORCH)) {
					level.setBlock(cell, torch, 3);
					lastTorchStep = bridgeSteps;
					return;
				}
			}
		}
	}

	/** Lamp posts on both edges: two blocks of accent material with a torch on top. */
	private void buildLamps(ServerLevel level, BlockPos next, Direction dir, BridgeStyle st, int hw) {
		Direction side = dir.getClockWise();
		for (int a = -hw; a <= hw; a += 2 * hw) {
			BlockPos base = next.relative(side, a);
			if (countItem(level, st.accent()) < 2 || countItem(level, Items.TORCH) < 1) {
				return;
			}
			BlockState post = blockOf(st.accent()).defaultBlockState();
			BlockState torch = Blocks.TORCH.defaultBlockState();
			if (!isOpen(level.getBlockState(base.above(2)))) {
				continue;
			}
			takeItem(level, st.accent());
			takeItem(level, st.accent());
			takeItem(level, Items.TORCH);
			level.setBlock(base, post, 3);
			level.setBlock(base.above(), post, 3);
			level.setBlock(base.above(2), torch, 3);
		}
	}

	// ------------------------------------------------------------ torches (only where it is dark)

	private void placeTorchBehind(ServerLevel level, BlockPos pos, Direction dir, int drop) {
		if (!dir.getAxis().isHorizontal()) {
			return;
		}
		BlockPos cell = pos.relative(dir.getOpposite()).below(drop);
		if (!level.hasChunkAt(cell)) {
			return;
		}
		BlockState torch = Blocks.TORCH.defaultBlockState();
		if (!level.getBlockState(cell).isAir() || !torch.canSurvive(level, cell)) {
			return;
		}
		if (level.getMaxLocalRawBrightness(cell) >= 7) {
			return; // already lit: don't waste a torch
		}
		if (takeItem(level, Items.TORCH)) {
			level.setBlock(cell, torch, 3);
		}
	}

	// ------------------------------------------------------------ storage

	private List<LinkedChestBlockEntity> chests(ServerLevel level) {
		List<LinkedChestBlockEntity> out = new ArrayList<>();
		if (useLinked) {
			for (BlockPos p : linkedChests) {
				if (level.getBlockEntity(p) instanceof LinkedChestBlockEntity c) {
					out.add(c);
				}
			}
		}
		return out;
	}

	static ItemStack insertAll(Container c, ItemStack stack) {
		return insert(c, 0, c.getContainerSize(), stack.copy());
	}

	/** The generator robot delivers blocks here. Returns what did not fit. */
	public ItemStack receive(ServerLevel level, ItemStack stack) {
		return store(level, stack);
	}

	public int stockOf(ServerLevel level, Item item) {
		return countItem(level, item);
	}

	static ItemStack insert(Container c, int from, int to, ItemStack stack) {
		for (int i = from; i < to && !stack.isEmpty(); i++) {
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
		for (int i = from; i < to && !stack.isEmpty(); i++) {
			if (c.getItem(i).isEmpty()) {
				int move = Math.min(stack.getMaxStackSize(), stack.getCount());
				c.setItem(i, stack.split(move));
			}
		}
		return stack;
	}

	/**
	 * Where mined items go: 1) the reserved slot of that ore, 2) the linked chests (if "Store items
	 * in this chest" is ON), 3) the drill's own storage. Returns what did not fit.
	 */
	private ItemStack store(ServerLevel level, ItemStack stack) {
		ItemStack rest = stack.copy();
		if (isSmart() || isBridge()) {
			rest = cleanup(level, rest);
			if (rest.isEmpty()) {
				return rest;
			}
		}
		for (int k = 0; k < ORE_SLOTS && !rest.isEmpty(); k++) {
			if (oreSlot[k] >= 0 && dropsOf(oreSlot[k], rest.getItem())) {
				ItemStack held = inventory.getItem(ORE_BASE + k);
				if (held.isEmpty() || ItemStack.isSameItemSameComponents(held, rest)) {
					rest = insert(inventory, ORE_BASE + k, ORE_BASE + k + 1, rest);
				}
			}
		}
		for (LinkedChestBlockEntity chest : chests(level)) {
			if (rest.isEmpty()) {
				break;
			}
			rest = insert(chest.inventory, 0, LinkedChestBlockEntity.SIZE, rest);
		}
		if (!rest.isEmpty()) {
			rest = insert(inventory, 0, STORAGE, rest);
		}
		return rest;
	}

	/** 0 = always keep (ores, fuel, torches), 1 = building block, 2 = junk. */
	private int classify(ItemStack s) {
		Item it = s.getItem();
		for (int o = 0; o < DrillMod.ORES.size(); o++) {
			if (dropsOf(o, it)) {
				return 0;
			}
		}
		if (it == Items.TORCH || FuelUtil.isChestFuel(s)) {
			return 0;
		}
		if (isBridge()) {
			for (Item needed : BridgeStyle.byIndex(style).needed()) {
				if (needed == it) {
					return 0;
				}
			}
			return 2;
		}
		return FILLER.contains(it) ? 1 : 2;
	}

	/**
	 * Smart Drill / Bridge Builder only keep what they can use. Building blocks are capped at 10 stacks
	 * per storage (its own + each linked chest) while "Block limit" is ON. Everything else is junk:
	 * it vanishes, or drops on the ground if "Junk: drop" is selected.
	 */
	private ItemStack cleanup(ServerLevel level, ItemStack s) {
		int kind = classify(s);
		if (kind == 0) {
			return s;
		}
		int keepCount = 0;
		if (kind == 1) {
			if (!blockLimit) {
				return s;
			}
			int cap = 640 * Math.max(1, linkedChests.size());   // 10 stacks, +10 for each extra chest
			keepCount = Math.max(0, Math.min(s.getCount(), cap - countFiller(level)));
		}
		int junkCount = s.getCount() - keepCount;
		if (junkCount > 0 && dropJunk) {
			Block.popResource(level, worldPosition, s.copyWithCount(junkCount));
		}
		return keepCount > 0 ? s.copyWithCount(keepCount) : ItemStack.EMPTY;
	}

	private boolean takeItem(ServerLevel level, Item item) {
		for (int i = 0; i < STORAGE; i++) {
			ItemStack s = inventory.getItem(i);
			if (s.is(item)) {
				s.shrink(1);
				if (s.isEmpty()) {
					inventory.setItem(i, ItemStack.EMPTY);
				}
				return true;
			}
		}
		for (LinkedChestBlockEntity chest : chests(level)) {
			for (int i = 0; i < LinkedChestBlockEntity.SIZE; i++) {
				ItemStack s = chest.inventory.getItem(i);
				if (s.is(item)) {
					s.shrink(1);
					if (s.isEmpty()) {
						chest.inventory.setItem(i, ItemStack.EMPTY);
					}
					return true;
				}
			}
		}
		return false;
	}

	private Block takeFiller(ServerLevel level) {
		Block b = takeFiller(inventory, STORAGE);
		if (b == null) {
			for (LinkedChestBlockEntity chest : chests(level)) {
				b = takeFiller(chest.inventory, LinkedChestBlockEntity.SIZE);
				if (b != null) {
					break;
				}
			}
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

	private int countFiller(ServerLevel level) {
		int n = countFiller(inventory, STORAGE);
		for (LinkedChestBlockEntity chest : chests(level)) {
			n += countFiller(chest.inventory, LinkedChestBlockEntity.SIZE);
		}
		return n;
	}

	private static int countFiller(Container c, int slots) {
		int n = 0;
		for (int i = 0; i < slots; i++) {
			ItemStack s = c.getItem(i);
			if (!s.isEmpty() && FILLER.contains(s.getItem())) {
				n += s.getCount();
			}
		}
		return n;
	}

	private boolean hasFreeSpace(ServerLevel level) {
		for (int i = 0; i < STORAGE; i++) {
			if (inventory.getItem(i).isEmpty()) {
				return true;
			}
		}
		for (LinkedChestBlockEntity chest : chests(level)) {
			for (int i = 0; i < LinkedChestBlockEntity.SIZE; i++) {
				if (chest.inventory.getItem(i).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}
}
