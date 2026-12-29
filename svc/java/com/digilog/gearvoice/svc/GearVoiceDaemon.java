package com.digilog.gearvoice.svc;

import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Root Dalvik service started by NEMESIS ([service.0]) for GearVoice (v0.7.0), no HMG-API involved.
 *  - Universal Gen5W gear sensing: combines ISystemService P, real physical R (ReverseLogTail / ISystemService),
 *    com.hkmc.vr.isGearNState, and HSCAN fallback (immune to Rear View Keep-On sticking PGS reverse=1).
 *  - Pushes live STATE, SAY, BELT, START and ACC lines to VoiceService over abstract socket @digilog-gear-voice. While the
 *    app is not connected, all but STATE go through "am startservice" instead: slower, but never lost.
 *  - Never flush() a LocalSocket: on Android 4.4 it blocks until the other side has read everything, and two sides
 *    greeting each other wait forever.
 *  - Properly closes accepted LocalSocket FDs on KitKat to avoid EMFILE leaks.
 *  - Sends the gear's ambient colour (AmbientControl), and START / BELT / ACC events the app turns into sound.
 *  - Those run on their own thread so their Binder calls never hold up the gear voice.
 *  - Never touches any Android or head-unit volume, nor the ambient light's brightness.
 */
public final class GearVoiceDaemon {
    static final String SOCKET_NAME = "digilog-gear-voice";
    static final String APP_SERVICE = "com.digilog.gearvoice/.VoiceService";
    private static final long POLL_MS = 80L;
    private static final long PEDAL_POLL_MS = 100L;
    private static final int CAR_EVERY = 3; // everything but the pedal: each third round, 300 ms
    /** The ambient light needs no hurry: it only follows a gear that is certain. */
    private static final long SETTLED_MS = 700L;
    private static final long SLEEP_GAP_MS = 30000L;
    private static final String LOG = "/data/local/tmp/gear-voice.log";
    private static final String LOG_OLD = "/data/local/tmp/gear-voice.log.1";
    /** The owner's own ambient colour while ours is shown; survives reboots. */
    private static final String OWNER_COLOR = "/data/local/tmp/gear-voice.owner";
    /** Holds the firmware version on which this car has reported a real reverse. */
    private static final String REAL_REVERSE = "/data/local/tmp/gear-voice.rev";
    /** Created by preuninstall.sh: put the owner's colour back, we are about to be removed. */
    private static final String STOP_FLAG = "/data/local/tmp/gear-voice.stop";
    private static final long LOG_MAX = 256 * 1024L;

    private static final class Client {
        final LocalSocket sock;
        final OutputStream out;

        Client(LocalSocket sock, OutputStream out) {
            this.sock = sock;
            this.out = out;
        }
    }

    private final GearReader reader = new GearReader();
    private final GearReader carReader = new GearReader(); // car thread only; GearReader is not thread safe
    private final GearAnnouncer announcer = new GearAnnouncer();
    private final GearAnnouncer settled = new GearAnnouncer(SETTLED_MS);
    private volatile char liveGear = 0;
    private volatile char settledGear = 0;
    private volatile boolean off = false;
    private final boolean hasLamp = "1".equals(sysProp("persist.sys.usmMoodLamp"));
    private final ReverseLogTail reverseTail;
    private final List<Client> clients = new ArrayList<Client>();
    private volatile String lastStateLine = "STATE ?|?|init\n";
    private volatile String lastLampLine = "LAMP wait\n";
    private final StartTrigger startTrigger = new StartTrigger();
    private final BeltWatch beltWatch = new BeltWatch();
    private final AccelWatch accelWatch = new AccelWatch();
    private int pedalMax; // car thread only
    private final AmbientControl ambient = new AmbientControl(new AmbientControl.Lamp() {
        @Override
        public void color(int[] rgb) {
            log("lamp color " + Arrays.toString(rgb));
            carReader.setAmbientColor(rgb);
        }

        @Override
        public void requestStatus() {
            carReader.requestAmbientStatus();
        }

        @Override
        public void saveOwner(int[] rgb) {
            log("lamp owner " + Arrays.toString(rgb));
            writeOwner(rgb);
        }
    }, readOwner());

    public static void main(String[] args) {
        new GearVoiceDaemon().run();
    }

