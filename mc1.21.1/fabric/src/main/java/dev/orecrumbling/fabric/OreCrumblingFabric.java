package dev.orecrumbling.fabric;

import dev.orecrumbling.OreCrumbling;
import dev.orecrumbling.ServerLogic;
import dev.orecrumbling.net.Message;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Fabric entrypoint (both sides): registers the messages and forwards server events to ServerLogic. */
public class OreCrumblingFabric implements ModInitializer {
    /** Our break hook runs after the default phase, so claim/protection mods get to cancel first. */
    private static final ResourceLocation LATE = OreCrumbling.id("late");

    @Override
    public void onInitialize() {
        OreCrumbling.init(new FabricPlatform());
        PayloadTypeRegistry.playS2C().register(Message.Cracks.TYPE, Message.Cracks.CODEC);
        PayloadTypeRegistry.playS2C().register(Message.Crumble.TYPE, Message.Crumble.CODEC);
        PayloadTypeRegistry.playS2C().register(Message.Config.TYPE, Message.Config.CODEC);

        ServerLifecycleEvents.SERVER_STARTING.register(server ->
                ServerLogic.onServerStarting(FabricLoader.getInstance().getConfigDir()));
        ServerTickEvents.END_SERVER_TICK.register(ServerLogic::onServerTick);

        PlayerBlockBreakEvents.BEFORE.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
        PlayerBlockBreakEvents.BEFORE.register(LATE, (level, player, pos, state, blockEntity) ->
                !(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)
                        || ServerLogic.onBreak(serverLevel, serverPlayer, pos, state));
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel) ServerLogic.onBrokenNormally(serverLevel, pos, state);
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> ServerLogic.onEntityJoin(level, entity));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerLogic.onPlayerJoin(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ServerLogic.onPlayerLeave(handler.player));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> ServerLogic.onPlayerChangedLevel(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> ServerLogic.onPlayerChangedLevel(newPlayer));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> ServerLogic.onTagsReloaded());
    }
}
