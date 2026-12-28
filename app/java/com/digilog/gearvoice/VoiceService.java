package com.digilog.gearvoice;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plays normalized prerecorded PCM voice clips (assets/voice/pack{1..8}/{p,r,n,d}.pcm, 22,050 Hz mono s16le)
 * over the Micom mix channel (v0.6.9):
 *  - Runs as a foreground service so KitKat LMK does not silently kill it in the background.
 *  - Also plays the seat belt reminder (belt/), start sound (start/) and sudden launch warning (accel/), and tells the
 *    daemon the ambient colours and the launch limits.
 *  - Repeats the reverse chime (reverse/) in R whenever nothing else is playing, CHIME_GAP_MS after the last sound.
 *  - Receives live STATE, SAY, BELT, START, ACC and LAMP lines from the root daemon over abstract socket @digilog-gear-voice.
 *  - Never touches any Android or head-unit volume; app sliders only attenuate gain in [0.0f, 1.0f].
 *  - Opens MicomMix per announcement/preview (with 80 ms settle + 1 retry on busy bus) and closes 700 ms after end.
 *  - Drops a gear clip that the next gear overtakes before its first sound.
 */
public final class VoiceService extends Service {
    static final int RATE = 22050;
    private static final int NOTIF_ID = 4201;
    private static final String TAG = "GearVoice";
    private static final String SOCKET_NAME = "digilog-gear-voice";
    private static final long MIX_SETTLE_MS = 80L;
    private static final long CLOSE_AFTER_MS = 700L;
    /** Every gear clip starts with at least this much silence. */
    private static final long LEAD_MS = 150L;

    /** Silence between the last sound in R and the first beat of the chime. */
    private static final long CHIME_GAP_MS = 1000L;

    public interface StateListener {
        void onDaemonStateChanged();
    }

