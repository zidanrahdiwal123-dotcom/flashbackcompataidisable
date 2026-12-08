package dev.compat.fbactorsdaot.mixin;

import dev.compat.fbactorsdaot.OdmHooks;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Danny's AOT: TorpedoHitbox.set(Player, boolean) runs on both sides whenever torpedo pose toggles. */
@Mixin(targets = "daot.TorpedoHitbox", remap = false)
public abstract class TorpedoHitboxMixin {

    @Inject(method = "set", at = @At("HEAD"), remap = false)
    private static void fbactorsDaot$torpedo(Player player, boolean active, CallbackInfo ci) {
        OdmHooks.torpedo(player.getUUID(), active);
    }
}
