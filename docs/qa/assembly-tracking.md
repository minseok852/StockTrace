# 주식 추적의 국회의원 보유 현황과 공시 조회 상태 QA

## 대상과 근거

기준은 `main d4eee85`, 기기는 `Pixel_10_Pro` API 37.2(5554)다. 기존 일반 앱과 인증 정보를 유지하고 기기 포트 18778을 사용했다. 정당 상세에서 연결된 의원을 선택하면 해당 연도의 재산 신고를 볼 수 있다. 독립 의원 검색과 전체 명단 화면은 후속 범위다. [국회의원 보유 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=178-2850) · [공시 조회 개정 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=282-2265)

- **최초 실패.** 기준 설치본에서 ‘주식 추적 → 국회의원’을 누르는 계측이 탭의 `Disabled` 상태에서 실패했다. 기존 화면의 추가 페이지 요청에만 503을 반환했을 때는 예전 행이 보였으며, 새 전면 오류의 ‘다시 불러오기’가 나타나지 않아 회귀 시험이 실패했다. 로컬 근거는 `build/assembly-tracking-qa/red.log`와 `red-append.log`다.
- **서버 실측.** 18778의 두 공개 연도 모두 `EXAMPLE`이다. 정당 소속은 해당 연도의 공개 당시 값이다. 공개 응답으로 의원별 명의 행과 종목별 합계·정당별 합계·종목 보유 의원 수를 독립 대조했다. 두 연도 각각 6개 정당 그룹과 3개 예시 의원이 있었다. 확인한 JSON은 `build/assembly-tracking-qa/assembly-api.json`에 저장했다.

| 서버 응답 | 확인값 |
|---|---|
| 2026년, 기준일 2025-12-31 | 삼성전자 2명 1,920주, 민주당 1,240주 + 개혁신당 680주. 배우자 80주를 제외했다. |
| 2025년, 기준일 2024-12-31 | 삼성전자 2명 1,680주, LG전자 1명 320주. 나예시의 당시 소속은 국민의힘이었다. |
| 2026년 수량 미확인 | 가예시의 LG전자 본인 행은 직전 320주, 현재·증감은 null이다. 실서버 종목별 목록에는 LG전자가 나오지 않는다. |
| 확인된 0과 미연결 | 2026년 국민의힘은 `COMPLETE`로 소속 0명·보유 0종목. 그 외·무소속은 소속 1명이나 신고 미연결로 `UNAVAILABLE`, 보유 종목 수 null이다. |
| Figma 고정 입력 | 2026년 삼성전자 2명 1,920주·LG전자 1명 325주를 그 외·무소속 그룹에 둔 별도 시안이다. 이 입력은 루프백 대역에서만 사용한다. |
| 공식 자료 표시 시험 | 격리 HTTP에서만 `OFFICIAL`을 공급해 ‘공식 자료’와 2025년 정당 보유 760주, 화면 뒤로 후 같은 정당 좌표를 확인했다. 설치 서버가 제공한 두 연도는 모두 예시다. |

## Pixel에서 재현한 동선

