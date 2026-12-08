package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-side capture of Danny's AOT client-to-server payloads, in case the replay server never routes
 * them to DAOT's server handlers. Duplicates with the server-side hooks are harmless: identical hook
 * states are not stored twice and repeated blade actions within a few ticks are merged.
 */
@Mixin(targets = "net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking", remap = false)
public abstract class ClientSendMixin {

    @Inject(method = "send", at = @At("HEAD"), remap = false)
    private static void fbactorsDaot$captureClient(CustomPacketPayload payload, CallbackInfo ci) {
        if (payload == null) {
            return;
        }
        String name = payload.getClass().getName();
        boolean hook = name.equals("daot.network.ODMHookUpdatePayload");
        boolean blade = name.equals("daot.network.AnimBroadcastPayload");
        if (!hook && !blade) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (hook) {
            OdmHooks.hookUpdate(mc.player.getUUID(), payload, "client");
        } else {
            OdmHooks.clientBladePayload(mc.player.getUUID(), payload);
        }
    }
}
