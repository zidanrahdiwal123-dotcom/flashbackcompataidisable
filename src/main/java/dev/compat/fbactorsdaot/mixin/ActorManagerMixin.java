package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Flashback Actors: ActorManager.applyTick(ReplayServer, int) drives every actor each replay tick. */
@Mixin(targets = "pdx.dev.fbactors.actor.ActorManager", remap = false)
public abstract class ActorManagerMixin {

    @Inject(method = "applyTick", at = @At("TAIL"), remap = false)
    private void fbactorsDaot$applyOdm(@Coerce Object server, int tick, CallbackInfo ci) {
        OdmHooks.applyTick(tick);
    }
}