| 입력과 동작 | 기기에서 확인한 결과 | 근거 |
|---|---|---|
| 주식 추적 → 국회의원 → 2026/2025 → 정당별·종목별 | 연도 선택과 기준일이 일치했다. 두 연도의 6개 정당을 각각 열고 보유 주식에서 종목별 보유 정당을 확인했다. 종목 → 정당 → 같은 종목을 거친 세 번의 뒤로가기에서 원래 종목 행의 화면 좌표가 복원됐다. | `live.log`, `design.log`, [의원 비교판](assembly-tracking-frames/131-7469.jpg) |
| 홈 최근 공시 2건 → 상세 → 뒤로 | 각 카드의 발행사·보고자에 대응하는 접수번호 20261202000003, 20261202000001을 상세에서 확인했다. 뒤로 가면 각각 원래 행의 네 경계 좌표가 일치했다. | `home.log`, `assembly-home-recent-{0,1}.png` |
| #20 전체 공시 → 더 보기 → 상세 → 뒤로 두 번 | 실서버 7일 332건, 30일 1,349건, 90일 3,464건. 전체 거래·장내매수·보유량 감소에서 열고, 각 보고서 접수번호와 접수일 범위, 전체 공시 및 이전 추적 목록의 위치를 대조했다. | `reports.log`, `tracking-reports-page-two-return.png` |
| 추적 7일 보유량 감소 → 추가 페이지 장애 → 재실패 → 성공 | 전면 오류에서 이전 행이 사라졌다. 세 번 모두 같은 `direction=DECREASE&limit=20&to=2026-07-31&cursor=20` 요청으로 503/503/200. 접수 20260728000005가 y=612~776dp로 복원됐고 서로 다른 보고서 25건을 확인했다. | `tracking-disclosure-failure-proof.json` |
| 전체 공시 30일 → 추가 페이지 장애 → 재실패 → 성공 | 같은 ALL·30일·종료일·커서 20을 유지했다. 접수 20260728000006이 y=680~844dp로 복원됐고 서로 다른 보고서 27건을 확인했다. | `tracking-report-failure-proof.json`, [재시도 전후](assembly-tracking-frames/report-retry.jpg) |
| 정상 0건·수량 미확인·한 영역 장애 | 200 빈 거래/공시에는 빈 문구, null 수량에는 수량 미확인, 503에는 재시도가 표시됐다. 요약만 실패하면 거래 행을 유지하고, 목록만 실패하면 성공한 기간 보고서 집계를 유지했다. | `states.log`, `report-states.log` |
| 첫 조회 지연·추가 요청·커서 만료 | 첫 조회의 카드 자리 2개, 지연 안내, 더 보기, 다음 공시 로딩, 마지막 페이지를 순서대로 확인했다. 감소 7일의 추가 요청이 410이면 기준 변경 안내 후 같은 감소 필터 첫 페이지를 커서 없이 조회했다. | `disclosure-progress.log`, [첫 조회](assembly-tracking-frames/282-2268.jpg), [추가 요청](assembly-tracking-frames/282-2462.jpg) |
| 좁은 폭과 큰 글꼴 | 320dp·글꼴 1.5에서 연도·보기·정당과 삼성전자 보유 정당의 숫자를 읽고 스크롤·원위치 복귀를 실행했다. 기본 검사는 실제 기기 1280×2856px·480dpi(약 427dp)에서 실행했다. | `narrow.log`, `assembly-narrow-2026-stock-005930.png` |
| 같은 좁은 화면에서 공시 오류 | 410은 감소 목록 첫 페이지로 돌아왔다. 전체 공시에서 다음 페이지 503을 두 번 받은 뒤 복구했을 때에는 접수 20260728000006의 y=387.3~625dp가 유지됐다. | `narrow/disclosure-progress.log`, [320dp 세 화면](assembly-tracking-frames/narrow.jpg) |

첫 요약과 목록이 모두 실패하면 예전 빌드에서는 두 개의 재시도 버튼이 나타났다. `a77bf9a`에서는 단일 ‘다시 불러오기’로 두 영역을 복구했다. 요청 기록에서 30일 요약과 그 종료일에 고정한 30일 장내매도 첫 페이지를 각 한 번 확인했다. [최초 실패 비교](assembly-tracking-frames/282-2614.jpg)

첫 조회와 지연 화면은 Figma 427×952에 맞춰 기기 캡처를 같은 크기로 줄인 뒤 x=100에서 자리표시 막대의 위·아래 경계를 측정했다. 기존 두 번째 카드의 마지막 막대는 y=582~593이었고, `0bff4af` 재검에서는 두 화면 모두 y=636~643으로 시안과 일치했다. 두 카드에서 측정한 막대 여섯 개의 위·아래 좌표 12개가 모두 같았다. 근거는 `loading-before.json`, `loading-after.json`, `delayed-after.json`이다.

## 디자인 대조

