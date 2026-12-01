# 관심 종목 Android QA

2026년 12월 1일에 `feature-favorites-qa`에서 확인했다. 관심 목록의 기준은 `origin/main 6b7f82a`, 계정·시세 계약은 `f05bdf3`, 첫 화면 통합은 `5bede53`, 하단 탭 수정은 `7b8ae5a`다. 이후 비회원 하트에 앱 로그인 시트를 추가한 `93d1525`와 시스템 바 대비 수정 `3881ad2`를 통합했다.

## 마이·서비스 안내 변경 후 검증 범위

FAQ·조회순·라이선스 안내 보강 이후의 본문 전체 검사와 최신 일반 APK는 [마이 8개 프레임 비교 및 Pixel 시연 인계](my-account.md)에 기록했다.

2026-12-01 Pixel 에뮬레이터 계측에서 마이의 서비스 안내 6개를 각각 열고 첫 본문 제목을 확인한 뒤 마이로 복귀했다. 상단 뒤로가기와 시스템 뒤로가기를 번갈아 사용했다. 계정 전환도 통과했다. JVM의 `MyAccountStateTest`는 1건 통과했다. Firebase 설정이 있고 로그인을 진행 중이지 않은 비회원에게만 로그인 버튼을 활성화하는 조건을 확인했다.

최종 기기 검증은 Pixel_10_Pro_2(Android 16, API 36)에서 진행했다. 실제 Google 계정 선택을 취소한 뒤 다시 선택해 로그인했고, 선택한 이메일 표시와 로그아웃 후 이메일 제거를 확인했다. 관심 탭에서는 로그인 후 캐시 안내와 로그아웃 후 빈 목록 → 검색 → 뒤로가기를 확인했다. 서버 동기화 완료와 실제 계정의 종목 등록·삭제는 확인하지 않았다.

마이·안내 계측은 2/2 통과했다. 기기 단독 실행에서 `FavoritesScreenTest`의 하트 중앙색 검사는 눌림 효과 도중 픽셀을 읽어 실패했다. 같은 좌표에서 정확한 색상 `#E34864`가 나타날 때까지 최대 5초 기다리도록 검사를 수정한 뒤 3회 연속 3/3 통과했다. 앞선 교차 실행의 날짜·해제 하트 탐색 실패는 단독 실행에서 재현되지 않았다.

디버그 앱과 테스트 APK를 빌드·설치한 뒤 다음 명령으로 계측했다.

```powershell
adb shell am instrument -w -e class 'com.example.stocktrace.MainActivityTest#myTabOpensEveryGuideAndReturnsToMyProfile,com.example.stocktrace.account.MyAccountScreenTest' com.example.stocktrace.test/androidx.test.runner.AndroidJUnitRunner
1..3 | ForEach-Object { adb shell am instrument -w -e class com.example.stocktrace.account.FavoritesScreenTest com.example.stocktrace.test/androidx.test.runner.AndroidJUnitRunner }
```

## Google 로그인 버튼의 공식 자산과 실제 배치