    public final class LocalBinder extends Binder {
        public VoiceService getService() {
            return VoiceService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, byte[]> clips = new ConcurrentHashMap<String, byte[]>();
    private VoicePrefs prefs;
    private MicomMix mix;
    private AudioTrack track;
    private Runnable pendingStart;
    private Runnable pendingSay;
    private Runnable pendingBelt;
    private String playing = "";
    private long busyUntil;
    private boolean inReverse;  // main thread only
    private String lastStart = "";
    private char saidGear;      // gear of the last daemon announcement; 0 = none
    private long audibleAt;
    private final Random random = new Random();
    private final Map<Character, Integer> lastPack = new HashMap<Character, Integer>();
    private volatile OutputStream daemonOut;
    private volatile String lampStatus = "wait";
    private volatile boolean alive = true;

    private String lastLinkError = ""; // listen thread only
    private volatile boolean daemonConnected = false;
    private volatile char rawGear = '?';
    private volatile char confirmedGear = '?';
    private volatile String signalSource = "";
    private volatile String lastMixStatus = "";
    private volatile StateListener stateListener;

    private final Runnable closeMix = new Runnable() {
        @Override
        public void run() {
            cancelPendingStart();
            stopTrack();
            playing = "";
            mix.close();
        }
    };

    private final Runnable startChime = new Runnable() {
        @Override
        public void run() {
            if (chimeWanted()) play(VoicePrefs.REVERSE_CLIP, -1);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new VoicePrefs(this);
        mix = new MicomMix(this);
        Log.i(TAG, "v0.6.9");
        try {
            boolean ko = UiLang.isKorean();
            Notification n = new Notification.Builder(this)
                    .setContentTitle(UiLang.appTitle())
                    .setContentText(UiLang.notifText(ko))
                    .setSmallIcon(R.drawable.ic_gear_voice)
                    .build();
            startForeground(NOTIF_ID, n);
        } catch (Throwable t) {
            Log.w(TAG, "startForeground failed", t);
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                // read the voices now so the first announcement does not wait for storage
                // only the chosen ones: any other is read when it is picked
                for (char g : "prnd".toCharArray()) {
                    int chosen = prefs.getGearPack(g);
                    for (int p = 1; p <= VoicePrefs.PACK_COUNT; p++) {
                        if (chosen == p || chosen == VoicePrefs.RANDOM_PACK) loadClip(gearClip(p, g));
                    }
                }
                loadClip("accel/" + prefs.getAccelVoice());
                loadClip("belt/" + prefs.getBeltPack());
                loadClip(VoicePrefs.REVERSE_CLIP);
                listen();
            }
        }, "gear-voice-listen");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            // the daemon could not reach us over the socket
            String line = intent.getStringExtra("line");
            if (line != null) {
                Log.i(TAG, "direct " + line);
                if (line.matches("SAY [prnd]")) {
                    rawGear = confirmedGear = Character.toUpperCase(line.charAt(4));
                    notifyUi();
                }
                onDaemonLine(line);
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        alive = false;
        main.removeCallbacksAndMessages(null);
        closeMix.run();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void setStateListener(StateListener l) {
        stateListener = l;
    }

    public boolean isDaemonConnected() {
        return daemonConnected;
    }

    public char getRawGear() {
        return rawGear;
    }

    public char getConfirmedGear() {
        return confirmedGear;
    }

    public String getSignalSource() {
        return signalSource;
    }

    public String getLastMixStatus() {
        return lastMixStatus;
    }

    /** "ok", "wait", "refused", "unknown" or "usm"; see UiLang.ambStatus. */
    public String getLampStatus() {
        return lampStatus;
    }

    /** Called by MainActivity when user picks a voice pack button. @return the pack played (random resolved). */
    public int preview(char gear, int pack) {
        char g = VoicePrefs.normalizeGear(gear);
        int p = pick(g, pack);
        cancelPendingSay();
        if (g != 0) playClip(gearClip(p, g));
        return p;
    }

    public void previewClip(String clip) {
        cancelPendingSay();
        playClip(clip);
    }

    public void previewStart() {
        previewClip("start/" + pickStart());
    }

    /** Three beats. */
    public void previewChime() {
        cancelPendingSay();
        play(VoicePrefs.REVERSE_CLIP, 2);
    }

    /** Main thread only (remembers the last start sound). */
    private String pickStart() {
        String id = prefs.getStartSound();
        if (id.equals(VoicePrefs.RANDOM_START)) id = VoicePrefs.randomStart(lastStart, random);
        lastStart = id;
        return id;
    }

    /** Call after the sound type changed: plays D the new way. */
    public void previewSound() {
        main.removeCallbacks(closeMix);
        closeMix.run(); // the open channel still has the old type
        preview('d', prefs.getGearPack('d'));
    }

    /** Main thread only (remembers the last pack of each gear). */
    private int pick(char gear, int pack) {
        int p = pack;
        if (pack == VoicePrefs.RANDOM_PACK) {
            Integer last = lastPack.get(gear);
            p = VoicePrefs.randomPack(last == null ? 0 : last, random);
        }
        p = VoicePrefs.clampPack(p);
        lastPack.put(gear, p);
        return p;
    }

    private static String gearClip(int pack, char gear) {
        return "pack" + pack + "/" + gear;
    }

    /** Sends the ambient switch and the four colours to the daemon; call after every change. */
    public void sendAmbient() {
        StringBuilder sb = new StringBuilder("AMB ").append(prefs.isAmbient() ? 1 : 0);
        for (char g : "drnp".toCharArray()) sb.append(String.format(Locale.US, " %06x", prefs.getColor(g)));
        send(sb.toString());
    }

    /** Sends the launch warning's switch and limits to the daemon; call after every change. */
    public void sendAccel() {
        send("ACC " + (prefs.isAccel() ? 1 : 0) + " " + prefs.getAccelSpeed() + " " + prefs.getAccelPedal() + " " + (prefs.isAccelOver() ? 1 : 0));
    }

    /** Lights one colour for two seconds. */
    public void peekColor(int rgb) {
        send(String.format(Locale.US, "PEEK %06x", rgb));
    }

    private void send(String line) {
        OutputStream out = daemonOut;
        if (out == null) return; // sent again on connect
        try {
            synchronized (out) {
                out.write((line + "\n").getBytes("UTF-8"));
            }
        } catch (Throwable t) {
            Log.w(TAG, "send " + line, t);
        }
    }

    private void onDaemonSay(char gearChar) {
        final char g = VoicePrefs.normalizeGear(gearChar);
        if (g == 0) return;
        if (!prefs.isMasterEnabled() || !prefs.isGearEnabled(g)) {
            Log.i(TAG, "skip say " + g + " (disabled in app prefs)");
            return;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                playClip(gearClip(pick(g, prefs.getGearPack(g)), g));
                saidGear = g;
            }
        });
    }

    /** Main thread only: the car is already in another gear and the announcement has not been heard yet. */
    private void dropOvertaken(char raw) {
        char g = VoicePrefs.normalizeGear(raw);
        if (g == 0 || saidGear == 0 || g == saidGear || SystemClock.uptimeMillis() >= audibleAt) return;
        Log.i(TAG, "drop " + saidGear + ", now " + g);
        saidGear = 0;
        silence();
    }

    /** Main thread only. Keeps the channel open for a moment: the next gear follows at once. */
    private void silence() {
        cancelPendingStart();
        stopTrack();
        playing = "";
        busyUntil = 0L;
        main.removeCallbacks(closeMix);
        main.postDelayed(closeMix, CLOSE_AFTER_MS);
    }

    private boolean chimeWanted() {
        return inReverse && prefs.isMasterEnabled() && prefs.isReverseChime();
    }

