package dev.compat.fbactorsdaot;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;

/** Reflection bridge to Danny's AOT (daot.*). Resolved lazily so no DAOT jar is needed to build. */
final class DaotAccess {

    private static final String[] ACCESSORS = {
            "leftActive", "leftExtending", "leftRetracting",
            "leftX", "leftY", "leftZ", "leftStartX", "leftStartY", "leftStartZ",
            "rightActive", "rightExtending", "rightRetracting",
            "rightX", "rightY", "rightZ", "rightStartX", "rightStartY", "rightStartZ",
            "isBoosting", "ropeTilt", "orbitDir"
    };

    private static boolean tried;
    private static boolean ok;

    // core: hook/wire state
    private static Class<?> updateCls;
    private static Method[] getters;
    private static Constructor<?> syncCtor;
    private static Method mUpdateFromPayload;
    private static Method mRemovePlayer;

    // optional: blade animations
    private static Class<?> animBroadcastCls;
    private static Method mAnimAction;
    private static Method mApplyRemoteAction;

    // optional: torpedo pose
    private static Set<Object> remoteTorpedo;

    private DaotAccess() {}

    static synchronized boolean init() {
        if (tried) {
            return ok;
        }
        tried = true;
        ClassLoader cl = DaotAccess.class.getClassLoader();
        try {
            updateCls = Class.forName("daot.network.ODMHookUpdatePayload", false, cl);
            Class<?> syncCls = Class.forName("daot.network.ODMHookSyncPayload", false, cl);
            Class<?> tracker = Class.forName("daot.RemoteHookTracker", false, cl);

            getters = new Method[ACCESSORS.length];
            for (int i = 0; i < ACCESSORS.length; i++) {
                getters[i] = updateCls.getMethod(ACCESSORS[i]);
                getters[i].setAccessible(true);
            }

            // (int playerId, 3 booleans, 6 doubles, 3 booleans, 6 doubles, 2 booleans, int orbitDir)
            syncCtor = syncCls.getConstructor(
                    int.class,
                    boolean.class, boolean.class, boolean.class,
                    double.class, double.class, double.class, double.class, double.class, double.class,
                    boolean.class, boolean.class, boolean.class,
                    double.class, double.class, double.class, double.class, double.class, double.class,
                    boolean.class, boolean.class, int.class);
            mUpdateFromPayload = tracker.getMethod("updateFromPayload", syncCls);
            mRemovePlayer = tracker.getMethod("removePlayer", int.class);

            ok = true;
            FbActorsDaotCompat.LOG.info("Bound to Danny's AOT hook state internals.");
        } catch (Throwable t) {
            ok = false;
            FbActorsDaotCompat.LOG.warn("Could not bind to Danny's AOT internals; "
                    + "ODM state capture/apply is disabled. "
                    + "This usually means the DAOT version differs from the one this was written for.", t);
            return false;
        }

        // optional features: a failure here only disables that feature
        try {
            animBroadcastCls = Class.forName("daot.network.AnimBroadcastPayload", false, cl);
            mAnimAction = animBroadcastCls.getMethod("action");
            mAnimAction.setAccessible(true);
            Class<?> handler = Class.forName("daot.ODMAnimationHandler", false, cl);
            mApplyRemoteAction = handler.getMethod("applyRemoteAction", int.class, int.class);
            FbActorsDaotCompat.LOG.info("Bound to Danny's AOT blade animation internals.");
        } catch (Throwable t) {
            mApplyRemoteAction = null;
            FbActorsDaotCompat.LOG.warn("Blade animation support disabled (could not bind).", t);
        }
        try {
            Class<?> handler = Class.forName("daot.ODMAnimationHandler", false, cl);
            Field f = handler.getDeclaredField("REMOTE_TORPEDO");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            Set<Object> set = (Set<Object>) f.get(null);
            remoteTorpedo = set;
            FbActorsDaotCompat.LOG.info("Bound to Danny's AOT torpedo state.");
        } catch (Throwable t) {
            remoteTorpedo = null;
            FbActorsDaotCompat.LOG.warn("Torpedo support disabled (could not bind).", t);
        }
        return true;
    }

    // ---- reading payloads (recording) -----------------------------------------------

    /** Reads an ODMHookUpdatePayload into an {@link OdmState}. */
    static OdmState read(Object payload) throws ReflectiveOperationException {
        if (!init() || !updateCls.isInstance(payload)) {
            return null;
        }
        Object[] v = new Object[ACCESSORS.length];
        for (int i = 0; i < v.length; i++) {
            v[i] = getters[i].invoke(payload);
        }
        return new OdmState(
                (Boolean) v[0], (Boolean) v[1], (Boolean) v[2],
                (Double) v[3], (Double) v[4], (Double) v[5],
                (Double) v[6], (Double) v[7], (Double) v[8],
                (Boolean) v[9], (Boolean) v[10], (Boolean) v[11],
                (Double) v[12], (Double) v[13], (Double) v[14],
                (Double) v[15], (Double) v[16], (Double) v[17],
                (Boolean) v[18], (Boolean) v[19], (Integer) v[20]);
    }

    /** Reads the action id of a client-to-server AnimBroadcastPayload, or -1 if unavailable. */
    static int readAnimAction(Object payload) throws ReflectiveOperationException {
        if (!init() || animBroadcastCls == null || mAnimAction == null || !animBroadcastCls.isInstance(payload)) {
            return -1;
        }
        return (Integer) mAnimAction.invoke(payload);
    }

    // ---- applying (playback) --------------------------------------------------------

    /** Feeds a state into DAOT's client-side RemoteHookTracker under the given entity id. */
    static void push(int entityId, OdmState s) throws ReflectiveOperationException {
        Object payload = syncCtor.newInstance(
                entityId,
                s.lActive(), s.lExtending(), s.lRetracting(),
                s.lx(), s.ly(), s.lz(), s.lsx(), s.lsy(), s.lsz(),
                s.rActive(), s.rExtending(), s.rRetracting(),
                s.rx(), s.ry(), s.rz(), s.rsx(), s.rsy(), s.rsz(),
                s.boosting(), s.ropeTilt(), s.orbitDir());
        mUpdateFromPayload.invoke(null, payload);
    }

    static void remove(int entityId) {
        try {
            mRemovePlayer.invoke(null, entityId);
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("removePlayer", "RemoteHookTracker.removePlayer failed.", t);
        }
    }

    /** Plays a blade animation on a remote player entity, exactly as DAOT does for other players. */
    static void applyBladeAction(int entityId, int action) {
        if (mApplyRemoteAction == null) {
            return;
        }
        try {
            mApplyRemoteAction.invoke(null, entityId, action);
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("blade", "ODMAnimationHandler.applyRemoteAction failed.", t);
        }
    }

    /** Marks or unmarks an entity as being in torpedo pose, like DAOT's TorpedoStateSyncPayload handler. */
    static void setTorpedo(int entityId, boolean active) {
        Set<Object> set = remoteTorpedo;
        if (set == null) {
            return;
        }
        try {
            if (active) {
                set.add(entityId);
            } else {
                set.remove(entityId);
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("torpedo", "Failed to update DAOT torpedo state.", t);
        }
    }
}
