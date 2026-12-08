package dev.compat.fbactorsdaot;

import java.util.UUID;

/** Public entry points for the mixins; the rest of the addon stays package-private. */
public final class OdmHooks {

    private OdmHooks() {}

    public static void hookUpdate(UUID performer, Object payload, String source) {
        OdmRecorder.onHookUpdate(performer, payload, source);
    }

    /** Client-to-server AnimBroadcastPayload seen on the client (fallback capture for blade actions). */
    public static void clientBladePayload(UUID performer, Object payload) {
        try {
            OdmRecorder.onBladeAction(performer, DaotAccess.readAnimAction(payload), "client");
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("blade-client", "Failed to read blade payload.", t);
        }
    }

    public static void bladeAction(UUID performer, int action, String source) {
        OdmRecorder.onBladeAction(performer, action, source);
    }

    public static void torpedo(UUID performer, boolean active) {
        OdmRecorder.onTorpedo(performer, active);
    }

    public static void takeStopped(Object take) {
        OdmRecorder.onTakeStopped(take);
    }

    public static void takeDeleted(UUID takeId) {
        OdmStore.delete(takeId);
    }

    public static void applyTick(int tick) {
        OdmPlayback.applyTick(tick);
    }

    private static final boolean TICK_DAOT_MOBS = Boolean.getBoolean("fbactorsdaot.tickDaotMobs");
    private static boolean skipLogged;

    /** True for Danny's AOT mobs (titans and their hitbox parts): their AI must not run in a replay. */
    public static boolean skipMobTick(Object mob) {
        if (TICK_DAOT_MOBS || mob == null || !mob.getClass().getName().startsWith("daot.")) {
            return false;
        }
        if (!skipLogged) {
            skipLogged = true;
            FbActorsDaotCompat.LOG.info(
                    "Not running AI ticks on Danny's AOT mobs during playback (first: {}).",
                    mob.getClass().getSimpleName());
        }
        return true;
    }
}