    /** Main thread only: the car moved into or out of R. */
    private void setReverse(boolean reverse) {
        if (reverse == inReverse) return;
        inReverse = reverse;
        updateChime();
    }

    /** Main thread only. Call after the chime or the master switch changed. */
    public void updateChime() {
        boolean chiming = playing.equals(VoicePrefs.REVERSE_CLIP);
        if (!chimeWanted()) {
            main.removeCallbacks(startChime);
            if (chiming) silence();
        } else if (!chiming) {
            armChime();
        }
    }

    /** Every clip starts with LEAD_MS of silence, so the gap counts from the last sound to the first beat. */
    private void armChime() {
        main.removeCallbacks(startChime);
        if (!chimeWanted()) return;
        main.postDelayed(startChime, Math.max(0L, busyUntil - SystemClock.uptimeMillis()) + CHIME_GAP_MS - LEAD_MS);
    }

    /** @param seats 1 driver, 2 passenger, 3 both */
    private void onDaemonBelt(final int seats) {
        main.post(new Runnable() {
            @Override
            public void run() {
                boolean wanted = ((seats & 1) != 0 && prefs.isBeltSeat(false))
                        || ((seats & 2) != 0 && prefs.isBeltSeat(true));
                if (!prefs.isMasterEnabled() || !prefs.isBelt() || !wanted) {
                    Log.i(TAG, "skip belt " + seats + " (disabled in app prefs)");
                    return;
                }
                if (pendingBelt != null) main.removeCallbacks(pendingBelt);
                pendingBelt = new Runnable() {
                    @Override
                    public void run() {
                        long wait = busyUntil - SystemClock.uptimeMillis();
                        if (wait > 0L) { // something more urgent started meanwhile
                            main.postDelayed(this, wait);
                            return;
                        }
                        pendingBelt = null;
                        playClip("belt/" + prefs.getBeltPack());
                    }
                };
                // the gear announcement goes first
                main.postDelayed(pendingBelt, Math.max(0L, busyUntil - SystemClock.uptimeMillis()));
            }
        });
    }

