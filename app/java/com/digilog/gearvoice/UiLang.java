package com.digilog.gearvoice;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Automatic Korean / English UI language helper for Hyundai/Kia/Genesis Gen5W head units.
 * Checks Gen5W's live `persist.sys.language` property first, then falls back to Android's default Locale.
 */
public final class UiLang {
    private static final String[] PACK_NAMES_KO = {
            "Girl KO (child1)",
            "Girl KO (child2)",
            "Girl KO (사투리)",
            "Male KO (standard)",
            "Female KO (standard)",
            "Female ENG",
            "Male ENG",
            "Robotics"
    };

    private static final String[] PACK_NAMES_EN = {
            "Girl KO (child1)",
            "Girl KO (child2)",
            "Girl KO (Dialect)",
            "Male KO (standard)",
            "Female KO (standard)",
            "Female ENG",
            "Male ENG",
            "Robotics"
    };

    private static final String[] GEAR_NAMES_KO = {"드라이브", "후진", "중립", "파킹"};
    private static final String[] GEAR_NAMES_EN = {"Drive", "Reverse", "Neutral", "Park"};

    private UiLang() {
    }

    /** Live check on head unit: true for Korean AVN, false for English/other AVNs. */
    public static boolean isKorean() {
        String prop = readSysProp("persist.sys.language");
        String loc = "";
        try {
            Locale def = Locale.getDefault();
            if (def != null && def.getLanguage() != null) loc = def.getLanguage();
        } catch (Throwable ignored) {
        }
        return isKoreanCode(prop, loc);
    }

    /** Pure-Java decision helper (host-testable). */
    public static boolean isKoreanCode(String sysPropLang, String localeLang) {
        if (sysPropLang != null) {
            String p = sysPropLang.trim().toLowerCase(Locale.US);
            if (p.length() > 0) {
                return p.startsWith("ko");
            }
        }
        if (localeLang != null) {
            String l = localeLang.trim().toLowerCase(Locale.US);
            if (l.length() > 0) {
                return l.startsWith("ko");
            }
        }
        return false;
    }

    public static String packName(int pack1Based, boolean ko) {
        int idx = VoicePrefs.clampPack(pack1Based) - 1;
        return ko ? PACK_NAMES_KO[idx] : PACK_NAMES_EN[idx];
    }

    public static String packLabelWithNum(int pack1Based, boolean ko) {
        if (pack1Based == VoicePrefs.RANDOM_PACK) return ko ? "랜덤 (매번 다른 음성)" : "Random (new voice each time)";
        int p = VoicePrefs.clampPack(pack1Based);
        return p + ". " + packName(p, ko);
    }

    public static String gearName(int gearIdx, boolean ko) {
        if (gearIdx < 0 || gearIdx >= 4) return "";
        return ko ? GEAR_NAMES_KO[gearIdx] : GEAR_NAMES_EN[gearIdx];
    }

    public static String appTitle() {
        return "GearVoice";
    }

    public static String headerSub(boolean ko) {
        return ko
                ? "8개 음성팩 기어별 개별 선택 · 차량 시스템 볼륨 미변경"
                : "8 voice packs per gear · Never modifies car volume";
    }

    public static String masterOn(boolean ko) {
        return ko ? "전체 안내 ON" : "Master ON";
    }

    public static String masterOff(boolean ko) {
        return ko ? "전체 안내 OFF" : "Master OFF";
    }

    public static String close(boolean ko) {
        return ko ? "닫기" : "Close";
    }

    public static String playBtn(boolean ko) {
        return ko ? "▶ 듣기" : "▶ Play";
    }

    public static String on(boolean ko) {
        return ko ? "켜짐" : "ON";
    }

    public static String off(boolean ko) {
        return ko ? "꺼짐" : "OFF";
    }

    public static String editGearHeader(String gearCode, String gearName, boolean ko) {
        return ko
                ? gearCode + " (" + gearName + ") 음성팩 선택"
                : "Voice Pack for " + gearCode + " (" + gearName + ")";
    }

    public static String applyAllBtn(boolean ko) {
        return ko ? "P·R·N·D 전체 적용" : "Apply to All Gears";
    }

    public static String appliedAllStatus(String packLabel, boolean ko) {
        return ko
                ? "전체 기어(P·R·N·D)에 '" + packLabel + "' 적용됨"
                : "Applied '" + packLabel + "' to all gears (P·R·N·D)";
    }

    public static String previewPlaying(String gearCode, String gearName, String packLabel, boolean ko) {
        return ko
                ? "▶ " + gearCode + " (" + gearName + ") · " + packLabel + " 미리듣기"
                : "▶ Preview: " + gearCode + " (" + gearName + ") · " + packLabel;
    }

    public static String defaultStatus(boolean ko) {
        return ko
                ? "기어 카드 클릭=선택 · ▶ 듣기=미리듣기 · 변속이 끝나면 1회 안내"
                : "Tap gear=Select · ▶ Play=Preview · Speaks once when the shift settles";
    }

