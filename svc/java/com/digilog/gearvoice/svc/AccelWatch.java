package com.digilog.gearvoice.svc;

/**
 * Sudden launch warning: once when the pedal stays at the owner's limit or beyond for HOLD_MS in D or R, at the owner's
 * speed or slower (a launch), or at it or faster (hard pedal while driving), as the owner chose. Easing off well below the limit arms it again. It starts unarmed, so a car that reports a constant
 * or invalid pedal value stays silent.
 */
final class AccelWatch {
    static final long HOLD_MS = 500L;
    static final int RELEASE = 20;
    static final int ANY_SPEED = 120;

    private volatile int[] limits; // {km/h, percent, 1 = or faster}, null = off
    private boolean armed;
    private long since = -1L;

    /** @param spec "&lt;0|1&gt; &lt;km/h&gt; &lt;percent&gt; [&lt;0|1 or faster&gt;]" from the app; anything else is ignored */
    void configure(String spec) {
        if (!spec.matches("[01] \\d{1,3} \\d{1,3}( [01])?")) return;
        String[] p = spec.split(" ");
        int speed = Integer.parseInt(p[1]), pedal = Integer.parseInt(p[2]);
        if (speed > ANY_SPEED || pedal < 50 || pedal > 100) return;
        int over = p.length > 3 && p[3].equals("1") ? 1 : 0;
        limits = p[0].equals("1") ? new int[]{speed, pedal, over} : null;
    }

    boolean enabled() {
        return limits != null;
    }

    /**
     * @param pedal 0..100, null unknown
     * @param speed km/h, null unknown; does not matter at any speed (ANY_SPEED or less, 0 or more)
     */
    private static boolean speedOk(int[] l, Float speed) {
        if (l[2] == 1) return l[0] == 0 || (speed != null && speed >= l[0]);
        return l[0] == ANY_SPEED || (speed != null && speed <= l[0]);
    }

    boolean feed(char gear, Float pedal, Float speed, long now) {
        int[] l = limits;
        if (l == null || pedal == null) {
            since = -1L;
            return false;
        }
        int percent = Math.round(pedal);
        if (percent < l[1] - RELEASE) armed = true;
        boolean hit = (gear == 'D' || gear == 'R') && percent >= l[1] && speedOk(l, speed);
        if (!hit) {
            since = -1L;
            return false;
        }
        if (since < 0) since = now;
        if (!armed || now - since < HOLD_MS) return false;
        armed = false;
        return true;
    }
}
