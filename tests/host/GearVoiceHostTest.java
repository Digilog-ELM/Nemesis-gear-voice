package com.digilog.gearvoice.svc;

import com.digilog.gearvoice.VoicePrefs;

/** Host JVM checks for gear announce rules, universal Gen5W decoding, Rear View Keep-On fix, and volume safety. */
public final class GearVoiceHostTest {
    private static int passed;

    public static void main(String[] args) {
        bootGearIsNotSpoken();
        dialSweepSpeaksOnlyLastGear();
        returnToPreviousGearSpeaksOnce();
        sameGearFlickerNotRepeated();
        unknownReadingsIgnored();
        resetMakesNewBaseline();
        pAndRWin();
        nFromNState();
        positionNeedsLearnedCodes();
        hscanFallbackDecodesCanCodes();
        palisadeRearViewKeepOnFullCycle();
        pgsFallbackSuppressedWhenNSeen();
        reverseLogTailParsing();
        attenuationNeverAmplifies();
        packAndGearValidation();
        localeDetectionAndDefaultPacks();
        startDelayRange();
        randomStartNeverRepeats();
        fastHoldsPerGear();
        reverseLagNeverSaysDrive();
        ambientStatusDecoding();
        ambientFollowsGearAndRestoresOwner();
        ambientRefusedAndUnsupported();
        ambientOwnerMenuChangeIsKept();
        ambientQuietUntilAppConnects();
        startSoundNormal();
        startSoundRemote();
        startSoundAtBoot();
        startSoundRemoteDoorOrScreen();
        beltReminder();
        beltSurvivesBadReadings();
        startNeedsCarOnlyWhilePending();
        beltOnlyReadInDrive();
        launchWarning();
        leverInReverseHoldsDrive();
        texts();
        leverParsing();
        leverOnlyVetoes();
        randomPackAndColors();
        System.out.println("GearVoiceHostTest: " + passed + " passed");
    }

    static void bootGearIsNotSpoken() {
        GearAnnouncer a = new GearAnnouncer(600L);
        eq(0, a.feed('P', 0));
        eq(0, a.feed('P', 700));
        eq('P', a.confirmedGear());
        eq(0, a.feed('P', 5000));
    }

    static void dialSweepSpeaksOnlyLastGear() {
        GearAnnouncer a = base('P');
        eq(0, a.feed('R', 1000));
        eq(0, a.feed('N', 1200));
        eq(0, a.feed('D', 1400));
        eq(0, a.feed('D', 1900));
        eq('D', a.feed('D', 2000));
        eq('D', a.confirmedGear());
        eq(0, a.feed('D', 2200));
    }

    static void returnToPreviousGearSpeaksOnce() {
        GearAnnouncer a = base('P');
        eq(0, a.feed('D', 1000));
        eq('D', a.feed('D', 1600));
        eq(0, a.feed('N', 3000));
        eq(0, a.feed('R', 3150));
        eq(0, a.feed('P', 3300));
        eq(0, a.feed('P', 3800));
        eq('P', a.feed('P', 3900));
        eq(0, a.feed('P', 5000));
    }

    static void sameGearFlickerNotRepeated() {
        GearAnnouncer a = base('D');
        eq(0, a.feed('N', 1000));
        eq(0, a.feed('D', 1300));
        eq(0, a.feed('D', 2500));
    }

    static void unknownReadingsIgnored() {
        GearAnnouncer a = base('P');
        eq(0, a.feed('R', 1000));
        eq(0, a.feed((char) 0, 1300));
        eq('R', a.feed('R', 1600));
    }

    static void resetMakesNewBaseline() {
        GearAnnouncer a = base('D');
        a.reset();
        eq(0, a.confirmedGear());
        eq(0, a.feed('P', 10000));
        eq(0, a.feed('P', 10700));
        eq('P', a.confirmedGear());
        eq(0, a.feed('P', 12000));
    }

    static void pAndRWin() {
        GearReader r = new GearReader();
        eq('P', r.decide(1, 1, 1, 9));
        eq('R', r.decide(0, 1, 0, 9));
        eq(0, r.decide(null, 0, 0, null));
    }

    static void nFromNState() {
        GearReader r = new GearReader();
        eq('N', r.decide(0, 0, 1, null));
        eq('D', r.decide(0, 0, 0, null));
    }

    static void positionNeedsLearnedCodes() {
        GearReader r = new GearReader();
        eq(0, r.decide(0, 0, null, 5));
        eq('P', r.decide(1, 0, null, 0));
        eq('R', r.decide(0, 1, null, 7));
        eq('D', r.decide(0, 0, null, 5));
        eq('D', r.decide(0, 0, null, 8)); // sport/manual mode treated as D
        eq('N', r.decide(0, 0, null, 6));

        GearReader q = new GearReader();
        q.decide(1, 0, null, 1);
        q.decide(0, 1, null, 2);
        eq('N', q.decide(0, 0, null, 3));
        eq('D', q.decide(0, 0, null, 4));

        GearReader s = new GearReader();
        s.decide(1, 0, null, 0);
        s.decide(0, 1, null, 1);
        eq('N', s.decide(0, 0, null, 2));
        eq('D', s.decide(0, 0, null, 3));
    }

    static void hscanFallbackDecodesCanCodes() {
        GearReader r = new GearReader();
        eq('D', r.decide(0, 0, null, 5, true));
        eq('N', r.decide(0, 0, null, 6, true));
        eq('R', r.decide(0, 0, null, 7, true));
        eq('D', r.decide(null, null, null, 5, true));
    }