    private GearVoiceDaemon() {
        this.reverseTail = new ReverseLogTail(new ReverseLogTail.Listener() {
            @Override
            public void onReverseEvent(boolean reverse) {
                log("real_rev " + (reverse ? "1" : "0"));
                if (reverse && !reverseTail.known) {
                    reverseTail.known = true;
                    write(REAL_REVERSE, firmware());
                }
            }

            @Override
            public void onAmbientStatus(int[] bytes, boolean live) {
                int[] rgb = AmbientControl.decode(bytes);
                log("lamp status " + Arrays.toString(bytes) + " -> " + Arrays.toString(rgb) + (live ? "" : " (old)"));
                if (hasLamp) ambient.onStatus(rgb, live, SystemClock.elapsedRealtime());
            }

            @Override
            public void onDriverDoorOpened() {
                log("driver door opened");
                startTrigger.onDriverDoorOpened(SystemClock.elapsedRealtime());
            }
        });
    }

    private void run() {
        log("started v0.7.0 (fd=" + openFdCount() + ") platform=" + sysProp("ro.board.platform") + " model=" + sysProp("ro.product.device")
                + " lamp=" + hasLamp);
        waitForBoot();
        startServer();
        reverseTail.known = firmware().equals(readLine(REAL_REVERSE));
        log("real reverse known=" + reverseTail.known);
        reverseTail.start();
        for (String line : reader.discover()) log(line);
        updateState('?', '?');
        startApp(null);
        startCarThread();

        Map<String, Integer> loggedRaw = new HashMap<String, Integer>();
        char lastGear = 0;
        char lastConfirmed = 0;
        String lastSource = reader.sourceSummary();
        String lastLever = "";
        boolean wasPowerOff = false;
        long lastLoop = SystemClock.elapsedRealtime();

        while (true) {
            try {
                long now = SystemClock.elapsedRealtime();
                if (now - lastLoop > SLEEP_GAP_MS) {
                    log("wake after " + (now - lastLoop) / 1000 + "s: new baseline");
                    resetGears();
                    lastConfirmed = 0;
                }
                lastLoop = now;

                boolean pwrOff = false;
                try {
                    pwrOff = reader.isPowerOff();
                } catch (Throwable ignored) {
                }
                if (pwrOff) {
                    if (!wasPowerOff) {
                        log("power off detected: reset baseline");
                        resetGears();
                        lastConfirmed = 0;
                        updateState('?', '?');
                    }
                    off = true;
                    wasPowerOff = true;
                    SystemClock.sleep(500L);
                    continue;
                } else if (wasPowerOff) {
                    log("power on detected: waiting for baseline gear");
                    off = false;
                    wasPowerOff = false;
                }

                char gear = 0;
                Integer leverNow = reverseTail.lever();
                boolean leverInR = leverNow != null && leverNow == 7;
                try {
                    gear = reader.read(reverseTail.currentReverseInt(), leverNow);
                } catch (Throwable t) {
                    log("read failed: " + t);
                }
                if (reverseTail.polled()) log("log reader was hanging: restarted");
                String lever = reverseTail.leverText();
                if (!lever.equals(lastLever)) log("lever " + lever);
                lastLever = lever;
                liveGear = gear;
                settled.feed(gear, leverInR, now);
                settledGear = settled.confirmedGear();
                logRawChanges(reader, loggedRaw);

                char say = announcer.feed(gear, leverInR, now);
                char confirmed = announcer.confirmedGear();
                String curSource = reader.sourceSummary();

                if (gear != lastGear || confirmed != lastConfirmed || !curSource.equals(lastSource)) {
                    if (gear != lastGear) {
                        log("gear " + (gear == 0 ? "?" : String.valueOf(gear)));
                    }
                    lastGear = gear;
                    lastConfirmed = confirmed;
                    lastSource = curSource;
                    updateState(gear == 0 ? '?' : gear, confirmed == 0 ? '?' : confirmed);
                }

                if (say != 0) {
                    send("SAY " + Character.toLowerCase(say));
                }
            } catch (Throwable t) {
                log("loop error: " + t);
            }
            SystemClock.sleep(POLL_MS);
        }
    }

    private void resetGears() {
        announcer.reset();
        settled.reset();
        liveGear = 0;
        settledGear = 0;
    }

