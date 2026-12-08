package dev.compat.fbactorsdaot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Playback side.
 * Replay-server thread (applyTick): for every actor, work out the ODM data at the current take tick
 * (hook state shifted by any path edit, torpedo pose, blade events that just passed) and publish it.
 * Client thread (clientTick): hand it to Danny's AOT the same way DAOT receives it for other players.
 */
final class OdmPlayback {

    /** Re-send an active state every N client ticks so DAOT's remote-hook timeout never fires. 0 = off. */
    static final int HEARTBEAT_TICKS = Integer.getInteger("fbactorsdaot.heartbeat", 4);

    /** Path shifts smaller than this (squared, in blocks) are treated as "path not moved". */
    private static final double MIN_SHIFT_SQ = 0.0001;

    /** Blade events only fire during normal forward playback, never when scrubbing or seeking. */
    private static final int MAX_STEP = 5;

    private record Slot(OdmState state, boolean torpedo, UUID takeId) {}

    private record Pushed(OdmState state, int clientTick) {}

    // written on the replay-server thread, read on the client thread
    private static final Map<Integer, Slot> SLOTS = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> LAST_TAKE_TICK = new ConcurrentHashMap<>();
    private static final Queue<int[]> BLADES = new ConcurrentLinkedQueue<>();

    // client thread only
    private static final Map<Integer, Pushed> PUSHED = new HashMap<>();
    private static final Map<Integer, Boolean> TORPEDO_PUSHED = new HashMap<>();
    private static final Map<Integer, Integer> MISSING = new HashMap<>();
    private static int clientTicks;

    private OdmPlayback() {}

    /** Replay-server thread, once per applied replay tick (end of ActorManager.applyTick). */
    static void applyTick(int tick) {
        if (!ActorsAccess.init() || !DaotAccess.init()) {
            return;
        }
        try {
            List<?> live = ActorsAccess.actors();
            if (live == null || live.isEmpty()) {
                return;
            }
            for (Object actor : new ArrayList<>(live)) {
                Object take = ActorsAccess.take(actor);
                if (take == null) {
                    continue;
                }
                UUID takeId = ActorsAccess.takeId(take);
                OdmTrack track = OdmStore.getOrLoad(takeId);
                if (track == null) {
                    continue;
                }
                Entity clone = ActorsAccess.cloneEntity(actor);
                if (clone == null || clone.isRemoved()) {
                    continue;
                }
                int entityId = clone.getId();
                int takeTick = ActorsAccess.takeTickFor(actor, tick);

                OdmState state = OdmState.IDLE;
                boolean torpedo = false;
                if (ActorsAccess.enabled(actor)) {
                    state = shifted(track.at(takeTick), track, take, takeTick);
                    torpedo = track.torpedoAt(takeTick);
                    fireBlades(track, entityId, takeTick);
                } else {
                    LAST_TAKE_TICK.remove(entityId);
                }
                SLOTS.put(entityId, new Slot(state, torpedo, takeId));
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("applyTick", "Failed to publish ODM data for actors.", t);
        }
    }

    /**
     * If the actor's path was moved or translated after recording, the recorded hook anchors would stay
     * behind. The shift is the difference between the frame now and the frame as originally recorded.
     */
    private static OdmState shifted(OdmState s, OdmTrack track, Object take, int takeTick)
            throws ReflectiveOperationException {
        boolean anchored = s.lActive() || s.lExtending() || s.lRetracting()
                || s.rActive() || s.rExtending() || s.rRetracting();
        double[] orig = track.origPositions();
        if (!anchored || orig == null) {
            return s;
        }
        List<?> frames = ActorsAccess.frames(take);
        int n = frames.size();
        if (n == 0 || orig.length != n * 3) {
            return s; // frames were added/removed since recording: cannot compare reliably
        }
        int base = ActorsAccess.lastTick(take) - (n - 1);
        int idx = Math.max(0, Math.min(n - 1, takeTick - base));
        double[] now = ActorsAccess.framePos(frames.get(idx));
        double dx = now[0] - orig[idx * 3];
        double dy = now[1] - orig[idx * 3 + 1];
        double dz = now[2] - orig[idx * 3 + 2];
        if (dx * dx + dy * dy + dz * dz < MIN_SHIFT_SQ) {
            return s;
        }
        return s.translated(dx, dy, dz);
    }

    private static void fireBlades(OdmTrack track, int entityId, int takeTick) {
        Integer last = LAST_TAKE_TICK.put(entityId, takeTick);
        if (last != null && takeTick > last && takeTick - last <= MAX_STEP) {
            for (int action : track.bladesBetween(last, takeTick)) {
                BLADES.add(new int[] {entityId, action});
            }
        }
    }

    /** Client thread, end of every client tick. */
    static void clientTick(Minecraft mc) {
        clientTicks++;
        if (mc.level == null) {
            SLOTS.clear();
            LAST_TAKE_TICK.clear();
            BLADES.clear();
            PUSHED.clear();
            TORPEDO_PUSHED.clear();
            MISSING.clear();
            return;
        }
        try {
            int[] event;
            while ((event = BLADES.poll()) != null) {
                if (mc.level.getEntity(event[0]) != null) {
                    DaotAccess.applyBladeAction(event[0], event[1]);
                }
            }
            if (SLOTS.isEmpty() || !DaotAccess.init()) {
                return;
            }
            var it = SLOTS.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                int entityId = entry.getKey();
                Slot slot = entry.getValue();

                if (mc.level.getEntity(entityId) == null) {
                    int missed = MISSING.merge(entityId, 1, Integer::sum);
                    if (missed > 40) {
                        DaotAccess.remove(entityId);
                        DaotAccess.setTorpedo(entityId, false);
                        it.remove();
                        PUSHED.remove(entityId);
                        TORPEDO_PUSHED.remove(entityId);
                        LAST_TAKE_TICK.remove(entityId);
                        MISSING.remove(entityId);
                    }
                    continue;
                }
                MISSING.remove(entityId);

                Pushed prev = PUSHED.get(entityId);
                boolean changed = prev == null || !prev.state().equals(slot.state());
                boolean heartbeat = HEARTBEAT_TICKS > 0 && prev != null && slot.state().anyActive()
                        && clientTicks - prev.clientTick() >= HEARTBEAT_TICKS;
                if (changed || heartbeat) {
                    DaotAccess.push(entityId, slot.state());
                    PUSHED.put(entityId, new Pushed(slot.state(), clientTicks));
                    if (prev == null) {
                        FbActorsDaotCompat.LOG.info(
                                "Applying ODM state to actor entity {} (take {}).", entityId, slot.takeId());
                    }
                }

                boolean wasTorpedo = TORPEDO_PUSHED.getOrDefault(entityId, false);
                if (slot.torpedo() != wasTorpedo) {
                    DaotAccess.setTorpedo(entityId, slot.torpedo());
                    TORPEDO_PUSHED.put(entityId, slot.torpedo());
                }
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("clientTick", "Failed to push ODM data into Danny's AOT.", t);
        }
    }
}