    /**
     * Exact reproduction of the real Palisade LX2PE log (16:42:59 -> 16:43:29):
     * P -> R -> N -> D -> N -> D -> R -> P while PgsService.isReverseStatus stays 1 the entire time
     * due to Rear View Keep-On, and MicomAudioService onReverseStatus reports true physical R.
     */
    static void palisadeRearViewKeepOnFullCycle() {
        GearReader r = new GearReader();
        GearAnnouncer a = base('P');
        // P -> R (realRev=1, pgsRev=1, ns=0)
        eq('R', r.decide(0, 1, 1, 0, 0, true));
        eq(0, a.feed('R', 1000));
        eq('R', a.feed('R', 1600));
        // R -> N (realRev=0, pgsRev STILL 1!, ns=1)
        eq('N', r.decide(0, 0, 1, 1, 0, true));
        eq(0, a.feed('N', 3000));
        eq('N', a.feed('N', 3600));
        // N -> D (realRev=0, pgsRev STILL 1!, ns=0)
        eq('D', r.decide(0, 0, 1, 0, 0, true));
        eq(0, a.feed('D', 5000));
        eq('D', a.feed('D', 5600));
        // D -> N -> D -> R (realRev=1 again while pgsRev NEVER left 1!)
        eq('N', r.decide(0, 0, 1, 1, 0, true));
        eq('D', r.decide(0, 0, 1, 0, 0, true));
        eq('R', r.decide(0, 1, 1, 0, 0, true));
        eq(0, a.feed('R', 8000));
        eq('R', a.feed('R', 8600));
        // R -> P (ps=1, realRev=0, pgsRev=0)
        eq('P', r.decide(1, 0, 0, 0, 0, true));
        eq(0, a.feed('P', 10000));
        eq('P', a.feed('P', 10600));
    }

    /**
     * Fallback guard when realRev is unavailable (null) and only PgsService.isReverseStatus exists:
     * entering N (ns=1) suppresses sticky pgsRev=1 so subsequent N and D still announce cleanly.
     */
    static void pgsFallbackSuppressedWhenNSeen() {
        GearReader r = new GearReader();
        eq('P', r.decide(1, null, 0, 0, 0, true));
        eq('R', r.decide(0, null, 1, 0, 0, true));
        // Shift R -> N while pgsRev remains stuck at 1
        eq('N', r.decide(0, null, 1, 1, 0, true));
        // Shift N -> D while pgsRev is still stuck at 1 -> MUST be D, not R!
        eq('D', r.decide(0, null, 1, 0, 0, true));
        // Shift to P -> clears latch; later new R entry works again
        eq('P', r.decide(1, null, 0, 0, 0, true));
        eq('R', r.decide(0, null, 1, 0, 0, true));
    }

    static void reverseLogTailParsing() {
        eqObj(Boolean.TRUE, ReverseLogTail.parseLine("D/MicomAudioService(  581): onReverseStatus : true"));
        eqObj(Boolean.FALSE, ReverseLogTail.parseLine("D/MicomAudioService(  581): onReverseStatus : false"));
        eqObj(null, ReverseLogTail.parseLine("D/PgsService(  581): onReverseStatus() isReverseStatus : true"));
        eqObj(null, ReverseLogTail.parseLine("D/SystemService(  581): onReverseStatus before :com.hkmc.micom.MicomAudioService$12@41ddbc10"));
    }

    static void attenuationNeverAmplifies() {
        eqFloat(0.0f, VoicePrefs.attenuationGain(-50));
        eqFloat(0.0f, VoicePrefs.attenuationGain(0));
        eqFloat(0.5f, VoicePrefs.attenuationGain(50));
        eqFloat(1.0f, VoicePrefs.attenuationGain(100));
        eqFloat(1.0f, VoicePrefs.attenuationGain(300));
    }

    static void packAndGearValidation() {
        eq(8, VoicePrefs.PACK_COUNT);
        eq(1, VoicePrefs.clampPack(0));
        eq(1, VoicePrefs.clampPack(1));
        eq(4, VoicePrefs.clampPack(4));
        eq(8, VoicePrefs.clampPack(8));
        eq(8, VoicePrefs.clampPack(99));
        eq('d', VoicePrefs.normalizeGear('D'));
        eq('r', VoicePrefs.normalizeGear('r'));
        eq(0, VoicePrefs.normalizeGear('X'));
    }

    static void localeDetectionAndDefaultPacks() {
        // persist.sys.language takes precedence over Locale
        eqObj(Boolean.TRUE, com.digilog.gearvoice.UiLang.isKoreanCode("ko", "en"));
        eqObj(Boolean.TRUE, com.digilog.gearvoice.UiLang.isKoreanCode("ko_KR", "en_US"));
        eqObj(Boolean.FALSE, com.digilog.gearvoice.UiLang.isKoreanCode("en", "ko"));
        eqObj(Boolean.FALSE, com.digilog.gearvoice.UiLang.isKoreanCode("en_US", "ko_KR"));
        // Fallback to Locale when system property is empty
        eqObj(Boolean.TRUE, com.digilog.gearvoice.UiLang.isKoreanCode("", "ko"));
        eqObj(Boolean.FALSE, com.digilog.gearvoice.UiLang.isKoreanCode("", "en"));
        eqObj(Boolean.FALSE, com.digilog.gearvoice.UiLang.isKoreanCode(null, null));
        // Initial default voice pack per language (1=Girl KO, 6=Female ENG)
        eq(1, VoicePrefs.getDefaultPack(true));
        eq(6, VoicePrefs.getDefaultPack(false));
        // Pack 3 localized name check
        eqObj("Girl KO (사투리)", com.digilog.gearvoice.UiLang.packName(3, true));
        eqObj("Girl KO (Dialect)", com.digilog.gearvoice.UiLang.packName(3, false));
        eqObj("Robotics", com.digilog.gearvoice.UiLang.packName(8, false));
    }

