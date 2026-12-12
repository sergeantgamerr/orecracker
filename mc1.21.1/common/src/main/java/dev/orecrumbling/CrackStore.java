package dev.orecrumbling;

import dev.orecrumbling.net.Message;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Crack counts, kept in memory only and never saved. A crack is forgotten when its chunk unloads, when its ore
 * is gone, or when its vein hasn't been hit for crackTimeoutMinutes. Players who have the block loaded are told.
 */
public final class CrackStore {
    /** How often to look for cracks to forget. */
    private static final int SWEEP_INTERVAL_TICKS = 20;
    /** Per dimension. Past this the least recently hit cracks go first. */
    private static final int MAX_ENTRIES = 8192;

    /** One cracked ore. */
    private static final class Crack {
        int count;
        long lastHit; // server tick
    }

    /** Per dimension, least recently hit first. */
    private static final Map<ResourceKey<Level>, Long2ObjectLinkedOpenHashMap<Crack>> LEVELS = new HashMap<>();

    private CrackStore() {}

    /** A server is starting: nothing carries over from the last one. */
    public static void reset() {
        LEVELS.clear();
    }

    private static Long2ObjectLinkedOpenHashMap<Crack> of(ServerLevel level) {
        return LEVELS.computeIfAbsent(level.dimension(), k -> new Long2ObjectLinkedOpenHashMap<>());
    }

    private static int count(Long2ObjectLinkedOpenHashMap<Crack> cracks, BlockPos pos) {
        Crack c = cracks.get(pos.asLong());
        return c == null ? 0 : c.count;
    }

    public static int get(ServerLevel level, BlockPos pos) {
        return count(of(level), pos);
    }

    public static int total(ServerLevel level, Veins.Vein vein) {
        Long2ObjectLinkedOpenHashMap<Crack> cracks = of(level);
        int sum = 0;
        for (BlockPos p : vein.blocks()) sum += count(cracks, p);
        return sum;
    }

    /** One more crack on pos. Every cracked ore in the vein starts its timeout again; players are told. */
    public static void addCrack(ServerLevel level, BlockPos pos, Veins.Vein vein, int required) {
        Long2ObjectLinkedOpenHashMap<Crack> cracks = of(level);
        long now = level.getServer().getTickCount();
        Crack hit = cracks.computeIfAbsent(pos.asLong(), k -> new Crack());
        hit.count++;
        for (BlockPos p : vein.blocks()) {
            Crack c = cracks.getAndMoveToLast(p.asLong());
            if (c != null) c.lastHit = now;
        }
        LongArrayList evicted = new LongArrayList();
        while (cracks.size() > MAX_ENTRIES) {
            evicted.add(cracks.firstLongKey());
            cracks.removeFirst();
        }
        syncVein(level, vein, required);
        sendRemoved(level, evicted);
    }

    /** Forget one ore's cracks (it was mined, crumbled or replaced). Players are told. */
    public static void clear(ServerLevel level, BlockPos pos) {
        if (of(level).remove(pos.asLong()) != null) sendRemoved(level, LongArrayList.of(pos.asLong()));
    }

    /** Forget one ore's cracks without telling anyone (a crumble message already removes them client-side). */
    static void forget(ServerLevel level, BlockPos pos) {
        of(level).remove(pos.asLong());
    }

    /** Send every cracked block in the vein with the vein's current crack stage. */
    public static void syncVein(ServerLevel level, Veins.Vein vein, int required) {
        Long2ObjectLinkedOpenHashMap<Crack> cracks = of(level);
        byte stage = (byte) Veins.stage(total(level, vein), required);
        LongArrayList pos = new LongArrayList();
        IntArrayList n = new IntArrayList();
        ByteArrayList st = new ByteArrayList();
        for (BlockPos p : vein.blocks()) {
            int c = count(cracks, p);
            if (c > 0) { pos.add(p.asLong()); n.add(c); st.add(stage); }
        }
        sendToTracking(level, vein.blocks(), new Message.Cracks(false, pos.toLongArray(), n.toIntArray(), st.toByteArray()));
    }

    /**
     * Once a second: forget cracks that are past their timeout, whose chunk is no longer loaded, or whose
     * block is no longer something that crumbles. Unloaded chunks need no message: nobody has them loaded.
     */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % SWEEP_INTERVAL_TICKS != 0) return;
        long expired = server.getTickCount() - CrumbleConfig.crackTimeoutMinutes * 60L * 20L;
        for (var it = LEVELS.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            ServerLevel level = server.getLevel(entry.getKey());
            if (level == null) { it.remove(); continue; }
            LongArrayList removed = new LongArrayList();
            Iterator<Long2ObjectMap.Entry<Crack>> cracks = entry.getValue().long2ObjectEntrySet().iterator();
            while (cracks.hasNext()) {
                Long2ObjectMap.Entry<Crack> e = cracks.next();
                long key = e.getLongKey(); // read before remove(): the entry is invalid afterwards
                BlockPos p = BlockPos.of(key);
                if (!level.isLoaded(p)) {
                    cracks.remove();
                } else if (e.getValue().lastHit <= expired || !Veins.crumbles(level.getBlockState(p))) {
                    cracks.remove();
                    removed.add(key);
                }
            }
            sendRemoved(level, removed);
        }
    }

    /**
     * For a player who just joined or arrived in this dimension: the cracks within their view distance (the chunks
     * they are about to load). Replaces whatever the client had.
     */
    public static void sendSnapshot(ServerPlayer player, ServerLevel level) {
        int view = level.getServer().getPlayerList().getViewDistance() + 1;
        ChunkPos at = player.chunkPosition();
        LongArrayList pos = new LongArrayList();
        IntArrayList n = new IntArrayList();
        for (Long2ObjectMap.Entry<Crack> e : of(level).long2ObjectEntrySet()) {
            BlockPos p = BlockPos.of(e.getLongKey());
            if (Math.abs((p.getX() >> 4) - at.x) <= view && Math.abs((p.getZ() >> 4) - at.z) <= view) {
                pos.add(e.getLongKey());
                n.add(e.getValue().count);
            }
        }
        byte[] st = new byte[pos.size()];
        Arrays.fill(st, Message.Cracks.STAGE_UNKNOWN); // the client works stages out itself
        OreCrumbling.platform().send(player, new Message.Cracks(true, pos.toLongArray(), n.toIntArray(), st));
    }

    /** Tell the players who have these blocks loaded that their cracks are gone. */
    private static void sendRemoved(ServerLevel level, LongArrayList removed) {
        if (removed.isEmpty()) return;
        long[] pos = removed.toLongArray();
        byte[] st = new byte[pos.length];
        Arrays.fill(st, Message.Cracks.STAGE_NONE);
        List<BlockPos> blocks = new ArrayList<>(pos.length);
        for (long l : pos) blocks.add(BlockPos.of(l));
        sendToTracking(level, blocks, new Message.Cracks(false, pos, new int[pos.length], st));
    }

    /** Only the players who have these blocks' chunks loaded right now; nobody else learns where they are. */
    public static void sendToTracking(ServerLevel level, Iterable<BlockPos> blocks, Message message) {
        Set<ServerPlayer> to = new HashSet<>();
        LongOpenHashSet chunks = new LongOpenHashSet();
        for (BlockPos p : blocks) {
            ChunkPos c = new ChunkPos(p);
            if (chunks.add(c.toLong())) to.addAll(level.getChunkSource().chunkMap.getPlayers(c, false));
        }
        for (ServerPlayer p : to) OreCrumbling.platform().send(p, message);
    }
}
