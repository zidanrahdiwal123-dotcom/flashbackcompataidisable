package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Same injection point the working Flashback bridge uses: the server-side handler of
 * Danny's AOT hook updates (private static handleODMHookUpdate(ServerPlayer, ODMHookUpdatePayload)).
 */
@Mixin(targets = "daot.network.ModNetworking", remap = false)
public abstract class OdmUpdateMixin {

    @Inject(method = "handleODMHookUpdate", at = @At("TAIL"), remap = false)
    private static void fbactorsDaot$capture(ServerPlayer player, @Coerce Object update, CallbackInfo ci) {
        OdmHooks.hookUpdate(player.getUUID(), update, "server");
    }
}
