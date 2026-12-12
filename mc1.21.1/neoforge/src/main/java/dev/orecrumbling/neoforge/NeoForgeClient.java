package dev.orecrumbling.neoforge;

import dev.orecrumbling.client.ClientCracks;
import dev.orecrumbling.client.CrumbleFx;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

/** Client-only event wiring. Only loaded on the physical client. */
final class NeoForgeClient {
    private NeoForgeClient() {}

    static void register() {
        ClientCracks.clear(); // no rules until a server with the mod sends them
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                CrumbleFx.renderLevel(e.getPoseStack(), e.getCamera().getPosition(),
                        e.getPartialTick().getGameTimeDeltaPartialTick(false));
            }
        });
        bus.addListener((ClientTickEvent.Post e) -> CrumbleFx.tick());
        bus.addListener((RenderGuiLayerEvent.Post e) -> {
            if (e.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
                CrumbleFx.renderHud(e.getGuiGraphics());
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ClientCracks.clear());
    }
}
