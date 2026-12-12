package dev.orecrumbling.fabric;

import dev.orecrumbling.client.ClientCracks;
import dev.orecrumbling.client.CrumbleFx;
import dev.orecrumbling.net.Message;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.resources.ResourceLocation;

/** Fabric client entrypoint: message handlers and the render, tick and HUD hooks. */
public class OreCrumblingFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientCracks.clear(); // no rules until a server with the mod sends them
        for (ResourceLocation id : new ResourceLocation[]{Message.CRACKS, Message.CRUMBLE, Message.CONFIG}) {
            ClientPlayNetworking.registerGlobalReceiver(id, (client, handler, buf, sender) -> {
                Message message = Message.read(id, buf); // decode now; the buffer is freed afterwards
                if (message != null) client.execute(() -> ClientCracks.handle(message));
            });
        }

        WorldRenderEvents.AFTER_ENTITIES.register(ctx ->
                CrumbleFx.renderLevel(ctx.matrixStack(), ctx.camera().getPosition(), ctx.tickDelta()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> CrumbleFx.tick());
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> CrumbleFx.renderHud(graphics));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientCracks.clear());
    }
}
