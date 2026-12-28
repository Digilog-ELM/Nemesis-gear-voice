package com.digilog.gearvoice.svc;

/**
 * Seat belt reminder: once per seat after OPEN_MS unbuckled in D. Buckling up or shifting to P starts over, so a belt
 * released later warns again; stopping at a light, going through R, a failed reading or a seat contact that comes and
 * goes under a bag does not.
 */
final class BeltWatch {
    static final int DRIVER = 1;
    static final int PASSENGER = 2;
    static final long OPEN_MS = 3000L;

    private final boolean[] warned = new boolean[2];
    private final long[] openSince = {-1L, -1L};

    /**
     * @param gear          live gear, or 0 when unknown
     * @param driverBelt    1 buckled, 0 not, null unknown (also for passengerBelt)
     * @param occupancy     1 driver only, 2 driver and passenger
     * @return seats to warn about now (DRIVER | PASSENGER), or 0
     */
    int feed(char gear, Integer driverBelt, Integer passengerBelt, Integer occupancy, long now) {
        return seat(0, driverBelt, true, gear, now)
                | seat(1, passengerBelt, occupancy != null && occupancy == 2, gear, now);
    }

    private int seat(int i, Integer belt, boolean taken, char gear, long now) {
        if (gear == 'P' || (belt != null && belt == 1)) warned[i] = false;
        if (belt == null || belt != 0 || !taken || gear != 'D') {
            openSince[i] = -1L;
            return 0;
        }
        if (openSince[i] < 0) openSince[i] = now;
        if (warned[i] || now - openSince[i] < OPEN_MS) return 0;
        warned[i] = true;
        return 1 << i;
    }
}
