#!/system/bin/sh
# Emergency one-click recovery script for GearVoice (digilog.gear-voice).
# Removes ONLY GearVoice and its APK; never modifies /system or other packages.
umask 077

PKG="com.digilog.gearvoice"
NPKG="digilog.gear-voice"

LOG=""
for d in /storage/usb0 /storage/usb1 /storage/usb2 /mnt/usb0 /mnt/usb1; do
    if [ -f "$d/NEMESIS.sh" ] && [ -f "$d/NEMESIS.data" ]; then
        LOG="$d/gear-voice-recovery.log"
        break
    fi
done

say() {
    echo "[gear-voice-recovery] $1"
    if [ -n "$LOG" ]; then
        echo "[$(date 2>/dev/null)] $1" >> "$LOG" 2>/dev/null || true
    fi
}

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

say "Starting GearVoice recovery"

# Let the daemon put the owner's ambient colour back
touch /data/local/tmp/gear-voice.stop
sleep 3

am force-stop "$PKG" >/dev/null 2>&1 || true
say "Stopped $PKG"

ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *gear-voice-svc*|*GearVoiceDaemon*)
            kill "$pid" >/dev/null 2>&1 || true
            say "Stopped daemon pid=$pid"
            ;;
    esac
done

case "$(pm path "$PKG" 2>/dev/null)" in
    package:*)
        pm uninstall "$PKG" >/dev/null 2>&1 || true
        say "Uninstalled APK $PKG"
        ;;
    *)
        say "APK $PKG already absent"
        ;;
esac

if [ -d "/data/nemesis/apps/$NPKG" ]; then
    rm -rf "/data/nemesis/apps/$NPKG"
    say "Removed /data/nemesis/apps/$NPKG"
fi

rm -f /data/local/tmp/gear-voice.stop /data/local/tmp/gear-voice.owner /data/local/tmp/gear-voice.rev /data/local/tmp/gear-voice-install.apk 2>/dev/null || true
sync
say "Recovery finished"
toast "GearVoice 제거 완료"
exit 0
