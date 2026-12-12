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

/**
 * Dev-only scene recorder (./gradlew :fabric:runShowcase). Creates a flat world, builds a lit stone room with an
 * iron vein in the back wall, then mines the vein through the client's normal mining code (as if the attack key
 * were held), so the server, the anti-cheat and the crack/crumble effects all run exactly as in play.
 * Screenshots go to screenshots/ in the run folder: one before mining, one per crack stage, one mid-crumble and
 * one after. Every tick from just before the mining until after the crumble is also saved to frames/ (numbered
 * PNGs, 20 per second of game time), straight from the game's own image, for turning into a video with ffmpeg.
 * Closes the game when done. Never part of the released jars.
 */
public final class Showcase implements ClientModInitializer {
    /** The ore the player mines; the rest of the vein is around it in the back wall. */
    private static final BlockPos TARGET = new BlockPos(5, -59, 11);
    private static final List<String> SETUP = List.of(
            "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false",
            "gamerule sendCommandFeedback false", "gamerule announceAdvancements false", "time set noon", "weather clear",
            "fill -2 -61 -2 12 -52 13 minecraft:stone hollow",
            "fill -1 -60 -1 11 -60 11 minecraft:andesite replace minecraft:stone",
            "fill -1 -53 -1 11 -53 11 minecraft:light[level=15] replace minecraft:air",
            // The vein: in the back wall (z 12) and a few ores standing proud of it (z 11).
            "fill 4 -60 12 7 -57 12 minecraft:iron_ore",
            "fill 3 -59 12 3 -58 12 minecraft:iron_ore",
            "setblock 8 -58 12 minecraft:iron_ore",
            "setblock 5 -59 11 minecraft:iron_ore", "setblock 6 -59 11 minecraft:iron_ore",
            "setblock 5 -58 11 minecraft:iron_ore",
            "setblock 4 -57 12 minecraft:stone", "setblock 7 -60 12 minecraft:stone",
            "item replace entity @p weapon.mainhand with minecraft:iron_pickaxe",
            "tp @p 5.5 -60 8.7 0 15");

    private enum Phase { WAIT_TITLE, WAIT_WORLD, SETUP, SETTLE, MINE, CRUMBLE, DONE }

    private Phase phase = Phase.WAIT_TITLE;
    private int ticks;
    private int lastStage = Integer.MIN_VALUE;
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
                next(Phase.SETTLE);
            }
            case SETTLE -> {
                lookAt(mc);
                if (ticks == 40) recording = true;
                if (ticks == 60) {
                    shot(mc, "0_before");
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
                if (stage != lastStage && stage >= 0) {
                    lastStage = stage;
                    shot(mc, "1_stage_" + stage);
                }
            }
            case CRUMBLE -> {
                if (ticks == 4) shot(mc, "2_crumbling");
                if (ticks == 60) {
                    shot(mc, "3_after");
                    recording = false;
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

    /** Keep the camera on the target ore. */
    private static void lookAt(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 d = Vec3.atCenterOf(TARGET).subtract(eye);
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
