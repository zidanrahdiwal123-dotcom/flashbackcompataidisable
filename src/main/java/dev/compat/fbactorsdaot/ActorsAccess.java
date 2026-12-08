package dev.compat.fbactorsdaot;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import net.minecraft.world.entity.Entity;

/** Reflection bridge to Flashback Actors (pdx.dev.fbactors). Everything is resolved lazily. */
final class ActorsAccess {

    private static final String BASE = "pdx.dev.fbactors.";

    private static boolean tried;
    private static boolean ok;

    private static Field fActors;      // FlashbackActors.ACTORS
    private static Field fRecorder;    // FlashbackActors.RECORDER
    private static Method mIsRecording;
    private static Method mIsPerformer;
    private static Method mCurrent;
    private static Method mActorList;  // ActorManager.actors()
    private static Field fActorTake;   // Actor.take
    private static Method mActorEnabled;
    private static Method mActorClone;
    private static Method mTakeTickFor;
    private static Field fTakeId;      // ActorTake.id
    private static Field fTakeFrames;  // ActorTake.frames (List<ActorFrame>)
    private static Method mFrameX;     // ActorFrame.x()
    private static Method mFrameY;
    private static Method mFrameZ;
    private static Method mLastTick;   // ActorTake.lastTick()

    private ActorsAccess() {}

    static synchronized boolean init() {
        if (tried) {
            return ok;
        }
        tried = true;
        try {
            ClassLoader cl = ActorsAccess.class.getClassLoader();
            Class<?> main = Class.forName(BASE + "FlashbackActors", false, cl);
            Class<?> manager = Class.forName(BASE + "actor.ActorManager", false, cl);
            Class<?> recorder = Class.forName(BASE + "record.TakeRecorder", false, cl);
            Class<?> actor = Class.forName(BASE + "actor.Actor", false, cl);
            Class<?> take = Class.forName(BASE + "take.ActorTake", false, cl);

            fActors = field(main, "ACTORS");
            fRecorder = field(main, "RECORDER");
            mIsRecording = find(recorder, "isRecording");
            mIsPerformer = find(recorder, "isPerformer", UUID.class);
            mCurrent = find(recorder, "current");
            mActorList = find(manager, "actors");
            fActorTake = field(actor, "take");
            mActorEnabled = find(actor, "enabled");
            mTakeTickFor = find(actor, "takeTickFor", int.class);
            fTakeId = field(take, "id");
            fTakeFrames = field(take, "frames");
            Class<?> frame = Class.forName(BASE + "take.ActorFrame", false, cl);
            mFrameX = find(frame, "x");
            mFrameY = find(frame, "y");
            mFrameZ = find(frame, "z");
            mLastTick = find(take, "lastTick");

            Method clone = null;
            for (Method m : actor.getMethods()) {
                if (m.getName().equals("clone") && m.getParameterCount() == 0
                        && m.getReturnType() != Object.class) {
                    clone = m;
                }
            }
            if (clone == null) {
                throw new NoSuchMethodException("Actor.clone() returning the clone player");
            }
            clone.setAccessible(true);
            mActorClone = clone;

            ok = true;
            FbActorsDaotCompat.LOG.info("Bound to Flashback Actors internals.");
        } catch (Throwable t) {
            ok = false;
            FbActorsDaotCompat.LOG.warn("Could not bind to Flashback Actors internals; "
                    + "recording/playback of ODM state is disabled. "
                    + "This usually means the Actors version differs from 0.11.2-edge.", t);
        }
        return ok;
    }

    private static Method find(Class<?> c, String name, Class<?>... params) throws NoSuchMethodException {
        Method m;
        try {
            m = c.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            m = c.getDeclaredMethod(name, params);
        }
        m.setAccessible(true);
        return m;
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        Field f;
        try {
            f = c.getField(name);
        } catch (NoSuchFieldException e) {
            f = c.getDeclaredField(name);
        }
        f.setAccessible(true);
        return f;
    }

    // ---- recording side -------------------------------------------------------------

    /** The take currently being recorded by this performer, or null if not recording. */
    static Object currentTakeFor(UUID performer) {
        if (!init()) {
            return null;
        }
        try {
            Object recorder = fRecorder.get(null);
            if (recorder == null || !(Boolean) mIsRecording.invoke(recorder)) {
                return null;
            }
            if (!(Boolean) mIsPerformer.invoke(recorder, performer)) {
                return null;
            }
            return mCurrent.invoke(recorder);
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("currentTakeFor", "Failed to query the Actors recorder.", t);
            return null;
        }
    }

    static UUID takeId(Object take) throws ReflectiveOperationException {
        return (UUID) fTakeId.get(take);
    }

    /** Last tick of the take so far, in the same coordinates Actors uses for playback. */
    static int lastTick(Object take) throws ReflectiveOperationException {
        return (Integer) mLastTick.invoke(take);
    }

    static List<?> frames(Object take) throws ReflectiveOperationException {
        return (List<?>) fTakeFrames.get(take);
    }

    /** Current x,y,z of one frame object. */
    static double[] framePos(Object frame) throws ReflectiveOperationException {
        return new double[] {
                (Double) mFrameX.invoke(frame), (Double) mFrameY.invoke(frame), (Double) mFrameZ.invoke(frame)
        };
    }

    /** Flat x,y,z of every frame in the take right now (rounded to 1e-4 to keep files small). */
    static double[] snapshotFramePositions(Object take) throws ReflectiveOperationException {
        List<?> frames = frames(take);
        double[] out = new double[frames.size() * 3];
        for (int i = 0; i < frames.size(); i++) {
            double[] p = framePos(frames.get(i));
            out[i * 3] = Math.round(p[0] * 10000.0) / 10000.0;
            out[i * 3 + 1] = Math.round(p[1] * 10000.0) / 10000.0;
            out[i * 3 + 2] = Math.round(p[2] * 10000.0) / 10000.0;
        }
        return out;
    }

    // ---- playback side --------------------------------------------------------------

    static List<?> actors() throws ReflectiveOperationException {
        Object manager = fActors.get(null);
        if (manager == null) {
            return null;
        }
        return (List<?>) mActorList.invoke(manager);
    }

    static Object take(Object actor) throws ReflectiveOperationException {
        return fActorTake.get(actor);
    }

    static boolean enabled(Object actor) throws ReflectiveOperationException {
        return (Boolean) mActorEnabled.invoke(actor);
    }

    static Entity cloneEntity(Object actor) throws ReflectiveOperationException {
        Object clone = mActorClone.invoke(actor);
        return clone instanceof Entity e ? e : null;
    }

    static int takeTickFor(Object actor, int replayTick) throws ReflectiveOperationException {
        return (Integer) mTakeTickFor.invoke(actor, replayTick);
    }
}
