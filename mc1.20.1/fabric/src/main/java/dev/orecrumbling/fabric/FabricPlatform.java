package dev.orecrumbling.fabric;

import dev.orecrumbling.Platform;
import dev.orecrumbling.net.Message;
import eu.pb4.common.protection.api.CommonProtection;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Fabric's side of Platform. */
final class FabricPlatform implements Platform {
    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return player instanceof FakePlayer;
    }

    /** Vanilla's ServerPlayerGameMode.destroyBlock with Fabric's break events, minus the tool wear. */
    @Override
    public boolean harvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        // Claim mods that don't use Fabric's break event can still say no here (Common Protection API).
        if (!CommonProtection.canBreakBlock(level, pos, player.getGameProfile(), player)) return false;
        if (player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())) return false;
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, blockEntity)) {
            PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(level, player, pos, state, blockEntity);
            return false;
        }
        Block block = state.getBlock();
        block.playerWillDestroy(level, pos, state, player);
        if (!level.removeBlock(pos, false)) return false;
        block.destroy(level, pos, state);
        // playerDestroy drops the items and (through spawnAfterBreak) the XP, honouring Fortune/Silk Touch.
        if (!player.isCreative() && player.hasCorrectToolForDrops(state)) {
            block.playerDestroy(level, player, pos, state, blockEntity, player.getMainHandItem().copy());
        }
        PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, state, blockEntity);
        return true;
    }

    @Override
    public void onToolBroken(ServerPlayer player, ItemStack brokenCopy) {
        // Vanilla already played the break effects; Fabric has no extra hook.
    }

    @Override
    public void send(ServerPlayer player, Message message) {
        if (!ServerPlayNetworking.canSend(player, message.id())) return; // players without the mod
        FriendlyByteBuf buf = PacketByteBufs.create();
        message.write(buf);
        ServerPlayNetworking.send(player, message.id(), buf);
    }
}
