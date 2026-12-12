package dev.orecrumbling;

import dev.orecrumbling.compat.VeinTooltip;
import dev.orecrumbling.net.Message;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** All server-side behaviour. Loader modules only forward their events here. */
public final class ServerLogic {
    /** True while we break a vein ourselves, so those breaks pass straight through. */
    private static boolean crumbling;
    /** Set only while crumble() runs with gatherDrops on, so onEntityJoin can move the vein's drops. */
    private static Level gatherLevel;
    private static Vec3 gatherPos;
    /** Server tick of each player's last accepted crack (anti-cheat). */
    private static final Map<UUID, Long> LAST_HIT = new HashMap<>();

    private ServerLogic() {}

    public static void onServerStarting(Path configDir) {
        CrumbleConfig.load(configDir);
        LAST_HIT.clear();
        CrackStore.reset();
        VeinTooltip.reset();
    }

    public static void onServerTick(MinecraftServer server) {
        CrackStore.tick(server);
    }

    /**
     * A player finished mining a block (claim/protection mods have had their say).
     * @return true to let it break normally, false to cancel because we cracked or crumbled it instead.
     */
    public static boolean onBreak(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        if (crumbling || OreCrumbling.platform().isFakePlayer(player)) return true;
        if (!Veins.shouldCrumble(player, state)) return true; // plain single-block mining; see onBrokenNormally
        // Faster than this player could really mine it. Checked before the (costlier) vein search, so spammed
        // break packets cost almost nothing.
        if (tooSoon(player, level, pos, state)) return false;
        Veins.Vein vein = Veins.find(level, pos, state);
        if (vein.size() < 2) return true;
        LAST_HIT.put(player.getUUID(), (long) level.getServer().getTickCount());

        int required = Veins.required(vein.size());
        int cracks = CrackStore.total(level, vein) + 1;
        if (cracks < required) {
            CrackStore.addCrack(level, pos, vein, required);
            // Break particles + sound for everyone, the breaker included.
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        } else {
            crumble(level, player, pos, vein);
        }
        // Every hit wears the tool as if one block was mined; the crumble itself costs nothing.
        wearTool(player, level, state, pos);
        return false;
    }

    /** An ore really was mined normally: forget its cracks and refresh the rest of its vein. */
    public static void onBrokenNormally(ServerLevel level, BlockPos pos, BlockState state) {
        if (crumbling || !Veins.crumbles(state) || CrackStore.get(level, pos) <= 0) return;
        CrackStore.clear(level, pos);
        Veins.Vein vein = Veins.find(level, pos, state); // origin is counted either way, hence size - 1 below
        if (vein.size() > 2) CrackStore.syncVein(level, vein, Veins.required(vein.size() - 1));
    }

    /**
     * Anti-cheat. A cracked ore stays in place, so vanilla's mining-time check (which assumes the block is gone)
     * would let a modified client spam "finished mining" packets for instant cracks. Require that at least as
     * much time passed since this player's last crack as vanilla requires for a real break (70% of mining time).
     */
    private static boolean tooSoon(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        long now = level.getServer().getTickCount();
        Long last = LAST_HIT.get(player.getUUID());
        if (last == null) return false;
        float perTick = state.getDestroyProgress(player, level, pos);
        if (perTick <= 0) return true;
        // Vanilla accepts a break at 70% of the mining time; one tick less allows for packet timing.
        long minTicks = Math.max(1, (long) Math.ceil(0.7f / perTick) - 1);
        return now - last < minTicks;
    }

    private static void wearTool(ServerPlayer player, ServerLevel level, BlockState state, BlockPos pos) {
        ItemStack held = player.getMainHandItem();
        ItemStack before = held.copy();
        held.mineBlock(level, state, pos, player);
        if (held.isEmpty() && !before.isEmpty()) OreCrumbling.platform().onToolBroken(player, before);
    }

    /** Harvest every ore in the vein as if mined one by one, minus the tool wear (the hits already paid). */
    private static void crumble(ServerLevel level, ServerPlayer player, BlockPos origin, Veins.Vein vein) {
        List<BlockPos> broken = new ArrayList<>();
        LongArrayList pos = new LongArrayList();
        IntArrayList ids = new IntArrayList();
        ByteArrayList depth = new ByteArrayList();

        crumbling = true;
        if (CrumbleConfig.gatherDrops) {
            gatherLevel = level;
            gatherPos = Vec3.atCenterOf(origin);
        }
        try {
            for (int i = 0; i < vein.size(); i++) { // origin first (depth 0)
                BlockPos p = vein.blocks().get(i);
                BlockState state = level.getBlockState(p);
                if (!Veins.crumbles(state)) continue;                    // changed since the search
                if (!level.mayInteract(player, p)) continue;              // spawn protection / world border
                if (state.getDestroySpeed(level, p) < 0) continue;       // unbreakable
                if (harvest(level, player, p, state)) {
                    CrackStore.forget(level, p); // unbroken ores keep their cracks
                    broken.add(p);
                    pos.add(p.asLong());
                    ids.add(Block.getId(state));
                    depth.add((byte) Math.min(vein.depth()[i], 127));
                }
            }
        } finally {
            crumbling = false;
            gatherLevel = null;
            gatherPos = null;
        }
        if (broken.isEmpty()) return;
        // Block removals reach clients at the end of the tick, so this still arrives first.
        CrackStore.sendToTracking(level, broken,
                new Message.Crumble(pos.toLongArray(), ids.toIntArray(), depth.toByteArray()));
    }

    /**
     * One block of a crumble; claim mods can veto it. If another mod's block throws while breaking, log it and
     * leave that block standing rather than take the server down with it.
     */
    private static boolean harvest(ServerLevel level, ServerPlayer player, BlockPos p, BlockState state) {
        try {
            return OreCrumbling.platform().harvest(level, player, p, state);
        } catch (RuntimeException e) {
            OreCrumbling.LOG.error("Ore Crumbling: breaking {} at {} failed, skipping it",
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()), p, e);
            return false;
        }
    }

    /** Items and XP from a crumbling vein land at the ore that was broken, not inside the rock. */
    public static void onEntityJoin(Level level, Entity entity) {
        if (gatherPos == null || level != gatherLevel) return;
        if (entity instanceof ItemEntity || entity instanceof ExperienceOrb) {
            var r = level.random;
            entity.setPos(gatherPos.x, gatherPos.y - 0.25, gatherPos.z);
            entity.setDeltaMovement((r.nextDouble() - 0.5) * 0.1, 0.2, (r.nextDouble() - 0.5) * 0.1);
        }
    }

    public static void onPlayerJoin(ServerPlayer player) {
        OreCrumbling.platform().send(player, new Message.Config(CrumbleConfig.serialize()));
        CrackStore.sendSnapshot(player, player.serverLevel());
    }

    /** Changed dimension or respawned: send that dimension's cracks. */
    public static void onPlayerChangedLevel(ServerPlayer player) {
        CrackStore.sendSnapshot(player, player.serverLevel());
    }

    public static void onPlayerLeave(ServerPlayer player) {
        LAST_HIT.remove(player.getUUID());
        VeinTooltip.forget(player);
    }

    public static void onTagsReloaded() {
        Veins.clearCache();
    }
}
