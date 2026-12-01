# 기업 검색 기기 검증

2026-12-01 KST. 기준 커밋 `38cebec`, 검색 데이터 `e586fd4`(계약 `4c5324d`), 화면 통합 `2708414`, 오류 카드 수정까지 반영한 최종 앱 `63c6f6e`. 로컬 브랜치는 `feature-stock-search-qa`다. 일반 debug APK와 격리 QA APK는 같은 앱 소스에서 빌드했다.

## 시연용 Pixel

Pixel_10_Pro_2(`emulator-5554`)에서 실제 런처를 열어 기본 목록의 동화약품을 확인하고 `000660`을 입력했다. **SK하이닉스 1건, 1,110,000원, 2026-11-27 종가**가 표시된 검색 화면에서 인계했다. [Pixel 캡처](search-frames/demo-pixel.jpg)

- APK는 작업 트리의 `build/search-qa/stocktrace-search-demo-debug.apk`에 있다. 시연 APK와 Pixel에 설치된 `base.apk`의 SHA-256은 `d0a34424cce12b52c44952205320a668f7db9ea2040ec3b4515cee5d179040a9`로 일치했다. Medium_Phone에 설치된 격리 APK의 SHA-256은 `6e072a7e7daa26aa51c6ddc16d34428ef4f3d70b85a834df95c46e0a58684b52`다.
- 기존 앱과 APK의 서명 SHA-256은 `d7deafa21f134f0c2df8e581660158d2ce1141a038812f36a8dd505ad17084a7`로 같았다. APK의 Firebase 프로젝트·앱 식별자·클라이언트 키를 시연 설정과 대조한 뒤 `adb -s emulator-5554 install -r`로 업데이트했다. 설치 전후 최초 설치 시각은 모두 `2026-11-24 02:16:50`이었다. Pixel에서는 공개 검색만 수행했다.
- 앱의 API 주소는 `http://127.0.0.1:18765/api/v1`이고 기존 reverse `tcp:18765 tcp:8080`을 사용한다. 원래 있던 `tcp:8080 tcp:8080`도 유지했다. 화면은 1280×2856px, 480dpi, 글꼴 1.0배다.

## Figma와 동일 폭 비교

표의 각 이미지는 왼쪽이 설계 원본, 오른쪽이 Medium_Phone(`emulator-5582`)의 실제 전체 화면이다. Figma 427×952와 Android 854×1904px·320dpi를 같은 폭으로 맞췄다. 고정 응답에는 세 종목과 공시 한 건을 넣었다. 실제 서버 가격과 검색 건수는 별도로 확인했다. [Figma 검색 섹션](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/?node-id=178-2817)

| 프레임 | 고정 입력 | 확인 결과 |
|---|---|---|
| [103:1322 기본](search-frames/103-1322.jpg) | 홈 → 검색 | 삼성전자·SK하이닉스·현대차의 로고, 이름, 6자리 코드, 우측 가격·기준일, 독립 하트가 표시됐다. |
| [87:977 초점](search-frames/87-977.jpg) | 빈 입력창에 초점 | 검색창 테두리와 최근 공시 카드에 삼성전자, 노태문, 보유량 +3,045주, 2026-07-31 접수를 표시했다. API가 제공하는 보유량 변동을 사용했다. 공시 503을 별도 주입했을 때는 같은 초점 상태에서 기본 목록을 유지했다. |
| [87:1021 회사명](search-frames/87-1021.jpg) | 삼성전자 | 1건, 005930, 174,700원. |
| [103:1403 코드](search-frames/103-1403.jpg) | 000660 | 1건, SK하이닉스, 218,000원. 이름을 누르면 기업 상세로 진입했고 뒤로 가면 입력값과 결과가 복원됐다. |
| [103:1456 회사명](search-frames/103-1456.jpg) | 현대차 | 1건, 005380, 246,500원. |
| [103:1509 빈 결과](search-frames/103-1509.jpg) | 삼성물산 | 고정 응답 0건과 검색어 확인 안내가 함께 표시됐다. 같은 회사명에 대한 실제 서버 결과는 2건이었다. |
| [103:1550 연결 실패](search-frames/103-1550.jpg) | 삼성전자 요청 중 연결 종료 | 오프라인 안내와 ‘다시 검색’을 표시했다. 연결을 복구하고 버튼을 누르자 입력값을 유지하고 174,700원을 다시 표시했다. |

