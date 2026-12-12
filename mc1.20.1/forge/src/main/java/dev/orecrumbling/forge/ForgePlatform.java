package dev.orecrumbling.forge;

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
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.network.PacketDistributor;

/** Forge's side of Platform. */
final class ForgePlatform implements Platform {
    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return player instanceof FakePlayer;
    }

    /**
     * ServerPlayerGameMode.destroyBlock without the tool wear (and without Item.onBlockStartBreak, the hook
     * area-mining tools use, so a held hammer can't set off its own area break for every ore).
     */
    @Override
    public boolean harvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        GameType mode = player.gameMode.getGameModeForPlayer();
        if (player.blockActionRestricted(level, pos, mode)) return false;
        int exp = ForgeHooks.onBlockBreakEvent(level, mode, player, pos); // claim mods veto here; XP honours Fortune/Silk Touch
        if (exp == -1) return false;
        BlockEntity blockEntity = level.getBlockEntity(pos);
        boolean canHarvest = state.canHarvestBlock(level, pos, player);
        if (!state.onDestroyedByPlayer(level, pos, player, canHarvest, level.getFluidState(pos))) return false;
        state.getBlock().destroy(level, pos, state);
        if (player.isCreative()) return true;
        if (canHarvest) state.getBlock().playerDestroy(level, player, pos, state, blockEntity, player.getMainHandItem().copy());
        if (exp > 0) state.getBlock().popExperience(level, pos, exp);
        return true;
    }

    @Override
    public void onToolBroken(ServerPlayer player, ItemStack brokenCopy) {
        ForgeEventFactory.onPlayerDestroyItem(player, brokenCopy, InteractionHand.MAIN_HAND);
    }

    @Override
    public void send(ServerPlayer player, Message message) {
        if (!OreCrumblingForge.CHANNEL.isRemotePresent(player.connection.connection)) return; // players without the mod
        OreCrumblingForge.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}
