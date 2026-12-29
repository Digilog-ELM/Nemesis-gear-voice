#!/system/bin/sh
# Standalone NEMESIS preinstall hook for GearVoice (digilog.gear-voice).
umask 077

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

# An older GearVoice would announce every gear a second time
OLD=""
[ -d /data/hmgapi/mods/gear-voice ] && OLD=1
[ -d /data/hmgapi/mods/mq4-gear-voice ] && OLD=1
for p in com.mq4.gearvoice com.gearvoice.app; do
    case "$(pm path $p 2>/dev/null)" in
        package:*) OLD=1 ;;
    esac
done
if [ -n "$OLD" ]; then
    echo "기존 GearVoice(HMG-API용)를 먼저 제거한 뒤 다시 설치해 주세요."
    toast "기존 GearVoice(HMG-API용)를 먼저 제거한 뒤 다시 설치해 주세요"
    exit 1
fi

# 0.6.0 to 0.6.3 were signed with another key: Android refuses to replace it, and the old app would stay behind unnoticed
case "$(dumpsys package com.digilog.gearvoice 2>/dev/null | grep 'versionCode=')" in
    *versionCode=[1-9]|*versionCode=[1-9]\ *)
        echo "기존 기어보이스 0.6.3 이하를 먼저 제거한 뒤 다시 설치해 주세요. (서명이 달라 덮어쓸 수 없습니다)"
        toast "기존 기어보이스 0.6.3 이하를 먼저 제거한 뒤 다시 설치해 주세요"
        exit 1 ;;
esac

# Stop a running daemon before an update
ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *gear-voice-svc*|*GearVoiceDaemon*)
            kill "$pid" >/dev/null 2>&1 || true
            ;;
    esac
done

echo "GearVoice 설치 준비 완료 (NEMESIS 단독 실행)"
exit 0
