package dev.orecrumbling.compat;

import dev.orecrumbling.CrackStore;
import dev.orecrumbling.OreCrumbling;
import dev.orecrumbling.Veins;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the Jade / WTHIT / The One Probe tooltips show:
 * one row with "3/8 cracks" followed by an icon per ore type in the vein with its count.
 */
public final class VeinTooltip {
    public static final ResourceLocation PLUGIN = OreCrumbling.id("plugin");
    public static final ResourceLocation SHOW_CRACKS = OreCrumbling.id("show_num_cracks_remaining");
    public static final ResourceLocation SHOW_BLOCK_COUNTS = OreCrumbling.id("show_vein_block_counts");

    /** Cracks so far, cracks needed, and one stack per kind of block in the vein (count = how many). */
    public record Info(int cracks, int required, List<ItemStack> blocks) {
        public Component crackText() {
            return Component.translatable("orecrumbling.waila.x_out_of_y_cracks", cracks, required);
        }
    }

    /** The vein each player last probed, kept until they look at a block outside it. */
    private record Probed(ServerLevel level, Veins.Vein vein, LongOpenHashSet blocks, Info info) {}

    private static final Map<UUID, Probed> PROBED = new HashMap<>();

    private VeinTooltip() {}

    /** A server is starting: forget everything from the last one. */
    public static void reset() {
        PROBED.clear();
    }

    public static void forget(ServerPlayer player) {
        PROBED.remove(player.getUUID());
    }

    /**
     * Server-side lookup (The One Probe builds its tooltip on the server). Null unless this player would crack it.
     * The vein is searched once when the player looks at it and reused while they keep looking at blocks in it;
     * only the crack count is refreshed. A probe held on one vein therefore costs no searches.
     */
    public static @Nullable Info server(Player player, ServerLevel level, BlockPos pos, BlockState state) {
        if (!Veins.shouldCrumble(player, state)) return null;
        Probed last = PROBED.get(player.getUUID());
        if (last == null || last.level != level || !last.blocks.contains(pos.asLong())) {
            Veins.Vein vein = Veins.find(level, pos, state);
            if (vein.size() < 2) {
                PROBED.remove(player.getUUID());
                return null;
            }
            LongOpenHashSet blocks = new LongOpenHashSet(vein.size());
            for (BlockPos p : vein.blocks()) blocks.add(p.asLong());
            last = new Probed(level, vein, blocks, build(level, vein, 0));
            PROBED.put(player.getUUID(), last);
        }
        Info info = last.info;
        return new Info(Math.min(CrackStore.total(level, last.vein), info.required), info.required, info.blocks);
    }

    public static Info build(Level level, Veins.Vein vein, int cracks) {
        int required = Veins.required(vein.size());
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (BlockPos p : vein.blocks()) {
            Item item = level.getBlockState(p).getBlock().asItem();
            if (item != Items.AIR) counts.merge(item, 1, Integer::sum);
        }
        List<ItemStack> blocks = new ArrayList<>(counts.size());
        counts.forEach((item, n) -> blocks.add(new ItemStack(item, n)));
        return new Info(Math.min(cracks, required), required, blocks);
    }
}