    private static GearAnnouncer base(char g) {
        GearAnnouncer a = new GearAnnouncer(600L);
        a.feed(g, 0);
        a.feed(g, 700);
        return a;
    }

    static void startDelayRange() {
        eq(0, VoicePrefs.clampDelaySec(-1));
        eq(1, VoicePrefs.clampDelaySec(1));
        eq(2, VoicePrefs.clampDelaySec(9));
    }

    static void randomStartNeverRepeats() {
        java.util.Random rnd = new java.util.Random(1);
        java.util.Set<String> seen = new java.util.HashSet<String>();
        String last = "";
        for (int i = 0; i < 500; i++) {
            String id = VoicePrefs.randomStart(last, rnd);
            eqObj(Boolean.FALSE, id.equals(last));
            seen.add(last = id);
        }
        eq(VoicePrefs.START_SOUNDS.length, seen.size());
    }

    /** The daemon skips the start sound's readings then: that must never change what plays. */
    static void startNeedsCarOnlyWhilePending() {
        java.util.Random rnd = new java.util.Random(1);
        StartTrigger all = new StartTrigger(), lazy = new StartTrigger();
        int skipped = 0, played = 0;
        Integer ign = 0, power = 2, screen = 0, remote = 0;
        char gear = 'P';
        for (long t = 20000; t < 60000000; t += 300) {
            if (rnd.nextInt(100) == 0) ign = rnd.nextInt(9) == 0 ? null : (Integer) rnd.nextInt(2);
            if (rnd.nextInt(30) == 0) power = rnd.nextInt(3);
            if (rnd.nextInt(30) == 0) screen = rnd.nextInt(2);
            if (rnd.nextInt(60) == 0) remote = rnd.nextInt(2);
            if (rnd.nextInt(60) == 0) gear = "PPPRND".charAt(rnd.nextInt(6));
            if (rnd.nextInt(80) == 0) {
                all.onDriverDoorOpened(t);
                lazy.onDriverDoorOpened(t);
            }
            String want = all.feed(ign, power, screen, remote, gear, t), got = null;
            if (lazy.needsCar(ign)) got = lazy.feed(ign, power, screen, remote, gear, t);
            else skipped++;
            eqObj(String.valueOf(want), String.valueOf(got));
            if (want != null) played++;
        }
        eqObj(Boolean.TRUE, skipped > 50000 && played > 100);
    }

    /** The daemon reads no belt outside D. */
    static void beltOnlyReadInDrive() {
        BeltWatch b = new BeltWatch();
        int n = 0;
        for (long t = 0; t < 9000; t += 300) n += b.feed('D', 0, 0, 1, t);
        for (long t = 9000; t < 18000; t += 300) n += b.feed('R', null, null, null, t);
        for (long t = 18000; t < 27000; t += 300) n += b.feed('D', 0, 0, 1, t);
        eq(1, n); // no repeat after parking back and forth
        for (long t = 27000; t < 30000; t += 300) n += b.feed('P', null, null, null, t);
        for (long t = 30000; t < 39000; t += 300) n += b.feed('D', 0, 0, 1, t);
        eq(2, n);
    }

    static void fastHoldsPerGear() {
        char[] to = {'P', 'R', 'N', 'D'};
        int[] hold = {150, 250, 350, 450};
        for (int i = 0; i < 4; i++) {
            GearAnnouncer a = new GearAnnouncer();
            char from = to[i] == 'P' ? 'D' : 'P';
            a.feed(from, 0);
            eq(0, a.feed(from, 450)); // baseline
            eq(0, a.feed(to[i], 1000));
            eq(0, a.feed(to[i], 1000 + hold[i] - 1));
            eq(to[i], a.feed(to[i], 1000 + hold[i]));
            eq(0, a.feed(to[i], 9000));
        }
    }

    /** P to R on a real car: the gear reads as D for 410-615 ms. "Drive" must never reach the speakers. */
    static void reverseLagNeverSaysDrive() {
        java.util.Random rnd = new java.util.Random(7);
        int early = 0, reverse = 0;
        for (int i = 0; i < 20000; i++) {
            GearAnnouncer a = new GearAnnouncer();
            a.feed('P', 0);
            a.feed('P', 450);
            long lag = 2000 + 410 + rnd.nextInt(206);
            long audible = -1;
            char playing = 0;
            for (long t = 1900 + rnd.nextInt(90); t < 4000; t += 83 + rnd.nextInt(10)) {
                char g = t < 2000 ? 'P' : t < lag ? 'D' : 'R';
                if (playing == 'D' && g == 'R' && t < audible) playing = 0; // VoiceService.dropOvertaken
                if (playing == 'D' && t >= audible) early++;
                char say = a.feed(g, t);
                if (say != 0) {
                    playing = say;
                    audible = t + 230; // 80 ms channel settle + 150 ms silence at the start of each clip
                }
            }
            if (playing == 'R') reverse++;
        }
        eq(0, early);
        eq(20000, reverse);
    }

