# 계정과 관심 종목

Compose 화면의 공통 색상, 글자 스타일, 터치 영역과 검증 기준은 [전체 앱 프로토타입 디자인 시스템](../docs/design/compose-design-system.md)을 따른다.

앱을 실행해 **마이 · 관심 종목**을 연다. 종목 검색 결과에서 하트를 누르면 Google 로그인 뒤 원래 종목을 저장한다. 마이에서 이름·이메일을 확인하고 로그아웃할 수 있다. 홈·검색의 종목 행을 연결할 때는 목록을 `AccountScreen(activity) { heart -> … }`로 감싸고 각 행에서 `heart(stockCode)`를 호출한다. 목록 전체가 한 구독을 공유한다.

## 기존 Firebase 프로젝트 연결

1. 프로젝트 설정에서 Android 패키지 `com.example.stocktrace`의 등록 여부를 확인한다. 사용할 빌드 서명 SHA-1은 `.\gradlew.bat :app:signingReport`로 확인한다.
2. Firebase Authentication에서 Google 로그인을 활성화하고 해당 서명과 웹 OAuth 클라이언트가 반영된 `google-services.json`을 `app/`에 둔다. Gradle이 로컬 파일에서 설정 리소스를 생성한다.
3. Firestore 규칙과 지원 종목 문서 게시를 프로젝트 관리자와 조율한다. 등록 가능한 코드는 `stocks/{stockCode}` 문서가 존재하는 코드다. 백엔드 일별 수집기가 로컬 카탈로그 교체 전에 전체 지원 종목을 Firestore에 동기화한다. [수집기 인증과 실행](../backend/README.md#종목-수집과-조회) 기존 프로젝트에 규칙을 배포할 때는 기존 규칙과 먼저 대조한다.
4. Android 에뮬레이터의 기본 시세 서버 주소는 `http://10.0.2.2:8080/api/v1`이다. HTTPS 서버 주소는 Gradle 속성 `stocktraceApiUrl`로 설정한다. 검색·관심 목록 시세 표시에는 종목 API가 필요하다.

## 로컬 검증

첫 터미널에서 `npx firebase-tools emulators:start --only auth,firestore --project demo-stocktrace`를 실행한다. 별도 PowerShell에서 아래 명령을 순서대로 실행한다. 규칙 검사 스크립트는 루프백의 데모 프로젝트에만 예시 종목을 시드한다. Android SDK 검사는 실행 중인 Android 에뮬레이터를 사용한다.

```powershell
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:18781'
node tools/test-favorite-rules.mjs
adb reverse tcp:19099 tcp:19099
adb reverse tcp:18781 tcp:18781
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.accountEmulators=true"
```

이 검사는 Auth 에뮬레이터의 임시 사용자 두 명과 Firestore 에뮬레이터의 보안 규칙을 사용한다. Google 계정 선택, OAuth 클라이언트와 서명 연결은 등록한 앱으로 따로 확인한다.

순위 JVM까지 검증하려면 빈 데모 Firestore에 위 스크립트로 종목을 시드한다. 순위 서버를 같은 `FIRESTORE_EMULATOR_HOST`, `GOOGLE_CLOUD_PROJECT=demo-stocktrace`, `005930`이 있는 `STOCK_SNAPSHOT_PATH`, `PORT=18783`으로 시작한다. `adb reverse tcp:18783 tcp:18783`을 추가하고 계측 명령에 `"-Pandroid.testInstrumentationRunnerArguments.accountRankingPort=18783"`을 전달한다. 테스트는 두 사용자의 등록·해제 및 같은 사용자의 재등록 직후마다 새 첫 페이지를 조회한다.

## 2026-11-29 실계정 확인

Pixel_10_Pro_2의 Google 계정 한 개로 삼성전자(`005930`)를 검색해 등록하고 앱을 강제 종료했다. 재실행 후 같은 계정에 하트와 종가 272,500원(2026-09-29)이 표시됐다. 해제 후 관심 목록은 다시 비었다.

| 단계 | Firestore의 해당 종목 등록 계정 수 | 같은 JVM에서 새로 조회한 관심 순위 |
|---|---:|---|
| 등록 전 | 0 | 항목 없음 |
| 앱에서 등록 | 1 | 1위 · 1명 |
| 앱 재실행 | 1 | 1위 · 1명 |
| 앱에서 해제 | 0 | 항목 없음 |

각 단계의 Firestore 직접 조회와 `GET /api/v1/stocks/rankings?sort=MOST_FAVORITED`가 모두 HTTP 200이었다. 순위 창에서 두 응답 전체를 대조한 gstack QA는 통과했다.

같은 기기에서 로그아웃한 뒤 검색 하트로 Google 계정 선택을 열었다. 취소하면 삼성전자 검색 결과와 꺼진 하트가 유지됐다. 다시 하트를 눌러 같은 계정으로 로그인하자 검색 결과의 하트가 켜졌고 순위 창에서도 1명·1위를 확인했다. 해제 후 실계정의 관심 목록은 시작 상태인 0건으로 복원됐다.

10:46~10:47 KST에는 두 실제 Google 계정으로 삼성전자의 관심 등록 계정 수를 확인했다. A만 등록한 상태에서 1명, B가 등록하면 2명, B가 해제하면 다시 1명이었다. 각 단계에서 Firestore 직접 집계와 같은 순위 JVM의 새 첫 페이지가 모두 HTTP 200이었고, 삼성전자는 계속 1위였다. 두 UID를 대조해 마지막에 A의 등록만 남았음을 확인했다. 검증 종료 시 Pixel에는 B가 로그인돼 있었고 B의 하트는 해제 상태였다. gstack QA는 통과했다.

별도 격리 검증에서는 Android SDK 테스트가 데모 계정 A로 공통 하트 버튼을 눌렀다. 같은 순위 JVM의 첫 페이지에서 등록 전 0, A 등록 1, A 중복 등록 1, B 등록 2, B 해제 1, A 해제 0을 확인했다. 매번 HTTP 200이었고 하트가 남은 단계는 모두 삼성전자 1위였다. 실제 홈 종목 행에 공통 하트를 연결하고 홈에서 검증하는 작업은 후속으로 진행한다.
