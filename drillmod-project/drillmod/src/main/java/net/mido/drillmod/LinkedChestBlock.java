package net.mido.drillmod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** A chest that is linked to a Smart Drill. Glows, sparkles, and has drill controls in its screen. */
public class LinkedChestBlock extends BaseEntityBlock {
	/** false = linked to a Smart Drill (cyan), true = linked to a Bridge Builder (red + gold). */
	public static final BooleanProperty BRIDGE = BooleanProperty.create("bridge");

	public LinkedChestBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(BRIDGE, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BRIDGE);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LinkedChestBlockEntity(pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player.isShiftKeyDown()) {
			if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof LinkedChestBlockEntity be) {
				be.revert(sl);
				if (player instanceof ServerPlayer sp) {
					sp.sendSystemMessage(Component.literal("Chest unlinked from the Smart Drill."), true);
				}
			}
			return InteractionResult.SUCCESS;
		}
		MenuProvider menu = state.getMenuProvider(level, pos);
		if (menu != null) {
			player.openMenu(menu);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide() && level.getBlockEntity(pos) instanceof LinkedChestBlockEntity be) {
			if (!player.isCreative()) {
				Containers.dropContents(level, pos, be.inventory);
			}
			be.inventory.clearContent();
			DrillBlockEntity drill = be.drill();
			if (drill != null) {
				drill.linkedChests.remove(pos);
				drill.setChanged();
			}
			be.drillPos = null;
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(6) == 0) {
			level.addParticle(state.getValue(BRIDGE) ? ParticleTypes.FLAME : ParticleTypes.END_ROD,
					pos.getX() + random.nextDouble(), pos.getY() + 1.05, pos.getZ() + random.nextDouble(),
					0.0, 0.02, 0.0);
		}
	}

	@Override
	public void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
		if (level.getBlockEntity(pos) instanceof LinkedChestBlockEntity be) {
			Containers.dropContents(level, pos, be.inventory);
			DrillBlockEntity drill = be.drill();
			if (drill != null) {
				drill.linkedChests.remove(pos);
				drill.setChanged();
			}
		}
		super.affectNeighborsAfterRemoval(state, level, pos, moved);
	}
}
