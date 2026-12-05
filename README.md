# StockTrace

국내 종목의 가격과 임원·주요주주의 보유 수량 변화를 함께 확인하는 Kotlin·Jetpack Compose Android 기말 프로젝트다. 아래 내용은 기획 기준이며, 현재 시세와 순위는 피그마에서 예시 데이터로 표현한다.

## 화면 구성

| 하단 메뉴 | 주요 기능 |
|---|---|
| 홈 | 종목명·코드 검색, 거래량순·관심 등록순·최근 7일 조회순 전환, 최근 지분 공시 |
| 공시 | 접수일 기준 7·30·90일, 보고 수량 증가·감소, 정정 표시, 공시 원문 열기 |
| 관심 종목 | 계정별 관심 등록·해제, 저장한 종목의 종가·등락률·거래량, 관심 목록 동기화 실패 시 재시도 |
| 마이 | Google 로그인·로그아웃, 계정 프로필, 서비스 소개·FAQ·데이터 출처·약관·개인정보·라이선스 안내 |

홈은 상위 3개 종목의 원화 가격을 오른쪽에 크게 보여 준다. 거래량과 관심 등록 계정 수는 선택한 정렬에 따라 가격 아래에 작게 표시한다. 종목을 누르면 종목 상세로, 공시를 누르면 해당 보고서 상세로 이동한다. 홈·검색·관심·종목 상세에서는 같은 기준 시각의 가격을 사용한다.

종목 상세에서 7일·30일·1년을 선택하고 거래일을 누르면 상단에 그날의 종가가 표시된다. 공시를 누르면 접수일 전후 종가를 볼 수 있다. **거래 더 보기**를 누르면 개별 거래의 날짜·수량·주당 단가가 펼쳐진다. [에뮬레이터 검증 기록과 화면](./docs/qa/detail-period.md)

## API 키 설정

