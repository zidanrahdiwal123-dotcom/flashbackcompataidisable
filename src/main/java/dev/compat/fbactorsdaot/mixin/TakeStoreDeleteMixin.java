package dev.compat.fbactorsdaot.mixin;

import java.util.UUID;

import dev.compat.fbactorsdaot.OdmHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flashback Actors: TakeStore.delete(UUID replayId, UUID takeId) removes a take; we remove its ODM data.
 * If a future Actors version changes this signature, Mixin logs a warning and only this cleanup is lost.
 */
@Mixin(targets = "pdx.dev.fbactors.take.TakeStore", remap = false)
public abstract class TakeStoreDeleteMixin {

    @Inject(method = "delete", at = @At("TAIL"), remap = false)
    private static void fbactorsDaot$delete(UUID replayId, UUID takeId, CallbackInfo ci) {
        OdmHooks.takeDeleted(takeId);
    }
}
