# StockTrace

국내 종목의 가격과 임원·주요주주의 보유 수량 변화를 함께 확인하는 Kotlin·Jetpack Compose Android 기말 프로젝트다. 앱은 서버가 수집한 거래일별 종가와 공시 원문을 기준으로 종목 순위와 거래 내역을 보여 준다.

## 화면 구성

| 하단 메뉴 | 주요 기능 |
|---|---|
| 홈 | 종목명·코드 검색, 거래량순·많이 본 종목·급상승·급하락 전환, 최근 지분 공시 |
| 주식 추적 | 기업 임원·주요주주 7·30·90일 공시와 원문, 국회의원 정당별 보유 종목과 재산신고 조회 |
| 관심 종목 | 계정별 관심 등록·해제, 저장한 종목의 종가·등락률·거래량, 관심 목록 동기화 실패 시 재시도 |
| 마이 | Google 로그인·로그아웃, 계정 프로필, 서비스 소개·FAQ·데이터 출처·약관·개인정보·라이선스 안내 |

홈은 상위 3개 종목의 원화 가격을 오른쪽에 크게 보여 준다. ‘많이 본 종목’은 최근 7일간 해당 종목의 상세를 연 로그인 계정 수를 기준으로 한다. 종목을 누르면 종목 상세로, 공시를 누르면 해당 보고서 상세로 이동한다. 홈·검색·관심·종목 상세에서는 같은 기준 시각의 가격을 사용한다.

종목 상세에서 7일·30일·1년을 선택하고 거래일을 누르면 상단에 그날의 종가가 표시된다. 공시를 누르면 접수일 전후 종가를 볼 수 있다. **거래 더 보기**를 누르면 개별 거래의 날짜·수량·주당 단가가 펼쳐진다. [에뮬레이터 검증 기록과 화면](./docs/qa/detail-period.md)

## API 키 설정

