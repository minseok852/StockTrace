# StockTrace Android 설계 초안

[전체 앱 프로토타입](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/?node-id=87-874)

## 화면과 상태

시안의 최상위 탭은 홈, 공시, 기업 검색, 관심 종목, 마이다. StockTraceApp에 테마와 Scaffold를 두고 탭별 탐색 위치를 복원한다. 기업 상세와 공시 상세는 ID를 받아 현재 탭의 스택에 쌓는다. 뒤로 가면 이전 검색어, 필터와 스크롤 위치를 복원한다.

| 목적지 (대표 Figma 노드) | Compose 구성 및 사용자 동작 | 데이터 |
|---|---|---|
| Home (87:875), Rankings (103:1021) | 홈의 검색창 → 기업 검색. 지표 아래 급상승·급하락·거래량순·많이 본 종목 선택. 전체 보기에 선택 기준 전달. 행 → 기업 상세, 하트 → 관심 변경, 최근 공시 → 공시 상세 | 지표, 순위, 최근 공시. 오프라인이면 저장 시각과 마지막 성공 결과 표시 |
| Search (103:1322, 103:1403) | 빈 입력은 추적 기업, 입력 후에는 기업명·종목코드 결과. 행과 하트는 독립 터치 영역. 새 입력 시 이전 검색 결과가 새 목록을 덮지 않게 취소 | 검색어, 목록, 결과 없음, 연결 끊김 |
| Company(code) (87:1080, 106:1619) | 헤더, 관심 하트, 기준 시각, 현재가·등락·누적 거래량, 장중 차트, 임원 거래 공시. 공시 행 → 상세 | 정상·지연·미수신·장 마감. 미수신 가격은 비워 두고 기업 정보는 표시 |
| Disclosures (103:1688, 103:2309) | 접수일 기준 7·30·90일과 전체·수량 증가·감소. 요약 그래프 선택과 목록 필터를 동기화. 변경 시 첫 페이지부터 조회 | 첫 로딩·응답 지연·실패·빈 결과. 추가 조회 중·실패는 기존 행 아래에 표시. 마지막 페이지에서는 추가 요청 종료 |
| Disclosure(id) (87:1156, 106:1975) | 거래 단가와 비교 시세, 직전·이번 보유량, 변동일·접수일·작성 기준일, 소유비율, DART 원문 열기 | 보고 수량과 거래 수량을 별도 표시. 비교할 수 없는 값은 시안의 안내로 대체 |
| Watchlist (103:2679) | 관심 행 → 기업 상세, 해제 → 목록 갱신. 빈 목록에서 종목 찾아보기 → 기업 검색 | 계정별 목록과 호가 기준 시각 |
| My, Info(kind) (103:2883, 103:2929, 105:1619) | 마이에서 Google 로그인·로그아웃. 서비스 소개·FAQ·데이터 출처·이용약관·개인정보처리방침·오픈소스 라이선스를 열고 뒤로 가면 마이로 복귀 | 계정 상태·프로필은 Firebase Auth에서 읽고, 안내 본문은 앱에 포함한다. 이용약관과 개인정보처리방침은 시연용 시안이다. |

마이에서 로그인하면 Firebase 사용자 이름과 이메일을 표시한다. 이름이 비어 있으면 ‘내 계정’을 표시하고, 이메일이 없으면 해당 줄을 생략한다. 프로필 사진은 Firebase 사용자의 `photoUrl`에서 읽는다. 비회원이거나 사진이 없을 때, 사진을 불러오는 중이거나 불러오지 못했을 때는 앱에 포함된 기본 이미지를 표시한다. [로그인 전 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/?node-id=103-2883) · [로그인 후 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/?node-id=103-2929)

### Compose 구현 경계

