package dev.orecrumbling.fabric.gametest;

import dev.orecrumbling.gametest.CrumbleTests;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Fabric's registration of the shared tests (fabric-gametest entrypoint). Run with ./gradlew :fabric:runGametest. */
public class FabricGameTests implements FabricGameTest {
    @GameTest(template = "orecrumbling:empty", timeoutTicks = 600)
    public void crackThenCrumble(GameTestHelper h) {
        CrumbleTests.crackThenCrumble(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 600)
    public void mixedVariantsAreOneVein(GameTestHelper h) {
        CrumbleTests.mixedVariantsAreOneVein(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 600)
    public void silkTouchApplies(GameTestHelper h) {
        CrumbleTests.silkTouchApplies(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 200)
    public void tooFastIsIgnored(GameTestHelper h) {
        CrumbleTests.tooFastIsIgnored(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 300)
    public void sneakingMinesNormally(GameTestHelper h) {
        CrumbleTests.sneakingMinesNormally(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 200)
    public void wrongToolMinesNormally(GameTestHelper h) {
        CrumbleTests.wrongToolMinesNormally(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 200)
    public void loneOreMinesNormally(GameTestHelper h) {
        CrumbleTests.loneOreMinesNormally(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 600, batch = "distance")
    public void distanceLimit(GameTestHelper h) {
        CrumbleTests.distanceLimit(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 1600, batch = "timeout")
    public void cracksTimeOut(GameTestHelper h) {
        CrumbleTests.cracksTimeOut(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 800)
    public void fortuneApplies(GameTestHelper h) {
        CrumbleTests.fortuneApplies(h);
    }

    @GameTest(template = "orecrumbling:empty", timeoutTicks = 800)
    public void xpMatchesHandMining(GameTestHelper h) {
        CrumbleTests.xpMatchesHandMining(h);
    }
}
