package dev.compat.fbactorsdaot;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Capture side: stores the performer's ODM data into a per-take track while a take is recording. */
final class OdmRecorder {

    private static final AtomicInteger HOOKS_SERVER = new AtomicInteger();
    private static final AtomicInteger HOOKS_CLIENT = new AtomicInteger();
    private static final AtomicInteger BLADES_SERVER = new AtomicInteger();
    private static final AtomicInteger BLADES_CLIENT = new AtomicInteger();
    private static final AtomicInteger TORPEDO_CALLS = new AtomicInteger();

    private OdmRecorder() {}

    /**
     * @param performer UUID of the player acting in the replay
     * @param payload   a daot.network.ODMHookUpdatePayload
     * @param source    "server" or "client"
     */
    static void onHookUpdate(UUID performer, Object payload, String source) {
        try {
            Object take = ActorsAccess.currentTakeFor(performer);
            if (take == null) {
                return;
            }
            OdmState state = DaotAccess.read(payload);
            if (state == null) {
                return;
            }
            ("server".equals(source) ? HOOKS_SERVER : HOOKS_CLIENT).incrementAndGet();
            UUID takeId = ActorsAccess.takeId(take);
            OdmTrack track = OdmStore.track(takeId);
            boolean first = track.size() == 0;
            int tick = ActorsAccess.lastTick(take);
            if (track.add(tick, state) && first) {
                FbActorsDaotCompat.LOG.info(
                        "First ODM state captured for take {} via {} (take tick {}).", takeId, source, tick);
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("record", "Failed to capture ODM state.", t);
        }
    }

    /** A blade animation action (the int DAOT broadcasts as BladeAnimSyncPayload.action). */
    static void onBladeAction(UUID performer, int action, String source) {
        try {
            if (action < 0) {
                return;
            }
            Object take = ActorsAccess.currentTakeFor(performer);
            if (take == null) {
                return;
            }
            UUID takeId = ActorsAccess.takeId(take);
            OdmTrack track = OdmStore.track(takeId);
            int tick = ActorsAccess.lastTick(take);
            if (track.addBlade(tick, action)) {
                ("server".equals(source) ? BLADES_SERVER : BLADES_CLIENT).incrementAndGet();
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("blade-record", "Failed to capture blade action.", t);
        }
    }

    /** Torpedo pose toggled for a player; only the performer's changes are stored. */
    static void onTorpedo(UUID performer, boolean active) {
        try {
            Object take = ActorsAccess.currentTakeFor(performer);
            if (take == null) {
                return;
            }
            UUID takeId = ActorsAccess.takeId(take);
            OdmTrack track = OdmStore.track(takeId);
            if (track.addTorpedo(ActorsAccess.lastTick(take), active)) {
                TORPEDO_CALLS.incrementAndGet();
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("torpedo-record", "Failed to capture torpedo state.", t);
        }
    }

    /** Called when Actors stops a take: closes the timelines, snapshots positions, saves, logs a summary. */
    static void onTakeStopped(Object take) {
        if (take == null) {
            return;
        }
        int hooksServer = HOOKS_SERVER.getAndSet(0);
        int hooksClient = HOOKS_CLIENT.getAndSet(0);
        int bladesServer = BLADES_SERVER.getAndSet(0);
        int bladesClient = BLADES_CLIENT.getAndSet(0);
        int torpedo = TORPEDO_CALLS.getAndSet(0);
        try {
            UUID takeId = ActorsAccess.takeId(take);
            OdmTrack track = OdmStore.get(takeId);
            if (track == null || track.totalSize() == 0) {
                FbActorsDaotCompat.LOG.info(
                        "Take {} stopped with NO ODM data captured (hook mixins never fired).", takeId);
                return;
            }
            int end = ActorsAccess.lastTick(take) + 1;
            track.add(end, OdmState.IDLE);
            track.addTorpedo(end, false);
            track.setOrigPositions(ActorsAccess.snapshotFramePositions(take));
            FbActorsDaotCompat.LOG.info(
                    "Take {} stopped: {} hook states (updates seen: server {}, client {}), "
                            + "{} blade events (server {}, client {}), {} torpedo changes.",
                    takeId, track.size(), hooksServer, hooksClient,
                    track.bladeSize(), bladesServer, bladesClient, track.torpedoSize());
            OdmStore.save(takeId);
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("stop", "Failed to finalize ODM track.", t);
        }
    }
}