    // ---- v0.6.0: frames below are copied from real Palisade (8 bytes) and Sorento (9 bytes) logs ----

    static void ambientStatusDecoding() {
        String pali = "D/SystemService(  584): SYS_SML_STATUS_M_RESP: 0x6d 0xde 0x47 0xf0 0x0b 0xa2 0x00 0x88 ";
        String sore = "D/SystemService(  783): SYS_SML_STATUS_M_RESP: 0x01 0xd0 0x01 0x70 0x01 0x57 0x0b 0x02 0xff ";
        String none = "D/SystemService(  670): SYS_SML_STATUS_M_RESP: 0xff 0xff 0xff 0xff 0xff 0xff 0xff 0xff 0xff ";
        rgb("[439, 484, 508]", AmbientControl.decode(AmbientControl.parseLogLine(pali)));
        rgb("[500, 489, 479]", AmbientControl.decode(new int[]{0x7d, 0x1e, 0x97, 0x7c, 0x0b, 0xa2, 0, 0x88}));
        rgb("[464, 368, 343]", AmbientControl.decode(AmbientControl.parseLogLine(sore)));
        rgb("null", AmbientControl.decode(AmbientControl.parseLogLine(none)));
        rgb("null", AmbientControl.decode(new int[]{255, 255, 255, 255, 255, 255, 255, 255}));
        rgb("null", AmbientControl.decode(new int[]{1, 2}));
        // v0.5.1: lengths no car has sent yet still read, by the values themselves
        rgb("[464, 368, 343]", AmbientControl.decode(new int[]{0x01, 0xd0, 0x01, 0x70, 0x01, 0x57, 0x0b}));
        rgb("[464, 368, 343]", AmbientControl.decode(new int[]{0x01, 0xd0, 0x01, 0x70, 0x01, 0x57, 0x0b, 0x02, 0xff, 0x00}));
        rgb("[439, 484, 508]", AmbientControl.decode(new int[]{0x6d, 0xde, 0x47, 0xf0, 0x0b, 0xa2, 0x00}));
        rgb("null", AmbientControl.decode(new int[]{255, 255, 255, 255, 255, 255, 255}));
        rgb("null", AmbientControl.parseLogLine("V/SystemService( 584): [RCV] FUNC : [SYS_SML_STATUS_M_RESP(0x815d)]"));
        rgb("null", AmbientControl.parseLogLine(null));
    }

    private static final class FakeCar implements AmbientControl.Lamp {
        final java.util.List<String> sent = new java.util.ArrayList<String>();
        int[] shown = {464, 368, 343};
        int[] saved;
        boolean accepts = true;
        boolean answers = true;
        AmbientControl control;
        long now = 100000L;

        FakeCar(int[] savedOwner) {
            saved = savedOwner;
            control = new AmbientControl(this, savedOwner);
        }

        public void color(int[] rgb) {
            sent.add(java.util.Arrays.toString(rgb));
            if (accepts) {
                shown = rgb;
                report();
            }
        }

        int asks;

        public void requestStatus() {
            asks++;
            if (answers) report();
        }

        public void saveOwner(int[] rgb) {
            saved = rgb;
        }

        void report() {
            control.onStatus(shown, true, now);
        }

        void run(char gear, int seconds) {
            for (int i = 0; i < seconds * 5; i++) {
                now += 200;
                control.tick(true, gear, now);
            }
        }
    }

    private static final String ON = "1 5dde69 ff321d fff362 1020ef";
    private static final String OFF = "0 5dde69 ff321d fff362 1020ef";

    static void ambientFollowsGearAndRestoresOwner() {
        FakeCar c = new FakeCar(null);
        c.control.configure(ON);
        c.run('P', 3);
        rgb("[16, 32, 239]", c.shown);
        rgb("[464, 368, 343]", c.saved);
        c.run('D', 3);
        rgb("[93, 222, 105]", c.shown);
        eq(2, c.sent.size()); // one command per gear, no repeats
        c.control.peek("b723ea", c.now);
        c.run('D', 1);
        rgb("[183, 35, 234]", c.shown);
        c.run('D', 2);
        rgb("[93, 222, 105]", c.shown);
        c.control.configure(OFF);
        c.run('D', 2);
        rgb("[464, 368, 343]", c.shown);
        rgb("null", c.saved);
        int n = c.sent.size();
        c.run('R', 3);
        eq(n, c.sent.size());
        c.control.configure("1 zzzzzz ff321d fff362 1020ef");
        c.control.configure("1 5dde69");
        c.run('R', 1);
        eq(n, c.sent.size());
    }

    static void ambientRefusedAndUnsupported() {
        FakeCar c = new FakeCar(null);
        c.accepts = false;
        c.control.configure(ON);
        c.run('D', 5);
        eq(3, c.sent.size()); // three tries, then quiet
        eqObj("refused", c.control.result(c.now));
        c.control.configure(OFF);
        c.run('D', 5);
        rgb("null", c.saved); // it still shows the owner's colour: nothing to restore

        FakeCar none = new FakeCar(null);
        none.answers = false;
        none.control.configure(ON);
        none.run('D', 30);
        eq(0, none.sent.size());
        eqObj("unknown", none.control.result(none.now));
        eq(5, none.asks); // fast asks, then one every 30 s
        none.run('D', 100);
        eq(9, none.asks); // at 38, 68, 98 and 128 s
        eqObj("unknown", none.control.result(none.now)); // no flicker back to "wait" after a slow ask
        eq(0, none.sent.size()); // never a colour without the owner's own
        none.answers = true; // a car that answers late (DN8 in 0.5.0 lost its tab here)
        none.run('D', 31);
        eqObj("ok", none.control.result(none.now));
        rgb("[93, 222, 105]", none.shown);
        rgb("[464, 368, 343]", none.saved);
    }

