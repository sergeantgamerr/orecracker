package dev.orecrumbling.neoforge;

import dev.orecrumbling.Platform;
import dev.orecrumbling.net.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.network.PacketDistributor;

/** NeoForge's side of Platform. */
final class NeoForgePlatform implements Platform {
    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return player instanceof FakePlayer;
    }

    /**
     * ServerPlayerGameMode.destroyBlock without the tool wear (and without Item.onBlockStartBreak, the hook
     * area-mining tools use, so a held hammer can't set off its own area break for every ore).
     * XP comes out of playerDestroy (NeoForge's block-drops hook), honouring Fortune/Silk Touch.
     */
    @Override
    public boolean harvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        GameType mode = player.gameMode.getGameModeForPlayer();
        if (player.blockActionRestricted(level, pos, mode)) return false;
        if (CommonHooks.fireBlockBreak(level, mode, player, pos, state).isCanceled()) return false; // claim mods veto here
        BlockEntity blockEntity = level.getBlockEntity(pos);
        boolean canHarvest = state.canHarvestBlock(level, pos, player);
        if (!state.onDestroyedByPlayer(level, pos, player, canHarvest, level.getFluidState(pos))) return false;
        state.getBlock().destroy(level, pos, state);
        if (!player.isCreative() && canHarvest) {
            state.getBlock().playerDestroy(level, player, pos, state, blockEntity, player.getMainHandItem().copy());
        }
        return true;
    }

    @Override
    public void onToolBroken(ServerPlayer player, ItemStack brokenCopy) {
        EventHooks.onPlayerDestroyItem(player, brokenCopy, InteractionHand.MAIN_HAND);
    }

    @Override
    public void send(ServerPlayer player, Message message) {
        if (player.connection.hasChannel(message)) PacketDistributor.sendToPlayer(player, message); // skip players without the mod
    }
}
