package dev.orecrumbling.neoforge;

import dev.orecrumbling.compat.VeinTooltip;

import mcjty.theoneprobe.api.ElementAlignment;
import mcjty.theoneprobe.api.IProbeHitData;
import mcjty.theoneprobe.api.IProbeInfo;
import mcjty.theoneprobe.api.IProbeInfoProvider;
import mcjty.theoneprobe.api.ITheOneProbe;
import mcjty.theoneprobe.api.ProbeMode;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.InterModComms;

import java.util.function.Function;

/**
 * The One Probe plugin. Only touched when TOP is installed (see OreCrumblingNeoForge). TOP builds probe info on the
 * server, so this reads the authoritative crack counts directly; VeinTooltip.server caches each player's vein.
 */
final class TopCompat implements Function<ITheOneProbe, Void>, IProbeInfoProvider {
    static void register() {
        InterModComms.sendTo("theoneprobe", "getTheOneProbe", TopCompat::new);
    }

    @Override
    public Void apply(ITheOneProbe probe) {
        probe.registerProvider(this);
        return null;
    }

    @Override
    public ResourceLocation getID() {
        return VeinTooltip.PLUGIN;
    }

    @Override
    public void addProbeInfo(ProbeMode mode, IProbeInfo probeInfo, Player player, Level level, BlockState state, IProbeHitData hit) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        VeinTooltip.Info info = VeinTooltip.server(player, serverLevel, hit.getPos(), state);
        if (info == null) return;

        IProbeInfo row = probeInfo.horizontal(probeInfo.defaultLayoutStyle().alignment(ElementAlignment.ALIGN_CENTER));
        row.text(info.crackText());
        for (ItemStack stack : info.blocks()) {
            if (stack.getCount() <= 64) {
                row.item(stack);
            } else { // TOP sends stack sizes as a byte; show big counts as text instead
                row.item(new ItemStack(stack.getItem()));
                row.text(Component.literal("x" + stack.getCount()));
            }
        }
    }
}
