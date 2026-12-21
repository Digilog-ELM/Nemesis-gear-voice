#!/system/bin/sh
# Root daemon launcher for NEMESIS [service.0] (gear-voice-svc, mode=restart).
umask 077

DIR="/data/nemesis/apps/digilog.gear-voice"
[ -d "$DIR" ] || DIR="$PWD"
JAR="$DIR/svc/gear-voice-svc.jar"
LOG="/data/local/tmp/gear-voice-svc.log"

[ -f "$JAR" ] || { echo "[gear-voice-svc] missing $JAR" > "$LOG" 2>&1; sleep 5; exit 1; }
rm -f /data/local/tmp/gear-voice.stop 2>/dev/null

# Wait for Android boot completion before accessing OEM Binder services
TRIES=0
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 1
    TRIES=$((TRIES + 1))
    [ "$TRIES" -ge 180 ] && break
done

# The environment Android's zygote has; a service started by NEMESIS may lack parts of it
unset LD_PRELOAD
export PATH="/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin"
export LD_LIBRARY_PATH="/vendor/lib:/system/lib"
export ANDROID_ROOT="/system"
export ANDROID_DATA="/data"
if [ -z "$BOOTCLASSPATH" ] && [ -r /init.environ.rc ]; then
    while read k v rest; do
        if [ "$k" = "export" ] && [ "$v" = "BOOTCLASSPATH" ] && [ -n "$rest" ]; then
            export BOOTCLASSPATH="$rest"
            break
        fi
    done < /init.environ.rc
fi

# The daemon keeps its own log (gear-voice.log, rotated); this one only catches start-up errors
export CLASSPATH="$JAR"
exec /system/bin/app_process -Djava.class.path="$JAR" /system/bin --nice-name=gear-voice-svc \
    com.digilog.gearvoice.svc.GearVoiceDaemon > /dev/null 2> "$LOG"
