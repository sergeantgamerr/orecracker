package dev.orecrumbling.gametest;

import com.mojang.authlib.GameProfile;
import dev.orecrumbling.CrackStore;
import dev.orecrumbling.CrumbleConfig;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * Headless tests of the server-side behaviour, run by each loader's game test server (./gradlew runGametest).
 * A survival test player mines through the loader's normal break path, so the loader's break events and the
 * mod's hooks all run exactly as in game. Each test builds its own vein along x from (1, 2, 2) in an empty
 * 8x8x8 area. Dev only: none of this is in the released jars.
 *
 * With the default config a vein of 2 ores needs 2 cracks, 3 needs 3, 4 needs 4, 5 needs 5 and 20 needs 12.
 */
public final class CrumbleTests {
    private static final BlockPos ORIGIN = new BlockPos(1, 2, 2);

    private CrumbleTests() {}

    // ---- Tests ----

    /** Hits crack the vein without breaking anything, the last hit crumbles it all, every hit costs durability. */
    public static void crackThenCrumble(GameTestHelper h) {
        vein(h, Blocks.IRON_ORE, 5);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        GameTestSequence s = h.startSequence();
        for (int i = 1; i <= 4; i++) {
            int hits = i;
            hit(s, h, p).thenExecute(() -> {
                assertVein(h, Blocks.IRON_ORE, 0, 5);
                h.assertTrue(cracks(h, 5) == hits, "expected " + hits + " cracks, got " + cracks(h, 5));
            });
        }
        hit(s, h, p).thenExecute(() -> {
            assertVein(h, Blocks.IRON_ORE, 5, 5);
            h.assertTrue(dropped(h, Items.RAW_IRON) == 5, "expected 5 raw iron at the broken ore, got " + dropped(h, Items.RAW_IRON));
            int damage = p.getMainHandItem().getDamageValue();
            h.assertTrue(damage == 5, "expected 5 durability used (one per hit), got " + damage);
            h.assertTrue(cracks(h, 5) == 0, "cracks left behind after the crumble");
        });
        done(s, h, p);
    }

    /** Stone and deepslate versions of the same ore are one vein. */
    public static void mixedVariantsAreOneVein(GameTestHelper h) {
        vein(h, Blocks.IRON_ORE, 4);
        for (int i = 1; i < 4; i += 2) h.setBlock(ORIGIN.east(i), Blocks.DEEPSLATE_IRON_ORE);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        GameTestSequence s = h.startSequence();
        for (int i = 0; i < 3; i++) hit(s, h, p);
        s.thenExecute(() -> h.assertBlockPresent(Blocks.DEEPSLATE_IRON_ORE, ORIGIN.east(3)));
        hit(s, h, p).thenExecute(() -> {
            for (int i = 0; i < 4; i++) h.assertBlockPresent(Blocks.AIR, ORIGIN.east(i));
        });
        done(s, h, p);
    }

    /** The crumble harvests with the held tool: Silk Touch gives the ore blocks. */
    public static void silkTouchApplies(GameTestHelper h) {
        vein(h, Blocks.IRON_ORE, 3);
        ItemStack tool = new ItemStack(Items.IRON_PICKAXE);
        tool.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        ServerPlayer p = player(h, tool);
        GameTestSequence s = h.startSequence();
        for (int i = 0; i < 3; i++) hit(s, h, p);
        s.thenExecute(() -> h.assertTrue(dropped(h, Items.IRON_ORE) == 3,
                "expected 3 iron ore blocks, got " + dropped(h, Items.IRON_ORE)));
        done(s, h, p);
    }