의원 두 연도의 정당별 시작 2장, 종목별 시작 2장, 각 당 보유 12장, 각 종목의 정당별 보유 4장을 합해 20개 비교판에 원본·시안 수치 대역·설치 서버를 함께 담았다. 2026년 LG전자는 설치 서버의 종목 목록에서 누락되므로 해당 비교판 오른쪽에는 실제로 제공된 목록을 실었다. 빈칸을 0주로 치환하지 않았다. 정당의 소속 의원 행을 펼치면 연결된 개별 신고서로 이동한다. [2026년 LG전자](assembly-tracking-frames/131-7883.jpg) · [2025년 LG전자](assembly-tracking-frames/131-8642.jpg) · [그 외·무소속](assembly-tracking-frames/138-3373.jpg)

공시 비교판은 원본 8장, 개정 8장과 같은 상태의 기기 화면을 묶었다. 기본 페이지 20행의 마지막에서 더 보기·추가 로딩·마지막 안내가 보인다. 시안의 두 행 고정 예와 스크롤 위치가 다르다. 추가 실패는 사용자가 확정한 전면 오류 동작으로 대조했다. [첫 조회](assembly-tracking-frames/282-2268.jpg) · [지연](assembly-tracking-frames/282-2327.jpg) · [추가 전](assembly-tracking-frames/282-2387.jpg) · [추가 중](assembly-tracking-frames/282-2462.jpg) · [마지막](assembly-tracking-frames/282-2538.jpg) · [첫 실패](assembly-tracking-frames/282-2614.jpg) · [추가 실패](assembly-tracking-frames/282-2669.jpg) · [0건](assembly-tracking-frames/282-2745.jpg)

## 승인된 의원 상태 네 화면

| 승인 시안 | Pixel에서 사용한 입력과 결과 |
|---|---|
| [일부 확인 297:4232](assembly-tracking-frames/297-4232.jpg) | 설치 서버의 2026년 더불어민주당은 `PARTIAL`이다. 예시 표시와 기준일 2025.12.31 아래에 일부 확인 문구와 삼성전자 본인 1명·1,240주가 함께 표시됐다. |
| [수량 미확인 297:4282](assembly-tracking-frames/297-4282.jpg) | 설치 서버의 같은 연도·정당에서 연결된 의원 목록을 펼치고 응답의 `ex-1` 가예시를 눌렀다. 개인 신고에서 본인 삼성전자 1,000→1,240주(+240), 본인 LG전자 직전 320주와 현재 수량 미확인, 배우자 삼성전자 80주와 비교 자료 없음을 각각 해당 행에서 확인했다. LG 행은 증가·감소를 표시하지 않았다. |
| [확인된 0건 297:4353](assembly-tracking-frames/297-4353.jpg) | 시안과 동일한 민주당의 `COMPLETE` 0종목은 격리 응답이다. 설치 서버에서는 2026년 국민의힘이 같은 0건 안내를 표시했다. 그 외·무소속은 소속 1명, 보유 자료 미확인, 연결된 신고서 없음으로 표시됐다. |
| [조회 실패 297:4403](assembly-tracking-frames/297-4403.jpg) | 격리 서버에서 `year=2026&partyId=democratic&limit=20`을 두 번 503으로 응답한 뒤 200을 반환했다. 같은 연도·정당의 재시도에서 삼성전자 1,240주와 부분 안내가 복구됐다. 공개 연도 503과 200 빈 연도 목록도 따로 재현했다. |

공개 연도 2025년으로 바꿔 같은 가예시의 1,000주와 당시 국민의힘 소속 나예시(`ex-2`)의 680주를 확인했다. 상세에서 뒤로 가면 펼친 명단의 같은 의원 행이 같은 화면 좌표에 있었고, 한 번 더 뒤로 가면 원래 정당과 선택 연도가 복원됐다. 320dp·글꼴 1.5에서도 의원별 선택, 가족 구역 스크롤, 실제 수치·기준일 및 복귀를 확인했다. 설치 서버는 두 연도 모두 `EXAMPLE`이다. 공식 재산공개 원문과의 일치 여부는 이 기기 시험의 범위 밖이다.

