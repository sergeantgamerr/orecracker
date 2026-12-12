package dev.orecrumbling.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.orecrumbling.client.ClientCracks;
import dev.orecrumbling.client.CrumbleFx;
import dev.orecrumbling.net.Message;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

/** Fabric client entrypoint: message handlers and the render, tick and HUD hooks. */
public class OreCrumblingFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientCracks.clear(); // no rules until a server with the mod sends them
        // Payload handlers run on the client thread.
        ClientPlayNetworking.registerGlobalReceiver(Message.Cracks.TYPE, (message, ctx) -> ClientCracks.handle(message));
        ClientPlayNetworking.registerGlobalReceiver(Message.Crumble.TYPE, (message, ctx) -> ClientCracks.handle(message));
        ClientPlayNetworking.registerGlobalReceiver(Message.Config.TYPE, (message, ctx) -> ClientCracks.handle(message));

        WorldRenderEvents.AFTER_ENTITIES.register(ctx -> {
            // Since 1.20.5 the camera rotation lives in the model-view matrix; this stack only gets our translation.
            PoseStack ps = ctx.matrixStack() != null ? ctx.matrixStack() : new PoseStack();
            CrumbleFx.renderLevel(ps, ctx.camera().getPosition(), ctx.tickCounter().getGameTimeDeltaPartialTick(false));
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> CrumbleFx.tick());
        HudRenderCallback.EVENT.register((graphics, tickCounter) -> CrumbleFx.renderHud(graphics));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientCracks.clear());
    }
}