각 Route는 ViewModel의 StateFlow를 collectAsStateWithLifecycle로 구독한다. Screen은 UiState와 콜백만 받아 Preview에서 시안의 상태별 데이터를 주입한다. StockRow, FavoriteButton, QuoteHeader, DisclosureRow, PeriodSelector를 화면 간 공유한다. 네트워크·디스크 접근은 Repository에서 처리한다. 검색어·기간·정렬은 SavedStateHandle에 보존한다. 순위와 공시 첫 화면의 리스트는 LazyColumn으로 구성하고 시스템 바 여백은 WindowInsets를 따른다.

관심 상태는 계정별 단일 Repository에서 발행해 홈·검색·상세·관심 탭을 함께 갱신한다. 비로그인 하트 선택 시 대상 code를 보관하고 Google 계정 선택을 연다. 성공하면 해당 종목 등록을 한 번 완료하고, 취소하면 원래 화면으로 복귀한다. 계정 전환 시 이전 계정의 목록과 미완료 요청을 분리한다.

## API 명세 초안

앱 전용 서버의 기본 경로는 /api/v1/. JSON 필드명은 camelCase. 종목코드는 선행 0을 보존하는 문자열, 날짜는 YYYY-MM-DD, 시각은 오프셋 포함 ISO 8601이다. 아래 표의 계정 세션과 관심 종목 REST 경로는 초기 설계 제안이다. 구현된 앱은 Firebase Auth로 로그인하고 Firestore의 계정별 관심 문서를 읽고 쓴다. [화면별 API와 구현 계약](./api/api-design.md)

| 메서드와 경로 | 요청 | 성공 응답 |
|---|---|---|
| GET /api/v1/market-indicators | 없음 | 200 items[{key,label,value,unit,change,changePct,asOf}] (KOSPI·KOSDAQ·원/달러) |
| GET /api/v1/stocks/rankings | sort=GAINERS/LOSERS/VOLUME/MOST_VIEWED/MOST_FAVORITED, limit, cursor? | 200 {items,asOf,nextCursor}. 조회순 항목의 viewerCount는 최근 7일간 종목 상세를 연 로그인 계정 수다. 관심 등록순은 favoriteCount를 사용한다. |
| POST /api/v1/stocks/{stockCode}/views | 종목 상세 진입 시 Firebase ID 토큰을 Bearer로 전송. 요청 본문 없음 | 성공 204. 인증 누락·무효 토큰·익명 계정은 401. |
| GET /api/v1/stocks | q?, cursor? | 200 {items:[{stock,quote}],nextCursor}. q 생략 시 추적 기업 |
| GET /api/v1/stocks/{code} | 종목코드 | 200 {stock,quote,intraday:[{at,price}]} |
| GET /api/v1/disclosures | code?, days=7/30/90, direction=all/increase/decrease, cursor?, limit | 200 {items:[summary],counts:{total,increase,decrease,unchanged,unknown},asOf,nextCursor} |
| GET /api/v1/disclosures/{id} | 보고 항목 ID | 200 {summary,role,shareClass,tradeType,tradeQty,unitPrice,previousQty,currentQty,changePct,ownershipPct,changeDate,reportDate,comparisonQuote,sourceUrl} |
| POST /api/v1/sessions/google | {idToken} | 200 {accessToken,expiresAt,user:{id,name,email}}. 서버가 Google 토큰의 서명·발급자·대상·만료 검증 |
| GET /api/v1/me | 세션 | 200 {id,name,email} |
| DELETE /api/v1/sessions/current | 세션 | 204, 세션 폐기 |
| GET /api/v1/me/favorites | 세션 | 200 {items:[{stock,quote}]} |
| PUT 또는 DELETE /api/v1/me/favorites/{code} | 세션, 종목코드 | 204. 동일 상태 재요청도 성공 |

stock = {code,name,market}. quote = {status,asOf,price,change,changePct,volume}. status는 live/delayed/unavailable/closed. 미수신 수치와 시각은 null 허용. summary = {id,stock,reporter,role,filedDate,deltaQty,direction}. reporter가 미확인일 수 있다. detail의 comparisonQuote는 기준 시각을 포함하며 미확보 시 null. 예시 시세를 사용한 빌드에서는 예시임을 명시한다.

