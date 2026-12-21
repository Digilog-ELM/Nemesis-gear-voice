#!/system/bin/sh
# Standalone NEMESIS preuninstall hook for GearVoice (digilog.gear-voice).
umask 077

PKG="com.digilog.gearvoice"
NPKG="digilog.gear-voice"

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

# NEMESIS also runs this before an update, with the new package already staged: keep the app and its settings then
case "$(cat /proc/$PPID/cmdline 2>/dev/null)" in
    *uninstall*) ;;
    *)
        if grep -q "^id=$NPKG" "/data/local/tmp/nemesis/stage/$NPKG/NEMESIS.data" 2>/dev/null; then
            echo "업데이트: 앱 설정을 유지합니다."
            exit 0
        fi ;;
esac

# Let the daemon put the owner's ambient colour back
touch /data/local/tmp/gear-voice.stop
sleep 3

am force-stop "$PKG" >/dev/null 2>&1 || true
ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *gear-voice-svc*|*GearVoiceDaemon*)
            kill "$pid" >/dev/null 2>&1 || true
            ;;
    esac
done

case "$(pm path "$PKG" 2>/dev/null)" in
    package:*)
        pm uninstall "$PKG" >/dev/null 2>&1 || true
        ;;
esac

rm -f /data/local/tmp/gear-voice.stop /data/local/tmp/gear-voice.owner /data/local/tmp/gear-voice.rev /data/local/tmp/gear-voice-install.apk 2>/dev/null || true
echo "gear-voice-svc 중지 및 GearVoice 정리 완료"
toast "GearVoice 제거 완료"
exit 0
