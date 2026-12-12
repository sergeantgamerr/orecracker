package dev.orecrumbling.compat;

import dev.orecrumbling.client.ClientVeinInfo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec2;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.IElement;
import snownee.jade.api.ui.IElementHelper;

import java.util.ArrayList;
import java.util.List;

/** Jade plugin. Only loaded by Jade, so Jade stays optional. */
@WailaPlugin
public class JadeCompat implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.addConfig(VeinTooltip.SHOW_BLOCK_COUNTS, true);
        registration.addConfig(VeinTooltip.SHOW_CRACKS, true);
        registration.registerBlockComponent(Provider.INSTANCE, Block.class);
    }

    public enum Provider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            boolean cracks = config.get(VeinTooltip.SHOW_CRACKS);
            boolean blocks = config.get(VeinTooltip.SHOW_BLOCK_COUNTS);
            if (!cracks && !blocks) return;
            VeinTooltip.Info info = ClientVeinInfo.get(accessor.getPlayer(), accessor.getLevel(), accessor.getPosition());
            if (info == null) return;

            IElementHelper h = tooltip.getElementHelper();
            List<IElement> row = new ArrayList<>();
            if (cracks) row.add(h.text(info.crackText()));
            if (blocks) {
                for (ItemStack stack : info.blocks()) {
                    row.add(h.item(stack, 1f, Integer.toString(stack.getCount())).translate(new Vec2(0, -1.5f)));
                }
            }
            tooltip.add(row);
        }

        @Override
        public ResourceLocation getUid() {
            return VeinTooltip.PLUGIN;
        }
    }
}
