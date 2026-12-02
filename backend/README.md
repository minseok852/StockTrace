# StockTrace 공시 API

Kotlin/JVM 21로 실행하는 로컬 서버다. Android 앱은 HTTP로 공시를 조회한다.

## 실행

새 체크아웃에서는 프로젝트 루트의 `.env`에 `OPENDART_API_KEY`를 설정한 뒤 표본을 준비하고 서버를 시작한다.

```powershell
powershell -NoProfile -File .\tools\check-dart.ps1 -All
.\gradlew.bat -p backend run
```

기본 주소는 `http://127.0.0.1:8080`이다. `PORT`로 포트를, `DART_ARCHIVE_DIR`로 ZIP 폴더의 절대 경로를 지정할 수 있다. 기본 ZIP 폴더는 프로젝트 루트의 `build/dart-check`다. 서버 실행 후 다른 PowerShell 창에서 조회한다.

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/v1/disclosures/20260731000755
```

## 종목 수집과 조회

서버 프로세스 환경의 `DATA_GO_KR_SERVICE_KEY`에 금융위 상장종목정보·주식시세정보·주식발행정보에 승인된 공공데이터포털 키(Encoding 또는 Decoding)를 설정한다. `STOCK_SNAPSHOT_PATH`는 수집기와 서버에서 같은 절대 경로로 지정한다.

`collect-stocks`는 전체 종목을 `GOOGLE_CLOUD_PROJECT`의 기본 Firestore DB와 대조한다. 수집기 계정에 문서 조회·생성·갱신 권한이 필요하다. 로컬에서는 해당 Windows 사용자로 `gcloud auth application-default login`을 한 번 실행해 자동 갱신되는 Google 기본 인증(ADC)을 준비한다. 에뮬레이터에서는 데모 프로젝트와 `FIRESTORE_EMULATOR_HOST`를 지정한다.

Windows에서는 프로젝트 루트에서 `.\tools\collect-stocks.ps1`을 실행한다. 이 명령은 `.env`의 금융위 키와 Android 설정의 Firebase 프로젝트를 사용한다. 별도 워크트리에서는 `-ConfigRoot`로 시연 프로젝트의 경로를 지정하면 시연 서버와 동일한 `build/stocks/catalog.json`이 갱신된다. `STOCK_SNAPSHOT_PATH`가 설정돼 있으면 해당 파일을 사용한다. 아래는 환경 변수를 직접 지정한 경우의 Gradle 명령이다.

```powershell
$env:GOOGLE_CLOUD_PROJECT = "stocktrace-506e7"
.\gradlew.bat -p backend run --args="collect-stocks"
.\gradlew.bat -p backend run
```

날짜를 생략하면 한국 날짜로 수집한다. 수집기에서 미확인 종목을 보고하면 코드와 ISIN을 원자료에서 확인한 뒤 재실행한다. 기존 종목이 다음 거래일 목록에서 사라지거나 같은 코드의 ISIN이 바뀌면, 해당 기준일의 주식발행정보에서 기존 ISIN·코드의 상장폐지일을 확인한다. 종전 게시일 이후, 새 기준일 이하의 종료 근거가 없으면 미확인 코드·ISIN과 함께 게시를 보류한다. 새 게시가 성공하기 전까지 서버는 직전 파일을 읽는다. 조회 예시는 `GET /api/v1/stocks?codes=005930,900140`이다. [종목 API 계약](../docs/api/api-design.md)

지정일 수집은 `collect-stocks YYYY-MM-DD`로 실행한다. 과거 날짜 재현에는 별도 DB와 스냅샷 경로를 사용한다. Firestore 검증이 실패하면 명령은 실패하고 기존 로컬 카탈로그가 유지된다. 재실행하면 이미 일치하는 문서를 건너뛰고 나머지를 반영한다.

## 시장 지표

서버를 시작하는 프로세스의 환경 변수 `DATA_GO_KR_SERVICE_KEY`에 금융위원회 지수시세정보의 공공데이터포털 키(Encoding 또는 Decoding)를, `KOREAEXIM_AUTH_KEY`에 한국수출입은행 인증키를 설정한다. 서버는 첫 조회 시 지표를 수집하고 메모리에서 결과를 공유한다. 세 행 모두 정상일 때 한 시간, 일부 또는 전체 실패 시 5분이 지나면 다음 요청에서 다시 수집한다. 서버 재시작 시 보관값은 초기화된다. 지수는 최근 30일 범위에서 종합지수 이름을 정확히 일치시킨다. 환율은 한국 날짜로 오늘부터 14일 전까지 조회해 최근 두 고시값을 찾는다. 비교값만 확인할 수 없으면 차액은 null이다.

```powershell
.\gradlew.bat -p backend run
# 다른 창에서 상태와 JSON 확인
curl.exe -si http://127.0.0.1:8080/api/v1/market/indicators
curl.exe -si -X POST http://127.0.0.1:8080/api/v1/market/indicators
```

두 키가 없는 새 프로세스에서 GET은 503, POST는 405다. 공급처 대역으로 정상·부분 실패 응답을 확인하려면 `.\gradlew.bat -p backend test --tests '*backend.market.*'`를 실행한다.

## 공시 상세

`GET /api/v1/disclosures/{receiptNo}`는 요청한 접수번호의 보유 수량, 변동 행, DART 원문 링크를 반환한다. DART 본문 목록에서 최신 유효 정정본을 확인하면 이전 공시의 `latestReceiptNo`에 해당 접수번호가 들어간다. `comparisonQuote`는 동일 주권으로 확인된 최근 종가이며, 거래일부터 종가일까지 가격 기준이 확인된 장내매수·매도 행에 차액과 차이율을 제공한다. [공시 상세 계약](../docs/api/api-design.md#상세-계약)

잘못된 접수번호 형식은 400, 저장된 공시가 없으면 404, 폴더나 원문을 읽을 수 없으면 503이다. 목록에 있고 공급처에서 원문을 제공하지 않은 공시는 기본 정보와 원문 링크를 반환한다.

## 공시 목록

프로젝트 루트에서 아래 명령을 순서대로 실행한다. 수집기는 최초 실행일을 포함한 최근 90일의 상장사 D002 접수분을 조회한다. 후속 실행에서는 최초 시작일부터 다시 대조해 과거 보고서에 대한 정정과 철회를 반영한다. 저장된 원문 ZIP은 재사용한다.

```powershell
.\gradlew.bat -p backend test
.\gradlew.bat -p backend run --args=collect
.\gradlew.bat -p backend run
```

수집기는 전체 기간의 접수 목록과 최종보고서 목록을 대조한 뒤, 이미 받은 ZIP의 거래 정보를 반영해 목록 파일을 교체한다. 기간 중 목록 조회가 실패하면 이전 파일을 유지한다. 실행 중인 서버는 재시작할 때 새 파일을 읽는다.

목록 저장 후에는 빠진 원문 ZIP을 요청한다. 연결이 끊기면 1초, 2초, 4초 뒤에 재시도하고, 계속 실패하면 해당 접수번호를 출력한 뒤 그때까지 확보한 원문을 목록에 반영한다. 원문이 없는 공시는 목록에 남고 보유량 변동 방향은 `UNKNOWN`이다. 마지막 로그의 ‘미확보’ 건수에는 OpenDART가 원문 미제공(014)으로 응답한 건도 포함된다. 재실행하면 저장된 ZIP을 재사용한다.

기업코드 ZIP은 한국 날짜 기준 같은 날의 재실행에서 재사용한다. JVM에서 OpenDART 연결이 반복해서 끊기면 프로젝트 루트에서 `powershell -NoProfile -File .\tools\resume-dart-collection.ps1`을 실행한다. Kotlin 수집기가 기업코드, 공시 목록, 개별 원문을 모두 Windows PowerShell을 통해 요청한다. 두 실행 방식은 같은 목록과 ZIP 저장소를 사용한다.

목록 요청에서 연결이 끊기면 `powershell -NoProfile -File .\tools\resume-dart-collection.ps1 -CheckList`로 인증된 목록 요청 한 번을 검사한다. 이 모드는 수집기를 시작하지 않는다. 2026년 9월 22일 D002 목록의 첫 접수번호와 상태 000이 나오면 해당 요청이 성공한 것이다.

```powershell
$list = 'http://127.0.0.1:8080/api/v1/disclosures'
curl.exe -si "${list}?limit=2"
curl.exe -si "${list}?days=30&direction=INCREASE"
curl.exe -si "${list}?limit=51"
```

성공 응답은 200이며 `period`, `counts`, `items`, `nextCursor`를 포함한다. 완료된 기간에서 일치하는 공시가 없으면 200과 빈 배열이다. 범위가 준비되지 않았거나 종목의 발행사를 확인할 수 없으면 503, 잘못된 필터나 페이지 크기는 400, 서버가 보관하던 페이지가 만료되면 410이다.

원문 ZIP 또는 내부 XML 형식 오류는 접수번호별로 기록한다. 목록에는 해당 공시의 기본 정보가 남고 변동 방향은 `UNKNOWN`이다. 실행 마지막의 ‘원문 해석 보류’는 ZIP 확보 건수와 별도로 집계한다.

## 공시 목록 HTTP 부하 시험

목록이 준비된 서버를 실행한 뒤 프로젝트 루트에서 Node.js 22 이상으로 `node tools/bench-disclosures.mjs`를 실행한다. 기본 포트는 8080이며 서버의 포트를 바꾼 경우 같은 `PORT` 환경 변수를 지정한다. 별도 인증키 없이 로컬 StockTrace 서버에만 요청한다.

| 시나리오 | 요청 | 목표 | 예정 요청 수 |
|---|---|---|---|
| 평상시 목록 조회 | `GET /api/v1/disclosures?limit=20` | 60초간 100 TPS | 6,000 |
| 홈 접속 집중 | `GET /api/v1/disclosures?limit=2` | 10초간 500 TPS | 5,000 |

출력의 `sentTpsInWindow`와 `successTpsInWindow`는 각각 구간 안에 전송한 요청과 본문 확인까지 마친 성공 응답을 구간 길이로 나눈 값이다. `successTpsIncludingDrain`은 마지막 응답까지 포함한다. 성공 응답의 p50·p95·p99 지연은 밀리초로 표시한다. `failed`는 시작 후 실패한 요청 수, `missed`는 구간 내 시작하지 못한 요청 수다. 이 시험은 공시 목록 한 경로의 처리량을 측정한다. 전체 홈 API 조합과 동시 사용자 1,000명의 세션 동작은 별도 시험 범위다.

## 성공·실패 응답 테스트 (Windows PowerShell)

위 실행 절차로 서버를 띄운 뒤, 두 번째 PowerShell 창에서 아래 명령을 실행한다. `curl.exe -i`는 HTTP 상태, 헤더, JSON 본문을 함께 보여준다. 아래 주소는 기본 포트 8080 기준이다.

```powershell
$api = 'http://127.0.0.1:8080/api/v1/disclosures'
curl.exe -sS -i "$api/20260731000755"
curl.exe -sS -i "$api/abc"
curl.exe -sS -i "$api/00000000000000"
curl.exe -sS -i -X POST "$api/20260731000755"
```

| 요청 | 기대 상태 | 본문·헤더 확인 |
|---|---|---|
| 준비한 노태문 공시 조회 | 200 | `receiptNo="20260731000755"`, `holdings.deltaShares=3045`, `holdings.changePercent=2.51`. 첫 거래 행의 `unitPriceKrw=230000` |
| `abc` 조회 | 400 | `code="INVALID_ARGUMENT"` |
| ZIP 폴더는 정상이나 해당 접수번호 파일이 없음 | 404 | `code="NOT_FOUND"` |
| 정상 경로에 POST | 405 | `code="METHOD_NOT_ALLOWED"`, 응답 헤더 `Allow: GET` |

**503 재현**. 첫 번째 창에서 서버를 Ctrl+C로 종료한다. 프로젝트 루트에서 아래 명령으로 존재하지 않는 임시 경로를 지정해 다시 실행한다. 기존 ZIP은 그대로 보관된다.

```powershell
$previousArchiveDir = $env:DART_ARCHIVE_DIR
$env:DART_ARCHIVE_DIR = Join-Path $env:TEMP ([guid]::NewGuid().ToString())
try {
    .\gradlew.bat -p backend run
} finally {
    $env:DART_ARCHIVE_DIR = $previousArchiveDir
}
```

두 번째 창에서 `curl.exe -sS -i "$api/20260731000755"`를 다시 실행한다. 기대값은 **503**과 `code="SERVICE_UNAVAILABLE"`이다. 모든 오류 응답에는 비어 있지 않은 `message`와 `requestId`가 있어야 한다. 연결 자체가 실패하면 먼저 서버 시작 로그와 포트를 확인한다. 503 확인 후 첫 번째 창에서 Ctrl+C로 종료하고 평소 실행 명령으로 다시 시작한다. 같은 접수번호가 200으로 돌아오는지 확인한다.

이미 받은 ZIP 표본의 거래 행만 다시 대조하려면 프로젝트 루트에서 `powershell -NoProfile -File .\tools\check-dart.ps1 -All -UseSavedZip`을 실행한다. 이 명령은 서버 없이 원문 데이터를 검사하며, 위 HTTP 응답 검사는 별도로 실행한다.
## 국회의원 재산공개 스냅샷

기본 실행은 내장 예시를 사용한다. 별도의 검증된 연도 자료로 시연하려면 아래 형식의 UTF-8 JSON 파일을 만들고 PowerShell에서 `$env:ASSEMBLY_SNAPSHOT_FILE = (Resolve-Path .\annual.json).Path`를 설정한 뒤 `.\gradlew.bat -p backend run`을 실행한다.

```json
{
  "stocks": {"005930": "삼성전자"},
  "years": [{
    "year": 2026, "referenceDate": "2025-12-31", "mode": "EXAMPLE",
    "members": [{
      "id": "ex-1", "name": "가예시", "party": "reform", "url": null,
      "holdings": [{
        "position": {"code": "005930", "name": "삼성전자", "owner": "self", "relationship": "SELF"},
        "quantity": 100
      }]
    }]
  }]
}
```

연도마다 검증된 전체 명단을 싣고, 신고 미연결 의원도 포함한다. `holdings=null`은 미연결, 빈 배열은 신고 연결 후 보유 종목 0건이다. `quantity=null`은 수량 미확인, `party=null`은 당시 소속 미확인이다. `owner`는 연도 간 동일 명의인을 확인한 식별자다. 관계는 `SELF/SPOUSE/FAMILY`이며 종목 미연결은 `code=null`로 남긴다. 파일의 모든 연도는 같은 자료 모드를 사용한다. `OFFICIAL`은 게시·재제공 범위, 연도별 명단·소속 및 원문을 대조한 데이터에만 지정하며 연결된 신고마다 원문 URL이 필요하다. 표본 수량만 확인한 CSV는 이 조건을 충족하지 않는다.

공식 명단과 의원별 PDF 시작 쪽만 게시하는 경우에는 PyMuPDF가 설치된 환경에서 다음 명령으로 스냅샷을 생성한다. `--evidence`는 공개 연도별 `audit-YYYY.csv`와 독립 식별표 `identities-YYYY.csv`, `--editions`는 검증한 원본 `YYYY.pdf`의 디렉터리다. 명단·공보·식별표가 모두 일치할 때 파일을 원자적으로 교체한다. 생성된 의원 항목은 `declarationSourceUrl`과 `holdings=null, url=null`을 갖는다. 구형 스냅샷에 새 필드가 없어도 읽을 수 있다.

```powershell
python -B tools/assembly_roster_sources.py --evidence <대조표_폴더> --editions <PDF_폴더> --catalog <종목_카탈로그.json> --output <명단_스냅샷.json>
```

개인 로컬 과제 시연에서 검증된 보유 행도 연결할 때는 같은 명령에 `--verified-holdings <검증된_공식_PDF_추출본.json>`을 지정한다. 생성기는 검증본의 SHA-256, 공개 연도·기준일, 전체 의원 ID, 이름·당적 및 각 연결 신고의 원문 시작 쪽을 검사한 뒤 원래 명의별 행과 수량을 결합한다. 이는 시작할 때마다 로컬 입력으로 재현한다. 양년 원본 PDF, 검증본, 생성된 출력은 Git 제외 경로에 보관한다.

갱신할 때는 새 파일을 완성한 후 같은 경로에 원자적으로 교체한다. 서버는 파일 속성이 달라질 때 다시 검증한다. 파일이 없거나 스키마가 잘못되면 `GET /api/v1/assembly/years`가 503을 반환하고, 유효한 파일이 복구되면 서버 재시작 없이 200이 된다.

양년 공식 PDF 직접 추출과 기존 응답의 오집계 검증에 사용한 로컬 생성 도구·입력 명세·테스트 명령은 [검증 기록](../docs/api/assembly-data-check.md)에 있다. 이 검증에서 `OFFICIAL`은 원자료 모드를 나타낸다. 실제 시연에 연결하려면 시연 용도의 이용 범위를 별도로 확인한다.

## 상세 조회 기록과 공개 조회순

JDK 21로 프로젝트 루트에서 `./gradlew -p backend installDist`를 실행한다. Windows 설치본은 `backend/build/install/stocktrace-backend/bin/stocktrace-backend.bat`이다. 서버의 `GOOGLE_CLOUD_PROJECT`를 앱의 Firebase 프로젝트 ID로 지정하고 Application Default Credentials를 설정한다. 서비스 계정 파일을 사용할 때는 저장소 밖에 두고 `GOOGLE_APPLICATION_CREDENTIALS`에 경로를 설정한다. `STOCK_VIEWS_PATH`에는 재시작 후에도 유지되는 쓰기 가능한 SQLite 파일의 절대 경로를 지정한다. 서버 인스턴스 하나가 해당 파일을 관리한다. 관심 종목은 Firestore에서 읽고 상세 진입 기록은 이 로컬 SQLite 파일에 저장한다.

로컬 Auth 에뮬레이터 검증은 운영과 별도의 서버 프로세스에서 진행한다. `GOOGLE_CLOUD_PROJECT`는 같은 `demo-` 프로젝트 ID, `FIREBASE_AUTH_EMULATOR_HOST`는 `127.0.0.1:19099`, `STOCK_VIEWS_PATH`는 전용 테스트 DB로 설정한다. 앱도 같은 프로젝트와 Auth 에뮬레이터를 사용한다. 운영 환경에서는 에뮬레이터 변수를 해제한다. 로그인 계정으로 상세 진입 후 `curl.exe -i "http://127.0.0.1:8080/api/v1/stocks/rankings?sort=MOST_VIEWED"`로 공개 순위를 확인한다.

### 조회순 설치본 검증 (2026-11-30)

Windows JDK 21 설치본을 loopback에서 실행하고, 전용 Auth 에뮬레이터의 이메일 계정 2개와 익명 계정 1개로 확인했다. 같은 종목에 A·A·B가 진입한 요청은 모두 204였고 공개 순위는 2명이었다. 익명·토큰 누락·무효 토큰은 401, 코드 형식 오류·본문·쿼리·페이지 크기 오류는 400, 미등록 종목은 404, GET으로 조회 기록을 요청하면 405였다. 다음 페이지를 열기 전에 인원이 바뀌어도 기존 커서의 인원과 기준 시각은 유지됐다. 서버 프로세스를 다시 띄워 두 종목이 각각 2명으로 유지됨을 확인했다.

2종목 표본의 공개 조회순 첫 페이지를 같은 PC에서 조건별로 10초간 호출했다. 인증 POST나 실제 앱 전체의 혼합 부하는 포함하지 않았다. 매번 같은 카탈로그와 조회 집계 스냅숏을 재사용한다. 조회 기록이나 만료 경계가 바뀌면 다음 첫 페이지에서 SQLite를 다시 읽고, 후속 페이지는 저장된 순위를 읽는다.

| 목표 TPS | 요청 수 | 송신 TPS | 성공 응답 TPS | p95 응답시간 | 실패 |
|---:|---:|---:|---:|---:|---:|
| 100 | 1,000 | 100.01 | 100.06 | 19.5 ms | 0 |
| 500 | 5,000 | 499.90 | 499.11 | 291.2 ms | 0 |
