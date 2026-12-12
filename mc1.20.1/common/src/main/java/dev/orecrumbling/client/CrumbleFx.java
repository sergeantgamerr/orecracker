package dev.orecrumbling.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.orecrumbling.OreCrumbling;
import dev.orecrumbling.Veins;
import dev.orecrumbling.net.Message;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;

/**
 * Crack overlays, the crumble animation and the crosshair indicator. Loader modules call these from their
 * render / tick / HUD events.
 *
 * Crumble: each ore waits its turn (rippling outward from the broken ore, one layer every TICKS_PER_LAYER
 * ticks), rattling in half-pixel steps. Then it sinks and shrinks (a pixel off each side per tick),
 * accelerating downward and shedding debris, and bursts into block particles.
 */
public final class CrumbleFx {
    static final int TICKS_PER_LAYER = 2;
    static final int CRUMBLE_TICKS = 6;
    private static final int MAX_STAGE = Veins.STAGES - 1;
    private static final ResourceLocation[] CRACKS = new ResourceLocation[Veins.STAGES];
    /** Cracks further than this from the camera aren't drawn. */
    private static final int CRACK_RENDER_RANGE = 64;
    /** Crumble sounds and particles only within this distance of the camera. */
    private static final int EFFECT_RANGE = 48;
    // Per-tick budgets, so a huge vein can't flood the sound engine or the particle system.
    private static final int MAX_SOUNDS_PER_TICK = 8;
    private static final int MAX_BURSTS_PER_TICK = 24;
    private static final int MAX_DEBRIS_PER_TICK = 96;
    /** Crack stages worked out per frame for blocks from a join snapshot (each needs a vein search). */
    private static final int MAX_STAGE_LOOKUPS_PER_FRAME = 8;
    private static ItemStack icon; // created on first use, after mods have finished loading

    static {
        for (int i = 0; i < CRACKS.length; i++) CRACKS[i] = OreCrumbling.id("textures/block/ore_crack_" + i + ".png");
    }

    private CrumbleFx() {}

    /** How big a crumbling block is after this many ticks: a pixel off each side per tick. */
    private static float crumbleScale(int step) {
        return 1f - step * 2f / 16f;
    }

    /** How far it has sunk after this many ticks, faster each tick. */
    private static float crumbleDrop(int step) {
        return step * step / 64f;
    }

    // ---- World rendering ----