    /** The launch warning cannot wait: it cuts off whatever is playing. */
    private void onDaemonAccel() {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!prefs.isMasterEnabled() || !prefs.isAccel()) return;
                cancelPendingSay();
                playClip("accel/" + prefs.getAccelVoice());
            }
        });
    }

    private void onDaemonStart(final String when) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!prefs.isMasterEnabled() || !prefs.isStart()) {
                    Log.i(TAG, "skip start sound (disabled in app prefs)");
                    return;
                }
                // a remote start reports both moments; plain START has no choice
                if (when.equals(prefs.isStartAtDoor() ? "START LATE" : "START DOOR")) return;
                announce("start/" + pickStart(), prefs.getStartDelaySec() * 1000L);
            }
        });
    }

    /** Main thread only: the car is being shifted out of P. */
    private void stopStartSound() {
        if (!playing.startsWith("start/")) return;
        cancelPendingSay();
        main.removeCallbacks(closeMix);
        closeMix.run();
        busyUntil = 0L;
    }

    /** Main thread only. A newer announcement replaces one still waiting. */
    private void announce(final String clip, long delayMs) {
        cancelPendingSay();
        playing = clip;
        busyUntil = SystemClock.uptimeMillis() + delayMs + MIX_SETTLE_MS + lengthMs(loadClip(clip));
        pendingSay = new Runnable() {
            @Override
            public void run() {
                pendingSay = null;
                playClip(clip);
            }
        };
        main.postDelayed(pendingSay, delayMs);
    }

    private void cancelPendingSay() {
        if (pendingSay != null) {
            main.removeCallbacks(pendingSay);
            pendingSay = null;
        }
    }

    /** Background thread: stays connected to root daemon over @digilog-gear-voice. */
    private void listen() {
        while (alive) {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(SOCKET_NAME, LocalSocketAddress.Namespace.ABSTRACT));
                daemonConnected = true;
                daemonOut = s.getOutputStream();
                sendAmbient();
                sendAccel();
                notifyUi();
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                String line;
                while (alive && (line = in.readLine()) != null) {
                    onDaemonLine(line);
                }
            } catch (Throwable t) {
                String why = String.valueOf(t);
                if (!why.equals(lastLinkError)) Log.w(TAG, "daemon link: " + why); // once, not every two seconds
                lastLinkError = why;
            } finally {
                daemonConnected = false;
                daemonOut = null;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        setReverse(false); // nobody left to tell us when R ends
                    }
                });
                notifyUi();
                try {
                    s.close();
                } catch (Throwable ignored) {
                }
            }
            try {
                Thread.sleep(2000L);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void onDaemonLine(String line) {
        if (line.matches("SAY [prnd]")) {
            onDaemonSay(line.charAt(4));
        } else if (line.matches("BELT [123]")) {
            onDaemonBelt(line.charAt(5) - '0');
        } else if (line.equals("START") || line.equals("START DOOR") || line.equals("START LATE")) {
            onDaemonStart(line);
        } else if (line.equals("ACC")) {
            onDaemonAccel();
        } else if (line.startsWith("LAMP ")) {
            lampStatus = line.substring(5).trim();
            notifyUi();
        } else if (line.startsWith("STATE ")) {
            parseState(line.substring(6).trim());
        }
    }

    private void parseState(String payload) {
        String[] parts = payload.split("\\|", 3);
        if (parts.length >= 1 && parts[0].length() > 0) rawGear = parts[0].charAt(0);
        if (parts.length >= 2 && parts[1].length() > 0) confirmedGear = parts[1].charAt(0);
        if (parts.length >= 3 && parts[2].length() > 0) signalSource = parts[2];
        final char raw = rawGear;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (raw == 'R' || raw == 'N' || raw == 'D') stopStartSound();
                dropOvertaken(raw);
                setReverse(raw == 'R');
            }
        });
        notifyUi();
    }

    private void notifyUi() {
        final StateListener l = stateListener;
        if (l != null) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    l.onDaemonStateChanged();
                }
            });
        }
    }

    /** Main thread only. Interrupts any clip currently playing. */
    private void playClip(String clip) {
        play(clip, 0);
    }

    /** @param loops how often to repeat it; -1 = until something stops it */
    private void play(final String clip, final int loops) {
        final byte[] pcm = loadClip(clip);
        if (pcm == null || pcm.length < 2) return;
        main.removeCallbacks(closeMix);
        cancelPendingStart();
        stopTrack();
        playing = clip;
        saidGear = 0;
        final long totalMs = loops < 0 ? 0L : lengthMs(pcm) * (loops + 1);
        busyUntil = SystemClock.uptimeMillis() + MIX_SETTLE_MS + totalMs;
        if (loops >= 0) armChime();

        boolean newlyOpened = false;
        if (!mix.isOpen()) {
            newlyOpened = true;
            String err = mix.open(prefs.isSpecialSound());
            if (err.length() > 0) {
                Log.w(TAG, "mix first open failed: " + err + " (retrying once)");
                mix.close();
                err = mix.open(prefs.isSpecialSound());
            }
            lastMixStatus = err;
            if (err.length() > 0) {
                Log.w(TAG, "mix: " + err + " (playing anyway)");
            }
        }

        final long delayMs = newlyOpened ? MIX_SETTLE_MS : 0L;
        audibleAt = SystemClock.uptimeMillis() + delayMs + LEAD_MS;
        final Runnable startTask = new Runnable() {
            @Override
            public void run() {
                pendingStart = null;
                int percent = prefs.volumeFor(clip);
                float gain = VoicePrefs.attenuationGain(percent);
                try {
                    AudioTrack t = new AudioTrack(
                            mix.stream(),
                            RATE,
                            AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            pcm.length,
                            AudioTrack.MODE_STATIC);
                    t.setStereoVolume(gain, gain);
                    t.write(pcm, 0, pcm.length);
                    if (loops != 0) t.setLoopPoints(0, pcm.length / 2, loops);
                    t.play();
                    track = t;
                    Log.i(TAG, "play " + clip + " vol=" + percent + "%");
                } catch (Throwable e) {
                    Log.e(TAG, "play " + clip, e);
                }
                if (loops < 0) return;
                // the chime follows on the same channel
                main.postDelayed(closeMix, totalMs + CLOSE_AFTER_MS + (chimeWanted() ? CHIME_GAP_MS : 0L));
            }
        };

        if (delayMs > 0L) {
            pendingStart = startTask;
            main.postDelayed(startTask, delayMs);
        } else {
            startTask.run();
        }
    }

    private void cancelPendingStart() {
        if (pendingStart != null) {
            main.removeCallbacks(pendingStart);
            pendingStart = null;
        }
    }

    private void stopTrack() {
        if (track == null) return;
        try {
            track.stop();
        } catch (Throwable ignored) {
        }
        try {
            track.release();
        } catch (Throwable ignored) {
        }
        track = null;
    }

    private static long lengthMs(byte[] pcm) {
        return pcm == null ? 0L : (pcm.length / 2L) * 1000L / RATE;
    }

    private byte[] loadClip(String clip) {
        String key = clip + ".pcm";
        byte[] cached = clips.get(key);
        if (cached != null) return cached;
        try {
            InputStream in = getAssets().open("voice/" + key);
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                cached = bos.toByteArray();
            } finally {
                in.close();
            }
            clips.put(key, cached);
            return cached;
        } catch (Throwable t) {
            Log.e(TAG, "loadClip " + key, t);
            return null;
        }
    }
}