| 발급처 | 변수명 | StockTrace에서 쓰는 곳 | 설정 방법 |
|---|---|---|---|
| 금융감독원 OpenDART | `OPENDART_API_KEY` | 기업 공시 목록·원문 수집 | [공시 수집 설정](./backend/README.md#실행) |
| 공공데이터포털 · 금융위원회 | `DATA_GO_KR_SERVICE_KEY` | 상장 종목·발행 정보와 일별 종가, 코스피·코스닥 지수 | [종목 수집 설정](./backend/README.md#종목-수집과-조회) · [지수 설정](./backend/README.md#시장-지표) |
| 한국수출입은행 | `KOREAEXIM_AUTH_KEY` | 원/달러 매매기준율 | [환율 설정](./backend/README.md#시장-지표) |

공급처별 신청 페이지와 사용 범위는 [외부 데이터·API 출처](./docs/api/external-sources.md#기업-공시시세환율에-사용하는-외부-서비스)에서 확인한다. 발급값은 로컬 설정에만 보관한다.

### 관심 종목 순위용 Firestore 액세스 토큰

`FIRESTORE_ACCESS_TOKEN`은 백엔드가 실제 Firestore의 계정별 관심 종목을 읽어 관심 등록순(`MOST_FAVORITED`)을 집계할 때 쓰는 단기 Google OAuth 토큰이다. 의원 신고 조회와 아래 에뮬레이터 시연은 이 토큰 없이 실행할 수 있다. 관심 등록순 API를 직접 조회할 때는 Google Cloud CLI가 설치된 PowerShell에서 `gcloud --version`을 확인한 뒤, Firestore 읽기 권한이 있는 서비스 계정으로 발급한다. 아래 예시는 StockTrace 시연 프로젝트 기준이며, 현재 로그인한 gcloud 사용자에게 해당 서비스 계정의 토큰 생성 권한이 필요하다.

```powershell
$env:GOOGLE_CLOUD_PROJECT = 'stocktrace-506e7'
$serviceAccount = 'stocktrace-rankings@stocktrace-506e7.iam.gserviceaccount.com'
$env:FIRESTORE_ACCESS_TOKEN = gcloud auth print-access-token --impersonate-service-account=$serviceAccount
```

발급에 성공하면 같은 창에서 백엔드를 시작한다. 루트 `.env`로 관리할 때는 `FIRESTORE_ACCESS_TOKEN=<발급값>` 형식으로 저장하고, 실행 시 이 값과 `GOOGLE_CLOUD_PROJECT`를 서버 프로세스 환경에 전달한다. 토큰 값에는 `Bearer` 접두사를 붙이지 않는다. 기본 유효기간은 1시간이다. 만료되면 다시 발급하고 새 값으로 백엔드를 재시작한다. [Google Cloud 발급 명령](https://docs.cloud.google.com/sdk/gcloud/reference/auth/print-access-token)

## Android 에뮬레이터가 오프라인일 때

**이 시연 PC에서는 현재 소스의 앱과 로컬 서버를 포트 `18778`로 연결한다.** 에뮬레이터를 켜고 서버 확인 → 포트 연결 → 앱 실행 순서로 진행한다. 서버 시작 스크립트와 공식 신고 자료는 이 PC의 하네스에 있다. 새 PC에서 기본 개발 서버(`8080`)를 준비하는 방법은 [백엔드 실행 안내](./backend/README.md#실행)를 따른다.

1. Android Studio의 **Device Manager → Pixel_10_Pro → ▶**로 에뮬레이터를 켠다. 아래 명령은 이 시연 PC의 PowerShell에서 같은 창에 순서대로 실행한다. `devices -l`에서 기기 번호를 확인하고, 다르면 `$device`를 바꾼다.

   ```powershell
   $repo = Join-Path $env:USERPROFILE 'orca\StockTrace'
   $workspace = Join-Path $env:USERPROFILE 'orca\workspaces\StockTrace'
   $serverScript = Join-Path $workspace 'home-api\build\member-roster-data\start-official-roster-18778.ps1'
   $adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
   & $adb devices -l
   $device = 'emulator-5554'
   ```

2. **시연 서버를 확인한다.** 꺼져 있으면 시작한다. 아래 조회로 2026년 한정애 의원의 기준일·개인 공보 시작 쪽·현재 신고 수량을 확인한다. 서버가 꺼진 경우 같은 스크립트가 검증한 양년 공보와 보유 자료로 18778을 다시 시작한다.

   ```powershell
   if (-not (Get-NetTCPConnection -LocalPort 18778 -State Listen -ErrorAction SilentlyContinue)) {
       & $serverScript
   }
   $url = 'http://127.0.0.1:18778/api/v1/assembly/members/XPP2564T/holdings?year=2026'
   $report = $null
   foreach ($attempt in 1..15) {
       try { $report = Invoke-RestMethod $url -TimeoutSec 2 -ErrorAction Stop; break }
       catch { Start-Sleep -Seconds 1 }
   }
   if (-not $report) { throw '18778 시연 서버의 응답을 확인하세요.' }
   if ($report.dataMode -ne 'OFFICIAL' -or $report.declarationSourceUrl -notlike '*controlNo=187346&fileNum=3#page=756') { throw '18778의 개인 신고 원문을 확인하세요.' }
   $report | Select-Object name, referenceDate, declarationSourceUrl
   $report.items | Where-Object reportPresence -eq 'CURRENT' | Select-Object stockName, relationship, shares, sharesExact
   ```

3. **기기에서 PC 서버로 포트를 연결한다.** `reverse --list`에 `tcp:18778 tcp:18778`이 표시되는지 확인한다. 에뮬레이터를 재시작하면 이 명령을 다시 실행한다.

   ```powershell
   & $adb -s $device reverse tcp:18778 tcp:18778
   if ($LASTEXITCODE -ne 0) { throw '18778 포트 연결에 실패했습니다.' }
   & $adb -s $device reverse --list
   ```

4. **현재 소스로 앱을 실행한다.** Android Studio에서는 프로젝트 루트 `local.properties`의 기존 SDK 설정을 유지하고, 아래 주소를 지정한다. 실행 대상으로 1단계의 Pixel을 선택해 **▶ Run**을 누르면 **Running Devices**에서 볼 수 있다.

   ```properties
   stocktraceApiUrl=http://127.0.0.1:18778/api/v1
   ```

   PowerShell에서 직접 실행할 때는 같은 창에서 아래 명령으로 현재 체크아웃의 APK를 빌드하고 설치한다. 빌드가 성공하면 설치 단계에서 `Success`가 표시된다. `install -r`은 기존 로그인과 앱 데이터를 보존한다.

   ```powershell
   Set-Location -LiteralPath $repo
   .\gradlew.bat "-PstocktraceApiUrl=http://127.0.0.1:18778/api/v1" :app:assembleDebug
   if ($LASTEXITCODE -ne 0) { throw '앱 빌드에 실패했습니다.' }
   $apk = Join-Path $repo 'app\build\outputs\apk\debug\app-debug.apk'
   & $adb -s $device install -r $apk
   if ($LASTEXITCODE -ne 0) { throw 'APK 설치에 실패했습니다. 기기 번호를 확인하세요.' }
   & $adb -s $device shell am start -W -n com.example.stocktrace/.MainActivity
   ```

앱 하단에서 **주식 추적 → 국회의원 → 2026년 → 더불어민주당 → 당시 소속이 확인된 정기공개 신고자**를 누르면 실명 명단이 열린다. 공개일 당시 소속을 확인한 신고자만 정당별로 표시한다. 2025년은 신고자 299명 중 50명, 2026년은 287명 중 45명이다. 명단을 내려 **더 보기 → 한정애 → 재산 신고**로 들어가면 2025년 12월 31일 기준 본인 광명전기 150주와 배우자 IHQ 182주가 표시된다. **국회공보 원문 보기**는 2026년 공보의 PDF 756쪽 주소를 연다. 이 Pixel의 Chrome 다운로드 뷰어는 표지부터 표시할 수 있다. [공식 신고 자료 검증 기록](./docs/api/assembly-data-check.md)

앱과 서버가 모두 최신인지 확인하려면 **주식 추적 → 국회의원 → 2026년 → 정당별 → 더불어민주당 → 확인된 보유 종목 → 삼성전자**를 연다. 보유 의원 명단에 **일부 자료에서 확인된 본인 보유분**으로 김준혁 100주·문금주 29주가 나오고, 이름을 누르면 해당 의원의 2026년 재산신고가 열린다.

같은 버전의 앱이 이미 설치돼 있고 에뮬레이터만 재시작했다면 2·3단계 후 기기에서 StockTrace를 열면 된다. 앱을 빌드할 때 명령행의 `-PstocktraceApiUrl`이 `local.properties`보다 우선하며, 둘 다 생략하면 기본 주소는 `http://10.0.2.2:8080/api/v1`이다.

## 데이터와 구현 범위

국회의원 CSV의 연도별 원출처와 가공 자료 작성자, 기업 공시·시세 공급처는 [외부 데이터·API 출처](./docs/api/external-sources.md)에 정리했다.

- Kotlin 서버가 금융위원회 일별 시세와 OpenDART 공시를 수집하고 API 키를 관리한다. [API 설계](./docs/api/api-design.md)
- Android가 검색·필터·화면 상태를 처리한다. 홈은 조회 조건별 마지막 성공 응답과 저장 시각을 SharedPreferences에 보관한다. Firebase Authentication은 로그인을, Firestore는 계정별 관심 목록 동기화를 담당한다.
- 국회의원 보유 현황은 연도별 정기 재산공개 신고를 기준으로 한다. 정당의 보유 종목을 선택하면 본인 명의로 보유한 의원을 확인하고 해당 연도 개인 신고와 국회공보 원문을 열 수 있다.

[피그마 홈 와이어프레임](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=87-875)