    public static String volumeTitle(boolean ko) {
        return ko ? "기어 음성 크기" : "Gear Voice Volume";
    }

    public static String volumeLabel(int pct, boolean ko) {
        if (pct == 100) return ko ? "100% (원본)" : "100% (Full)";
        return pct + "%";
    }

    public static String volumeNote(boolean ko) {
        return ko ? "차량 볼륨은 바꾸지 않음" : "Car volume stays as is";
    }

    public static String connConnecting(boolean ko) {
        return ko ? "서비스 연결 중" : "Connecting";
    }

    public static String connConnected(boolean ko) {
        return ko ? "데몬 연결됨" : "Connected";
    }

    public static String connWaiting(boolean ko) {
        return ko ? "데몬 대기 중" : "Waiting";
    }

    public static String gearLabelPrefix(boolean ko) {
        return ko ? "현재 기어" : "Gear";
    }

    public static String signalPrefix(boolean ko) {
        return ko ? "신호: " : "Signal: ";
    }

    public static String waitingSignal(boolean ko) {
        return ko ? "신호 대기 중" : "Waiting";
    }

    /** 1 = the car has an external amplifier (DN8, Palisade), which keeps sound type A silent. */
    public static boolean externalAmp() {
        return "1".equals(readSysProp("persist.sys.amptype"));
    }

    /** Set by the car's own option coding; without it nothing about ambient is shown or sent. */
    public static boolean hasAmbient() {
        return "1".equals(readSysProp("persist.sys.usmMoodLamp"));
    }

    public static String tab(int page, boolean ko) {
        String[] t = ko ? new String[]{"기어 음성", "엠비언트", "벨트 · 시동음", "급출발", "소리 종류"}
                : new String[]{"Gear Voice", "Ambient", "Belt · Start", "Launch", "Sound Type"};
        return t[page];
    }

    public static String random(boolean ko) {
        return ko ? "랜덤" : "Random";
    }

    public static String ambTitle(boolean ko) {
        return ko ? "기어별 엠비언트" : "Gear Ambient";
    }

    public static String ambReset(boolean ko) {
        return ko ? "기본 색으로" : "Default colors";
    }

    /** @param lamp daemon's LAMP word; "usm" hides the page */
    public static String ambStatus(boolean on, String lamp, boolean ko) {
        if (!on) return ko ? "꺼짐 · 차량 원래 색상 유지" : "Off · your own color stays";
        if ("refused".equals(lamp)) {
            return ko ? "차량 설정에서 사용자 색상을 선택하세요" : "Select Custom color in car settings";
        }
        if ("unknown".equals(lamp)) {
            return ko ? "이 차의 엠비언트 신호를 아직 읽을 수 없어 색을 바꾸지 않습니다"
                    : "Can't read this car's ambient signal yet, so colors stay as they are";
        }
        return ko ? "켜짐 · 색을 누르면 2초 동안 비춰 봅니다 · 밝기는 그대로"
                : "On · tap a color to see it for 2 seconds · brightness unchanged";
    }

    public static String reverseTitle(boolean ko) {
        return ko ? "후진 알림음" : "Reverse Chime";
    }

    public static String reverseSub(boolean ko) {
        return ko ? "R 안내 뒤 후진이 끝날 때까지 반복" : "After the R voice, until R ends";
    }

    public static String beltTitle(boolean ko) {
        return ko ? "안전벨트 경고" : "Seatbelt Warning";
    }

    public static String beltSub(boolean ko) {
        return ko ? "D단에서 벨트가 3초 이상 풀려 있으면 1회"
                : "Once when unbuckled for 3 seconds in D";
    }

    public static String seat(boolean passenger, boolean ko) {
        if (passenger) return ko ? "조수석" : "Passenger";
        return ko ? "운전석" : "Driver";
    }

    public static String seatSub(boolean passenger, boolean ko) {
        if (passenger) return ko ? "사람이 앉아 있을 때만 경고" : "Only when someone is seated";
        return ko ? "벨트가 풀려 있으면 경고" : "Warns when not buckled";
    }

    public static String beltVoice(boolean ko) {
        return ko ? "경고 음성" : "Warning voice";
    }

    public static String startTitle(boolean ko) {
        return ko ? "시동음" : "Start Sound";
    }

    public static String startSub(boolean ko) {
        return ko ? "차를 켤 때마다 1회 · 변속하면 바로 멈춤"
                : "Once each time the car turns on · Stops when you shift";
    }

    public static String startRemote(boolean ko) {
        return ko ? "원격시동 때" : "Remote start";
    }

    public static String startRemoteBtn(boolean door, boolean ko) {
        if (door) return ko ? "문 열고 1초 뒤" : "1s after door";
        return ko ? "화면 켜질 때" : "Screen on";
    }

