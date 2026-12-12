package dev.orecrumbling.neoforge;

import dev.orecrumbling.OreCrumbling;
import dev.orecrumbling.ServerLogic;
import dev.orecrumbling.client.ClientCracks;
import dev.orecrumbling.net.Message;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** NeoForge entrypoint (both sides): registers the messages and forwards server events to ServerLogic. */
@Mod(OreCrumbling.MOD_ID)
public class OreCrumblingNeoForge {
    private static final String NET_VERSION = "2";

    public OreCrumblingNeoForge(IEventBus modBus) {
        OreCrumbling.init(new NeoForgePlatform());

        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            PayloadRegistrar r = e.registrar(NET_VERSION); // handlers run on the main thread
            r.playToClient(Message.Cracks.TYPE, Message.Cracks.CODEC, (m, ctx) -> ClientCracks.handle(m));
            r.playToClient(Message.Crumble.TYPE, Message.Crumble.CODEC, (m, ctx) -> ClientCracks.handle(m));
            r.playToClient(Message.Config.TYPE, Message.Config.CODEC, (m, ctx) -> ClientCracks.handle(m));
        });
        modBus.addListener((InterModEnqueueEvent e) -> {
            if (ModList.get().isLoaded("theoneprobe")) TopCompat.register();
        });

        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerStartingEvent e) -> ServerLogic.onServerStarting(FMLPaths.CONFIGDIR.get()));
        bus.addListener((ServerTickEvent.Post e) -> ServerLogic.onServerTick(e.getServer()));
        // LOW: claim/protection mods that cancel the break get to go first (cancelled events never reach us).
        bus.addListener(EventPriority.LOW, (BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level && e.getPlayer() instanceof ServerPlayer player
                    && !ServerLogic.onBreak(level, player, e.getPos(), e.getState())) {
                e.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.LOWEST, (BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level) ServerLogic.onBrokenNormally(level, e.getPos(), e.getState());
        });
        bus.addListener((EntityJoinLevelEvent e) -> ServerLogic.onEntityJoin(e.getLevel(), e.getEntity()));
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) ServerLogic.onPlayerJoin(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) ServerLogic.onPlayerChangedLevel(p);
        });
        bus.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) ServerLogic.onPlayerChangedLevel(p);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) ServerLogic.onPlayerLeave(p);
        });
        bus.addListener((TagsUpdatedEvent e) -> ServerLogic.onTagsReloaded());

        if (FMLEnvironment.dist == Dist.CLIENT) NeoForgeClient.register();
    }
}
