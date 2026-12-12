package dev.orecrumbling.mixin;

import dev.orecrumbling.client.ClientVein;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The client normally removes a block the moment it finishes mining it and waits for the server to agree.
 * For ores that will only crack, skip that so the ore doesn't flicker out and back in.
 * The break packet is still sent; the server decides what actually happens.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void orecrumbling$keepCrackingOre(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (ClientVein.shouldKeepBlock(pos)) cir.setReturnValue(false);
    }
}
