package dev.orecrumbling.compat;

import dev.orecrumbling.client.ClientVeinInfo;
import mcp.mobius.waila.api.IBlockAccessor;
import mcp.mobius.waila.api.IBlockComponentProvider;
import mcp.mobius.waila.api.IPluginConfig;
import mcp.mobius.waila.api.IRegistrar;
import mcp.mobius.waila.api.ITooltip;
import mcp.mobius.waila.api.ITooltipLine;
import mcp.mobius.waila.api.IWailaPlugin;
import mcp.mobius.waila.api.TooltipPosition;
import mcp.mobius.waila.api.component.ItemComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** WTHIT plugin, registered through waila_plugins.json so it only loads when WTHIT is installed. */
public class WthitCompat implements IWailaPlugin {
    @Override
    public void register(IRegistrar registrar) {
        registrar.addConfig(VeinTooltip.SHOW_BLOCK_COUNTS, true);
        registrar.addConfig(VeinTooltip.SHOW_CRACKS, true);
        registrar.addComponent(Provider.INSTANCE, TooltipPosition.BODY, Block.class);
    }

    public enum Provider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendBody(ITooltip tooltip, IBlockAccessor accessor, IPluginConfig config) {
            boolean cracks = config.getBoolean(VeinTooltip.SHOW_CRACKS);
            boolean blocks = config.getBoolean(VeinTooltip.SHOW_BLOCK_COUNTS);
            if (!cracks && !blocks) return;
            VeinTooltip.Info info = ClientVeinInfo.get(accessor.getPlayer(), accessor.getLevel(), accessor.getPosition());
            if (info == null) return;

            ITooltipLine line = tooltip.addLine();
            if (cracks) line.with(info.crackText());
            if (blocks) {
                for (ItemStack stack : info.blocks()) line.with(new ItemComponent(stack));
            }
        }
    }
}