    static void ambientOwnerMenuChangeIsKept() {
        FakeCar c = new FakeCar(null);
        c.control.configure(ON);
        c.run('D', 2);
        int n = c.sent.size();
        c.run('D', 5);
        c.shown = new int[]{439, 484, 508};
        c.report();
        c.run('D', 5);
        eq(n, c.sent.size()); // no fight with the owner's menu
        rgb("[439, 484, 508]", c.saved);
        c.run('P', 2);
        rgb("[16, 32, 239]", c.shown);
        c.control.disable();
        c.run('P', 2);
        rgb("[439, 484, 508]", c.shown);
    }

    static void ambientQuietUntilAppConnects() {
        FakeCar c = new FakeCar(new int[]{439, 484, 508}); // rebooted while our blue was showing
        c.shown = new int[]{16, 32, 239};
        c.run('P', 10);
        eq(0, c.sent.size());
        c.control.configure(ON);
        c.run('D', 2);
        rgb("[93, 222, 105]", c.shown);
        rgb("[439, 484, 508]", c.saved);
    }

    private static int plays(StartTrigger t, Integer ign, Integer power, Integer remote, char gear, long from, long to) {
        String s = events(t, ign, power, null, remote, gear, from, to);
        return s.isEmpty() ? 0 : s.split(",").length;
    }

    private static String events(StartTrigger t, Integer ign, Integer power, Integer screen, Integer remote, char gear,
                                 long from, long to) {
        StringBuilder sb = new StringBuilder();
        for (long u = from; u < to; u += 300) {
            String e = t.feed(ign, power, screen, remote, gear, u);
            if (e != null) sb.append(sb.length() == 0 ? "" : ",").append(e);
        }
        return sb.toString();
    }

    /** The owner's car: opening the driver's door after a remote start lights the screen only seconds later. */
    static void startSoundRemoteDoorOrScreen() {
        for (int remote = 0; remote < 2; remote++) { // the remote flag may be missing
            StartTrigger t = new StartTrigger();
            eqObj("", events(t, 1, 0, 0, remote, 'P', 30000, 180000)); // booted, dark, nobody in
            t.onDriverDoorOpened(180000);
            eqObj("", events(t, 1, 0, 0, remote, 'P', 180000, 180900));
            eqObj("START DOOR", events(t, 1, 0, 0, remote, 'P', 181000, 184000));
            eqObj("START LATE", events(t, 1, 0, 1, remote, 'P', 184000, 300000));

            t = new StartTrigger(); // no door signal
            eqObj("", events(t, 1, 2, 0, remote, 'P', 30000, 180000));
            eqObj("START", events(t, 1, 0, 1, remote, 'P', 180000, 300000));

            t = new StartTrigger(); // shifted before the screen came on
            eqObj("", events(t, 1, 0, 0, remote, 'P', 30000, 180000));
            eqObj("", events(t, 1, 0, 1, remote, 'D', 180000, 300000));
        }
        StartTrigger t = new StartTrigger();
        eqObj("START", events(t, 1, 0, 1, 0, 'P', 30000, 100000));
        eqObj("", events(t, 1, 0, 0, 0, 'D', 100000, 110000)); // screen switched off and on while driving
        eqObj("", events(t, 1, 0, 1, 0, 'P', 110000, 120000));
        eqObj("", events(t, 0, 2, 0, 0, 'P', 120000, 130000));
        t.onDriverDoorOpened(130000); // getting out
        eqObj("", events(t, 0, 2, 0, 0, 'P', 130000, 200000));
        eqObj("START", events(t, 1, 0, 1, 0, (char) 0, 200000, 203000)); // gear not reported yet
        eqObj("", events(t, 0, 2, 0, 0, 'P', 203000, 208000));
        eqObj("START", events(t, 1, 0, 1, 0, 'P', 208000, 230000)); // off and on again within seconds
    }

    static void startSoundNormal() {
        StartTrigger t = new StartTrigger();
        eq(0, plays(t, 0, 0, 0, 'P', 20000, 60000));
        eq(0, plays(t, 1, 0, 0, 'P', 60000, 60800));
        eq(0, plays(t, 1, 2, 0, 'P', 60800, 62000)); // power drop while cranking
        eq(1, plays(t, 1, 0, 0, 'P', 62000, 200000));
        eq(0, plays(t, 1, 0, 0, 'D', 200000, 210000));
        eq(0, plays(t, 1, 0, 0, 'P', 210000, 220000));
        eq(0, plays(t, 0, 0, 0, 'P', 220000, 230000));
        eq(1, plays(t, 1, 0, 0, 'P', 230000, 240000));
        eq(0, plays(t, 0, 0, 0, 'P', 300000, 301000));
        eq(0, plays(t, 1, 0, 0, 'P', 301000, 301400));
        eq(0, plays(t, 1, 0, 0, 'D', 301400, 330000)); // shifted at once
        eq(0, plays(t, null, null, null, 'P', 330000, 340000));
    }

