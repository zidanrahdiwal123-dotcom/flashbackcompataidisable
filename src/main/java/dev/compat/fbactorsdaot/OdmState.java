package dev.compat.fbactorsdaot;

/**
 * One snapshot of Danny's AOT ODM state, mirroring the fields of
 * daot.network.ODMHookUpdatePayload / ODMHookSyncPayload (minus the player id).
 */
public record OdmState(
        boolean lActive, boolean lExtending, boolean lRetracting,
        double lx, double ly, double lz,
        double lsx, double lsy, double lsz,
        boolean rActive, boolean rExtending, boolean rRetracting,
        double rx, double ry, double rz,
        double rsx, double rsy, double rsz,
        boolean boosting, boolean ropeTilt, int orbitDir) {

    public static final OdmState IDLE = new OdmState(
            false, false, false, 0, 0, 0, 0, 0, 0,
            false, false, false, 0, 0, 0, 0, 0, 0,
            false, false, 0);

    /** True while anything in this state needs the remote entry to be kept alive. */
    public boolean anyActive() {
        return lActive || rActive || boosting;
    }

    /** Shifts every hook coordinate that is in use by the given world-space offset. */
    public OdmState translated(double dx, double dy, double dz) {
        boolean l = lActive || lExtending || lRetracting;
        boolean r = rActive || rExtending || rRetracting;
        return new OdmState(
                lActive, lExtending, lRetracting,
                l ? lx + dx : lx, l ? ly + dy : ly, l ? lz + dz : lz,
                l ? lsx + dx : lsx, l ? lsy + dy : lsy, l ? lsz + dz : lsz,
                rActive, rExtending, rRetracting,
                r ? rx + dx : rx, r ? ry + dy : ry, r ? rz + dz : rz,
                r ? rsx + dx : rsx, r ? rsy + dy : rsy, r ? rsz + dz : rsz,
                boosting, ropeTilt, orbitDir);
    }
}
