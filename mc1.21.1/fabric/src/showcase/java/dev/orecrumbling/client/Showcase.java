package dev.orecrumbling.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Dev-only scene recorder (./gradlew :fabric:runShowcase). Creates a superflat world in daylight, places a 13-ore
 * diamond vein in the ground, and mines it through the client's normal mining code (as if the attack key were held),
 * so the server, the anti-cheat and the crack/crumble effects all run exactly as in play. The UI and hand are hidden.
 * <p>
 * A 13-ore vein needs 9 cracks, so each crack moves the texture up one stage and crack 9 crumbles it. Mining pauses
 * after every crack until the hit particles settle; after the cracks in {@link #STILLS} a screenshot is saved to
 * screenshots/crack_N.png. The crumbling hit is recorded tick by tick to frames/ (numbered PNGs, 20 per second of game
 * time) for turning into a video with ffmpeg. Closes the game when done. Never part of the released jars.
 */
public final class Showcase implements ClientModInitializer {
    /** The ore the player mines: the front of the vein, poking out of the grass. */
    private static final BlockPos TARGET = new BlockPos(0, -60, 3);
    /** Where the camera points: the middle of the visible vein, so it's centred in the frame. */
    private static final Vec3 AIM = new Vec3(0.6, -59.7, 3.8);
    private static final Set<Integer> STILLS = Set.of(2, 4, 7, 8);
    /** Ticks to wait after a crack before the next hit, so the hit particles are gone from the screenshot. */
    private static final int SETTLE_TICKS = 60;
    private static final List<String> SETUP = List.of(
            "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false",
            "gamerule sendCommandFeedback false", "gamerule announceAdvancements false", "time set 6000", "weather clear",
            // Superflat grass is the layer at y -61. The vein is sunk into the ground: four ores in the dirt below,
            // five in the grass layer, and four poking up out of it, the target at the front.
            "setblock 0 -62 3 minecraft:diamond_ore", "setblock 1 -62 3 minecraft:diamond_ore",
            "setblock 0 -62 4 minecraft:diamond_ore", "setblock -1 -62 4 minecraft:diamond_ore",
            "setblock -1 -61 3 minecraft:diamond_ore", "setblock 0 -61 3 minecraft:diamond_ore",
            "setblock 1 -61 3 minecraft:diamond_ore", "setblock 0 -61 4 minecraft:diamond_ore",
            "setblock 1 -61 4 minecraft:diamond_ore",
            "setblock 0 -60 3 minecraft:diamond_ore", "setblock 0 -60 4 minecraft:diamond_ore",
            "setblock 1 -60 4 minecraft:diamond_ore", "setblock 0 -59 4 minecraft:diamond_ore",
            "item replace entity @p weapon.mainhand with minecraft:diamond_pickaxe",
            "tp @p 1.6 -60 -0.7 0 20");

    private enum Phase { WAIT_TITLE, WAIT_WORLD, SETUP, SETTLE, MINE, PAUSE, CRUMBLE, DONE }

    private Phase phase = Phase.WAIT_TITLE;
    private int ticks;
    private int cracks;
    private boolean recording;
    private int frame;

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (phase == Phase.WAIT_TITLE && screen instanceof TitleScreen) {
                phase = Phase.WAIT_WORLD;
                createWorld(mc);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void createWorld(Minecraft mc) {
        String name = "showcase-" + System.currentTimeMillis();
        LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(0, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                mc.screen);
    }

    private void tick(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (phase == Phase.WAIT_TITLE || phase == Phase.DONE) return;
        if (mc.level == null || mc.player == null || server == null || mc.screen != null) return;
        if (recording) saveFrame(mc);
        ticks++;
        switch (phase) {
            case WAIT_WORLD -> {
                if (ticks >= 60) next(Phase.SETUP);
            }
            case SETUP -> {
                server.execute(() -> {
                    var source = server.createCommandSourceStack().withSuppressedOutput();
                    for (String command : SETUP) server.getCommands().performPrefixedCommand(source, command);
                });
                mc.options.hideGui = true;
                // Narrower view from further back: the vein stays big in the frame, and the drops land out of
                // pickup range so they stay visible.
                mc.options.fov().set(45);
                next(Phase.SETTLE);
            }
            case SETTLE -> {
                lookAt(mc);
                if (ticks == 60) {
                    shot(mc, "crack_0");
                    next(Phase.MINE);
                }
            }
            case MINE -> {
                lookAt(mc);
                if (mc.level.getBlockState(TARGET).isAir()) { // the vein crumbled
                    next(Phase.CRUMBLE);
                    return;
                }
                if (mc.gameMode.continueDestroyBlock(TARGET, Direction.NORTH)) {
                    mc.particleEngine.crack(TARGET, Direction.NORTH);
                    mc.player.swing(InteractionHand.MAIN_HAND);
                }
                int stage = ClientCracks.STAGE.getOrDefault(TARGET.asLong(), -1);
                if (stage + 1 > cracks) { // stage s is crack s + 1 for this vein
                    cracks = stage + 1;
                    mc.gameMode.stopDestroyBlock();
                    next(Phase.PAUSE);
                }
            }
            case PAUSE -> {
                lookAt(mc);
                if (ticks == SETTLE_TICKS) {
                    if (STILLS.contains(cracks)) shot(mc, "crack_" + cracks);
                    if (cracks == 8) recording = true; // the next hit crumbles the vein
                    next(Phase.MINE);
                }
            }
            case CRUMBLE -> {
                if (ticks == 60) {
                    recording = false;
                    shot(mc, "after");
                }
                if (ticks == 80) {
                    phase = Phase.DONE;
                    mc.stop();
                }
            }
            default -> { }
        }
    }

    private void next(Phase p) {
        phase = p;
        ticks = 0;
    }

    /** Keep the camera on the vein. Mining doesn't need the crosshair on the ore. */
    private static void lookAt(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 d = AIM.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        mc.player.setYRot(yaw);
        mc.player.setYHeadRot(yaw);
        mc.player.setXRot(pitch);
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> { });
    }

    /** The frame just drawn, read on the render thread and written to disk in the background. */
    private void saveFrame(Minecraft mc) {
        NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        Path file = mc.gameDirectory.toPath().resolve("frames").resolve(String.format("%05d.png", frame++));
        Util.ioPool().execute(() -> {
            try (image) {
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }
}
