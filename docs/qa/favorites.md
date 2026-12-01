# 관심 종목 Android QA

2026년 12월 1일에 `feature-favorites-qa`에서 확인했다. 기준은 `origin/main 6b7f82a`, 계정·시세 계약은 `f05bdf3`, 첫 화면 통합은 `5bede53`, 하단 탭 수정은 `7b8ae5a`다.

## 427dp에서 본 목록과 빈 화면

각 비교판 왼쪽은 Figma 원본 427×952, 오른쪽은 동일 논리 해상도에서 사용자가 진입한 Android 화면이다. Medium_Phone에서 854×1904px, 320dpi, 글꼴 1.0을 사용했다. 화면 전체를 같은 폭으로 축소해 시스템 바와 하단 탭도 비교했다.

| 프레임 | 실제 화면 대조 |
|---|---|
| 관심 목록 262:880 | 제목, 11월 30일 종가 기준, 세 종목의 로고·기업명·코드, 우측 정렬한 가격·등락·거래량, 행과 분리된 하트, 종목 찾아보기, 하단 관심 탭을 확인했다. 시안 순서는 삼성전자·SK하이닉스·현대차이고 앱은 Firestore 문서 ID 순서인 SK하이닉스·현대차·삼성전자다. [원본과 목록](favorites-frames/favorites-filled.jpg) |
| 빈 목록 103:2679 | 마지막 하트를 해제한 뒤 서버 문서가 0개가 되고 ‘아직 관심 종목이 없어요’, 등록 안내, ‘종목 찾아보기’ 버튼이 표시됐다. 버튼에서 일반 검색 입력란이 열렸다. [원본과 빈 상태](favorites-frames/favorites-empty.jpg) |
| 작은 화면 | 320×848dp, 글꼴 1.5에서 회사명·코드와 가격이 줄을 나누며 세 종목의 금액·거래량과 하트가 표시됐다. SK하이닉스 가격의 실제 좌우 경계가 화면 안에 있고 세 하트의 가로·세로가 모두 48dp 이상이었다. [320dp 화면](favorites-frames/favorites-narrow.jpg) |

첫 통합 화면에서 관심 탭을 선택해도 홈 아이콘은 녹색, 관심 하트는 빈 회색으로 남았다. `7b8ae5a`에서 수정한 뒤 목록과 빈 화면 모두에서 녹색으로 채운 관심 하트와 회색 홈 아이콘을 확인했다. 427dp 비교판에서 좌측 본문 여백은 양쪽 모두 24dp였다. 제목 글리프 상단은 시안 y=57, Android y=49로 8dp 차이가 남는다. 상단 기준일과 각 행, 하단 탐색은 겹치거나 잘리지 않았다.

## 실자료와 계정별 저장

시세는 로컬 StockTrace 서버 18767의 실제 수집본이다. 각 검색 등록 전후와 관심 목록·재실행에서 Android SDK의 Firestore 서버 읽기(`Source.SERVER`)를 사용했다. 시험 계정은 `demo-stocktrace` Auth·Firestore 에뮬레이터에만 생성했다.

| 종목 | 코드 | 2026-11-30 종가 | 등락률 | 거래량 |
|---|---|---:|---:|---:|
| 삼성전자 | 005930 | 191,700원 | +7.04% | 24,506,445주 |
| SK하이닉스 | 000660 | 1,237,000원 | +11.44% | 7,200,230주 |
| 현대차 | 005380 | 282,000원 | +4.83% | 731,904주 |

- **등록과 접근성.** 빈 계정으로 관심 → 종목 찾아보기에서 차례로 세 코드를 검색하고 하트를 눌렀다. 저장 문서는 0→1→2→3개였다. 각 문서 ID와 `stockCode`가 같고 서버의 `createdAt`이 있었다. 검색 화면을 유지한 상태에서 회색 외곽선(`#777777`)·흰 중앙·체크 해제·‘미등록’이 분홍 중앙(`#E34864`)·체크·‘등록됨’으로 바뀌었다. [등록 직후 검색](favorites-frames/favorites-search-selected.jpg)
- **복귀와 해제.** 등록 후 앱 프로세스를 강제 종료하고 같은 인증 세션으로 다시 실행했다. 세 문서와 세 하트가 남았다. 현대차 행에서 기업 상세·실제 가격을 확인하고 뒤로 돌아와 하트만 눌렀다. 현대차 검색 결과의 회색 하트와 남은 두 종목의 분홍 하트를 확인했다. 이어 SK하이닉스와 삼성전자를 지우면서 매 단계 서버 코드 집합을 대조했다. [해제 후 검색](favorites-frames/favorites-search-cleared.jpg)
- **미수신.** 격리 저장소에만 등록한 시험 코드 `999999`에 대해 실서버 일괄 조회가 `total=0, items=[]`를 반환했다. 행에는 코드와 시세·등락·거래량·거래일 미제공이 표시됐으며 해제할 수 있었다. 혼합 기준일과 부분 필드 누락은 별도의 고정 입력 UI 시험에서도 확인했다. [미제공 행](favorites-frames/favorites-missing.jpg)
- **비회원 취소.** 로그아웃 상태에서 SK하이닉스 검색 결과의 하트를 눌러 기기의 Google Play services 계정 선택기를 열었다. 취소 후 같은 검색어·결과와 미선택 하트가 남고, 상세 진입은 발생하지 않았다. 격리 저장소 전체 관심 문서의 ID·갱신시각과 Firestore 보안 규칙 평가 횟수가 전후 동일했다. [실제 Google 선택기](favorites-frames/google-picker.jpg) · [취소 후 검색](favorites-frames/google-canceled.jpg)
- **성공 콜백.** 테스트에서 현대차를 선택 대상으로 보관하고 Android Firebase Auth 에뮬레이터의 로그인 성공을 전달했다. 같은 성공 콜백을 두 번 호출해도 실제 저장 메서드 호출은 한 번이고 해당 계정 서버 문서는 `005380` 한 개였다. 검색과 관심에 분홍 하트가 표시됐다. Google 사용자 자격증명 발급·로그인 성공은 대체했으며 사용자 계정으로 하트를 쓰지 않았다. [콜백 후 관심 탭](favorites-frames/callback-favorites.jpg)

