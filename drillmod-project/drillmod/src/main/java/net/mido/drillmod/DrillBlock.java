package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

public class DrillBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
	public final boolean smart;
	public final boolean bridge;

	public DrillBlock(Properties properties, boolean smart) {
		this(properties, smart, false);
	}

	public DrillBlock(Properties properties, boolean smart, boolean bridge) {
		super(properties);
		this.smart = smart;
		this.bridge = bridge;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		// The drill digs in the direction the player is looking.
		return defaultBlockState().setValue(FACING, bridge ? context.getHorizontalDirection() : context.getNearestLookingDirection());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new DrillBlockEntity(pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide() || (Object) type != DrillMod.DRILL_BE) {
			return null;
		}
		return (lvl, pos, st, be) -> DrillBlockEntity.serverTick(lvl, pos, st, (DrillBlockEntity) be);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DrillBlockEntity be) {
			if (placer instanceof Player placingPlayer) {
				be.owner = placingPlayer.getUUID();
			}
			be.origin = pos.immutable();
			be.originFacing = state.getValue(FACING);
			if (smart) {
				ItemContainerContents saved = stack.get(DataComponents.CONTAINER);
				if (saved != null) {
					NonNullList<ItemStack> list = NonNullList.withSize(DrillBlockEntity.SIZE, ItemStack.EMPTY);
					saved.copyInto(list);
					for (int i = 0; i < DrillBlockEntity.SIZE; i++) {
						be.inventory.setItem(i, list.get(i).copy());
					}
				}
			}
			be.setChanged();
		}
	}

	@Override
	public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide()) {
			MenuProvider menu = state.getMenuProvider(level, pos);
			if (menu != null) {
				player.openMenu(menu);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DrillBlockEntity be) {
			if (smart) {
				// The Smart Drill keeps everything inside when you pick it up.
				if (!player.isCreative()) {
					ItemStack drop = new ItemStack(DrillMod.SMART_DRILL_ITEM);
					List<ItemStack> list = new ArrayList<>();
					for (int i = 0; i < DrillBlockEntity.SIZE; i++) {
						list.add(be.inventory.getItem(i).copy());
					}
					drop.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(list));
					Block.popResource(level, pos, drop);
				}
				be.dropHandled = true;
			} else if (!player.isCreative()) {
				// Regular drill: contents spill out.
				Containers.dropContents(level, pos, be.inventory);
			}
			for (int i = 0; i < DrillBlockEntity.SIZE; i++) {
				be.inventory.setItem(i, ItemStack.EMPTY);
			}
			for (BlockPos gp : be.generators) {
				if (level.getBlockEntity(gp) instanceof GeneratorBlockEntity gen) {
					gen.builderPos = null;
					gen.setChanged();
				}
			}
			// Cut the link: the chest turns back into a normal chest (keeping its items).
			if (level instanceof ServerLevel serverLevel) {
				for (BlockPos cp : new ArrayList<>(be.linkedChests)) {
					if (level.getBlockEntity(cp) instanceof LinkedChestBlockEntity chest) {
						chest.revert(serverLevel);
					}
				}
				be.linkedChests.clear();
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
		if (level.getBlockEntity(pos) instanceof DrillBlockEntity be && !be.moved) {
			// Regular drill (or a destroyed Smart Drill): contents spill out.
			Containers.dropContents(level, pos, be.inventory);
			if (smart && !be.dropHandled) {
				Block.popResource(level, pos, new ItemStack(DrillMod.SMART_DRILL_ITEM));
			}
			for (BlockPos cp : new ArrayList<>(be.linkedChests)) {
				if (level.getBlockEntity(cp) instanceof LinkedChestBlockEntity chest) {
					chest.revert(level);
				}
			}
			be.linkedChests.clear();
		}
		super.affectNeighborsAfterRemoval(state, level, pos, moved);
	}
}