    /**
     * Call after entities/block entities are drawn. ps: a world-space pose stack without the camera's position
     * (we translate by -cam per block); cam: the camera position.
     */
    public static void renderLevel(PoseStack ps, Vec3 cam, float partial) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || (ClientCracks.STAGE.isEmpty() && ClientCracks.CRUMBLES.isEmpty())) return;

        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        MultiBufferSource.BufferSource crackBuf = mc.renderBuffers().crumblingBufferSource();
        MultiBufferSource.BufferSource ghostBuf = mc.renderBuffers().bufferSource();
        renderCracks(level, blocks, crackBuf, ps, cam);
        renderCrumbling(level, blocks, crackBuf, ghostBuf, ps, cam, partial);
        ghostBuf.endBatch();
        crackBuf.endBatch();
    }

    /** Crack overlays on ores that are still standing. */
    private static void renderCracks(ClientLevel level, BlockRenderDispatcher blocks,
                                     MultiBufferSource.BufferSource crackBuf, PoseStack ps, Vec3 cam) {
        int lookups = 0;
        for (Long2IntMap.Entry e : ClientCracks.STAGE.long2IntEntrySet()) {
            BlockPos pos = BlockPos.of(e.getLongKey());
            if (pos.distToCenterSqr(cam) > CRACK_RENDER_RANGE * CRACK_RENDER_RANGE) continue;
            BlockState state = level.getBlockState(pos);
            if (!Veins.crumbles(state)) continue;
            int stage = e.getIntValue();
            if (stage == Message.Cracks.STAGE_UNKNOWN) { // from a join/dimension snapshot: work it out once, nearby
                if (lookups++ >= MAX_STAGE_LOOKUPS_PER_FRAME) continue;
                Veins.Vein vein = Veins.find(level, pos, state);
                stage = Veins.stage(ClientCracks.total(vein), Veins.required(vein.size()));
                e.setValue(stage);
            }
            if (stage < 0) continue;
            ps.pushPose();
            ps.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
            drawCracks(blocks, crackBuf, ps, state, pos, level, Math.min(stage, MAX_STAGE));
            ps.popPose();
        }
    }

    /** Crumbling veins. The server removes the real blocks; we draw a stand-in until each one's turn is over. */
    private static void renderCrumbling(ClientLevel level, BlockRenderDispatcher blocks,
                                        MultiBufferSource.BufferSource crackBuf, MultiBufferSource.BufferSource ghostBuf,
                                        PoseStack ps, Vec3 cam, float partial) {
        long time = level.getGameTime();
        for (ClientCracks.CrumblingBlock c : ClientCracks.CRUMBLES) {
            float t = (time - c.start) + partial;
            if (t >= CRUMBLE_TICKS) continue;
            boolean realBlockThere = level.getBlockState(c.pos) == c.state; // removal not here yet
            ps.pushPose();
            ps.translate(c.pos.getX() - cam.x, c.pos.getY() - cam.y, c.pos.getZ() - cam.z);
            if (t < 0) {
                if (!realBlockThere) { // rattle in half-pixel steps, a new offset each tick
                    long h = Mth.getSeed(c.pos) ^ (time * 0x9E3779B97F4A7C15L);
                    ps.translate(((h & 3) - 1.5f) / 32f, 0, (((h >> 2) & 3) - 1.5f) / 32f);
                }
            } else {
                int step = Math.min(CRUMBLE_TICKS, (int) t + 1);
                float scale = crumbleScale(step);
                ps.translate(0.5, -crumbleDrop(step), 0.5);
                ps.scale(scale, scale, scale);
                ps.translate(-0.5, 0, -0.5);
            }
            if (!realBlockThere || t >= 0) {
                blocks.renderSingleBlock(c.state, ps, ghostBuf, LevelRenderer.getLightColor(level, c.pos),
                        OverlayTexture.NO_OVERLAY);
            }
            drawCracks(blocks, crackBuf, ps, c.state, c.pos, level, MAX_STAGE);
            ps.popPose();
        }
    }

    private static void drawCracks(BlockRenderDispatcher blocks, MultiBufferSource.BufferSource buf, PoseStack ps,
                                   BlockState state, BlockPos pos, Level level, int stage) {
        PoseStack.Pose last = ps.last();
        VertexConsumer vc = new SheetedDecalTextureGenerator(
                buf.getBuffer(RenderType.crumbling(CRACKS[stage])), last.pose(), last.normal(), 1.0f);
        blocks.renderBreakingTexture(state, pos, level, ps, vc);
    }

    // ---- Sounds and particles ----

    /** Call once per client tick (end of tick). */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        ClientCracks.tick(level);
        if (ClientCracks.CRUMBLES.isEmpty()) return;
        long time = level.getGameTime();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        int sounds = 0, bursts = 0, debris = 0;
        Iterator<ClientCracks.CrumblingBlock> it = ClientCracks.CRUMBLES.iterator();
        while (it.hasNext()) {
            ClientCracks.CrumblingBlock c = it.next();
            long age = time - c.start;
            if (age < 0) continue;
            boolean near = c.pos.distToCenterSqr(cam) < EFFECT_RANGE * EFFECT_RANGE;
            SoundType sound = c.state.getSoundType();
            if (c.lastStep < 0 && near && sounds < MAX_SOUNDS_PER_TICK) { // its turn: a crunch as it gives way
                sounds++;
                play(level, c, sound.getHitSound(), (sound.getVolume() + 1f) / 3f, sound.getPitch() * 0.6f);
            }
            while (c.lastStep < Math.min(age, CRUMBLE_TICKS)) {
                c.lastStep++;
                if (near && debris < MAX_DEBRIS_PER_TICK) debris += shedDebris(level, c, c.lastStep);
            }
            if (age >= CRUMBLE_TICKS) {
                if (near && bursts++ < MAX_BURSTS_PER_TICK) level.addDestroyBlockEffect(c.pos, c.state);
                if (near && sounds++ < MAX_SOUNDS_PER_TICK) {
                    play(level, c, sound.getBreakSound(), (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f);
                }
                it.remove();
            }
        }
    }

    private static void play(ClientLevel level, ClientCracks.CrumblingBlock c, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(c.pos.getX() + 0.5, c.pos.getY() + 0.5, c.pos.getZ() + 0.5, sound,
                SoundSource.BLOCKS, volume, pitch, false);
    }

    /** A few chips and some dust falling off a shrinking block. Returns the number of particles added. */
    private static int shedDebris(ClientLevel level, ClientCracks.CrumblingBlock c, int step) {
        RandomSource r = level.random;
        float size = crumbleScale(step);
        double baseY = c.pos.getY() - crumbleDrop(step);
        BlockParticleOption chunk = new BlockParticleOption(ParticleTypes.BLOCK, c.state);
        for (int i = 0; i < 3; i++) {
            level.addParticle(chunk,
                    c.pos.getX() + 0.5 + (r.nextDouble() - 0.5) * size,
                    baseY + r.nextDouble() * size,
                    c.pos.getZ() + 0.5 + (r.nextDouble() - 0.5) * size,
                    (r.nextDouble() - 0.5) * 0.15, 0.05, (r.nextDouble() - 0.5) * 0.15);
        }
        level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, c.state),
                c.pos.getX() + 0.5 + (r.nextDouble() - 0.5) * size, baseY, c.pos.getZ() + 0.5 + (r.nextDouble() - 0.5) * size,
                0, 0, 0);
        return 4;
    }

    // ---- HUD ----

    /** Small pickaxe beside the crosshair when looking at a vein that will crack. */
    public static void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        if (ClientVein.crackable(mc.player, mc.level, hit.getBlockPos(), false) == null) return;

        if (icon == null) icon = new ItemStack(Items.IRON_PICKAXE);
        g.pose().pushPose();
        // Just right of and above the crosshair's centre, at 10x10 pixels (items draw at 16x16).
        g.pose().translate(g.guiWidth() / 2f + 6, g.guiHeight() / 2f - 5, 0);
        g.pose().scale(10f / 16f, 10f / 16f, 1f);
        g.renderItem(icon, 0, 0);
        g.pose().popPose();
    }
}
