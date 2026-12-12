package dev.orecrumbling.forge;

import dev.orecrumbling.OreCrumbling;
import dev.orecrumbling.ServerLogic;
import dev.orecrumbling.client.ClientCracks;
import dev.orecrumbling.net.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Function;
import java.util.function.Supplier;

/** Forge entrypoint (both sides): registers the messages and forwards server events to ServerLogic. */
@Mod(OreCrumbling.MOD_ID)
public class OreCrumblingForge {
    private static final String NET_VERSION = "2";
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            OreCrumbling.id("main"), () -> NET_VERSION, NET_VERSION::equals, NET_VERSION::equals);

    @SuppressWarnings("removal")
    public OreCrumblingForge() {
        OreCrumbling.init(new ForgePlatform());
        registerMessage(0, Message.Cracks.class, Message.Cracks::read);
        registerMessage(1, Message.Crumble.class, Message.Crumble::read);
        registerMessage(2, Message.Config.class, Message.Config::read);

        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener((InterModEnqueueEvent e) -> {
            if (ModList.get().isLoaded("theoneprobe")) TopCompat.register();
        });

        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener((ServerStartingEvent e) -> ServerLogic.onServerStarting(FMLPaths.CONFIGDIR.get()));
        bus.addListener((TickEvent.ServerTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) ServerLogic.onServerTick(e.getServer());
        });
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

        if (FMLEnvironment.dist == Dist.CLIENT) ForgeClient.register();
    }

    private static <M extends Message> void registerMessage(int index, Class<M> type, Function<FriendlyByteBuf, M> reader) {
        CHANNEL.messageBuilder(type, index, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Message::write)
                .decoder(reader)
                .consumerMainThread((M message, Supplier<NetworkEvent.Context> ctx) -> {
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientCracks.handle(message));
                    ctx.get().setPacketHandled(true);
                })
                .add();
    }
}
