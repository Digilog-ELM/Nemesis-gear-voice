package com.digilog.gearvoice.svc;

/**
 * Decides when the start sound plays: once per ignition cycle, with the head unit on and its screen lit, unless the
 * car has already been shifted.
 *  - Remote start: the screen stays dark until the driver's door opens and follows a few seconds later. The app's owner
 *    picks one of the two moments, so both are reported: DOOR, then LATE instead of START.
 *  - The head unit needs about 20 s to boot, so ignition already on at boot still counts within BOOT_WINDOW_MS.
 */
final class StartTrigger {
    static final long SETTLE_MS = 1000L;       // the head unit's power drops for a second while the engine cranks
    static final long BOOT_WINDOW_MS = 90000L;
    static final long CRANK_MS = 5000L;        // a shorter power drop is the engine cranking, not a head unit that was off
    static final long DOOR_LEAD_MS = 10000L;   // the door may open just before we wake up and see the ignition

    static final long DOOR_WAIT_MS = 1000L;
    static final long REPEAT_GAP_MS = 5000L;   // nobody switches off and on again faster

    static final String START = "START";
    static final String DOOR = "START DOOR";
    static final String LATE = "START LATE";

    private Boolean ignition;
    private long playedAt = Long.MIN_VALUE / 2;
    private boolean pending;
    private boolean remoteSeen;
    private boolean driverIn;
    private boolean doorSent;
    private long onSince;
    private long doorAt = Long.MIN_VALUE / 2;
    private long offSince = -1L;
    private long readySince = -1L;

    synchronized void onDriverDoorOpened(long uptime) {
        doorAt = uptime;
        driverIn = true;
    }

    /** Micom power status: 0 = accessory on, 1 = switched on from the battery; unknown counts as on. */
    static boolean isOn(Integer power) {
        return power == null || power == 0 || power == 1;
    }

    /** false while feed() would ignore every reading but the ignition: the caller can save itself those calls. */
    synchronized boolean needsCar(Integer ign) {
        return ign != null && (pending || ignition == null || (ign == 1) != ignition);
    }

    /**
     * @param ign     1 on, 0 off, null unknown
     * @param power   head unit power status, see isOn
     * @param screen  1 lit, 0 dark, null unknown
     * @param remote  1 while the engine runs from a remote start, null unknown
     * @param gear    live gear or 0
     * @param uptime  milliseconds since the head unit booted
     * @return START, DOOR, LATE or null
     */
    synchronized String feed(Integer ign, Integer power, Integer screen, Integer remote, char gear, long uptime) {
        if (ign == null) return null;
        boolean on = ign == 1;
        if (ignition == null || on != ignition) {
            boolean first = ignition == null;
            ignition = on;
            pending = on && (!first || uptime < BOOT_WINDOW_MS);
            remoteSeen = false;
            doorSent = false;
            onSince = uptime;
            readySince = -1L;
            offSince = -1L;
            driverIn = uptime - doorAt < DOOR_LEAD_MS || (first && driverIn);
        }
        if (!pending) return null;
        if (gear == 'R' || gear == 'N' || gear == 'D') {
            pending = false;
            return null;
        }
        if (remote != null && remote == 1) remoteSeen = true;
        if (!isOn(power) || (screen != null && screen == 0)) {
            if (offSince < 0) offSince = uptime;
            readySince = -1L;
            if (!doorSent && uptime - offSince >= CRANK_MS && doorAt >= onSince && uptime - doorAt >= DOOR_WAIT_MS) {
                doorSent = true;
                return DOOR;
            }
            return null;
        }
        if (offSince >= 0) {
            if (uptime - offSince >= CRANK_MS) driverIn = true; // the driver's door switched the head unit on
            offSince = -1L;
        }
        boolean lit = screen != null && screen == 1; // a remote start alone does not light it
        if (remoteSeen && !driverIn && !lit) {
            readySince = -1L;
            return null;
        }
        if (readySince < 0) readySince = uptime;
        if (uptime - readySince < SETTLE_MS) return null;
        pending = false;
        if (doorSent) return LATE;
        if (uptime - playedAt < REPEAT_GAP_MS) return null;
        playedAt = uptime;
        return START;
    }
}
