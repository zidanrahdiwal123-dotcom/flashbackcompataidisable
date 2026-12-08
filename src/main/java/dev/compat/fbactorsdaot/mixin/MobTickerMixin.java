package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flashback Actors runs one vanilla AI tick per replay tick for every recorded mob
 * (MobTicker.tickOne(ServerLevel, Mob)). Danny's AOT titans are Monster mobs, so during playback their
 * AI starts roaring, attacking and using abilities on its own. Skipping the tick keeps them as the
 * recorded puppets Flashback normally shows.
 */
@Mixin(targets = "pdx.dev.fbactors.actor.MobTicker", remap = false)
public abstract class MobTickerMixin {

    @Inject(method = "tickOne", at = @At("HEAD"), cancellable = true, remap = false)
    private static void fbactorsDaot$skipDaotMobs(ServerLevel level, Mob mob, CallbackInfo ci) {
        if (OdmHooks.skipMobTick(mob)) {
            ci.cancel();
        }
    }
}
