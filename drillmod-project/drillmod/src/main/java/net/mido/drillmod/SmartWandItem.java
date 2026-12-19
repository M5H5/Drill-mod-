package net.mido.drillmod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * Smart Wand:
 *  - Smart Drill / Bridge Builder, then a chest: links the chest (many chests are allowed).
 *  - Generator robot, then a Bridge Builder (or the other way round): links the robot to the builder.
 *  - Shift + right-click a linked chest: unlinks it.
 */
public class SmartWandItem extends Item {
	private static final Map<UUID, BlockPos> PENDING = new HashMap<>();

	public SmartWandItem(Properties properties) {
		super(properties);
	}

	public static void forget(UUID player) {
		PENDING.remove(player);
	}

	public static InteractionResult interact(Player player, Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		boolean isDrill = state.getBlock() instanceof DrillBlock;
		boolean isGen = state.is(DrillMod.GENERATOR);
		boolean isChest = state.is(Blocks.CHEST);
		boolean isLinked = state.is(DrillMod.LINKED_CHEST);
		if (!isDrill && !isChest && !isLinked && !isGen) {
			return InteractionResult.PASS;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}
		BlockPos pend = PENDING.get(player.getUUID());

		if (isGen) {
			if (pend != null && serverLevel.getBlockState(pend).getBlock() instanceof DrillBlock pb && pb.bridge) {
				linkGenerator(serverLevel, player, pos, pend);
			} else {
				PENDING.put(player.getUUID(), pos.immutable());
				say(player, "Generator selected. Now right-click a Bridge Builder.");
			}
		} else if (isDrill) {
			DrillBlock db = (DrillBlock) state.getBlock();
			if (db.bridge && pend != null && serverLevel.getBlockState(pend).is(DrillMod.GENERATOR)) {
				linkGenerator(serverLevel, player, pend, pos);
			} else if (!db.smart && !db.bridge) {
				say(player, "Only the Smart Drill and the Bridge Builder can be linked.");
			} else {
				PENDING.put(player.getUUID(), pos.immutable());
				say(player, (db.bridge ? "Bridge Builder" : "Smart Drill") + " selected. Now right-click a chest"
						+ (db.bridge ? " or a Generator." : "."));
			}
		} else if (isChest) {
			if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				say(player, "Use a single chest, not a double chest.");
			} else if (pend == null) {
				say(player, "Right-click a Smart Drill or Bridge Builder with the wand first.");
			} else if (!(serverLevel.getBlockEntity(pend) instanceof DrillBlockEntity drill)) {
				PENDING.remove(player.getUUID());
				say(player, "Select a Smart Drill or Bridge Builder first (it may have moved).");
			} else if (drill.linkedChests.size() >= DrillBlockEntity.MAX_CHESTS) {
				say(player, "This machine already has " + DrillBlockEntity.MAX_CHESTS + " chests linked.");
			} else {
				LinkedChestBlockEntity.convert(serverLevel, pos, pend);
				drill.linkedChests.add(pos.immutable());
				drill.setChanged();
				say(player, "Chest linked (" + drill.linkedChests.size() + "). Click another chest to add more storage.");
			}
		} else {
			if (player.isShiftKeyDown()) {
				if (serverLevel.getBlockEntity(pos) instanceof LinkedChestBlockEntity be) {
					be.revert(serverLevel);
					say(player, "Chest unlinked.");
				}
			} else if (pend != null && serverLevel.getBlockEntity(pend) instanceof DrillBlockEntity drill
					&& serverLevel.getBlockEntity(pos) instanceof LinkedChestBlockEntity chest) {
				DrillBlockEntity previous = chest.drill();
				if (previous == drill) {
					say(player, "This chest is already linked to that machine.");
				} else if (drill.linkedChests.size() >= DrillBlockEntity.MAX_CHESTS) {
					say(player, "This machine already has " + DrillBlockEntity.MAX_CHESTS + " chests linked.");
				} else {
					if (previous != null) {
						previous.linkedChests.remove(pos);
						previous.setChanged();
					}
					chest.drillPos = pend.immutable();
					chest.setChanged();
					serverLevel.setBlock(pos, state.setValue(LinkedChestBlock.BRIDGE, drill.isBridge()), 3);
					drill.linkedChests.add(pos.immutable());
					drill.setChanged();
					say(player, "Chest linked (" + drill.linkedChests.size() + ").");
				}
			} else {
				say(player, "Linked chest. To move it to a machine: wand on the machine, then on this chest. Shift + right-click unlinks.");
			}
		}
		return InteractionResult.SUCCESS;
	}

	private static void linkGenerator(ServerLevel level, Player player, BlockPos genPos, BlockPos builderPos) {
		if (!(level.getBlockEntity(genPos) instanceof GeneratorBlockEntity gen)
				|| !(level.getBlockEntity(builderPos) instanceof DrillBlockEntity builder)) {
			PENDING.remove(player.getUUID());
			say(player, "One of them is gone. Select them again.");
			return;
		}
		if (gen.builderPos != null && level.getBlockEntity(gen.builderPos) instanceof DrillBlockEntity old && old != builder) {
			old.generatorPos = null;
			old.setChanged();
		}
		if (builder.generatorPos != null && level.getBlockEntity(builder.generatorPos) instanceof GeneratorBlockEntity oldGen && oldGen != gen) {
			oldGen.builderPos = null;
			oldGen.setChanged();
		}
		gen.builderPos = builderPos.immutable();
		gen.setChanged();
		builder.generatorPos = genPos.immutable();
		builder.setChanged();
		PENDING.remove(player.getUUID());
		say(player, "Generator linked to the Bridge Builder! Switch it on in its screen.");
	}

	private static void say(Player player, String text) {
		if (player instanceof ServerPlayer sp) {
			sp.sendSystemMessage(Component.literal(text), true);
		}
	}
}