공시 기본값은 30일·전체. counts는 기간·기업 조건을 적용한 뒤 방향 필터 적용 전에 계산한다. 비교 불가 항목도 전체에 포함한다. Asia/Seoul 접수일 내림차순, 같은 날은 id 내림차순. cursor는 동일 조건과 기준 시점에만 유효하며 마지막 페이지는 null. 페이지 재시도는 같은 cursor를 사용한다. 홈은 작은 limit로 같은 API를 재사용한다.

실패 본문은 {error:{code,message}}. 400은 잘못된 필터·커서, 401은 세션 만료, 404는 없는 기업·공시, 503은 일시적 조회 실패다. 빈 검색·공시 목록은 200과 빈 배열을 반환한다. 연결 자체가 끊긴 경우는 앱에서 판별한다.

## 논리 ERD

~~~mermaid
erDiagram
    STOCK ||--o{ QUOTE_POINT : has
    STOCK ||--o{ DISCLOSURE : concerns
    REPORTER o|--o{ DISCLOSURE : files
    DISCLOSURE o|--o{ DISCLOSURE : precedes
    ACCOUNT ||--o{ FAVORITE : saves
    STOCK ||--o{ FAVORITE : appears_in
    ACCOUNT ||--o{ SESSION : owns
    STOCK ||--o{ STOCK_VIEW : receives
    ACCOUNT ||--o{ STOCK_VIEW : records
    INDICATOR ||--o{ INDICATOR_POINT : has
~~~

| 엔티티 | 키와 주요 속성 |
|---|---|
| STOCK | code PK, name, market, tracked |
| QUOTE_POINT | (code FK, at) PK, price, prevClose, cumulativeVolume, marketState. 현재가는 최신 유효 관측값, 차트는 거래일 내 시계열 |
| INDICATOR / INDICATOR_POINT | key PK, label, unit / (key FK, at) PK, value, previousClose |
| REPORTER | id PK, sourceIdentity. 동명이인 비교를 피하도록 출처에서 식별 가능한 보고자만 연결 |
| DISCLOSURE | id PK, receiptNo, itemNo, UNIQUE(receiptNo,itemNo), code FK, reporterId FK nullable, previousId 자기참조 FK nullable, role, shareClass, currentQty, tradeQty, tradeType, unitPrice, ownershipPct, changeDate, filedDate, reportDate, sourceUrl |
| ACCOUNT / SESSION | id PK, googleSubject UNIQUE, name, email / tokenHash PK, accountId FK, expiresAt |
| FAVORITE | (accountId FK, code FK) PK, createdAt |
| STOCK_VIEW (논리 모델) | 계정과 종목의 조합별 마지막 상세 조회 시각. 재방문하면 시각을 갱신한다. 저장 구조는 [DB 모델](database/db-model-draft.md)을 따른다. |

공시의 직전 보고는 동일 기업·보고자·주식 종류의 비교 가능한 보고에서 선택한다. deltaQty = 이번 보유량 − 직전 보유량. 직전 수량이 0이면 변화율은 null, 두 수량이 같으면 증감은 0이다. 한쪽 수량이나 보고자 식별이 누락되면 증감과 변화율은 null이다. 거래 단가 비교는 관측가와 공시 단가의 차이를 쓰고 양쪽 가격 및 관측 시각을 함께 보여준다.

## 구현 전 결정할 사항

- 운영 시세 공급원, 갱신 주기, 지연 판정 시간. 캐시 시각과 시장 데이터의 관측 시각은 분리한다.
- 정정 공시와 복수 거래 행의 직전 보고 연결 기준. 원문 구조를 확인한 뒤 수량 비교와 건수 집계 단위를 확정한다.
