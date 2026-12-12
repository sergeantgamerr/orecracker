package dev.orecrumbling;

import dev.orecrumbling.net.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** The few things that differ between Forge, NeoForge and Fabric. */
public interface Platform {
    /** Machines and other mods' automation acting as a player; they mine normally. */
    boolean isFakePlayer(ServerPlayer player);

    /**
     * Break a block exactly as if the player mined it (loader break hooks so claim mods can veto, drops with
     * Fortune/Silk Touch, XP, hunger, stats) but without wearing the tool.
     */
    boolean harvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state);

    /** Fire the loader's "tool broke" hook, if it has one. */
    void onToolBroken(ServerPlayer player, ItemStack brokenCopy);

    /** Send one message to one player; players without the mod are skipped. */
    void send(ServerPlayer player, Message message);
}