| 발급처 | 변수명 | StockTrace에서 쓰는 곳 | 설정 방법 |
|---|---|---|---|
| 금융감독원 OpenDART | `OPENDART_API_KEY` | 기업 공시 목록·원문 수집 | [공시 수집 설정](./backend/README.md#실행) |
| 공공데이터포털 · 금융위원회 | `DATA_GO_KR_SERVICE_KEY` | 상장 종목·발행 정보와 일별 종가, 코스피·코스닥 지수 | [종목 수집 설정](./backend/README.md#종목-수집과-조회) · [지수 설정](./backend/README.md#시장-지표) |
| 한국수출입은행 | `KOREAEXIM_AUTH_KEY` | 원/달러 매매기준율 | [환율 설정](./backend/README.md#시장-지표) |

공급처별 신청 페이지와 사용 범위는 [외부 데이터·API 출처](./docs/api/external-sources.md#기업-공시시세환율에-사용하는-외부-서비스)에서 확인한다. 발급값은 로컬 설정에만 보관한다.

### 관심 종목 순위용 Firestore 액세스 토큰

`FIRESTORE_ACCESS_TOKEN`은 백엔드가 실제 Firestore의 계정별 관심 종목을 읽어 관심 등록순(`MOST_FAVORITED`)을 집계할 때 쓰는 단기 Google OAuth 토큰이다. 백엔드를 실행할 PowerShell에서, Firestore 읽기 권한이 있는 서비스 계정으로 발급한다. 아래 예시는 StockTrace 시연 프로젝트 기준이며, 현재 로그인한 gcloud 사용자에게 해당 서비스 계정의 토큰 생성 권한이 필요하다.

```powershell
$env:GOOGLE_CLOUD_PROJECT = 'stocktrace-506e7'
$serviceAccount = 'stocktrace-rankings@stocktrace-506e7.iam.gserviceaccount.com'
$env:FIRESTORE_ACCESS_TOKEN = gcloud auth print-access-token --impersonate-service-account=$serviceAccount
```

발급에 성공하면 같은 창에서 백엔드를 시작한다. 루트 `.env`로 관리할 때는 `FIRESTORE_ACCESS_TOKEN=<발급값>` 형식으로 저장하고, 실행 시 이 값과 `GOOGLE_CLOUD_PROJECT`를 서버 프로세스 환경에 전달한다. 토큰 값에는 `Bearer` 접두사를 붙이지 않는다. 기본 유효기간은 1시간이다. 만료되면 다시 발급하고 새 값으로 백엔드를 재시작한다. [Google Cloud 발급 명령](https://docs.cloud.google.com/sdk/gcloud/reference/auth/print-access-token)

## Android 에뮬레이터가 오프라인일 때

**주식 추적 → 국회의원**은 포트 18778을 사용한다. [의원 시연 APK 설치·실행](docs/qa/assembly-tracking.md#의원-시연-apk-설치)

Android Studio에서 기업 상세를 18778 서버로 실행하려면 루트 `local.properties`에 `stocktraceApiUrl=http://127.0.0.1:18778/api/v1`을 넣고 `adb reverse tcp:18778 tcp:18778`을 실행한 뒤 ▶ Run을 누른다. 명령행에서는 `-PstocktraceApiUrl`이 우선하고, 주소를 설정하지 않은 빌드는 `http://10.0.2.2:8080/api/v1`을 사용한다.

아래 PowerShell 절차는 기기의 `127.0.0.1:18767`로 접속하도록 빌드한 기존 관심 종목·종목 상세 시연 APK에 해당한다.

1. **백엔드를 확인한다.** 서버가 꺼져 있으면 이 PC에 준비된 시연 스크립트로 시작한다. 마지막 줄의 `200`은 PC에서 삼성전자 시세를 읽었다는 뜻이다. [백엔드 실행 방법](./backend/README.md)

   ```powershell
   $serverScript = "$env:USERPROFILE\orca\workspaces\StockTrace\home-api\build\hyundai-qa\start-period-demo.ps1"
   if (-not (Get-NetTCPConnection -LocalPort 18767 -State Listen -ErrorAction SilentlyContinue)) {
       & $serverScript
       Start-Sleep -Seconds 3
   }
   (Invoke-WebRequest -UseBasicParsing 'http://127.0.0.1:18767/api/v1/stocks/005930').StatusCode
   ```

2. **시연 APK를 설치한다.** Android Studio의 **Device Manager → Pixel_10_Pro_2 → ▶**로 기기를 켠다. 같은 PowerShell 창에서 아래 명령을 실행한다. `devices -l`에 표시되는 기기 번호가 다르면 `$device` 값을 바꾼다. `install -r`은 기존 로그인과 관심 종목을 보존하며, 성공하면 `Success`가 뜬다.

   ```powershell
   $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $adb devices -l
   $device = 'emulator-5554'
   $demoRoot = "$env:USERPROFILE\orca\StockTrace"
   $apk = Join-Path $demoRoot 'build\my-qa\stocktrace-my-demo.apk'
   & $adb -s $device install -r $apk
   ```

3. **포트를 연결하고 앱을 연다.** `reverse --list`에 `tcp:18767 tcp:18767`이 보이면 기기에서 PC의 시연 서버에 접속할 수 있다.

   ```powershell
   & $adb -s $device reverse tcp:18767 tcp:18767
   & $adb -s $device reverse --list
   & $adb -s $device shell am start -n com.example.stocktrace/.MainActivity
   ```

   에뮬레이터만 재시작했다면 APK를 다시 설치할 필요 없이 포트를 다시 연결하면 된다. Android Studio의 **▶ Run**으로 기본 빌드를 설치한 경우에는 **2단계의 APK 설치부터** 다시 실행한다.

   보관한 APK가 없으면 마이 수정본과 로컬 Firebase 설정이 있는 같은 저장소 루트에서 다시 빌드하고 3단계를 실행한다.

   ```powershell
   Set-Location $demoRoot
   .\gradlew.bat "-PstocktraceApiUrl=http://127.0.0.1:18767/api/v1" :app:assembleDebug
   New-Item -ItemType Directory -Force (Split-Path $apk) | Out-Null
   Copy-Item .\app\build\outputs\apk\debug\app-debug.apk $apk -Force
   & $adb -s $device install -r $apk
   ```

앱 하단 **마이**에서 계정 카드와 서비스 안내 여섯 항목을 연다. **홈 → 검색 → 현대차(005380)**에서 서버 종가를 확인할 수 있다. 로그인 상태이고 저장한 종목이 있으면 **관심 종목**에도 종가·거래량·기준일이 표시된다.

## 데이터와 구현 범위

국회의원 CSV의 연도별 원출처와 가공 자료 작성자, 기업 공시·시세 공급처는 [외부 데이터·API 출처](./docs/api/external-sources.md)에 정리했다.

- Kotlin 서버가 금융위원회 일별 시세와 OpenDART 공시를 수집하고 API 키를 관리한다. [API 설계](./docs/api/api-design.md)
- Android가 검색·필터·화면 상태를 처리한다. Room은 로컬 조회, Firebase Authentication과 Firestore는 계정과 관심 목록 동기화를 맡는다.
- 기업 임원·주요주주 공시를 먼저 구현한다. 정치인 보유 현황은 별도 공개자료와 공개 기준일을 사용하는 2차 기능이다.

[피그마 홈 와이어프레임](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=11-45)