    static void startSoundRemote() {
        StartTrigger t = new StartTrigger();
        eq(0, plays(t, 0, 2, 0, 'P', 100000, 110000));
        eq(0, plays(t, 1, 2, 1, 'P', 110000, 400000)); // nobody in, screen off
        eq(1, plays(t, 1, 0, 1, 'P', 400000, 410000)); // driver's door switched the head unit on
        eq(0, plays(t, 1, 0, 0, 'P', 410000, 500000));
        eq(0, plays(t, 0, 2, 0, 'P', 500000, 900000));
        StartTrigger battery = new StartTrigger();
        eq(0, plays(battery, 0, 2, 0, 'P', 100000, 110000));
        eq(0, plays(battery, 1, 5, 1, 'P', 110000, 200000));
        eq(1, plays(battery, 1, 1, 1, 'P', 200000, 210000));

        eq(0, plays(t, 1, 0, 1, 'P', 900000, 901000)); // a head unit that stays on during remote start
        eq(0, plays(t, 1, 2, 1, 'P', 901000, 902200)); // cranking
        eq(0, plays(t, 1, 0, 1, 'P', 902200, 1200000));
        t.onDriverDoorOpened(1200000);
        eq(1, plays(t, 1, 0, 1, 'P', 1200000, 1210000));

        eq(0, plays(t, 0, 2, 0, 'P', 1300000, 1400000));
        eq(0, plays(t, 1, 2, 1, 'P', 1400000, 2000000)); // timed out without anyone
        eq(0, plays(t, 0, 2, 0, 'P', 2000000, 2100000));
        t.onDriverDoorOpened(2100000);
        eq(0, plays(t, 0, 0, 0, 'P', 2100000, 2110000));
        eq(1, plays(t, 1, 0, 0, 'P', 2110000, 2120000)); // ordinary start afterwards
    }

    static void startSoundAtBoot() {
        StartTrigger early = new StartTrigger();
        eq(1, plays(early, 1, 0, 0, 'P', 24000, 60000));
        StartTrigger late = new StartTrigger(); // service restarted mid-drive
        eq(0, plays(late, 1, 0, 0, 'P', 600000, 700000));
        StartTrigger remote = new StartTrigger();
        eq(0, plays(remote, 1, 0, 1, 'P', 24000, 300000));
        StartTrigger door = new StartTrigger();
        door.onDriverDoorOpened(24000);
        eq(1, plays(door, 1, 0, 1, 'P', 24200, 60000));
    }

    private static int warn(BeltWatch b, char gear, int drv, int pax, int occ, long from, long to) {
        int sum = 0;
        for (long t = from; t < to; t += 300) sum += b.feed(gear, drv, pax, occ, t);
        return sum;
    }

    static void beltReminder() {
        BeltWatch b = new BeltWatch();
        eq(0, warn(b, 'P', 0, 0, 1, 0, 9000));
        eq(0, warn(b, 'R', 0, 0, 1, 9000, 18000));
        eq(0, warn(b, 'D', 0, 0, 1, 18000, 20900)); // not three seconds yet
        eq(1, warn(b, 'D', 0, 0, 1, 21000, 60000));
        eq(0, warn(b, 'R', 0, 0, 1, 60000, 69000));
        eq(0, warn(b, 'D', 0, 0, 1, 69000, 90000)); // parking back and forth: no repeat
        eq(0, warn(b, 'D', 1, 0, 1, 90000, 99000));
        eq(1, warn(b, 'D', 0, 0, 1, 99000, 120000)); // released while driving
        eq(0, warn(b, 'P', 0, 0, 1, 120000, 123000));
        eq(1, warn(b, 'D', 0, 0, 1, 123000, 150000)); // set off again without it
        eq(0, warn(b, 'D', 1, 0, 1, 150000, 153000));
        eq(0, warn(b, 'D', 1, 0, 2, 153000, 154500)); // seat contact flicker
        eq(0, warn(b, 'D', 1, 0, 1, 154500, 160000));
        eq(2, warn(b, 'D', 1, 0, 2, 160000, 180000));
        BeltWatch both = new BeltWatch();
        eq(3, warn(both, 'D', 0, 0, 2, 0, 9000));
        eq(0, both.feed('D', null, null, null, 9300));
        BeltWatch reverse = new BeltWatch(); // R reads as D for up to 615 ms
        eq(0, warn(reverse, 'D', 0, 0, 1, 0, 700));
        eq(0, warn(reverse, 'R', 0, 0, 1, 700, 9000));
    }

    static void beltSurvivesBadReadings() {
        BeltWatch b = new BeltWatch();
        int n = 0, bag = 0;
        for (long t = 0; t < 60000; t += 300) n += b.feed('D', t % 10200 == 0 ? null : 0, 1, 1, t);
        eq(1, n);
        BeltWatch c = new BeltWatch();
        for (long t = 0; t < 60000; t += 300) bag += c.feed('D', 1, 0, t / 6000 % 2 == 0 ? 2 : 1, t);
        eq(2, bag); // once (2 = passenger)
    }

    private static int floored(AccelWatch w, char gear, Float pedal, Float speed, long from, long to) {
        int n = 0;
        for (long t = from; t < to; t += 100) if (w.feed(gear, pedal, speed, t)) n++;
        return n;
    }

