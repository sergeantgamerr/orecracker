package dev.orecrumbling.forge;

import dev.orecrumbling.client.ClientCracks;
import dev.orecrumbling.client.CrumbleFx;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** Client-only event wiring. Only loaded on the physical client. */
final class ForgeClient {
    private ForgeClient() {}

    static void register() {
        ClientCracks.clear(); // no rules until a server with the mod sends them
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                CrumbleFx.renderLevel(e.getPoseStack(), e.getCamera().getPosition(), e.getPartialTick());
            }
        });
        bus.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) CrumbleFx.tick();
        });
        bus.addListener((RenderGuiOverlayEvent.Post e) -> {
            if (e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) {
                CrumbleFx.renderHud(e.getGuiGraphics());
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ClientCracks.clear());
    }
}
