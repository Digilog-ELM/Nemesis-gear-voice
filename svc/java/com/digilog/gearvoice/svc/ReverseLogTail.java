package com.digilog.gearvoice.svc;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight KitKat logcat tail for the true physical reverse gear event emitted by SystemService
 * to MicomAudioService:
 *   "D/MicomAudioService(  581): onReverseStatus : true"
 *   "D/MicomAudioService(  581): onReverseStatus : false"
 *
 * The same tail also picks up the ambient light's status frames, ignition changes, the driver's door and the shift
 * lever, which have no getter or callback a shell process can use. VRService logs the lever each time the daemon polls
 * isGearNState, so on those cars the lines double as a heartbeat: none for HUNG_POLLS polls means the tail hangs.
 *
 * Unlike IPgsService.isReverseStatus() — which stays true while Rear View Keep-On keeps the backup
 * camera displayed after shifting R -> N -> D — MicomAudioService's onReverseStatus reflects the
 * actual physical R gear transition within ~10 ms on Hyundai/Kia/Genesis Gen5W head units.
 */
final class ReverseLogTail {
    private static final String DOOR_TAG = "ivi_welcome_driver_door_opened";

    interface Listener {
        void onReverseEvent(boolean reverse);

        /** @param live false while lines logged before this tail started are being replayed */
        void onAmbientStatus(int[] bytes, boolean live);

        void onDriverDoorOpened();
    }

    private static final long REPLAY_MS = 1500L;
    static final int HUNG_POLLS = 40;
    private static final int FRESH_POLLS = 12;
    private static final Pattern LEVER = Pattern.compile("mGear(\\w+) = (-?\\d+)");

    private final Listener listener;
    private volatile Integer ignition = null;
    private volatile boolean running = true;
    private volatile Boolean reverseState = null;
    private Thread thread;

    /** This car has reported a real reverse before, on an earlier drive. */
    volatile boolean known;
    private volatile Process process;      // null while not reading
    private volatile long startedAt;
    private volatile boolean restarted;
    private volatile int pollsSinceBeat;
    private volatile boolean beats;        // this car logs the lever
    private volatile boolean beatSinceStart;
    private volatile int lever = -1;
    private volatile String leverText = "";

    ReverseLogTail(Listener listener) {
        this.listener = listener;
    }

    /** Call once per gear poll. @return true when the tail was hanging and has been restarted */
    boolean polled() {
        Process p = process;
        if (++pollsSinceBeat < HUNG_POLLS || !beats || p == null) return false;
        pollsSinceBeat = 0;
        process = null;
        p.destroy();
        return true;
    }

    /** The log buffer is still replaying lines from before this tail started. */
    boolean replaying() {
        return nowMs() - startedAt <= REPLAY_MS;
    }

    boolean restarted() {
        return restarted;
    }

    private boolean healthy() {
        return process != null && !(restarted && replaying()) && (beatSinceStart || !beats);
    }

    /** Shift lever: 0 = P, 5 = D, 6 = N, 7 = R; null when this car does not log it or the value is old. */
    Integer lever() {
        int l = lever;
        return l < 0 || pollsSinceBeat > FRESH_POLLS || !healthy() ? null : Integer.valueOf(l);
    }

    /** All lever sources as logged, for the daemon log. */
    String leverText() {
        return leverText;
    }

    private static long nowMs() {
        return System.nanoTime() / 1000000L;
    }

    synchronized void start() {
        if (thread != null) return;
        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (running) {
                    Process p = null;
                    try {
                        startedAt = nowMs();
                        beatSinceStart = false;
                        pollsSinceBeat = 0;
                        p = Runtime.getRuntime().exec(new String[]{
                                "logcat", "-v", "brief", "-b", "main", "-b", "system", "-b", "events", "-s",
                                "MicomAudioService:D", "SystemService:D", "UsageLoggingService:I", "VRService:D", DOOR_TAG + ":I"
                        });
                        process = p;
                        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                        String line;
                        while (running && (line = r.readLine()) != null) {
                            Integer l = parseLever(line);
                            if (l != null) {
                                lever = l;
                                if (line.indexOf(',') > 0) leverText = line.substring(line.indexOf("mGear"));
                                pollsSinceBeat = 0;
                                beats = beatSinceStart = true;
                                continue;
                            }
                            int[] sml = AmbientControl.parseLogLine(line);
                            if (sml != null) {
                                listener.onAmbientStatus(sml, !replaying());
                                continue;
                            }
                            if (line.contains("UsageLoggingService") && line.contains("onIgnitionChanged : ")) {
                                ignition = line.trim().endsWith("true") ? 1 : 0;
                                continue;
                            }
                            if (line.contains(DOOR_TAG)) {
                                if (line.trim().endsWith(": 1") && !(restarted && replaying())) listener.onDriverDoorOpened();
                                continue;
                            }
                            Boolean parsed = parseLine(line);
                            if (parsed != null) {
                                Boolean prev = reverseState;
                                reverseState = parsed;
                                if (prev == null || !prev.equals(parsed)) {
                                    if (listener != null) listener.onReverseEvent(parsed.booleanValue());
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        process = null;
                        restarted = true;
                        if (p != null) {
                            try {
                                p.destroy();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (!running) break;
                    try {
                        Thread.sleep(1000L);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "gear-voice-revlog");
        thread.setDaemon(true);
        thread.start();
    }

    /** Last logged ignition change, or null when none was logged since boot. */
    Integer ignition() {
        return ignition;
    }

    /**
     * Returns 1 (true), 0 (false), or null when the real reverse event cannot be relied on: the tail is down, or no
     * such event was ever seen on this car. The caller then falls back to the camera's reverse signal.
     */
    Integer currentReverseInt() {
        if (!healthy()) return null;
        Boolean b = reverseState;
        if (b == null) return known && !replaying() ? Integer.valueOf(0) : null;
        return b.booleanValue() ? Integer.valueOf(1) : Integer.valueOf(0);
    }

    /**
     * "mGearEClutch = -1, mGearInhibit = -1, mGearTCU = -1, mGearHTCU = 0, ..." Each drivetrain fills its own field.
     * @return 0 P, 5 D, 6 N, 7 R, -1 no usable value, or null when the line is not about the lever
     */
    static Integer parseLever(String line) {
        if (line == null || !line.contains("VRService")) return null;
        Matcher m = LEVER.matcher(line);
        Integer found = null;
        while (m.find()) {
            int v = Integer.parseInt(m.group(2));
            if (v != 0 && v != 5 && v != 6 && v != 7) v = -1;
            if (v >= 0 && m.group(1).equals("Inhibit")) return v;
            if (found == null || found == -1) found = v;
            else if (v >= 0 && v != found) return -1; // two sources disagree
        }
        return found;
    }

    /** Pure parser so host unit tests can verify real-car log lines. */
    static Boolean parseLine(String line) {
        if (line == null) return null;
        if (!line.contains("MicomAudioService")) return null;
        int idx = line.indexOf("onReverseStatus");
        if (idx < 0) return null;
        String tail = line.substring(idx + "onReverseStatus".length()).toLowerCase();
        // Exclude unrelated lines and match ": true" / ": false"
        int colon = tail.indexOf(':');
        if (colon < 0) return null;
        String val = tail.substring(colon + 1).trim();
        if (val.startsWith("true")) return Boolean.TRUE;
        if (val.startsWith("false")) return Boolean.FALSE;
        return null;
    }
}
