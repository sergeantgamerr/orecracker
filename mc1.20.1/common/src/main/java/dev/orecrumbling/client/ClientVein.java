package dev.orecrumbling.client;

import dev.orecrumbling.Veins;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Client-side vein lookups for the HUD, tooltips and break prediction. */
public final class ClientVein {
    /** The HUD and tooltips ask every frame; a vein search is reused for this many ticks. */
    private static final int CACHE_TICKS = 5;
    private static BlockPos lastPos;
    private static BlockState lastState;
    private static long lastTime = Long.MIN_VALUE;
    private static Veins.Vein last;

    private ClientVein() {}

    private static Veins.Vein cached(Level level, BlockPos pos, BlockState state) {
        long t = level.getGameTime();
        if (last == null || state != lastState || !pos.equals(lastPos) || t - lastTime > CACHE_TICKS || t < lastTime) {
            last = Veins.find(level, pos, state);
            lastPos = pos.immutable();
            lastState = state;
            lastTime = t;
        }
        return last;
    }

    /** The vein this player would crack by mining pos, or null if it would be mined normally. */
    public static @Nullable Veins.Vein crackable(Player player, Level level, BlockPos pos, boolean fresh) {
        BlockState state = level.getBlockState(pos);
        if (!Veins.shouldCrumble(player, state)) return null;
        Veins.Vein vein = fresh ? Veins.find(level, pos, state) : cached(level, pos, state);
        return vein.size() >= 2 ? vein : null;
    }

    /** Called from the mixin: keep the client from predicting the break of an ore that will only crack. */
    public static boolean shouldKeepBlock(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null && crackable(mc.player, mc.level, pos, true) != null;
    }
}
