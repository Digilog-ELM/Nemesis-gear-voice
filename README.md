# GearVoice (NEMESIS Standalone)

기어 음성, 후진 알림음, 안전벨트 경고, 시동음, 급출발 경고, 기어별 엠비언트 색상, 소리 종류 선택을 지원하는 현대·기아·제네시스 Gen5W 헤드유닛(Android 4.4.2)용 앱입니다.
**HMG-API 없이 NEMESIS 단독으로 구동**됩니다. (**제작: `Digilog-ELM`**)

## 구조

- `app/`: 설정 화면과 소리 재생 (`com.digilog.gearvoice`)
- `svc/`: NEMESIS `[service.0]`이 실행하는 root 데몬
  - `GearReader`: 차량 Binder 서비스 읽기
  - `AmbientControl`: 기어별 색상, 차량 신호 형식 자동 구분, 원래 색 저장과 복원 (밝기는 쓰지 않음)
  - `GearAnnouncer`: 기어별 대기 시간 (변속 레버가 R이면 잘못 읽힌 D를 막음)
  - `AccelWatch`: 급출발 경고 판단 (속도 이하/이상)
  - `BeltWatch`: 안전벨트 경고 판단
  - `StartTrigger`: 시동음을 낼 때 판단
- `nemesis/`: 패키지 메타데이터와 설치 스크립트
- `recovery/`: 비상 제거 USB
- `tests/host/`: 실차 로그 값으로 만든 단위 테스트
- `tests/fakes/`: 가짜 시계로 돌리는 후진 알림음 시험

## 빌드

```powershell
powershell -ExecutionPolicy Bypass -File scripts\build.ps1 -AndroidHome <android-sdk> -SignKey <digilog-elm-author.key>
```

Linux: `SIGN_KEY=<digilog-elm-author.key> ANDROID_HOME=<sdk> scripts/build_linux.sh`

APK는 **Digilog-ELM 키**(`digilog-elm-author.key`)로 서명합니다. 공개 인증서 `signing/digilog-elm.x509.pem`은 바꾸지 마세요.
인증서가 바뀌면 이미 설치한 사람이 업데이트할 수 없습니다. 개인 키는 이 폴더에 넣지 않습니다.
0.6.0~0.6.3은 다른 키로 서명되어 있어 제거한 뒤에만 설치됩니다.

## 진단 기록

`/data/local/tmp/gear-voice.log` (변속, 변속 레버, 엠비언트, 최대 악셀 값 변화가 남습니다.)