    private void startCarThread() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                carReader.discover();
                Map<String, Integer> loggedRaw = new HashMap<String, Integer>();
                for (int round = 0; ; round = (round + 1) % CAR_EVERY) {
                    try {
                        long now = SystemClock.elapsedRealtime();
                        if (!off) pedal(liveGear, now);
                        if (round == 0) {
                            if (off) {
                                if (hasLamp) ambient.tick(false, (char) 0, now);
                            } else {
                                car(liveGear, settledGear, now);
                                logRawChanges(carReader, loggedRaw);
                            }
                        }
                    } catch (Throwable e) {
                        log("car loop error: " + e);
                    }
                    SystemClock.sleep(PEDAL_POLL_MS);
                }
            }
        }, "gear-voice-car");
        t.setDaemon(true);
        t.start();
    }

    /** Sudden launch warning. Car thread only. */
    private void pedal(char gear, long now) {
        if (!accelWatch.enabled()) return;
        Float pedal = carReader.pedalPercent();
        Float speed = carReader.speedKmh();
        if (accelWatch.feed(gear, pedal, speed, now)) {
            log("pedal " + pedal + " speed " + speed + " gear " + gear);
            send("ACC");
        }
        if (pedal != null && Math.round(pedal) >= pedalMax + 5) { // does this car ever report a floored pedal?
            pedalMax = Math.round(pedal);
            log("pedal max " + pedalMax + " speed " + speed);
        }
    }

    /** Start sound, seat belt reminder and ambient colour. Car thread only; asks the car only what is needed right now. */
    private void car(char gear, char settled, long now) {
        Integer ign = reverseTail.ignition();
        if (ign == null) ign = carReader.ignition();
        boolean starting = startTrigger.needsCar(ign);
        Integer power = hasLamp || starting ? carReader.powerStatus() : null;
        // ignition changes replayed from the log are old; at boot they are exactly what we want
        if (starting && (!reverseTail.replaying() || (!reverseTail.restarted() && now < StartTrigger.BOOT_WINDOW_MS))) {
            String start = startTrigger.feed(ign, power, carReader.screen(), carReader.remoteEngine(), gear, now);
            if (start != null) send(start);
        }

        boolean drive = gear == 'D'; // the only gear it warns in
        int seats = beltWatch.feed(gear, drive ? carReader.driverBelt() : null, drive ? carReader.passengerBelt() : null,
                drive ? carReader.occupancy() : null, now);
        if (seats != 0) send("BELT " + seats);

        if (!hasLamp) return; // no ambient light: never send the car anything about it
        if (new File(STOP_FLAG).exists()) ambient.disable();
        ambient.tick(StartTrigger.isOn(power), settled, now);
        String lamp = ambient.result(now);
        if ("unknown".equals(lamp) && "1".equals(sysProp("persist.sys.usmAmbientLight"))) lamp = "usm";
        String line = "LAMP " + lamp + "\n";
        if (!line.equals(lastLampLine)) {
            lastLampLine = line;
            log("lamp " + lamp);
            broadcast(line.getBytes());
        }
    }

    // ---- IPC with app ----

    private void updateState(char raw, char confirmed) {
        String line = "STATE " + raw + "|" + confirmed + "|" + reader.sourceSummary() + "\n";
        lastStateLine = line;
        broadcast(line.getBytes());
    }

    private void send(String line) {
        boolean sent = broadcast((line + "\n").getBytes());
        if (!sent) startApp(line);
        log("sent " + line + (sent ? "" : " (app not connected)"));
    }

    private boolean broadcast(byte[] line) {
        boolean sent = false;
        synchronized (clients) {
            for (int i = clients.size() - 1; i >= 0; i--) {
                Client c = clients.get(i);
                try {
                    c.out.write(line);
                    sent = true;
                } catch (Throwable t) {
                    clients.remove(i);
                    closeAccepted(c.sock);
                }
            }
        }
        return sent;
    }

    private void startServer() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    LocalServerSocket server = null;
                    try {
                        server = new LocalServerSocket(SOCKET_NAME);
                        while (true) {
                            LocalSocket s = server.accept();
                            try {
                                OutputStream out = s.getOutputStream();
                                out.write((lastStateLine + lastLampLine).getBytes("UTF-8"));
                                synchronized (clients) {
                                    while (clients.size() >= 4) {
                                        Client old = clients.remove(0);
                                        closeAccepted(old.sock);
                                    }
                                    clients.add(new Client(s, out));
                                }
                                listenTo(s);
                                log("app connected (fd=" + openFdCount() + ")");
                            } catch (Throwable t) {
                                closeAccepted(s);
                            }
                        }
                    } catch (Throwable e) {
                        log("socket error: " + e);
                        try {
                            if (server != null) server.close();
                        } catch (Throwable ignored) {
                        }
                        SystemClock.sleep(1000L);
                    }
                }
            }
        }, "gear-voice-ipc");
        t.setDaemon(true);
        t.start();
    }

    /** Reads the app's settings: "ACC <0|1> <km/h> <percent> <0|1 or more>", "AMB <0|1> <D> <R> <N> <P>" and "PEEK <rrggbb>". */
    private void listenTo(final LocalSocket sock) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"), 256);
                    String line;
                    while ((line = in.readLine()) != null) {
                        if (line.startsWith("ACC ")) {
                            log(line);
                            accelWatch.configure(line.substring(4));
                        }
                        if (!hasLamp) continue;
                        if (line.startsWith("AMB ")) {
                            log(line);
                            ambient.configure(line.substring(4));
                        } else if (line.startsWith("PEEK ")) {
                            ambient.peek(line.substring(5), SystemClock.elapsedRealtime());
                        }
                    }
                } catch (Throwable ignored) {
                }
                synchronized (clients) {
                    for (int i = clients.size() - 1; i >= 0; i--) {
                        if (clients.get(i).sock == sock) {
                            clients.remove(i);
                            closeAccepted(sock);
                        }
                    }
                }
            }
        }, "gear-voice-app");
        t.setDaemon(true);
        t.start();
    }

    static void closeAccepted(LocalSocket sock) {
        if (sock == null) return;
        FileDescriptor fd = null;
        try {
            fd = sock.getFileDescriptor();
        } catch (Throwable ignored) {
        }
        try {
            sock.close();
        } catch (Throwable ignored) {
        }
        if (fd != null && fd.valid()) {
            try {
                Object os = Class.forName("libcore.io.Libcore").getField("os").get(null);
                os.getClass().getMethod("close", FileDescriptor.class).invoke(os, fd);
            } catch (Throwable ignored) {
            }
        }
    }

    static int openFdCount() {
        String[] fds = new File("/proc/self/fd").list();
        return fds == null ? -1 : fds.length;
    }

    private void startApp(String line) {
        List<String> cmd = new ArrayList<String>();
        cmd.add("/system/bin/am");
        cmd.add("startservice");
        cmd.add("-n");
        cmd.add(APP_SERVICE);
        if (line != null) {
            cmd.add("--es");
            cmd.add("line");
            cmd.add(line);
        }
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getInputStream().close();
            p.waitFor();
        } catch (Throwable t) {
            log("am startservice failed: " + t);
        }
    }

    private static String sysProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object v = sp.getMethod("get", String.class).invoke(null, key);
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "?";
        }
    }

    private static void waitForBoot() {
        for (int i = 0; i < 600; i++) {
            try {
                Class<?> sp = Class.forName("android.os.SystemProperties");
                Object v = sp.getMethod("get", String.class).invoke(null, "sys.boot_completed");
                if ("1".equals(v)) return;
            } catch (Throwable t) {
                return;
            }
            SystemClock.sleep(1000L);
        }
    }

    // ---- log ----

    private static void logRawChanges(GearReader reader, Map<String, Integer> loggedRaw) {
        for (Map.Entry<String, Integer> e : reader.lastRaw.entrySet()) {
            Integer old = loggedRaw.get(e.getKey());
            if (old == null || !old.equals(e.getValue())) {
                loggedRaw.put(e.getKey(), e.getValue());
                log("raw " + e.getKey() + "=" + e.getValue());
            }
        }
    }

    private static synchronized void log(String msg) {
        System.out.println("[GearVoice] " + msg);
        try {
            File f = new File(LOG);
            if (f.isFile() && f.length() >= LOG_MAX) {
                File old = new File(LOG_OLD);
                if (old.exists()) old.delete();
                f.renameTo(old);
            }
            FileOutputStream out = new FileOutputStream(f, true);
            try {
                String ts = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
                out.write((ts + " " + msg + "\n").getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static String firmware() {
        return sysProp("ro.build.version.incremental").trim();
    }

    private static String readLine(String path) {
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(path), "UTF-8"));
            try {
                return in.readLine().trim();
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private static void write(String path, String line) {
        try {
            FileOutputStream out = new FileOutputStream(path);
            try {
                out.write((line + "\n").getBytes("UTF-8"));
                out.getFD().sync();
            } finally {
                out.close();
            }
        } catch (Throwable t) {
            log("not saved: " + path + " " + t);
        }
    }

    private static int[] readOwner() {
        try {
            String[] p = readLine(OWNER_COLOR).split(",");
            return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeOwner(int[] rgb) {
        if (rgb == null) new File(OWNER_COLOR).delete();
        else write(OWNER_COLOR, rgb[0] + "," + rgb[1] + "," + rgb[2]);
    }
}