## 재현

통합 앱 JVM 37/37, Android 기기 계측 14/14회 통과했다. 기기 실행은 화면 4건, 인증 2건, 등록·재실행·좁은 화면 3회, 기존 검색·상세 회귀 2건, 저장소·API 3건이다. 등록·재실행·좁은 화면은 같은 메서드를 서로 다른 앱 프로세스와 조건에서 실행한 횟수다. 신규 런처 시험은 화면 연결 전 `f05bdf3`에서 첫 빈 상태를 찾지 못하는 실패를 먼저 확인했다.

1. 단위 시험은 `:app:testDebugUnitTest`를 실행한다. 격리 Android 빌드는 운영 Firebase 설정이 없는 소스 사본에서 `:app:assembleDebug :app:assembleDebugAndroidTest`와 `-PstocktraceApiUrl=http://127.0.0.1:18769/api/v1`를 사용한다. Google 선택기용 웹 클라이언트 식별자만 [QA 빌드 설정](search-login.init.gradle)으로 주입한다.
2. QA 기기에서 `adb reverse tcp:18769 tcp:18767`, `adb reverse tcp:19099 tcp:19099`, `adb reverse tcp:18781 tcp:18781`을 적용하고 격리 Auth와 Firestore를 시작한다. Firestore `stocks` 컬렉션에 005930·000660·005380·035420과 미수신용 999999 지원 문서를 준비한다.
3. `adb shell am instrument -w -e class <클래스#메서드> -e <키> <모드> com.example.stocktrace.test/androidx.test.runner.AndroidJUnitRunner`로 실행한다. 등록·좁은 폭·재실행 사이에서는 앱 프로세스를 종료하고 앱 데이터를 보존한다.

| 시험 | 클래스·메서드 또는 모드 |
|---|---|
| 화면과 상태 | `FavoritesScreenTest`, `AccountHeartTest` |
| 실서버 검색·계정 | `StockSearchLauncherQaTest#favoriteListPersistsAcrossProcessLaunchesAndRemovesTheFinalRow`에 `favoritesQa=register → narrow → restart`. 등록·재실행은 427dp, narrow는 320dp/1.5 |
| 인증 | 같은 클래스의 `signedOutHeartOpensGoogleAndCancelReturnsToSearch`에 `searchQa=chooser`, `loginSuccessCallbackSavesOnlyPendingTargetInRealStore`에 `searchQa=callback` |
| 검색·상세 회귀 | `threeLiveStocksSyncHeartsWithIsolatedAccount`에 `searchQa=hearts`. 상세는 [공시·시세 대역](detail-fixture.py)을 18769에 연결한 후 `StockDetailLauncherQaTest#favoriteTabReturnAndOnlyOneViewPerSuccessfulEntry`에 `detailQa=hearts` |
| 저장소·API | `AccountEmulatorTest`에 `accountEmulators=true`와 `AccountStocksTest`. 두 계정 및 Firestore 네트워크 중단·복원, 서버 확인 전의 빈 캐시와 확인된 0개, 코드 일괄 조회의 누락·오류를 포함한다. |

## Pixel 시연 인계

`Pixel_10_Pro_2`(`emulator-5554`)에 운영 Firebase 설정의 일반 debug APK를 `adb install -r`로 설치했다. 마이의 기존 로그인 식별값과 관심 코드 집합, 최초 설치 시각(2026-11-24 02:16:50)이 전후 동일했다. 종목 목록을 서버가 확인해 캐시 안내가 사라지고 삼성전자 한 행의 하트가 체크·활성화됐을 때 캡처했다. 삼성전자 191,700원·+7.04%·24,506,445주를 18767 응답과 대조하고 관심 탭을 전면에 열어 두었다. [시연 Pixel 화면](favorites-frames/pixel-handoff.jpg)

APK는 이 작업트리의 `build/favorites-qa/stocktrace-favorites-demo.apk`, 앱 주소는 `http://127.0.0.1:18767/api/v1`이다. 기기 `tcp:18767`은 호스트 `tcp:18767`에 역방향 연결되어 있다. 설치된 `base.apk`와 로컬 APK의 SHA-256은 모두 `35efc2f63dee602d2ba2d42be3e352cb2f4a61049054442258550c51208b37b8`였다.
