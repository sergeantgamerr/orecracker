package dev.orecrumbling.client;

import dev.orecrumbling.CrumbleConfig;
import dev.orecrumbling.Veins;
import dev.orecrumbling.net.Message;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** Client copy of crack counts/stages, plus running crumble animations. Fed by the server's messages. */
public final class ClientCracks {
    static final Long2IntOpenHashMap CRACKS = new Long2IntOpenHashMap();
    static final Long2IntOpenHashMap STAGE = new Long2IntOpenHashMap();
    static final List<CrumblingBlock> CRUMBLES = new ArrayList<>();
    private static final int MAX_CRUMBLES = 8192;
    /** How often to drop cracks in chunks this client has unloaded. */
    private static final int SWEEP_INTERVAL_TICKS = 20;

    /** One ore of a crumbling vein: shakes until its turn, then crumbles away. */
    static final class CrumblingBlock {
        final BlockPos pos;
        final BlockState state;
        final long start; // game time this ore starts crumbling
        int lastStep = -1;

        CrumblingBlock(BlockPos pos, BlockState state, long start) {
            this.pos = pos;
            this.state = state;
            this.start = start;
        }
    }

    private ClientCracks() {}

    /** Called by the loader's network code, on the client thread. */
    public static void handle(Message message) {
        if (message instanceof Message.Cracks m) apply(m);
        else if (message instanceof Message.Crumble m) crumble(m);
        else if (message instanceof Message.Config m) CrumbleConfig.applyFromServer(m.toml());
    }

    private static void apply(Message.Cracks p) {
        if (p.replaceAll()) {
            CRACKS.clear();
            STAGE.clear();
        }
        for (int i = 0; i < p.pos().length; i++) {
            long k = p.pos()[i];
            if (p.cracks()[i] <= 0) {
                CRACKS.remove(k);
                STAGE.remove(k);
            } else {
                CRACKS.put(k, p.cracks()[i]);
                STAGE.put(k, p.stage()[i]);
            }
        }
    }

    private static void crumble(Message.Crumble p) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        for (int i = 0; i < p.pos().length; i++) {
            long k = p.pos()[i];
            CRACKS.remove(k);
            STAGE.remove(k);
            if (CRUMBLES.size() >= MAX_CRUMBLES) continue;
            BlockState state = Block.stateById(p.stateIds()[i]);
            CRUMBLES.add(new CrumblingBlock(BlockPos.of(k), state, now + (long) p.depth()[i] * CrumbleFx.TICKS_PER_LAYER));
        }
    }

    /**
     * Once a second: forget cracks in chunks this client no longer has. The server forgets them too once nobody
     * has the chunk loaded, so keeping them would show stale cracks on return.
     */
    static void tick(ClientLevel level) {
        if (CRACKS.isEmpty() || level.getGameTime() % SWEEP_INTERVAL_TICKS != 0) return;
        CRACKS.keySet().removeIf((long k) -> {
            boolean gone = !level.hasChunk(SectionPos.blockToSectionCoord(BlockPos.getX(k)),
                    SectionPos.blockToSectionCoord(BlockPos.getZ(k)));
            if (gone) STAGE.remove(k);
            return gone;
        });
    }

    public static int total(Veins.Vein vein) {
        int sum = 0;
        for (BlockPos p : vein.blocks()) sum += CRACKS.get(p.asLong());
        return sum;
    }

    /** Leaving a world or server: forget its cracks and its rules until the next server sends them. */
    public static void clear() {
        CrumbleConfig.awaitServer();
        CRACKS.clear();
        STAGE.clear();
        CRUMBLES.clear();
    }
}
