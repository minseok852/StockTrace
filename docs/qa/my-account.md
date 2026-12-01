# 마이와 서비스 안내 기기 검증

2026년 12월 1일, 로컬 `main`의 미커밋 앱으로 검증했다. 기준 커밋은 `4892676`, `MyAccountScreen.kt`와 `ServiceGuide.kt`의 Git blob은 각각 `da9dffc3`, `fd09cbf6`이다. QA 기기는 Medium_Phone, 운영 설정 시연 기기는 Pixel_10_Pro_2다.

## Figma와 Android 비교

각 비교판의 왼쪽은 Figma 원본, 가운데는 Android 427×952dp·글꼴 1.0, 오른쪽은 Android 320×720dp·글꼴 1.5다. 기기 스크린샷에는 시스템 바가 포함돼 있다. 기기 계정은 로컬 Auth 에뮬레이터에서 만든 가상 계정이며, 비교판에서 Figma의 인물·이름·이메일은 가렸다. [Figma 전체 페이지](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=87-874)

| 화면 | 원문·실기 대조 |
|---|---|
| [103:2883 마이 로그인 전](my-account-frames/103-2883.png) | 기본 프로필, 로그인 안내, Google 버튼, 여섯 메뉴 순서, 하단 마이 선택을 확인했다. Google 버튼 터치 높이는 48dp 이상이다. 좁은 폭에서는 메뉴 목록을 스크롤한다. |
| [103:2929 마이 로그인 후](my-account-frames/103-2929.png) | 격리 Auth 사용자의 이름·이메일, 사진 미제공 시 기본 이미지, 계정 유형과 로그아웃을 확인했다. 좁은 폭에서는 사진과 로그아웃을 한 줄에, 신원 정보를 아랫줄에 배치한다. |
| [105:1619 서비스 소개](my-account-frames/105-1619.png) | 두 제목과 본문 모두 원문과 일치한다. |
| [105:1686 자주 묻는 질문](my-account-frames/105-1686.png) | 세 질문과 전체 답변이 일치한다. 두 번째 답변의 ‘임원·주요주주 거래 내역’과 ‘이 기업에 등록된 공시가 없어요.’는 현재 종목 상세의 실제 문구와도 일치한다. |
| [105:1756 데이터 출처](my-account-frames/105-1756.png) | DART 보고서와 OpenDART 수집 경로를 명시했다. 금융위 일별 시세, 수출입은행 환율, 직전 보고와의 보유 수량 비교를 확인했다. 추가된 순위 설명은 최근 7일간 종목 상세를 본 서로 다른 로그인 계정 수와 관심 등록 계정 수를 구분한다. |
| [105:1826 이용약관](my-account-frames/105-1826.png) | 서비스 범위, 접수일과 변동일, 정식 약관과 시행일 미확정까지 세 단락 모두 원문과 일치한다. |
| [105:1896 개인정보처리방침](my-account-frames/105-1896.png) | 시안에 프로필, UID별 Firestore 관심 저장·삭제 및 로그아웃 이후 보존, 상세 조회 시 기록하는 UID·종목코드·마지막 조회 시각을 보강했다. 7일은 조회순 집계 기간이다. 보관 기간·삭제 요청 방법·문의처는 확정 전이다. |
| [105:1963 오픈소스 라이선스](my-account-frames/105-1963.png) | AndroidX 목록과 정식 라이선스 고지 예정 문구를 확인했다. 추가된 Noto Sans KR·Google Sans 라이선스와 Google Sans 상표 고지를 각각 펼쳐 앱 자산의 전문과 화면 텍스트를 대조하고 닫았다. |

## 실행 범위

- 이전 소스로 같은 계측을 실행했을 때 FAQ의 공시 안내 질문을 찾지 못해 실패했다. 수정 후 두 크기에서 각 화면의 모든 제목과 본문을 스크롤해 확인했다. 좁은 화면에서 첫 화면 밖으로 내려간 내용도 검사했다.
- 안내 화면은 하단 앱 탭을 숨겼다. 비회원과 격리 로그인 상태에서 여섯 메뉴를 각각 열고 반대 방식으로 복귀해 화면별 상단 뒤로가기와 Android 뒤로가기를 모두 검사했다. 두 폭에서 합계 24회 마이 선택과 계정 상태가 유지됐다.
- 실제 시스템 Google 계정 선택기를 마이 버튼으로 열고 취소했다. 비회원 유지와 격리 Firestore 규칙 평가 횟수 불변을 확인했다. 로그인 후 화면과 계정별 관심 동작은 별도 격리 Firebase SDK 계정으로 검사했다. 사용자 Google 계정을 자동 선택하지 않았다.
- 비교판의 계정은 사진이 없는 합성 계정이다. 실제 외부 사진의 다운로드, TalkBack 음성 낭독, 정식 약관·라이선스 공개 범위는 이번 실행에서 검증하지 않았다.