[320dp에서 개인 신고 상단과 가족 구역까지 스크롤한 화면](assembly-tracking-frames/member-scroll.jpg)

같은 연도·같은 당에 신고서가 연결된 두 명은 격리 입력으로 검증했다. 명단을 펼친 시점의 개인 신고 요청은 0회였다. 둘째를 눌러 230주, 뒤로 간 뒤 첫째를 눌러 110주를 확인했다. 서버에서 관찰한 개인 요청은 순서대로 `qa-second`, `qa-first` 각 1회였고 둘 다 2026년이었다. [실행한 테스트](../../app/src/androidTest/java/com/example/stocktrace/tracking/AssemblyLauncherQaTest.kt)

재시도 버튼은 최초 Pixel 캡처에서 약 129dp로 시안의 112dp보다 넓었다. 수정 후 427dp로 정규화한 검은 배경은 시안 x=44~156, y=406~454와 기기 x=44~157, y=407~454였다(끝 좌표 제외). 기기의 실제 터치 높이는 48dp 이상이었다. 실패한 같은 GET의 503→503→200 응답과 복원 결과는 `assembly-failure.log`, 픽셀 경계는 `retry-button-bounds.json`에 남겼다.

## 의원 시연 APK 설치

시연 파일은 `home-qa/build/assembly-tracking-qa/stocktrace-assembly-demo.apk`다. 앱 소스 `703563d7358e26d4a565b38d309e2526e81433f5`, APK SHA-256 `6e862305859277fb509a688b54a9d7acba3a679144a35fca207d90e58e17fbfc`. 아래 명령은 이 시연 PC의 PowerShell에서 실행한다.

```powershell
$qaRoot = "$env:USERPROFILE\orca\workspaces\StockTrace\home-qa"
$apk = Join-Path $qaRoot "build\assembly-tracking-qa\stocktrace-assembly-demo.apk"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
(Invoke-RestMethod "http://127.0.0.1:18778/api/v1/assembly/years").items
(Get-FileHash $apk -Algorithm SHA256).Hash
& $adb -s emulator-5554 reverse tcp:18778 tcp:18778
& $adb -s emulator-5554 install -r $apk
& $adb -s emulator-5554 shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.example.stocktrace/.MainActivity
```

홈에서 **주식 추적 → 국회의원 → 2026년 → 정당별**을 선택한다. 18778에서 제공하는 2025년·2026년 자료 모드는 모두 `EXAMPLE`이다. 정당·종목 목록과 의원 신고 상세에서 별도 배지를 제거했고, 연도·기준일과 ‘가예시’·‘예시 1명’ 등 원래 응답값은 유지했다. 기업 상세의 국회의원 보유 영역에서도 연도와 기준일을 확인할 수 있다.

### Pixel 회귀 결과

JVM 64건과 Pixel 계측 9건이 모두 통과했다. 이전 설치본에서 배지가 화면과 접근성 트리에 나타나 새 단언이 실패하는 것을 먼저 재현했다. `build/assembly-label-qa/`에 이전 결과(`red.log`), 수정 후 결과(`green-*.log`), 런처의 PNG와 접근성 트리를 보관했다.

| 입력 | 기기에서 확인한 결과 |
|---|---|
| 18778 설치 서버, 양년 `EXAMPLE` | 정당별·종목별 목록과 상세에서 서버 기준일을 확인했다. 예시 배지와 공식 배지가 모두 사라졌고 가예시 신고 상세에는 공식 원문 버튼도 없었다. |
| 격리한 가상 의원, 양년 `OFFICIAL` | 공식 배지를 유지했다. 양년 원문 버튼이 보낸 Android `ACTION_VIEW`에서 각각 해당 연도 국회공보 URL과 페이지를 대조했다. URL이 없는 경우에는 ‘원문 주소 미제공’과 공식 배지를 표시하고 버튼을 숨겼다. 이번 검사는 외부 PDF 렌더링 전 단계까지다. |
| 격리한 정당 응답과 기업 상세 | 부분 자료와 같은 정당 재시도(503→503→200)에서 기준일이 유지됐다. 기업 상세의 시세 미수신 상황에서도 ‘2026년 공개 · 기준일 2025-12-31’과 의원 목록 열기를 확인했다. |

