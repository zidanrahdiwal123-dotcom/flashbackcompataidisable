package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Flashback Actors: TakeRecorder.stop() returns the finished ActorTake. */
@Mixin(targets = "pdx.dev.fbactors.record.TakeRecorder", remap = false)
public abstract class TakeRecorderMixin {

    @Inject(method = "stop", at = @At("RETURN"), remap = false)
    private void fbactorsDaot$onStop(CallbackInfoReturnable<Object> cir) {
        OdmHooks.takeStopped(cir.getReturnValue());
    }
}