    /** Fortune applies to every ore: Fortune III on 20 diamond ores gives more than 20 diamonds. */
    public static void fortuneApplies(GameTestHelper h) {
        int n = 20;
        for (int i = 0; i < n; i++) h.setBlock(ORIGIN.offset(i % 5, i / 5, 0), Blocks.DIAMOND_ORE);
        floor(h);
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        tool.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.FORTUNE), 3);
        ServerPlayer p = player(h, tool);
        GameTestSequence s = h.startSequence();
        int hits = dev.orecrumbling.Veins.required(n);
        for (int i = 1; i < hits; i++) hit(s, h, p);
        s.thenExecute(() -> {
            mine(h, p);
            int got = dropped(h, Items.DIAMOND);
            h.assertTrue(got > n, "Fortune III on " + n + " diamond ores gave only " + got + " diamonds");
        });
        done(s, h, p);
    }

    /** XP is the same as mining each ore by hand (diamond ore: 3 - 7 each), not doubled or lost. */
    public static void xpMatchesHandMining(GameTestHelper h) {
        vein(h, Blocks.DIAMOND_ORE, 4);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        GameTestSequence s = h.startSequence();
        for (int i = 0; i < 3; i++) hit(s, h, p);
        s.thenExecute(() -> {
            mine(h, p); // the crumbling hit; XP is counted at once, before orbs can merge or be picked up
            int xp = h.getLevel().getEntitiesOfClass(ExperienceOrb.class, new AABB(h.absolutePos(ORIGIN)).inflate(1.5))
                    .stream().mapToInt(ExperienceOrb::getValue).sum();
            h.assertTrue(xp >= 3 * 4 && xp <= 7 * 4, "4 diamond ores gave " + xp + " XP, expected 12 - 28");
        });
        done(s, h, p);
    }

    /** A second hit sooner than the block could really be mined is ignored (anti-cheat). */
    public static void tooFastIsIgnored(GameTestHelper h) {
        vein(h, Blocks.IRON_ORE, 3);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        h.startSequence()
                .thenExecute(() -> mine(h, p))
                .thenIdle(1)
                .thenExecute(() -> mine(h, p))
                .thenExecute(() -> {
                    assertVein(h, Blocks.IRON_ORE, 0, 3);
                    h.assertTrue(cracks(h, 3) == 1, "the early hit counted: " + cracks(h, 3) + " cracks");
                })
                .thenExecute(() -> remove(h, p))
                .thenSucceed();
    }

    /** Sneaking mines one ore normally, and that clears the cracks it had. */
    public static void sneakingMinesNormally(GameTestHelper h) {
        vein(h, Blocks.IRON_ORE, 3);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        GameTestSequence s = h.startSequence();
        hit(s, h, p).thenExecute(() -> {
            h.assertTrue(CrackStore.get(h.getLevel(), h.absolutePos(ORIGIN)) == 1, "first hit didn't crack");
            p.setShiftKeyDown(true);
            mine(h, p);
            h.assertBlockPresent(Blocks.AIR, ORIGIN);
            h.assertBlockPresent(Blocks.IRON_ORE, ORIGIN.east());
            h.assertTrue(CrackStore.get(h.getLevel(), h.absolutePos(ORIGIN)) == 0, "mined ore kept its cracks");
        });
        done(s, h, p);
    }

    /** A tool that can't harvest the ore mines it normally (requireCorrectTool). */
    public static void wrongToolMinesNormally(GameTestHelper h) {
        vein(h, Blocks.DIAMOND_ORE, 2);
        ServerPlayer p = player(h, new ItemStack(Items.STONE_PICKAXE));
        h.startSequence()
                .thenExecute(() -> mine(h, p))
                .thenExecute(() -> {
                    h.assertBlockPresent(Blocks.AIR, ORIGIN);
                    h.assertBlockPresent(Blocks.DIAMOND_ORE, ORIGIN.east());
                })
                .thenExecute(() -> remove(h, p))
                .thenSucceed();
    }

    /** A single ore with no vein just mines. */
    public static void loneOreMinesNormally(GameTestHelper h) {
        vein(h, Blocks.IRON_ORE, 1);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        h.startSequence()
                .thenExecute(() -> mine(h, p))
                .thenExecute(() -> h.assertBlockPresent(Blocks.AIR, ORIGIN))
                .thenExecute(() -> remove(h, p))
                .thenSucceed();
    }

    /** maxCrumbleDistance: ores further than that from the hit one aren't part of the vein. */
    public static void distanceLimit(GameTestHelper h) {
        int old = CrumbleConfig.maxCrumbleDistance;
        CrumbleConfig.maxCrumbleDistance = 2;
        vein(h, Blocks.IRON_ORE, 6);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        GameTestSequence s = h.startSequence();
        for (int i = 0; i < 3; i++) hit(s, h, p); // the vein is the 3 ores within 2 blocks: 3 cracks
        s.thenExecute(() -> {
            CrumbleConfig.maxCrumbleDistance = old;
            assertVein(h, Blocks.IRON_ORE, 3, 6);
        });
        done(s, h, p);
    }

    /** crackTimeoutMinutes: a vein's cracks fade once it hasn't been hit for that long. */
    public static void cracksTimeOut(GameTestHelper h) {
        int old = CrumbleConfig.crackTimeoutMinutes;
        CrumbleConfig.crackTimeoutMinutes = 1;
        vein(h, Blocks.IRON_ORE, 3);
        ServerPlayer p = player(h, new ItemStack(Items.IRON_PICKAXE));
        h.startSequence()
                .thenExecute(() -> mine(h, p))
                .thenExecute(() -> h.assertTrue(cracks(h, 3) == 1, "first hit didn't crack"))
                .thenIdle(50 * 20)
                .thenExecute(() -> h.assertTrue(cracks(h, 3) == 1, "cracks faded before the timeout"))
                .thenIdle(12 * 20)
                .thenExecute(() -> {
                    CrumbleConfig.crackTimeoutMinutes = old;
                    h.assertTrue(cracks(h, 3) == 0, "cracks still there after the timeout");
                    assertVein(h, Blocks.IRON_ORE, 0, 3);
                })
                .thenExecute(() -> remove(h, p))
                .thenSucceed();
    }

    // ---- Helpers ----

    /** n blocks in a row along x from ORIGIN, on a stone floor that catches the drops. */
    private static void vein(GameTestHelper h, Block block, int n) {
        floor(h);
        for (int i = 0; i < n; i++) h.setBlock(ORIGIN.east(i), block);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
    }

    /** The first `gone` blocks of the row are air and the rest are still `block`. */
    private static void assertVein(GameTestHelper h, Block block, int gone, int n) {
        for (int i = 0; i < n; i++) h.assertBlockPresent(i < gone ? Blocks.AIR : block, ORIGIN.east(i));
    }

    private static int cracks(GameTestHelper h, int n) {
        int sum = 0;
        for (int i = 0; i < n; i++) sum += CrackStore.get(h.getLevel(), h.absolutePos(ORIGIN.east(i)));
        return sum;
    }

    /** Items of this kind lying at the hit ore (where gatherDrops puts a crumbled vein's drops). */
    private static int dropped(GameTestHelper h, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(ORIGIN)).inflate(1.5)).stream()
                .filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** The player finishes mining the block at ORIGIN, through the normal server break path. */
    private static void mine(GameTestHelper h, ServerPlayer p) {
        p.gameMode.destroyBlock(h.absolutePos(ORIGIN));
    }

    /** Mine ORIGIN, then wait as long as really mining it would take, so the anti-cheat accepts the next hit. */
    private static GameTestSequence hit(GameTestSequence s, GameTestHelper h, ServerPlayer p) {
        BlockPos pos = h.absolutePos(ORIGIN);
        float perTick = h.getLevel().getBlockState(pos).getDestroyProgress(p, h.getLevel(), pos);
        int wait = perTick > 0 ? (int) Math.ceil(1 / perTick) + 1 : 1;
        return s.thenExecute(() -> mine(h, p)).thenIdle(wait);
    }

    private static void done(GameTestSequence s, GameTestHelper h, ServerPlayer p) {
        s.thenExecute(() -> remove(h, p)).thenSucceed();
    }

    /** A survival player standing 3 blocks from the vein (out of pickup range of its drops), holding tool. Like vanilla's mock player, but survival. */
    private static ServerPlayer player(GameTestHelper h, ItemStack tool) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "crumble-test"), false);
        ServerPlayer p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        BlockPos at = h.absolutePos(ORIGIN.north(3));
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        p.setGameMode(GameType.SURVIVAL);
        p.setOnGround(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool);
        return p;
    }

    private static void remove(GameTestHelper h, ServerPlayer p) {
        h.getLevel().getServer().getPlayerList().remove(p);
    }
}
