package com.digilog.gearvoice.svc;

/**
 * Decides when a gear change should be spoken. Pure logic so host unit tests can verify every edge case.
 *  - The first settled gear after boot / wake / daemon restart is remembered as baseline and never spoken.
 *  - The shift dial sweeps through R and N between P and D, so a gear must remain steady for a while before being
 *    confirmed; intermediate gears passed along the way are ignored.
 *  - P and R are certain at once. D is not: until the car reports reverse (410-615 ms on a real car) R reads as D,
 *    so D waits longest, and the app drops a clip whose gear changes before it is audible. Some cars (DN8) show D for
 *    up to 1.1 s on the way from P to R: there the shift lever already says R, which holds D for D_LEVER_R_MS.
 *  - Only transitions to a different settled gear are spoken (once). Returning to a previous gear after another
 *    gear settled (e.g. P -> D [speak D] -> P [speak P]) speaks once because the settled gear changed.
 *  - Brief glitches back to the same settled gear (e.g. D -> N for 200 ms -> D) are NOT spoken again.
 *  - Unknown readings (0) are ignored without resetting the settled gear.
 */
final class GearAnnouncer {
    static final long P_MS = 150L, R_MS = 250L, N_MS = 350L, D_MS = 450L;
    /** D while the lever says R. Not forever: a lever signal that is stuck must not silence D. */
    static final long D_LEVER_R_MS = 1500L;

    private final long uniformMs;

    private char spoken = 0;     // last confirmed/spoken gear (or initial baseline gear)
    private char candidate = 0;
    private long candidateSince = 0L;

    GearAnnouncer() {
        this(0L);
    }

    /** @param uniformMs the same hold for every gear; 0 = the fast per-gear holds */
    GearAnnouncer(long uniformMs) {
        this.uniformMs = uniformMs;
    }

    private long holdMs(char gear, boolean leverInR) {
        if (gear == 'D' && leverInR) return D_LEVER_R_MS;
        if (uniformMs > 0L) return uniformMs;
        return gear == 'P' ? P_MS : gear == 'R' ? R_MS : gear == 'N' ? N_MS : D_MS;
    }

    char feed(char gear, long nowMs) {
        return feed(gear, false, nowMs);
    }

    /** @param gear 'P', 'R', 'N', 'D', or 0 when unknown. @return the gear to speak now, or 0. */
    char feed(char gear, boolean leverInR, long nowMs) {
        if (gear != 'P' && gear != 'R' && gear != 'N' && gear != 'D') return 0;
        if (gear != candidate) {
            candidate = gear;
            candidateSince = nowMs;
        }
        if (nowMs - candidateSince < holdMs(gear, leverInR)) return 0;
        if (spoken == 0) {
            spoken = gear; // baseline: do not talk on boot/wake
            return 0;
        }
        if (gear == spoken) return 0;
        spoken = gear;
        return gear;
    }

    /** Returns the currently confirmed/settled gear, or 0 if not yet settled. */
    char confirmedGear() {
        return spoken;
    }

    /** Forget baseline, e.g. after head-unit sleep or power-off: the next stable gear becomes a new baseline. */
    void reset() {
        spoken = 0;
        candidate = 0;
        candidateSince = 0L;
    }
}
