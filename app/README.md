# 계정과 관심 종목

앱을 실행해 **마이 · 관심 종목**을 연다. 종목 검색 결과에서 하트를 누르면 Google 로그인 뒤 원래 종목을 저장한다. 마이에서 이름·이메일을 확인하고 로그아웃할 수 있다. 홈·검색의 종목 행을 연결할 때는 목록을 `AccountScreen(activity) { heart -> … }`로 감싸고 각 행에서 `heart(stockCode)`를 호출한다. 목록 전체가 한 구독을 공유한다.

## 기존 Firebase 프로젝트 연결

1. 프로젝트 설정에서 Android 패키지 `com.example.stocktrace`의 등록 여부를 확인한다. 사용할 빌드 서명 SHA-1은 `.\gradlew.bat :app:signingReport`로 확인한다.
2. Firebase Authentication에서 Google 로그인을 활성화하고 해당 서명과 웹 OAuth 클라이언트가 반영된 `google-services.json`을 `app/`에 둔다. Gradle이 로컬 파일에서 설정 리소스를 생성한다.
3. Firestore 규칙과 지원 종목 문서 게시를 프로젝트 관리자와 조율한다. 등록 가능한 코드는 `stocks/{stockCode}` 문서가 존재하는 코드다. 종목 서버는 현재 로컬 카탈로그를 게시하므로 운영 Firestore에도 같은 완료본을 반영해야 한다. 기존 프로젝트에 규칙을 배포할 때는 기존 규칙과 먼저 대조한다.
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
