package dev.orecrumbling.neoforge.gametest;

import dev.orecrumbling.OreCrumbling;
import dev.orecrumbling.gametest.CrumbleTests;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** NeoForge's registration of the shared tests. Run with ./gradlew :neoforge:runGametest. */
@GameTestHolder(OreCrumbling.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NeoForgeGameTests {
    private NeoForgeGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void crackThenCrumble(GameTestHelper h) {
        CrumbleTests.crackThenCrumble(h);
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void mixedVariantsAreOneVein(GameTestHelper h) {
        CrumbleTests.mixedVariantsAreOneVein(h);
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void silkTouchApplies(GameTestHelper h) {
        CrumbleTests.silkTouchApplies(h);
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void tooFastIsIgnored(GameTestHelper h) {
        CrumbleTests.tooFastIsIgnored(h);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void sneakingMinesNormally(GameTestHelper h) {
        CrumbleTests.sneakingMinesNormally(h);
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void wrongToolMinesNormally(GameTestHelper h) {
        CrumbleTests.wrongToolMinesNormally(h);
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void loneOreMinesNormally(GameTestHelper h) {
        CrumbleTests.loneOreMinesNormally(h);
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "distance")
    public static void distanceLimit(GameTestHelper h) {
        CrumbleTests.distanceLimit(h);
    }

    @GameTest(template = "empty", timeoutTicks = 1600, batch = "timeout")
    public static void cracksTimeOut(GameTestHelper h) {
        CrumbleTests.cracksTimeOut(h);
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void fortuneApplies(GameTestHelper h) {
        CrumbleTests.fortuneApplies(h);
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void xpMatchesHandMining(GameTestHelper h) {
        CrumbleTests.xpMatchesHandMining(h);
    }
}