    static void launchWarning() {
        AccelWatch w = new AccelWatch();
        eq(0, floored(w, 'D', 0f, 0f, 0, 1000));
        eq(0, floored(w, 'D', 100f, 50f, 1000, 3000)); // off until the app says so
        for (String bad : new String[]{"1 0", "1 130 90", "1 0 20", "1 0 101", "1 121 90", "2 0 90", "1 -5 90", ""}) w.configure(bad);
        eqObj(Boolean.FALSE, w.enabled());
        w.configure("1 120 90");
        eq(0, floored(w, 'D', 100f, 50f, 3000, 9000)); // a constant value never arms it
        eq(0, floored(w, 'D', 5f, 50f, 9000, 9500));
        eq(0, floored(w, 'D', 95f, null, 9500, 10000)); // half a second first
        eq(1, floored(w, 'D', 95f, null, 10000, 20000)); // speed does not matter
        eq(0, floored(w, 'D', 75f, 50f, 20000, 21000));
        eq(0, floored(w, 'D', 95f, 50f, 21000, 25000)); // not eased off far enough
        eq(0, floored(w, 'D', 60f, 50f, 25000, 25100));
        eq(1, floored(w, 'R', 89.6f, 3f, 25100, 30000));
        eq(0, floored(w, 'P', 0f, 0f, 30000, 30500));
        eq(0, floored(w, 'P', 100f, 0f, 30500, 33000)); // revving in P or N
        eq(0, floored(w, 'N', 100f, 0f, 33000, 35000));
        w.configure("1 20 50");
        eq(0, floored(w, 'D', 10f, 10f, 35000, 35500));
        eq(0, floored(w, 'D', 60f, 20.1f, 35500, 40000)); // overtaking on the road
        eq(0, floored(w, 'D', 60f, null, 40000, 42000)); // speed unknown but required
        eq(1, floored(w, 'D', 60f, 20f, 42000, 44000));
        eq(0, floored(w, 'D', 10f, 0f, 44000, 44100));
        eq(1, floored(w, 'R', 60f, 0f, 44100, 44900)); // standing still
        eq(0, floored(w, 'D', null, 15f, 44900, 45000));
        w.configure("0 15 50");
        eqObj(Boolean.FALSE, w.enabled());
        eq(0, VoicePrefs.clampStep(0, VoicePrefs.ACCEL_SPEED_MIN, VoicePrefs.ACCEL_SPEED_ANY));
        launchOrMore();
        eq(VoicePrefs.ACCEL_SPEED_ANY, AccelWatch.ANY_SPEED);
        eq(15, VoicePrefs.clampStep(16, 0, 120));
        eq(100, VoicePrefs.clampStep(105, 50, 100));
        eq(50, VoicePrefs.clampStep(45, 50, 100));
    }

    /** v0.5.1: the owner can warn at the speed or faster instead, like 0.6. */
    static void launchOrMore() {
        AccelWatch w = new AccelWatch();
        for (String bad : new String[]{"1 60 90 2", "1 60 90 1 1", "1 60 90 x", "1 60 90 "}) w.configure(bad);
        eqObj(Boolean.FALSE, w.enabled());
        w.configure("1 60 90 1");
        eq(0, floored(w, 'D', 10f, 30f, 0, 500));
        eq(0, floored(w, 'D', 95f, 30f, 500, 3000)); // a launch is not the point here
        eq(0, floored(w, 'D', 95f, null, 3000, 5000)); // speed unknown but required
        eq(1, floored(w, 'D', 95f, 80f, 5000, 7000));
        eq(1, floored(w, 'D', 10f, 60f, 7000, 7100) + floored(w, 'D', 95f, 60f, 7100, 9000)); // at the limit itself
        w.configure("1 0 90 1"); // left end with "or more": any speed
        eq(0, floored(w, 'D', 10f, null, 9000, 9100));
        eq(1, floored(w, 'D', 95f, null, 9100, 11000));
        w.configure("1 0 90 0"); // left end with "or less": standing still only
        eq(0, floored(w, 'D', 10f, 1f, 11000, 11100));
        eq(0, floored(w, 'D', 95f, 1f, 11100, 13000));
        eq(1, floored(w, 'D', 95f, 0f, 13000, 15000));
        w.configure("1 20 90"); // the 0.5.0 message still means "or less"
        eq(0, floored(w, 'D', 10f, 80f, 15000, 15100));
        eq(0, floored(w, 'D', 95f, 80f, 15100, 17000));
    }

    private static char held(GearAnnouncer a, boolean leverInR, long from, long to) {
        for (long t = from; t <= to; t++) {
            char say = a.feed('D', leverInR, t);
            if (say != 0) return (char) (t - from);
        }
        return 0;
    }

    /** DN8 log of 2026-12-17: the time D showed up on each shift from P to R. */
    static void leverInReverseHoldsDrive() {
        int[] dn8 = {417, 437, 449, 458, 612, 620, 621, 636, 638, 642, 650, 672, 720, 864, 1082};
        int[] wrong = new int[2];
        for (int lag : dn8) {
            for (int k = 0; k < 2; k++) { // lever seen, lever missing: D waits only 0.45 s, for type A and B alike
                GearAnnouncer a = new GearAnnouncer();
                a.feed('P', 0);
                a.feed('P', 450);
                if (held(a, k == 0, 1000, 1000 + lag) != 0) wrong[k]++;
                a.feed('R', 1001 + lag);
                eq('R', a.feed('R', 1251 + lag));
            }
        }
        eq(0, wrong[0]);
        eq(12, wrong[1]); // why the lever must be read on DN8
        GearAnnouncer stuck = new GearAnnouncer(); // a lever signal that stays at R must not silence D for good
        stuck.feed('P', 0);
        stuck.feed('P', 450);
        eq(1500, held(stuck, true, 1000, 9000));
    }