427dp에서 검색창·가격·하단 탐색의 좌우 정렬과 가격의 굵은 글씨를 확인했다. 시스템 상태 아이콘과 탐색 막대는 Android 기기 표시를 사용한다. 앱은 수신한 종가 기준일을 표시하므로 시안의 장중 시각과 다르다. 첫 통합본의 오프라인 카드에서 ‘세요.’만 마지막 줄에 남고 버튼 폭이 약 104dp인 차이를 발견했다. 수정본에서는 ‘연결을 확인한 뒤’ 다음 줄에서 ‘다시 검색해 주세요.’가 시작하고 버튼 최소 폭은 112dp다. 복구한 연결에서 같은 검색을 다시 실행했다.

320dp·글꼴 1.5배에서는 기본 검색 안내가 두 줄로 바뀌고 종가가 종목 코드 아래로 이동했다. 단일 검색 결과의 218,000원과 하트가 화면 안에 있고, 하트 영역은 가로·세로 각각 48dp 이상이었다. [큰 글씨 캡처](search-frames/large-type.jpg)

## 실제 API와 계정 관심 목록

2026-12-01에 시연 서버 `GET /api/v1/stocks`를 조회하고 동일 응답을 Android 런처에서 확인했다. 기본은 2,879건 중 첫 20건, 첫 종목 동화약품 000020·5,060원이었다. 삼성전자 검색은 2건, 현대차는 5건, 삼성물산은 2건, `QA없는기업778899`는 0건이었다. [실제 목록과 코드 검색](search-frames/live.jpg)

아래 세 종목은 2,879건에서 선택한 표본이다. 회사명과 코드 양쪽으로 찾은 뒤 코드 결과에서 하트를 눌렀다. 관심 저장 대상 종목 문서는 격리 프로젝트 `demo-stocktrace`에 시드했고, Android Firebase SDK로 만든 새 계정을 사용했다. 종가는 모두 2026-11-27 기준이다.

| 회사 | 코드 | 실제 종가 | 미선택 → 선택 |
|---|---|---:|---|
| SK하이닉스 | 000660 | 1,110,000원 | [결과 행](search-frames/heart-000660.jpg) |
| 현대차 | 005380 | 269,000원 | [결과 행](search-frames/heart-005380.jpg) |
| NAVER | 035420 | 163,400원 | [결과 행](search-frames/heart-035420.jpg) |

등록 전 아이콘 중심 픽셀은 `#FFFFFF`, 등록 후에는 `#E34864`였다. 체크박스 상태와 한국어 상태 설명도 꺼짐·미등록에서 켜짐·등록됨으로 바뀌었다. 하트를 눌러도 상세가 열리지 않았다. 각 등록 뒤 Firestore의 `users/{uid}/favorites`를 서버에서 읽어 코드 집합이 0→1→2→3개가 됐음을 확인했다. 관심 탭에 이름과 코드가 모두 나타났다. 검색에서 현대차만 해제하자 해당 하트의 중심이 흰색으로 돌아왔고 저장소와 관심 탭에 000660·035420만 남았다. 두 종목은 분홍색과 등록됨 상태를 유지했다. [세 종목 등록과 한 종목 해제](search-frames/favorites.jpg)

## 비로그인 하트와 로그인 복귀

- **실제 선택기와 취소.** 기기에 등록된 Google 계정이 0개이고 Firebase에서도 로그아웃한 상태에서 `000660` 결과 하트를 눌렀다. 검색 화면 위에 Google Play services의 ‘Choose an account / to continue to stocktrace / Add another account’ 창이 열렸다. 취소 후 입력값·SK하이닉스 결과·미선택 하트가 복원됐고 기업 상세는 열리지 않았다. 격리 Firestore의 전체 관심 문서 이름·갱신시각과 보안 규칙 평가 횟수를 전후 비교해 쓰기 0건을 확인했다. [Google 선택기와 취소 후 검색](search-frames/login-cancel.jpg)
- **격리 성공 콜백.** 런처에 현대차 결과를 표시하고 기존 `FavoritesSession`에 005380을 보류 대상으로 전달했다. 실제 Auth 에뮬레이터 SDK에서 새 계정의 로그인이 성공한 후 테스트가 같은 UID로 `loginSucceeded`를 두 번 호출했다. 프로덕션 Firestore 저장 메서드의 호출을 세어 005380 등록 1회, 서버의 실제 관심 문서도 그 코드 한 건임을 확인했다. 검색의 분홍 하트와 관심 탭의 ‘현대차 005380’까지 확인했다. 이 성공 시험은 Google 토큰 발급과 전달을 대체하며, 실계정 선택을 통한 인증 완료는 시험 범위 밖이다. [성공 콜백 후 검색과 관심 탭](search-frames/login-callback.jpg)

## 실행과 범위

