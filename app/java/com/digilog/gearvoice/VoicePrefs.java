package com.digilog.gearvoice;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent settings for GearVoice v0.6.9:
 *  - Master ON/OFF
 *  - Per-gear (P/R/N/D) ON/OFF
 *  - Per-gear (P/R/N/D) voice pack selection (1..8, or 0 = a different one each time)
 *  - Per-gear ambient colour, reverse chime, seat belt reminder, start sound, sudden launch warning, sound type
 *  - Locale-aware initial default pack (1 = Girl KO on Korean AVN, 6 = Female ENG on English AVN)
 *  - App-only attenuation volume for each kind of sound (0..100%, NEVER amplifies and NEVER changes system/head-unit volume)
 */
public final class VoicePrefs {
    private static final String PREFS_NAME = "gear_voice_prefs";
    private static final String KEY_MASTER = "master_enabled";
    private static final String KEY_VOLUME = "volume_percent";
    public static final int MAX_DELAY_SEC = 2;
    public static final int PACK_COUNT = 8;
    public static final int RANDOM_PACK = 0;
    /** Voice packs that have a seat belt recording. */
    public static final int[] BELT_PACKS = {1, 4, 5, 6, 7, 8};
    public static final String[] START_SOUNDS = {"cobra", "m5", "magic", "opti", "trans"};
    public static final String RANDOM_START = "random";
    public static final String REVERSE_CLIP = "reverse/1";
    /** The 64 colours of the car's own picker; it ignores any other. */
    public static final int[] PALETTE = {
            0x1043f4, 0x102ef2, 0x1020ef, 0x211cef, 0x2f1cef, 0x401cef, 0x521cef, 0x641cef,
            0x781cef, 0x881def, 0x9b21ef, 0xa923ef, 0xb723ea, 0xc121e0, 0xcc1fd2, 0xd51bc0,
            0xdd17ae, 0xe41399, 0xeb0e99, 0xef0a74, 0xf60660, 0xfa0451, 0xfe0145, 0xff321d,
            0xff4423, 0xff5027, 0xff6930, 0xff7835, 0xff8f3e, 0xffa646, 0xffc04f, 0xffd356,
            0xffe55c, 0xfff362, 0xfefd66, 0xffffff, 0xf4fd66, 0xe8fd66, 0xd9fd66, 0xcbfd63,
            0xb7f962, 0xa8f362, 0x95eb62, 0x84e562, 0x75df62, 0x68dd62, 0x5dde69, 0x51e176,
            0x47e785, 0x3eee98, 0x35f5a9, 0x2cfabd, 0x25facf, 0x1efae1, 0x19faed, 0x14faf9,
            0x10f4fc, 0x10e6fc, 0x10d2fc, 0x10bbfc, 0x10a3fc, 0x108afc, 0x106ffc, 0x1059f8,
    };
    /** D, R, N, P. */
    public static final int[] DEFAULT_COLORS = {0x5dde69, 0xff321d, 0xfff362, 0x1020ef};
    private static final String GEAR_ORDER = "drnp";
    public static final int DEFAULT_PACK_KO = 1;
    public static final int DEFAULT_PACK_EN = 6;

    private final SharedPreferences sp;
    private final int defaultPack;

    public VoicePrefs(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.defaultPack = getDefaultPack(UiLang.isKorean());
    }

    public static int getDefaultPack(boolean isKorean) {
        return isKorean ? DEFAULT_PACK_KO : DEFAULT_PACK_EN;
    }

    public boolean isMasterEnabled() {
        return sp.getBoolean(KEY_MASTER, true);
    }

