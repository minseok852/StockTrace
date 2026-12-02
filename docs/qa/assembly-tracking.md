# 주식 추적의 국회의원 보유 현황과 공시 조회 상태 QA

## 대상과 근거

기준은 `main d4eee85`, 기기는 `Pixel_10_Pro` API 37.2(5554)다. 기존 일반 앱과 인증 정보를 유지하고 기기 포트 18778을 사용했다. 의원 명단·검색·신고서 화면은 별도 기능이다. [국회의원 보유 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=178-2850) · [공시 조회 개정 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=282-2265)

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

의원 두 연도의 정당별 시작 2장, 종목별 시작 2장, 각 당 보유 12장, 각 종목의 정당별 보유 4장을 합해 20개 비교판에 원본·시안 수치 대역·설치 서버를 함께 담았다. 2026년 LG전자는 설치 서버의 종목 목록에서 누락되므로 해당 비교판 오른쪽에는 실제로 제공된 목록을 실었다. 빈칸을 0주로 치환하지 않았다. 실제 검색·명단·개별 신고서 이동은 후속 화면이다. [2026년 LG전자](assembly-tracking-frames/131-7883.jpg) · [2025년 LG전자](assembly-tracking-frames/131-8642.jpg) · [그 외·무소속](assembly-tracking-frames/138-3373.jpg)

공시 비교판은 원본 8장, 개정 8장과 같은 상태의 기기 화면을 묶었다. 기본 페이지 20행의 마지막에서 더 보기·추가 로딩·마지막 안내가 보인다. 시안의 두 행 고정 예와 스크롤 위치가 다르다. 추가 실패는 사용자가 확정한 전면 오류 동작으로 대조했다. [첫 조회](assembly-tracking-frames/282-2268.jpg) · [지연](assembly-tracking-frames/282-2327.jpg) · [추가 전](assembly-tracking-frames/282-2387.jpg) · [추가 중](assembly-tracking-frames/282-2462.jpg) · [마지막](assembly-tracking-frames/282-2538.jpg) · [첫 실패](assembly-tracking-frames/282-2614.jpg) · [추가 실패](assembly-tracking-frames/282-2669.jpg) · [0건](assembly-tracking-frames/282-2745.jpg)

## 재현

의원 보유 자료의 부분 집계, 미확인 수량, 확인된 0건, 실패·재시도 네 전용 화면은 사용자 검토 중이다. 위 20개 대조는 연도·정당·종목 정상 탐색과 응답값에 대한 결과다. 예시 의원의 개별 신고 상세에 해당하는 미확인 수량 화면은 API의 `현재 null / 직전 320주`까지 확인했다. 전용 화면 기기 합격 판정은 보류했다. [네 상태 검토본](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=297-4231)

일반 앱에는 데이터 `da56a6a`, 첫 실패 합동 재시도 `a77bf9a`, 로딩 카드 간격 `0bff4af`가 포함됐다. 이 조합에서 JVM 59/59와 Pixel의 `TrackingScreenTest` 6/6이 통과했다. 기기 로그와 원본 캡처는 `build/assembly-tracking-qa/`에 있다. 동일 폴더의 `stocktrace-assembly-demo.apk`가 시연용 일반 APK다. 기존 거래 추적 시연 APK는 별도 경로에 보존했다.

2026-12-02 11:12 KST에 일반 APK를 `install -r`로 업데이트한 기기에서 런처 → 주식 추적 → 국회의원 → 2026년 정당별 화면을 열었다. 1280×2856, 480dpi, 글꼴 1.0과 기존 포트 18767 및 18778 연결을 확인했다. APK와 기기 설치 파일의 SHA-256은 `8ad2d0fcbddbc54f8053e793e6f30aa6efcd31ee327669b484ae2e695834c7c8`로 같았다. 인계 당시 화면과 좌표는 `handoff.png` 및 `handoff.json`에 있다.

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
python docs/qa/assembly-device.py --narrow disclosure-progress report-failure
```
