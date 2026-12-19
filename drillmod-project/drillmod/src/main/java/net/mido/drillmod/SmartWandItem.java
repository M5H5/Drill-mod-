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
 * Right-click a Smart Drill, then a chest, to link them. You can link up to 4 chests to one drill
 * (more chests = more storage). Shift + right-click a linked chest to unlink it.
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
		boolean isChest = state.is(Blocks.CHEST);
		boolean isLinked = state.is(DrillMod.LINKED_CHEST);
		if (!isDrill && !isChest && !isLinked) {
			return InteractionResult.PASS;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			return InteractionResult.SUCCESS;
		}

		if (isDrill) {
			DrillBlock db = (DrillBlock) state.getBlock();
			if (!db.smart && !db.bridge) {
				say(player, "Only the Smart Drill and the Bridge Builder can be linked to a chest.");
			} else {
				PENDING.put(player.getUUID(), pos.immutable());
				say(player, (db.bridge ? "Bridge Builder" : "Smart Drill") + " selected. Now right-click a chest (up to " + DrillBlockEntity.MAX_CHESTS + ").");
			}
		} else if (isChest) {
			BlockPos drillPos = PENDING.get(player.getUUID());
			if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				say(player, "Use a single chest, not a double chest.");
			} else if (drillPos == null) {
				say(player, "Right-click a Smart Drill with the wand first.");
			} else if (!(serverLevel.getBlockEntity(drillPos) instanceof DrillBlockEntity drill)) {
				PENDING.remove(player.getUUID());
				say(player, "That drill is gone or has moved. Select it again.");
			} else if (drill.linkedChests.size() >= DrillBlockEntity.MAX_CHESTS) {
				say(player, "This drill already has " + DrillBlockEntity.MAX_CHESTS + " chests linked (the maximum).");
			} else {
				LinkedChestBlockEntity.convert(serverLevel, pos, drillPos);
				drill.linkedChests.add(pos.immutable());
				drill.setChanged();
				say(player, "Chest linked (" + drill.linkedChests.size() + "/" + DrillBlockEntity.MAX_CHESTS + "). Click another chest to add more storage.");
			}
		} else {
			if (player.isShiftKeyDown()) {
				if (serverLevel.getBlockEntity(pos) instanceof LinkedChestBlockEntity be) {
					be.revert(serverLevel);
					say(player, "Chest unlinked from the Smart Drill.");
				}
			} else {
				BlockPos pendingDrill = PENDING.get(player.getUUID());
				if (pendingDrill != null && serverLevel.getBlockEntity(pendingDrill) instanceof DrillBlockEntity drill
						&& serverLevel.getBlockEntity(pos) instanceof LinkedChestBlockEntity chest) {
					DrillBlockEntity previous = chest.drill();
					if (previous == drill) {
						say(player, "This chest is already linked to that drill.");
					} else if (drill.linkedChests.size() >= DrillBlockEntity.MAX_CHESTS) {
						say(player, "This drill already has " + DrillBlockEntity.MAX_CHESTS + " chests linked (the maximum).");
					} else {
						if (previous != null) {
							previous.linkedChests.remove(pos);
							previous.setChanged();
						}
						chest.drillPos = pendingDrill.immutable();
						chest.setChanged();
						serverLevel.setBlock(pos, state.setValue(LinkedChestBlock.BRIDGE, drill.isBridge()), 3);
						drill.linkedChests.add(pos.immutable());
						drill.setChanged();
						say(player, "Chest linked to the Smart Drill (" + drill.linkedChests.size() + "/" + DrillBlockEntity.MAX_CHESTS + ").");
					}
				} else {
					say(player, "Linked chest. To move it to a drill: wand on the drill, then on this chest. Shift + right-click unlinks.");
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	private static void say(Player player, String text) {
		if (player instanceof ServerPlayer sp) {
			sp.sendSystemMessage(Component.literal(text), true);
		}
	}
}