    public void setMasterEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_MASTER, enabled).apply();
    }

    public boolean isGearEnabled(char gear) {
        char g = normalizeGear(gear);
        if (g == 0) return false;
        return sp.getBoolean("gear_enabled_" + g, true);
    }

    public void setGearEnabled(char gear, boolean enabled) {
        char g = normalizeGear(gear);
        if (g == 0) return;
        sp.edit().putBoolean("gear_enabled_" + g, enabled).apply();
    }

    /** Returns 1..PACK_COUNT, or RANDOM_PACK. */
    public int getGearPack(char gear) {
        char g = normalizeGear(gear);
        if (g == 0) return defaultPack;
        return clampChoice(sp.getInt("gear_pack_" + g, defaultPack));
    }

    public void setGearPack(char gear, int pack) {
        char g = normalizeGear(gear);
        if (g == 0) return;
        sp.edit().putInt("gear_pack_" + g, clampChoice(pack)).apply();
    }

    /** Assigns the same voice pack to all four gears (P/R/N/D). */
    public void setAllGearPacks(int pack) {
        int p = clampChoice(pack);
        sp.edit()
                .putInt("gear_pack_p", p)
                .putInt("gear_pack_r", p)
                .putInt("gear_pack_n", p)
                .putInt("gear_pack_d", p)
                .apply();
    }

    /** Returns 0..100 (attenuation only: 100 = 1.0x normalized PCM, lower = quieter). */
    public int getVolumePercent() {
        return clampPercent(sp.getInt(KEY_VOLUME, 100));
    }

    public void setVolumePercent(int percent) {
        sp.edit().putInt(KEY_VOLUME, clampPercent(percent)).apply();
    }

    /** 0..100, attenuation only. @param kind "reverse", "belt", "start" or "accel" */
    public int getVolumePercent(String kind) {
        return clampPercent(sp.getInt(kind + "_volume", 100));
    }

    public void setVolumePercent(String kind, int percent) {
        sp.edit().putInt(kind + "_volume", clampPercent(percent)).apply();
    }

    public int volumeFor(String clip) {
        return clip.startsWith("pack") ? getVolumePercent() : getVolumePercent(clip.substring(0, clip.indexOf('/')));
    }

    public static int clampDelaySec(int sec) {
        if (sec < 0) return 0;
        if (sec > MAX_DELAY_SEC) return MAX_DELAY_SEC;
        return sec;
    }

    /** Pure attenuation gain in [0.0f, 1.0f]. Never exceeds 1.0f. */
    public static float attenuationGain(int percent) {
        return clampPercent(percent) / 100.0f;
    }

    public static int clampPercent(int percent) {
        if (percent < 0) return 0;
        if (percent > 100) return 100;
        return percent;
    }

    public static int clampChoice(int pack) {
        return pack == RANDOM_PACK ? RANDOM_PACK : clampPack(pack);
    }

    /** Any start sound but the one played last. */
    public static String randomStart(String last, java.util.Random rnd) {
        String id;
        do id = START_SOUNDS[rnd.nextInt(START_SOUNDS.length)]; while (id.equals(last));
        return id;
    }

    /** Any pack but the one played last. */
    public static int randomPack(int last, java.util.Random rnd) {
        if (last < 1) return 1 + rnd.nextInt(PACK_COUNT);
        int p = 1 + rnd.nextInt(PACK_COUNT - 1);
        return p >= last ? p + 1 : p;
    }

    // ---- ambient ----

    public boolean isAmbient() {
        return sp.getBoolean("ambient", false);
    }

    public void setAmbient(boolean on) {
        sp.edit().putBoolean("ambient", on).apply();
    }

    public int getColor(char gear) {
        char g = normalizeGear(gear);
        return g == 0 ? 0 : sp.getInt("color_" + g, DEFAULT_COLORS[GEAR_ORDER.indexOf(g)]);
    }

    public void setColor(char gear, int rgb) {
        char g = normalizeGear(gear);
        if (g != 0) sp.edit().putInt("color_" + g, rgb & 0xffffff).apply();
    }

    public void resetColors() {
        sp.edit().remove("color_d").remove("color_r").remove("color_n").remove("color_p").apply();
    }

    // ---- reverse chime ----

    public boolean isReverseChime() {
        return sp.getBoolean("reverse_chime", false);
    }

    public void setReverseChime(boolean on) {
        sp.edit().putBoolean("reverse_chime", on).apply();
    }

    // ---- seat belt reminder ----

    public boolean isBelt() {
        return sp.getBoolean("belt", true);
    }

    public void setBelt(boolean on) {
        sp.edit().putBoolean("belt", on).apply();
    }

    public boolean isBeltSeat(boolean passenger) {
        return sp.getBoolean(passenger ? "belt_passenger" : "belt_driver", true);
    }

    public void setBeltSeat(boolean passenger, boolean on) {
        sp.edit().putBoolean(passenger ? "belt_passenger" : "belt_driver", on).apply();
    }

    public int getBeltPack() {
        return sp.getInt("belt_pack", BELT_PACKS[0]);
    }

    public void setBeltPack(int pack) {
        sp.edit().putInt("belt_pack", pack).apply();
    }

    // ---- start sound ----

    public boolean isStart() {
        return sp.getBoolean("start", false);
    }

    public void setStart(boolean on) {
        sp.edit().putBoolean("start", on).apply();
    }

    /** One of START_SOUNDS, or RANDOM_START. */
    public String getStartSound() {
        return sp.getString("start_sound", START_SOUNDS[0]);
    }

    public void setStartSound(String id) {
        sp.edit().putString("start_sound", id).apply();
    }

    /** Remote start: true = when the driver's door opens, false = when the screen lights up. */
    public boolean isStartAtDoor() {
        return sp.getBoolean("start_at_door", false);
    }

    public void setStartAtDoor(boolean on) {
        sp.edit().putBoolean("start_at_door", on).apply();
    }

    public int getStartDelaySec() {
        return clampDelaySec(sp.getInt("start_delay_sec", 0));
    }

    public void setStartDelaySec(int sec) {
        sp.edit().putInt("start_delay_sec", clampDelaySec(sec)).apply();
    }

    // ---- sound type ----

    /** true = type B, for cars whose amplifier keeps type A silent. */
    public boolean isSpecialSound() {
        return isSoundPicked() ? sp.getBoolean("sound_special", false) : UiLang.externalAmp();
    }

    /** false until the owner taps A or B: the type then follows the car's amplifier. */
    public boolean isSoundPicked() {
        return sp.contains("sound_special");
    }

    public void setSpecialSound(boolean on) {
        sp.edit().putBoolean("sound_special", on).apply();
    }

    // ---- sudden launch warning ----

    public static final int ACCEL_STEP = 5;
    public static final int ACCEL_SPEED_MIN = 0;
    /** "Or less" at the right end of the slider, and "or more" at the left end: warn at any speed. */
    public static final int ACCEL_SPEED_ANY = 120;
    public static final int ACCEL_PEDAL_MIN = 50;
    public static final int ACCEL_VOICES = 3;

    public boolean isAccel() {
        return sp.getBoolean("accel", false);
    }

    public void setAccel(boolean on) {
        sp.edit().putBoolean("accel", on).apply();
    }

    /** true = warn at the speed or faster (hard pedal while driving), false = at the speed or slower (sudden launch). */
    public boolean isAccelOver() {
        return sp.getBoolean("launch_over", false);
    }

    public void setAccelOver(boolean over) {
        sp.edit().putBoolean("launch_over", over).apply();
    }

    /** km/h; see isAccelOver. */
    public int getAccelSpeed() {
        return clampStep(sp.getInt("launch_speed", 20), ACCEL_SPEED_MIN, ACCEL_SPEED_ANY);
    }

    public void setAccelSpeed(int kmh) {
        sp.edit().putInt("launch_speed", clampStep(kmh, ACCEL_SPEED_MIN, ACCEL_SPEED_ANY)).apply();
    }

    public int getAccelPedal() {
        return clampStep(sp.getInt("accel_pedal", 90), ACCEL_PEDAL_MIN, 100);
    }

    public void setAccelPedal(int percent) {
        sp.edit().putInt("accel_pedal", clampStep(percent, ACCEL_PEDAL_MIN, 100)).apply();
    }

    public int getAccelVoice() {
        return Math.min(ACCEL_VOICES, Math.max(1, sp.getInt("accel_voice", 1)));
    }

    public void setAccelVoice(int voice) {
        sp.edit().putInt("accel_voice", voice).apply();
    }

    public static int clampStep(int v, int min, int max) {
        return Math.min(max, Math.max(min, Math.round(v / (float) ACCEL_STEP) * ACCEL_STEP));
    }

    public static int clampPack(int pack) {
        if (pack < 1) return 1;
        if (pack > PACK_COUNT) return PACK_COUNT;
        return pack;
    }

    public static char normalizeGear(char gear) {
        char g = Character.toLowerCase(gear);
        if (g == 'p' || g == 'r' || g == 'n' || g == 'd') return g;
        return 0;
    }
}