일반 런처로 연 민주당 상세에서 제목의 위쪽은 전후 모두 y=193px였고 당명의 위쪽은 472px에서 354px로 올라왔다. 배지가 차지하던 행까지 사라졌다. 소유자 프로필에서 APK를 보존 설치한 뒤 양년 정당 목록, 종목별 목록, 삼성전자 보유 정당과 가예시 신고를 직접 열었다. 뒤로 돌아와 2026년 정당별 화면을 열어 두었고 기기에 설치된 APK와 위 파일의 해시가 일치했다. 원본 화면·좌표·해시는 `build/assembly-label-qa/final-owner.json`과 같은 폴더의 PNG에 있다. [Pixel 정당별 화면](assembly-tracking-frames/example-party-current.png)

## 이전 시안 검증 기록

당시 앱 소스는 `4b8cffaa9ec63bfcacd67a0452dfc269fbd0c79f`이며 데이터 계약 `da56a6a`를 포함한다. **주식 추적 → 국회의원 → 2026년 정당별 → 더불어민주당 → 소속 의원 → 가예시**에서 본인·배우자 구분과 LG전자 직전 320주를 볼 수 있다. 원본 캡처, 공개 HTTP 응답, 계측 로그는 같은 폴더에 있다. 기준 `0bff4af`에서는 의원 부분 안내, 확인된 0건 본문, 장애 재시도 경로 세 시험이 실패했고 `red-approved.log`에 기록했다.

당시 빌드에서 JVM 60/60, 공시 화면 계측 6/6과 정상 앱을 여는 계측 시나리오 12/12가 통과했다. 시나리오는 기본 폭 의원 6개, 좁은 폭 의원 3개, 공시 회귀 3개다. 공시 추가 요청 실패 후 같은 행 복귀와 전체 공시 410 만료 후 첫 페이지 교체가 포함된다. 원본 출력을 `approved-final-default.log`, `approved-final-narrow.log`, `approved-final-regression.log`, `approved-final-ui.log`에 보관했다.

12월 2일 11:36 KST, `install -r`로 보존 설치한 Pixel의 일반 런처에서 위 경로를 직접 눌러 가예시 신고 상세를 열어 두었다. 기기 설치 파일과 시연 APK의 SHA-256은 `21021ffa4ad678436f6363311b530f010ee0b1e3320e15e7408c57ecc62cb4fe`로 같았다. 크기 1280×2856, 밀도 480dpi, 글꼴 1.0 및 호스트 18767·18778 포트 연결을 확인했다. 인계 근거는 `handoff.json`과 `handoff.png`다.

시연 APK는 일반 Firebase 설정을 사용한다. 기기 인증 없이 공개 조회만 실행했다. 18778은 설치 서버, 18872는 공시 결손·실패·지연 대역, 18873은 의원 시안/오류 대역이다. 아래 계측 드라이버는 Pixel_10_Pro 5554에만 실행하고 각 대역 검사가 끝나면 기기 포트 18778을 다시 호스트 18778로 연결한다. 기기에서 로그인하거나 관심 문서를 쓰는 동작은 이 시험에 포함하지 않았다.

```powershell
./gradlew.bat --offline '-PstocktraceApiUrl=http://127.0.0.1:18778/api/v1' :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python docs/qa/assembly-api-check.py
# 별도 터미널에서 각각 실행
python docs/qa/tracking-fixture.py 18872
python docs/qa/assembly-fixture.py
# 두 대역이 준비된 뒤 실행
python docs/qa/assembly-device.py entry home live design official narrow reports states pages disclosure-progress disclosure-failure report-failure report-states
python docs/qa/assembly-device.py members two-members party-partial party-zero party-unavailable empty-years assembly-failure
python docs/qa/assembly-device.py --narrow members assembly-failure party-zero disclosure-progress report-failure
```