관심 시트의 ‘Google 계정으로 계속하기’와 마이의 ‘Google 계정으로 로그인’을 427×952dp, 320dpi, 글꼴 1.0의 Medium_Phone에서 열었다. 같은 Light 버튼을 두 위치에서 각각 캡처해 Android용 공식 자산과 비교했다. [Google 공식 지침](https://developers.google.com/identity/branding-guidelines) · [공식 버튼과 기기 버튼 확대](favorites-frames/brand-buttons.png)

| 검사 | 실측 |
|---|---|
| 로고 | Google 공식 ZIP의 Android + Web Light, 텍스트 포함 Pill, @4x 원본의 (48,40)–(128,120) 영역과 APK에 사용한 80×80px G 자산의 RGBA 전체가 일치했다. 기기에서는 두 버튼 안의 같은 위치에 20×20dp로 렌더링됐다. [공식 자산 ZIP](https://developers.google.com/static/identity/images/signin-assets.zip) |
| 글꼴·색 | Compose가 반환한 실제 텍스트 레이아웃은 두 곳 모두 14sp·행 높이 20sp·굵기 500이었다. Google Fonts의 정적 배포본과 저장소 TTF의 바이트가 일치했다. 내부 이름은 `GoogleSans-Medium`이며 한글 음절 글리프가 없어 한글은 Android 대체 글꼴로 표시된다. 캡처에서 흰 배경 `#FFFFFF`, 글자 `#1F1F1F`, 안쪽 테두리 `#747775`를 확인했다. [폰트 원본과 라이선스](../api/external-sources.md) |
| 패딩·터치 | 버튼 왼쪽에서 로고까지 12dp, 로고 끝에서 레이블까지 10dp, 레이블 끝에서 오른쪽까지 12dp였다. 두 버튼의 중앙 세로선에서 테두리가 y=8–9px와 86–87px에 있어 보이는 버튼 높이는 40dp, 테두리 두께는 1dp였다. 실제 터치 영역은 관심 214×48dp, 마이 201×48dp다. [관심 시트](favorites-frames/brand-sheet.jpg) · [마이](favorites-frames/brand-my.jpg) |

비회원 SK하이닉스 검색 결과에서 하트를 누르면 앱 시트가 열렸다. 계속하기를 누르면 Google Play services의 실제 선택기로 넘어갔다. 마이의 로그인 버튼에서도 실제 선택기가 열렸다. 선택기를 취소한 뒤 마이는 로그아웃 상태였고 검색은 같은 000660 행의 미선택 하트로 돌아왔다. 격리 Firestore에서 관심 문서의 ID·갱신시각과 규칙 평가 횟수를 대조했다. [관심에서 연 선택기](favorites-frames/brand-google-picker.jpg) · [취소 후 원래 검색](favorites-frames/brand-canceled.jpg) · [마이에서 연 선택기](favorites-frames/brand-my-picker.jpg)

재현 시 `StockSearchLauncherQaTest`의 검색 취소 시험을 `searchQa=chooser`로, 마이 시험 `myGoogleButtonOpensTheDevicePickerAndCancelKeepsTheGuestAccount`를 `searchQa=brandMy`로 실행한다. 두 시험 모두 클릭 가능한 버튼 자체의 픽셀, 텍스트 레이아웃, 접근성 크기를 읽는다. `GoogleSignInButtonTest`는 시각적 테두리 바깥쪽의 터치 영역을 직접 누르고 비활성화 뒤에는 호출 수가 증가하지 않는지도 확인한다. Android 에뮬레이터의 렌더링과 현지화 문구를 검증했으며 Google OAuth 앱의 브랜드 심사 통과 여부는 별도다.

**하단 관심 탭.** 브랜드 버튼을 적용한 `684e456`에서 빈 관심 탭의 하트 중심이 `#126457`로 찍혀 새 단언이 실패했다. 수정본 `92fe091`에서 관심 탭과 등록된 종목 하트의 중심은 모두 `#E34864`였다. 등록이 0건이어도 관심 탭을 선택하면 분홍색이었다. 홈에서 들어간 검색에서는 현대차를 등록해도 하단 관심 아이콘이 흰 중심·회색(`#4B5563`) 윤곽을 유지했다. 관심 목록에서 마이로 나갔다 돌아와도 서버 문서는 3개 그대로였다. [빈 관심 목록·홈 검색·등록된 관심 목록의 실제 화면](favorites-frames/brand-nav-states.jpg)

**최종 시험 수.** `92fe091` 통합 후 JVM 37/37, Android 계측 12/12회 통과했다. 기기 실행은 버튼·시트 2건, 목록·하트 4건, 하단 탭과 실등록의 독립성 1건, 두 방식의 검색 선택기 취소와 마이 취소 3회, 격리 인증 성공·중복 콜백 2건이다. 세 취소 실행 동안 격리 저장소 전체의 기존 문서 12개와 각각의 갱신시각이 같았고 앱 SDK의 규칙 평가 횟수도 각 실행의 전후가 같았다. 성공 시험에서는 실제 계정 화면에 주입한 Firebase Auth 에뮬레이터 공급자가 현대차를 저장했다. 개인 Google 계정의 자격증명을 입력하는 성공 시험은 수행하지 않았다.

## 이전 검증 · 비회원 하트에서 로그인까지

검색에서 SK하이닉스(000660)의 하트를 눌렀다. 앱 안에서 먼저 ‘계정을 선택하세요’, ‘StockTrace에 사용할 Google 계정’, ‘Google 계정으로 계속하기’, ‘취소’가 표시됐다. 계속하기를 누른 뒤에만 Google Play services의 실제 계정 선택기가 열렸다.

| 조작 | 확인한 결과 |
|---|---|
| 앱 시트에서 취소 또는 시스템 뒤로 | 같은 검색어·종목·미선택 하트가 돌아왔다. 인증 공급자 호출을 계수한 시험에서도 두 조작 후 호출이 0회였다. 홈 순위에서도 하트를 누르고 취소하면 같은 행에 머물렀다. |
| 계속하기 → Google 선택기에서 바깥 탭 또는 시스템 뒤로 | 두 번의 독립 런처 실행 모두 검색어 000660, SK하이닉스 행, 미선택 하트, 로그아웃 상태가 유지됐다. 격리 Firestore 전체 관심 문서의 ID와 갱신시각, 보안 규칙 평가 횟수에 변화가 없었다. [실제 선택기](favorites-frames/sheet-google-picker.jpg) · [취소 후 원래 검색](favorites-frames/sheet-google-canceled.jpg) |
| 계속하기 → 격리 로그인 성공 | 실제 검색 행·계정 화면·Firestore 저장 코드를 사용하고 Google 공급자 함수만 격리 Firebase Auth SDK 로그인으로 교체했다. 현대차와 삼성전자 중 현대차를 눌렀다. 공급자 호출은 1회, 서버 문서는 현대차(005380) 1개였고 삼성전자는 미선택이었다. Activity를 다시 만든 뒤에도 동일한 문서의 생성시각과 분홍 하트를 확인했다. 별도로 같은 성공 콜백을 두 번 전달해 저장 메서드 호출 1회를 검증했다. [성공 후 관심 탭](favorites-frames/sheet-success.jpg) |
| 로그인 상태에서 검색 하트 등록·해제 | 격리 계정에서 SK하이닉스·현대차·NAVER를 등록하고 현대차만 해제했다. 시트가 열리지 않았고, 각 단계의 하트·검색 행·서버 문서 집합이 일치했다. |
| 기업 상세에서 취소 | SK하이닉스 상세의 하트를 눌러 앱 시트와 Google 선택기를 거쳐 취소했다. 격리 Auth의 로그아웃 상태와 미선택 하트가 유지됐다. 대역 서버의 해당 상세 조회 기록 요청 수도 같았으며 뒤로 돌아가면 검색어 000660이 남았다. |

**427dp 시안 대조.** Figma 103:2733(삼성전자), 103:2783(SK하이닉스), 103:2833(현대차)는 같은 427×952 시트를 사용한다. 비교판은 SK하이닉스 원본과 같은 폭의 실제 앱이다. 중앙의 흰 시트 시작점은 y=617/616dp, 회색 배경은 양쪽 모두 `#E5E5E5`였다. Google 로고·제목·설명·버튼·취소와 시스템 내비게이션을 확인했다. 시안의 예시 이름·사진·이메일 자리는 실제 기기 선택기로 이어지는 버튼으로 표시한다. 초기 앱 시트에서 흰 바탕 위 시계와 신호가 사라진 문제를 수정한 뒤 어두운 시스템 아이콘을 확인했다. [Figma와 앱 시트](favorites-frames/login-sheet-comparison.jpg)

**추가 검증 결과.** 시스템 바 수정 앱에서 JVM 37/37, Android 계측 12/12회가 통과했다. 검색 선택기 2회(바깥 탭·뒤로), 홈·상세 각 1회, 공급자 성공 1회, 중복 콜백 1회, 로그인 검색 하트 1회, 관심 화면·하트 4건, 앱의 모달 포커스와 취소 1건이다. 마지막 계측은 실제 다이얼로그 창 포커스를 기다리도록 수정한 `e08fe5b`에서 재실행했다. 수정 전 앱 `2c4bb13`에서는 비회원 하트를 누르자 곧바로 Google 선택기가 열려 앱 시트 제목을 찾는 런처 시험이 실패했다.

같은 격리 빌드·포트에서 아래의 재현 명령 형식을 사용한다. 검색 클래스에서 `searchQa=chooser`와 같은 모드에 `-e dismissGoogle back`를 붙인 경우를 각각 실행한다. `searchQa=homeSheet`는 `signedOutHomeHeartReturnsToItsRankingRowAfterSheetCancel`, `searchQa=provider`는 `sheetContinuationSignsIntoIsolatedFirebaseAndSavesOnlyTheTappedStock`이다. 상세 시험은 `detailQa=chooser`와 `signedOutDetailHeartReturnsFromGoogleWithoutViewOrSave`를 사용하며, 조회 기록 횟수를 셀 수 있도록 18769를 아래의 상세 대역에 연결한다. Google 계정 자격증명으로 실제 로그인을 완료하는 동작은 시험하지 않았다.

## 기존 검증 · 427dp 목록과 빈 화면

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

## Pixel 시연 인계 · 공식 버튼과 분홍 관심 탭

`Pixel_10_Pro_2`(`emulator-5554`)에 일반 debug APK를 `adb install -r`로 업데이트했다. 직전과 직후의 로그인 계정 비교값·관심 코드 3개·최초 설치 시각(2026-11-24 02:16:50)이 일치했다. 사용자 하트에 쓰지 않고 앱에서 서버 확인을 마친 뒤 세 종목의 종가와 거래량을 18767 응답에 대조했다. 실제 Pixel 원본 캡처에서 선택된 하단 탭과 세 종목 하트의 중심 네 곳이 모두 RGB(227,72,100)이었다. 이 관심 탭을 전면에 열어 두었다. [최종 Pixel 화면](favorites-frames/brand-pixel-handoff.jpg)

일반 APK는 `build/favorites-qa/stocktrace-favorites-demo.apk`다. 파일과 기기의 설치된 `base.apk` SHA-256은 `3518719ebec7d9ce832fa46af7738b903cb47da354e33a9836402d92783ac76a`로 일치했다. APK의 80×80px G 자산은 공식 추출본과 픽셀 단위로 일치했고, APK의 Google Sans 및 Google Fonts 배포본 SHA-256은 `4d6fb537efc4fd169ff6779cff64b3be9fe375dc8451a03bbcc171ad72f20029`였다. OFL과 상표 고지도 APK 안에 있었다. 기기의 `http://127.0.0.1:18767/api/v1`은 `adb reverse tcp:18767 tcp:18767`로 실자료 서버에 연결되어 있다.

## 이전 Pixel 시연 인계 · 로그인 시트 적용 당시

사용자 입력이 19분 이상 없고 편집 중인 입력란이 없는 것을 확인한 뒤 `Pixel_10_Pro_2`(`emulator-5554`)에 `adb install -r`로 업데이트했다. 설치 직전과 직후에 같은 로그인 계정·같은 관심 종목 2개·같은 최초 설치 시각(2026-11-24 02:16:50)을 대조했다. 하트는 누르지 않았다. 관심 목록의 서버 확인 후 두 하트가 활성·체크 상태였고, 11월 30일 기준 삼성전자 191,700원·24,506,445주와 드림시큐리티 2,800원·27,315,785주가 실서버 값과 일치했다. Pixel은 이 목록을 열어 두었다. [최종 시연 화면](favorites-frames/sheet-pixel-handoff.jpg)

로그인 시트 초기 버전의 SHA-256은 `9c09498096c4f097e6c965cd3e3c3bf5ce8de83f5ff255f6f32f4c3ed8512031`이었다.

### 이전 관심 목록 APK 확인 기록

`Pixel_10_Pro_2`(`emulator-5554`)에 운영 Firebase 설정의 일반 debug APK를 `adb install -r`로 설치했다. 마이의 기존 로그인 식별값과 관심 코드 집합, 최초 설치 시각(2026-11-24 02:16:50)이 전후 동일했다. 종목 목록을 서버가 확인해 캐시 안내가 사라지고 삼성전자 한 행의 하트가 체크·활성화됐을 때 캡처했다. 삼성전자 191,700원·+7.04%·24,506,445주를 18767 응답과 대조하고 관심 탭을 전면에 열어 두었다. [시연 Pixel 화면](favorites-frames/pixel-handoff.jpg)

첫 관심 목록 검증 당시 설치된 `base.apk`와 로컬 APK의 SHA-256은 `35efc2f63dee602d2ba2d42be3e352cb2f4a61049054442258550c51208b37b8`였다.
