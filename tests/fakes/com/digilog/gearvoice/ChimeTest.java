package com.digilog.gearvoice;

import android.media.AudioTrack;
import android.os.Handler;
import android.os.SystemClock;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** When the reverse chime sounds, what interrupts it, and that it never outlives R. */
public final class ChimeTest {
    static final VoiceService s = new VoiceService();
    static final VoicePrefs prefs = new VoicePrefs(s);
    static int checks;

    public static void main(String[] args) throws Exception {
        set("prefs", prefs);
        set("mix", new MicomMix(s));
        prefs.setAllGearPacks(1);
        final long r = len("pack1/r"), acc = len("accel/1");

        toReverse();
        run(5000);
        is(null); // off until the owner turns it on
        line("STATE P|P|x");

        prefs.setReverseChime(true);
        toReverse();
        long said = SystemClock.now;
        run(r + 80);
        is("pack1/r");
        long end = said + 80 + r;
        Handler.run(end + 800);
        ok(AudioTrack.live == null || !playing().equals("reverse/1"), "too early");
        ok(MicomMix.open, "channel closed between voice and chime");
        Handler.run(end + 1000);
        is("reverse/1");
        long beat = AudioTrack.live.since + 150 - end;
        ok(beat >= 900 && beat <= 1100, "first beat after " + beat + " ms");
        ok(AudioTrack.live.loops == -1, "endless");
        run(600000);
        is("reverse/1");
        line("STATE R|R|other"); // a repeated state changes nothing
        run(10);
        is("reverse/1");

        line("ACC"); // off in the app: ignored
        run(10);
        is("reverse/1");
        prefs.setAccel(true);
        line("ACC");
        run(100);
        is("accel/1");
        run(acc + 1100);
        is("reverse/1");

        line("STATE D|R|x"); // out of R: at once, before D is spoken
        run(0);
        is(null);
        run(450);
        line("SAY d");
        run(100);
        is("pack1/d");
        run(10000);
        is(null);
        ok(!MicomMix.open, "music stays ducked after R");

        toReverse(); // left during the pause
        run(r + 500);
        line("STATE P|R|x");
        run(10000);
        is(null);
        ok(!MicomMix.open, "music stays ducked after a short R");

        line("STATE R|P|x"); // passing through
        run(200);
        line("STATE D|P|x");
        run(5000);
        is(null);

        prefs.setGearEnabled('r', false); // no R voice: straight to the chime after the pause
        toReverse();
        run(1100);
        is("reverse/1");
        prefs.setMasterEnabled(false);
        s.updateChime();
        is(null);
        run(5000);
        is(null);
        prefs.setMasterEnabled(true);
        s.updateChime();
        run(1100);
        is("reverse/1");
        prefs.setReverseChime(false);
        s.updateChime();
        is(null);
        prefs.setReverseChime(true);
        s.updateChime();
        run(1100);
        is("reverse/1");
        line("STATE ?|?|x"); // ignition off in R
        run(3000);
        is(null);
        ok(!MicomMix.open, "music stays ducked after power off");

        s.previewChime(); // in D: three beats, then the channel closes
        run(2900);
        is("reverse/1");
        run(900);
        ok(!MicomMix.open, "preview never ends");
        is(null);

        prefs.setBelt(true); // the belt reminder waits for the voice
        line("SAY d");
        run(100);
        line("BELT 1");
        run(100);
        is("pack1/d");
        run(len("pack1/d"));
        is("belt/1");
        run(10000);

        prefs.setStart(true);
        prefs.setStartSound(VoicePrefs.RANDOM_START);
        String last = "";
        for (int i = 0; i < 20; i++) {
            line("START");
            run(200);
            String now = playing();
            ok(now.startsWith("start/") && !now.equals(last), last + " then " + now);
            last = now;
            line("STATE D|P|x"); // shifting stops it
            run(0);
            is(null);
            line("STATE P|P|x");
            run(2000);
        }
        System.out.println("ok  reverse chime: " + checks + " checks");
    }

    static void toReverse() throws Exception {
        line("STATE R|P|x");
        run(250);
        line("SAY r");
        run(0);
    }

    static void run(long ms) {
        Handler.run(SystemClock.now + ms);
    }

    static void is(String clip) throws Exception {
        ok(clip == null ? AudioTrack.live == null : AudioTrack.live != null && playing().equals(clip)
                && AudioTrack.live.bytes == new File("app/assets/voice/" + clip + ".pcm").length(),
                "wanted " + clip + ", playing " + (AudioTrack.live == null ? null : playing()));
    }

    static void ok(boolean good, String what) {
        checks++;
        if (!good) throw new AssertionError(what + " at " + SystemClock.now);
    }

    static long len(String clip) {
        return new File("app/assets/voice/" + clip + ".pcm").length() / 2 * 1000 / 22050;
    }

    static String playing() throws Exception {
        Field f = VoiceService.class.getDeclaredField("playing");
        f.setAccessible(true);
        return (String) f.get(s);
    }

    static void set(String name, Object v) throws Exception {
        Field f = VoiceService.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(s, v);
    }

    static void line(String l) throws Exception {
        Method m = VoiceService.class.getDeclaredMethod("onDaemonLine", String.class);
        m.setAccessible(true);
        m.invoke(s, l);
    }
}