    static void texts() {
        com.digilog.gearvoice.UiLang u = null;
        eqObj("시속 20km 이하에서 악셀을 90% 이상 밟으면 안내합니다.", u.accelSummary(20, 90, false, true));
        eqObj("속도와 상관없이 악셀을 90% 이상 밟으면 안내합니다.", u.accelSummary(120, 90, false, true));
        eqObj("시속 60km 이상에서 악셀을 90% 이상 밟으면 안내합니다.", u.accelSummary(60, 90, true, true));
        eqObj("속도와 상관없이 악셀을 90% 이상 밟으면 안내합니다.", u.accelSummary(0, 90, true, true));
        eqObj("Speaks when the pedal is at 90% or more at 60 km/h or faster.", u.accelSummary(60, 90, true, false));
        eqObj("20 km/h 이하", u.accelValue(false, 20, false, true));
        eqObj("60 km/h 이상", u.accelValue(false, 60, true, true));
        eqObj("0 km/h 이하", u.accelValue(false, 0, false, true)); // standing still only
        eqObj("120 km/h 이상", u.accelValue(false, 120, true, true));
        eqObj("Any speed", u.accelValue(false, 120, false, false));
        eqObj("Any speed", u.accelValue(false, 0, true, false));
        eqObj("모든 소리가 B. 특수 방식으로 나옵니다. (이 차의 외장 앰프에 맞춰 자동 선택)", u.soundSummary(true, true, true));
        eqObj("All sounds use A. Standard.", u.soundSummary(false, false, false));
        eqObj("이 차의 엠비언트 신호를 아직 읽을 수 없어 색을 바꾸지 않습니다", u.ambStatus(true, "unknown", true));
        eqObj("꺼짐 · 차량 원래 색상 유지", u.ambStatus(false, "unknown", true));
        eqObj(Boolean.FALSE, u.externalAmp()); // no SystemProperties on the host
    }

    static void leverParsing() {
        String sorento = "D/VRService(  672): mGearEClutch = -1, mGearInhibit = -1, mGearTCU = -1, mGearHTCU = %d, mGearHDCT = -1, mGearVCU = -1";
        for (int v : new int[]{0, 5, 6, 7}) eqObj(v, ReverseLogTail.parseLever(String.format(sorento, v)));
        eqObj(-1, ReverseLogTail.parseLever(String.format(sorento, -1)));
        eqObj(-1, ReverseLogTail.parseLever(String.format(sorento, 15)));
        eqObj(7, ReverseLogTail.parseLever("D/VRService(  584): mGearInhibit = 7"));
        eqObj(7, ReverseLogTail.parseLever("D/VRService(  584): mGearEClutch = -1, mGearInhibit = 7, mGearTCU = 0, mGearHTCU = -1"));
        eqObj(-1, ReverseLogTail.parseLever("D/VRService(  584): mGearEClutch = -1, mGearInhibit = -1, mGearTCU = 5, mGearHTCU = 7"));
        eqObj(null, ReverseLogTail.parseLever("I/VRService(  672): getVRStatus : 0"));
        eqObj(null, ReverseLogTail.parseLever("D/MicomAudioService(  581): onReverseStatus : true"));
        eqObj(null, ReverseLogTail.parseLever(null));
    }

    static void leverOnlyVetoes() {
        eq('D', GearReader.veto('R', 0, null, 5)); // the camera came on by itself
        eq('D', GearReader.veto('N', 0, 0, 5));
        eq('R', GearReader.veto('R', 0, 1, 5)); // a real reverse event outranks the lever
        eq('R', GearReader.veto('R', 0, null, 7));
        eq('R', GearReader.veto('R', 0, null, null));
        eq('N', GearReader.veto('N', 0, 0, 6));
        eq('D', GearReader.veto('D', 0, 0, 7)); // never announces by itself
        eq('P', GearReader.veto('P', 1, 0, 5));
        eq(0, GearReader.veto((char) 0, 0, 0, 5));
    }

    static void randomPackAndColors() {
        for (int last = 1; last <= 8; last++) {
            boolean[] seen = new boolean[9];
            for (int i = 0; i < 2000; i++) {
                int p = VoicePrefs.randomPack(last, new java.util.Random(i));
                if (p < 1 || p > 8 || p == last) throw new AssertionError("random " + p + " after " + last);
                seen[p] = true;
            }
            int kinds = 0;
            for (boolean s : seen) if (s) kinds++;
            eq(7, kinds);
        }
        eq(64, VoicePrefs.PALETTE.length);
        eq(0, VoicePrefs.clampChoice(0));
        eq(8, VoicePrefs.clampChoice(99));
        for (int c : VoicePrefs.DEFAULT_COLORS) {
            boolean found = false;
            for (int q : VoicePrefs.PALETTE) found |= q == c;
            eqObj(Boolean.TRUE, found);
        }
    }

    private static void rgb(String want, int[] got) {
        eqObj(want, java.util.Arrays.toString(got));
    }

    private static void eq(int want, int got) {
        if (want != got) throw new AssertionError("want " + want + " got " + got);
        passed++;
    }

    private static void eqObj(Object want, Object got) {
        if (want == null ? got != null : !want.equals(got)) {
            throw new AssertionError("want " + want + " got " + got);
        }
        passed++;
    }

    private static void eqFloat(float want, float got) {
        if (Math.abs(want - got) > 0.0001f) throw new AssertionError("want " + want + " got " + got);
        passed++;
    }
}