- JVM 20개 통과. 검색 상태 테스트 4개에는 입력 경합(느린 삼성 응답 도중 000660 입력), 공백 처리, 불투명 커서, 추가 페이지 실패·재시도, 410 후 첫 페이지 갱신, 초기 503 및 빈 목록이 포함된다.
- 기기 11개 통과. `StockSearchScreenTest` 2개, `AccountHeartTest` 1개, `StockSearchLauncherQaTest` 8개다. 런처 하네스는 설치 앱의 MAIN/LAUNCHER 인텐트로 시작한다. 41건 고정 결과에서 ‘더 보기’로 두 번째 페이지의 30번을 확인하고 15번 행으로 돌아가 상세를 열었다. 뒤로 간 뒤 검색어 ‘모의’와 15번 행이 복원됐고 행 상단 위치 차이가 1dp 이내였다.
- 시안 비교는 로컬 고정 데이터, 읽기 검증은 기존 8080 서버, 쓰기 검증은 로컬 Auth 19099·Firestore 18781이었다. API 실패에는 고정 하네스로 연결 종료와 503을 주입했다. 통신사 망 절체·운영 계정 쓰기·2,879개 종목 전수 검사는 검증 범위 밖이다.

격리 빌드에서는 운영용 `app/google-services.json`이 없는 상태에서 다음 명령을 사용한다. 기기 QA용 저장본은 `build/search-qa/stocktrace-search-qa-debug.apk`와 `stocktrace-search-qa-test.apk`다.

```powershell
./gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest '-PstocktraceApiUrl=http://127.0.0.1:18769/api/v1'
python docs/qa/search-fixture.py
adb -s emulator-5582 reverse tcp:18769 tcp:18769
adb -s emulator-5582 shell am instrument -w -e class 'com.example.stocktrace.search.StockSearchLauncherQaTest#prototypeFramesAndDetailReturn' -e searchQa fixture com.example.stocktrace.test/androidx.test.runner.AndroidJUnitRunner
```

같은 방식으로 `fallback`, `scroll`, `large`를 해당 메서드에 전달한다. `large`는 논리 폭 320dp와 글꼴 1.5배가 필요하다. `live`와 `hearts`는 기기 18769를 호스트 8080으로 연결한다. `hearts`는 기기에 Auth·Firestore 포트도 reverse한 뒤 실행한다. 시연용 빌드에는 기존 프로젝트의 운영용 Firebase 설정과 `-PstocktraceApiUrl=http://127.0.0.1:18765/api/v1`을 사용했다.

Google 선택기 시험에는 같은 격리 빌드 명령에 `-I docs/qa/search-login.init.gradle -PstocktraceQaOAuthConfig=<등록된 google-services.json의 절대경로>`를 추가했다. 이 스크립트는 Google 선택기에 필요한 웹 OAuth 클라이언트 식별자만 추가한다. 빌드 결과 `build/search-qa/stocktrace-search-qa-login-debug.apk`를 설치한 뒤 `chooser`는 `signedOutHeartOpensGoogleAndCancelReturnsToSearch`, `callback`은 `loginSuccessCallbackSavesOnlyPendingTargetInRealStore`로 실행한다. 두 경우 모두 Auth와 데이터 저장소는 명시적으로 `demo-stocktrace` 에뮬레이터를 사용한다.

격리 계정 검증 재현 시 로컬 에뮬레이터를 `firebase emulators:start --only auth,firestore --project demo-stocktrace --config firebase.json`으로 시작하고 다음 명령으로 지원 종목 세 개를 준비한다. 계정 생성과 각 관심 문서 쓰기는 기기 테스트가 수행한다.

```powershell
$root = 'http://127.0.0.1:18781/v1/projects/demo-stocktrace/databases/(default)/documents/stocks'
foreach ($code in '000660', '005380', '035420') {
    $document = @{ fields = @{ stockCode = @{ stringValue = $code } } } | ConvertTo-Json -Depth 4
    Invoke-RestMethod -Method Patch -Uri "$root/$code" -Headers @{ Authorization = 'Bearer owner' } -ContentType 'application/json' -Body $document
}
adb -s emulator-5582 reverse tcp:19099 tcp:19099
adb -s emulator-5582 reverse tcp:18781 tcp:18781
adb -s emulator-5582 reverse tcp:18769 tcp:8080
adb -s emulator-5582 shell am instrument -w -e class 'com.example.stocktrace.search.StockSearchLauncherQaTest#threeLiveStocksSyncHeartsWithIsolatedAccount' -e searchQa hearts com.example.stocktrace.test/androidx.test.runner.AndroidJUnitRunner
```
