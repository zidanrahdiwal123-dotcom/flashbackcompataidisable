package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Same injection point the working Flashback bridge uses for blade animations:
 * public static ModNetworking.broadcastBladeAnim(ServerPlayer, int action).
 */
@Mixin(targets = "daot.network.ModNetworking", remap = false)
public abstract class BladeBroadcastMixin {

    @Inject(method = "broadcastBladeAnim", at = @At("TAIL"), remap = false)
    private static void fbactorsDaot$blade(ServerPlayer player, int action, CallbackInfo ci) {
        OdmHooks.bladeAction(player.getUUID(), action, "server");
    }
}