    public static String startDelay(boolean ko) {
        return ko ? "재생 지연" : "Extra delay";
    }

    public static String startDelayBtn(int sec, boolean ko) {
        return sec == 0 ? (ko ? "즉시" : "None") : sec + (ko ? "초" : "s");
    }

    public static String soundTitle(boolean ko) {
        return ko ? "소리 종류" : "Sound Type";
    }

    public static String soundSub(boolean ko) {
        return ko ? "누르면 시험 음성이 나옵니다. A가 안 들리면 B를 눌러 보세요."
                : "Tap one to hear a test voice. If A is silent, try B.";
    }

    public static String soundName(boolean special, boolean ko) {
        if (special) return ko ? "B. 특수" : "B. Special";
        return ko ? "A. 일반" : "A. Standard";
    }

    public static String soundDesc(boolean special, boolean ko) {
        if (special) return ko ? "A가 안 들리는 차량용입니다. 순정 내비 안내와 같은 방식으로 나옵니다."
                : "For cars where A is silent. Plays the same way as the built-in navigation voice.";
        return ko ? "대부분의 차량은 이 방식입니다. 잘 들리면 바꾸지 마세요."
                : "Right for most cars. Keep this if you can hear it.";
    }

    public static String soundInUse(boolean ko) {
        return ko ? "✓ 사용 중" : "✓ In use";
    }

    /** @param auto the owner has not picked a type yet: it follows the car's amplifier */
    public static String soundSummary(boolean special, boolean auto, boolean ko) {
        String s = ko ? "모든 소리가 " + soundName(special, true) + " 방식으로 나옵니다."
                : "All sounds use " + soundName(special, false) + ".";
        if (!auto) return s;
        return s + (ko ? " (이 차의 외장 앰프에 맞춰 자동 선택)" : " (picked for this car's amplifier)");
    }

    public static String soundNote(boolean ko) {
        return ko ? "소리가 크면 각 탭에서 줄일 수 있습니다. 둘 다 안 들리면 아직 지원하지 않는 차량입니다."
                : "Too loud? Lower it in each tab. If neither can be heard, this car is not supported yet.";
    }

    public static String size(boolean ko) {
        return ko ? "소리 크기" : "Volume";
    }

    public static String accelTitle(boolean ko) {
        return ko ? "급출발 경고" : "Sudden Launch Warning";
    }

    public static String accelSub(boolean ko) {
        return ko ? "아래 두 조건이 모두 맞으면 1회 · 발을 뗐다가 다시 밟으면 다시 안내"
                : "Once when both conditions are met · Again after you ease off the pedal";
    }

    public static String accelName(boolean pedal, boolean ko) {
        if (pedal) return ko ? "악셀 밟는 정도" : "Pedal";
        return ko ? "속도" : "Speed";
    }

    public static String accelDir(boolean over, boolean ko) {
        if (over) return ko ? "이상" : "or more";
        return ko ? "이하" : "or less";
    }

    /** The far end of the slider in the chosen direction means every speed. */
    public static boolean accelAnySpeed(int speed, boolean over) {
        return over ? speed <= VoicePrefs.ACCEL_SPEED_MIN : speed >= VoicePrefs.ACCEL_SPEED_ANY;
    }

    public static String accelValue(boolean pedal, int v, boolean over, boolean ko) {
        if (pedal) return v + (ko ? "% 이상" : "% or more");
        if (accelAnySpeed(v, over)) return ko ? "모든 속도" : "Any speed";
        return v + " km/h " + accelDir(over, ko);
    }

    public static String accelSummary(int speed, int pedal, boolean over, boolean ko) {
        boolean any = accelAnySpeed(speed, over);
        if (ko) {
            return (any ? "속도와 상관없이" : "시속 " + speed + "km " + accelDir(over, true) + "에서")
                    + " 악셀을 " + pedal + "% 이상 밟으면 안내합니다.";
        }
        return "Speaks when the pedal is at " + pedal + "% or more "
                + (any ? "at any speed." : "at " + speed + " km/h or " + (over ? "faster." : "slower."));
    }

    public static String accelVoiceTitle(boolean ko) {
        return ko ? "경고 음성" : "Warning voice";
    }

    public static String accelNote(boolean ko) {
        return ko ? "보조 안내이며 안전장치가 아닙니다. 소리는 조금 늦게 나올 수 있습니다."
                : "An extra reminder, not a safety device. The sound may come slightly late.";
    }

    public static String accelVoice(int voice) {
        return voice + ". " + (voice == 1 ? "Female KO" : voice == 2 ? "Male KO" : "Male ENG");
    }

    public static String notifText(boolean ko) {
        return ko ? "기어 변경 감지 대기 중" : "Listening for gear shifts";
    }

    private static String readSysProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object v = get.invoke(null, key, "");
            return v == null ? "" : v.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }
}
