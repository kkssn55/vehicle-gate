# 차량 인식 (VehicleRecognition)

WebView 기반 한국어 차량 번호판 인식 출입관리 안드로이드 앱.

- 화면: `app/src/main/assets/index.html` (WebView로 표시)
- 번호판 OCR: 기기 내장 ML Kit 한국어 텍스트 인식 (오프라인)
- 차량 분류: 등록 / 임원 / 출입불가 / 미등록 — 표시등, 효과음, 음성(TTS) 안내
- 차량 목록은 기기에 저장 (localStorage)

## 빌드

`main`에 push하면 GitHub Actions가 디버그 APK를 빌드합니다.
Actions 탭 → 최근 실행 → Artifacts에서 `VehicleGateOffline-debug-apk`를 내려받으세요.

이전 Kotlin 네이티브 버전(UI v8)은 git 기록(`b6e0452`)에 남아 있습니다.
