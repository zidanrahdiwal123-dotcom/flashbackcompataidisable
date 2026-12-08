package dev.compat.fbactorsdaot;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything captured for one take, keyed by take tick:
 * hook/boost states (change-only), torpedo on/off (change-only), blade animation events,
 * and the original frame positions used to detect later path edits (move/translate).
 */
public final class OdmTrack {

    public record Entry(int tick, OdmState state) {}

    public record TorpedoEntry(int tick, boolean active) {}

    public record BladeEntry(int tick, int action) {}

    /** The server and client capture paths can both see the same action a tick or two apart. */
    private static final int BLADE_DEDUPE_TICKS = 3;

    private final List<Entry> entries = new ArrayList<>();
    private final List<TorpedoEntry> torpedo = new ArrayList<>();
    private final List<BladeEntry> blades = new ArrayList<>();
    private double[] origPos;
    private boolean dirty;

    // ---- hook states ----------------------------------------------------------------

    /** Adds a state if it differs from the last one. Returns true if something was stored. */
    public synchronized boolean add(int tick, OdmState state) {
        if (!entries.isEmpty()) {
            Entry last = entries.get(entries.size() - 1);
            if (last.state().equals(state)) {
                return false;
            }
            if (tick <= last.tick()) {
                tick = last.tick();
                entries.set(entries.size() - 1, new Entry(tick, state));
                dirty = true;
                return true;
            }
        }
        entries.add(new Entry(tick, state));
        dirty = true;
        return true;
    }

    /** Used when loading from disk: no de-duplication, does not mark dirty. */
    synchronized void addRaw(int tick, OdmState state) {
        entries.add(new Entry(tick, state));
    }

    /** State in force at the given tick: the last entry whose tick is not after it. */
    public synchronized OdmState at(int tick) {
        int lo = 0;
        int hi = entries.size() - 1;
        int found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (entries.get(mid).tick() <= tick) {
                found = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return found < 0 ? OdmState.IDLE : entries.get(found).state();
    }

    public synchronized int size() {
        return entries.size();
    }

    // ---- torpedo --------------------------------------------------------------------

    public synchronized boolean addTorpedo(int tick, boolean active) {
        boolean current = !torpedo.isEmpty() && torpedo.get(torpedo.size() - 1).active();
        if (current == active) {
            return false;
        }
        if (!torpedo.isEmpty()) {
            tick = Math.max(tick, torpedo.get(torpedo.size() - 1).tick());
        }
        torpedo.add(new TorpedoEntry(tick, active));
        dirty = true;
        return true;
    }

    synchronized void addRawTorpedo(int tick, boolean active) {
        torpedo.add(new TorpedoEntry(tick, active));
    }

    public synchronized boolean torpedoAt(int tick) {
        int lo = 0;
        int hi = torpedo.size() - 1;
        int found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (torpedo.get(mid).tick() <= tick) {
                found = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return found >= 0 && torpedo.get(found).active();
    }

    public synchronized int torpedoSize() {
        return torpedo.size();
    }

    // ---- blade events ---------------------------------------------------------------

    public synchronized boolean addBlade(int tick, int action) {
        for (int i = blades.size() - 1; i >= 0; i--) {
            BladeEntry b = blades.get(i);
            if (tick - b.tick() > BLADE_DEDUPE_TICKS) {
                break;
            }
            if (b.action() == action && Math.abs(tick - b.tick()) <= BLADE_DEDUPE_TICKS) {
                return false;
            }
        }
        blades.add(new BladeEntry(tick, action));
        dirty = true;
        return true;
    }

    synchronized void addRawBlade(int tick, int action) {
        blades.add(new BladeEntry(tick, action));
    }

    /** Actions with fromExclusive &lt; tick &lt;= toInclusive, in recorded order. */
    public synchronized int[] bladesBetween(int fromExclusive, int toInclusive) {
        int count = 0;
        for (BladeEntry b : blades) {
            if (b.tick() > fromExclusive && b.tick() <= toInclusive) {
                count++;
            }
        }
        int[] out = new int[count];
        int i = 0;
        for (BladeEntry b : blades) {
            if (b.tick() > fromExclusive && b.tick() <= toInclusive) {
                out[i++] = b.action();
            }
        }
        return out;
    }

    public synchronized int bladeSize() {
        return blades.size();
    }

    // ---- original frame positions ---------------------------------------------------

    /** Flat x,y,z per frame as they were when the take was recorded. */
    public synchronized void setOrigPositions(double[] flatXyz) {
        this.origPos = flatXyz;
        dirty = true;
    }

    synchronized void setOrigPositionsRaw(double[] flatXyz) {
        this.origPos = flatXyz;
    }

    public synchronized double[] origPositions() {
        return origPos;
    }

    // ---- bookkeeping ----------------------------------------------------------------

    public synchronized int totalSize() {
        return entries.size() + torpedo.size() + blades.size();
    }

    public synchronized List<Entry> snapshot() {
        return new ArrayList<>(entries);
    }

    public synchronized List<TorpedoEntry> snapshotTorpedo() {
        return new ArrayList<>(torpedo);
    }

    public synchronized List<BladeEntry> snapshotBlades() {
        return new ArrayList<>(blades);
    }

    public synchronized boolean consumeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }
}