427dp 비교판에서 배경색으로 잰 비회원 카드 높이는 Figma 246dp, Android 약 246.5dp였다. 회원 카드는 각각 124dp와 약 124.5dp였다. 앱의 카드 상단은 화면 위에서 약 102dp로 시안보다 약 5dp 높았다. 안내 여섯 화면의 첫 소제목은 양쪽 모두 첫 글자의 가로 위치가 25dp였다. 세로 위치는 Figma 120dp, Android 109dp였다. 시스템 상태 표시줄까지 포함해 같은 폭으로 환산한 값이다.

| 검사 | 통과 |
|---|---|
| 일반 앱 소스 JVM 단위 테스트 | 41/41, 건너뜀 0 |
| 427dp 및 320dp 런처에서 8개 화면·안내 전문·라이선스 토글·계정 복귀 | 2/2 |
| Google 버튼·비회원 로그인 시트·계정 카드·마이 내비게이션 기존 계측 | 4/4 |
| 실제 Google 선택기 취소·쓰기 불변 | 1/1 |
| 격리 검색 하트 세 종목과 Firestore 문서·관심 동기화 | 1/1 |
| 격리 Android SDK 계정 두 개의 쓰기·접근 분리·삭제 | 1/1 |

검색 하트 회귀 검사에서 탭을 누른 직후 눌림 효과가 적용된 중앙색을 읽어 한 차례 실패했다. 같은 좌표가 지정 색 `#E34864`로 돌아올 때까지 최대 5초 기다리도록 계측을 고친 후, 세 종목의 검색·관심·Firestore 문서 대조가 통과했다.

## Pixel 시연 인계

루트에서 빌드한 일반 Firebase 설정 APK는 `build/my-qa/stocktrace-my-demo.apk`다. SHA-256은 `e0e13bae6712f01a8082f09396679130043491e11e301862895f1661d4b45d40`이다. `adb -s emulator-5554 install -r` 후 설치된 base.apk와 해시가 일치했다. 설치 전후 기존 로그인 프로필과 화면에서 확인할 수 있는 관심 종목 코드 집합이 같았다. Pixel에서는 로그아웃·하트 쓰기를 수행하지 않았다.

`adb reverse tcp:18767 tcp:18767` 연결 후 일반 앱에서 현대차를 검색했다. 검색 결과의 282,000원이 서버의 2026-11-30 종가와 일치했다. 마지막으로 마이에서 메뉴 여섯 개를 한 화면에서 다시 확인했다. [프로필을 가린 Pixel 인계 화면](my-account-frames/pixel-handoff.png)

## 재현

기존 [검색 QA](stock-search.md)의 OAuth 전용 Gradle 초기화 스크립트 `docs/qa/search-login.init.gradle`를 사용한다. 로컬 루트의 **현재 소스**를 별도 임시 디렉터리에 복사하면서 `app/google-services.json`을 제외한다. 복사본에서 아래 빌드 속성을 적용하면 앱에는 테스트용 웹 OAuth 클라이언트만 들어간다. 인증 테스트는 운영 기본 Firebase 앱이 초기화돼 있으면 중단한다.

```powershell
.\gradlew.bat -I docs/qa/search-login.init.gradle "-PstocktraceQaOAuthConfig=$env:USERPROFILE\orca\StockTrace\app\google-services.json" "-PstocktraceApiUrl=http://127.0.0.1:18769/api/v1" :app:assembleDebug :app:assembleDebugAndroidTest
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$qa = 'emulator-5582'
& $adb -s $qa install -r app/build/outputs/apk/debug/app-debug.apk
& $adb -s $qa install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
& $adb -s $qa reverse tcp:18769 tcp:18767
& $adb -s $qa reverse tcp:19099 tcp:19099
& $adb -s $qa reverse tcp:18781 tcp:18781
& $adb -s $qa shell wm density 320
foreach ($layout in 'normal','narrow') {
    if ($layout -eq 'normal') { $size='854x1904'; $scale='1.0' }
    else { $size='640x1440'; $scale='1.5' }
    & $adb -s $qa shell wm size $size
    & $adb -s $qa shell settings put system font_scale $scale
    & $adb -s $qa shell am instrument -w -e myQa $layout -e class com.example.stocktrace.account.MyServiceGuideDeviceTest com.example.stocktrace.test/androidx.test.runner.AndroidJUnitRunner
}
```

캡처 파일은 격리 앱의 `files/my-qa-{normal,narrow}-{guest,member,guide-0…guide-5}.png`에 저장된다. 같은 에뮬레이터에서 `StockSearchLauncherQaTest`의 `brandMy`와 `hearts`, `AccountEmulatorTest`의 `accountEmulators=true`를 실행한다. Auth·Firestore 대상은 `demo-stocktrace`이며 관심 회귀에 사용하는 삼성전자·SK하이닉스·현대차·NAVER의 종목 문서가 필요하다. 일반 시연 APK 설치와 18767 연결은 [README의 시연 절차](../../README.md#android-에뮬레이터가-오프라인일-때)를 따른다.
