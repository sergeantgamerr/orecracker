package dev.orecrumbling.client;

import dev.orecrumbling.Veins;
import dev.orecrumbling.compat.VeinTooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Client-side tooltip data for Jade and WTHIT, from the client's synced crack counts. */
public final class ClientVeinInfo {
    private ClientVeinInfo() {}

    /** Null unless this player would crack this ore: no tooltip for ores that would mine normally. */
    public static @Nullable VeinTooltip.Info get(Player player, Level level, BlockPos pos) {
        if (player == null) return null;
        Veins.Vein vein = ClientVein.crackable(player, level, pos, false);
        return vein == null ? null : VeinTooltip.build(level, vein, ClientCracks.total(vein));
    }
}
