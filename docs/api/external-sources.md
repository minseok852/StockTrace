# StockTrace 외부 데이터·API 출처

2026-11-27 기준. 앱의 ‘데이터 출처’ 화면과 기말 보고서에서 원자료 발행기관과 실제 사용한 가공 자료의 작성자를 함께 표기하기 위한 목록이다.

## 국회의원 보유 주식에 사용한 자료

개인 신고의 연말 평가에는 금융위원회 `getStockPriceInfo_V2`의 거래일별 국내 KOSPI·KOSDAQ·KONEX `clpr`를 사용한다. 2025년 공개분의 2024-12-30 시세 2,866개, 2026년 공개분의 2025-12-30 시세 2,903개를 전 페이지에서 확인했다. 두 해 12월 31일 당일 조회는 각각 0건이었다. 기준일 이전의 해당 거래일에 종목 이름·단축코드·ISIN을 확인한 국내 보유행만 평가한다. 해외 종목과 통화 미확인 자료는 평가 대상 밖이다. 로컬에서 `python tools/collect_assembly_master.py <폴더> <공개연도> --prices`로 수집하고, 기존 `assembly_roster_sources.py` 실행에 `--closing-prices-dir <폴더>`를 추가해 검증한 시세를 연도별 스냅샷에 넣는다. [금융위원회 주식시세정보](https://www.data.go.kr/data/15094808/openapi.do)

2026-12-02 국회도서관 입법자료포털의 공식 PDF에서 양년 정기공개 의원 신고자 299명·287명과 상장주식 명세를 직접 추출했다. 권리 명세는 신고자·명의 관계별로 가공 CSV 501행과 대조했다. 종목명 연결에는 재산 기준일 직전 거래일의 금융위원회 주식시세정보를, 의원 식별에는 열린국회 의원 이력을 사용했다. 공개 당시 정당은 당일 근거로 확인한 범위만 연결했다. [2025년 공식 공개목록](https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=168626&fileNum=3) · [2026년 공식 공개목록](https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3) · [대조 결과와 재현 방법](./assembly-data-check.md)

| 공개 연도 | 원자료 | StockTrace가 실제로 읽은 자료 | 로컬 산출물 |
|---|---|---|---|
| 2025 | 국회공직자윤리위원회, 2025-03-27 공개, 2024-12-31 기준. [국회공보 제2025-51호](https://www.assembly.go.kr/portal/cnts/cntsCont/dataA.do?cntsDivCd=NAMGZN&menuNo=601019&pdfClsCd=CPR&pdfId=379578) | 정보공개센터가 국회공보를 정리한 Google Sheets의 `상세` 탭. [저장소 opengirok/congress_asset_disclosure](https://github.com/opengirok/congress_asset_disclosure) · [사용한 시트](https://docs.google.com/spreadsheets/d/182m4MFFj4Ho2cICo3PGy8RyxHZ3vwNklyo5yM4M5M4Q/edit#gid=1164580719) | 상장주식 신고 254행. [2025년 CSV](../assembly-data/2025-listed-stock-rows.csv) |
| 2026 | 국회공직자윤리위원회, 2026-03-26 공개, 2025-12-31 기준. [국회공보 제2026-54호](https://www.assembly.go.kr/portal/cnts/cntsCont/dataA.do?cntsDivCd=NAMGZN&menuNo=601019&pdfClsCd=CPR&pdfId=379837) | GitHub 사용자 `yongkyu4803`가 국회공보를 파싱한 `data/source/재산공개_파싱.csv`. [저장소 yongkyu4803/NA_AssetReview](https://github.com/yongkyu4803/NA_AssetReview) · [사용한 커밋의 CSV](https://github.com/yongkyu4803/NA_AssetReview/blob/52f081965bbf0e96ea076661c84c6ef7e720b976/data/source/재산공개_파싱.csv) | 상장주식 신고 247행. [2026년 CSV](../assembly-data/2026-listed-stock-rows.csv) |

**보고서용 표기 문구**

> 국회의원 보유 주식의 원자료는 국회공직자윤리위원회의 2025년·2026년 정기 재산공개다. StockTrace는 2025년 공개분에 정보공개센터의 국회고위공직자 재산정보 공개 시트를, 2026년 공개분에 yongkyu4803의 NA_AssetReview CSV를 사용했다. 각 자료에서 국회의장·부의장·국회의원의 상장주식 신고 행을 추출했다.

두 CSV는 로컬 검증용으로 Git 추적에서 제외했다. 2025년 시트 안내에는 출처 표시와 비영리 이용, 2차적 저작물 작성 제한이 기재돼 있다. 2026년 CSV의 재배포 허락은 확인되지 않았다. [2025년 시트 이용 안내](https://docs.google.com/spreadsheets/d/182m4MFFj4Ho2cICo3PGy8RyxHZ3vwNklyo5yM4M5M4Q/edit#gid=438404318) · [표본 대조와 검증 범위](./assembly-data-check.md)

## 기업 공시·시세·환율에 사용하는 외부 서비스

기업 상세 7일 차트의 휴장 판정은 한국 시간의 토·일요일과 `backend/src/main/resources/krx-weekday-closures.txt`의 평일 휴장일을 사용한다. 파일에는 2025~2026년 휴장일과 2027년 예정일을 기록했다. 임시 휴장 공지와 다음 연도 일정이 나오면 이 파일을 갱신한다. 종가는 별도로 금융위원회 수신값을 사용한다. [한국거래소 휴장일](https://open.krx.co.kr/contents/MKD/01/0110/01100305/MKD01100305.jsp) · [2025년 일정 대조](https://alltimehigh.co.kr/kr-market-holiday-calendar/) · [2026년 일정 대조](https://atsview.com/calendar/2026) · [2027년 예정일 대조](https://exchanges.com/ko/stocks/korea-exchange)

| 제공기관과 자료 | 용도 | 현재 상태 |
|---|---|---|
| 금융감독원 OpenDART · [공시서류 원본](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019003) | 임원·주요주주의 거래 사유, 수량, 주당 단가 | 공시 표본 10건의 대표 행 14개 대조. [검증 기록](./공시-단가-검증.md) |
| 금융감독원 OpenDART · [고유번호](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019018) · [공시검색](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019001) · [임원·주요주주 소유보고](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS004&apiId=2019022) | 발행사와 종목 연결, D002 접수 목록과 보고 수량 수집 | 수집 설계에 반영. 시장 전체 집계 검증 예정 |
| 금융위원회 · [KRX상장종목정보](https://www.data.go.kr/data/15094775/openapi.do) · [주식시세정보](https://www.data.go.kr/data/15094808/openapi.do) · [지수시세정보](https://www.data.go.kr/data/15094807/openapi.do) | 국내 종목 검색, 최근 30일 종가 차트, 거래량·등락률 순위, 코스피·코스닥 지수 | 시장 지표는 2026-11-26 인증 응답의 `idxNm` 코스피·코스닥, `clpr`, `vs`, `fltRt`, `basDt`를 로컬 HTTP 응답과 대조했다. 코스피 4711.21(+0.29%), 코스닥 655.71(+0.78%)이었다. |
| 한국수출입은행 · [현재환율 API](https://www.data.go.kr/data/3068846/openapi.do) | 홈의 원/달러 매매기준율과 직전 고시일 대비 차이 | 인증 응답의 USD 매매기준율은 2026-11-26 1,343.9원, 11-27 1,342.7원이었다. 로컬 HTTP 응답의 기준일 11-27 및 차액 -1.2원과 대조했다. 11-28·29 휴일 조회에서는 빈 배열을 확인했다. |
| 국회사무처 · [역대 국회의원 인적사항](https://www.data.go.kr/data/79931/linkedData.do) | 의원 식별과 공개 당시 정당 대조 | 연도별 명단 연결 후보 |

요청 경로, 필드 매핑과 오류 처리 기준은 [내부·외부 API 명세](./api-design.md)에 있다.

일별 `collect-stocks`는 금융위 KRX상장종목정보의 KOSPI·KOSDAQ·KONEX 목록을 읽고, 기준일 시세에만 있는 종목을 주식발행정보에서 조회한다. ISIN·단축코드·기준일·상장 기간·주식 종류를 확인하고 같은 시장의 발행법인번호로 법인명을 연결한다. 발행정보에 없는 엘브이엠씨홀딩스(900140, KYG5307W1015)는 거래소 변경상장 공시의 적용일·코드·ISIN·기명식 보통주와 당일 KOSPI 시세를 대조한다. 새 후보의 근거가 부족하면 종목코드와 ISIN을 보고하고 게시를 보류한다. [KRX상장종목정보](https://www.data.go.kr/data/15094775/openapi.do) · [주식시세정보](https://www.data.go.kr/data/15094808/openapi.do) · [주식발행정보](https://www.data.go.kr/data/15043423/openapi.do) · [거래소 변경상장 공시](https://kind.krx.co.kr/external/2018/04/25/000352/20180425000960/68155.htm)

일별 수집기로 2026-09-29에 기본 2,757개·발행정보 114개·거래소 공시 1개, 2026-11-26에 각각 2,769개·109개·1개를 게시했다. 별도로 받은 금융위 기준일별 응답과 비교한 결과 두 게시본의 코드 차집합은 비었고, 최근 30일 각각 57,326행·63,206행의 종가·등락액·등락률·거래량이 모두 일치했다. 각 날짜의 유효 상장 기간만 적용한 발행정보 중 게시 목록 밖 코드는 같은 날 금융투자협회 K-OTC 목록 127개·130개와 일치했다. K-OTC 대조는 두 날짜의 독립 검증에 사용했다. [K-OTC 일자별 시가총액 순위](https://www.k-otc.or.kr/public/invest/rankList)

종목 순위는 금융위원회 시세의 게시 스냅샷을 읽는다. 2026-09-29 기준 2,872종목의 실수집 검증본으로 거래량순 58쪽(2,872건), 상승순 17쪽(842건), 하락순 35쪽(1,740건)을 HTTP로 조회했다. 각 페이지의 순번·종목코드·가격·등락률·거래량이 스냅샷에서 별도로 계산한 결과와 일치했다. 동점이 페이지를 넘은 34곳에서도 종목코드 오름차순을 유지했다.

관심 등록순은 Firestore의 관심 문서 경로를 조회해 종목별 계정 수를 센다. 2026-11-29 Pixel 앱에서 삼성전자(`005930`)를 등록하고 앱을 강제 종료한 뒤 재실행해 해제했다. 같은 JVM 서버에서 매 단계 새 첫 페이지를 조회한 결과는 등록 전 목록에서 제외, 등록 후 1위(1명), 재실행 후 1위(1명), 해제 후 빈 목록이었다. 네 단계 모두 Firestore 직접 조회와 순위 API가 HTTP 200이었고 전체 집계가 일치했다. 복수 계정 동률과 페이지 도중 하트 수 변경은 고정 테스트 데이터로 검증했다. [Firestore runQuery](https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/runQuery)

같은 날 10:46~10:47 KST에 명세의 두 계정 검증도 수행했다. A만 삼성전자를 등록한 상태에서 Pixel 앱의 B가 같은 종목을 등록하고 해제했다. 같은 JVM 서버에 매번 커서 없이 요청한 관심 순위 첫 페이지에서 삼성전자는 계속 1위였고 `favoriteCount`는 1 → 2 → 1이었다. 세 단계 모두 순위 API와 Firestore 직접 조회가 HTTP 200을 반환했고 첫 페이지 전체가 독립 집계와 일치했다. 등록 시 서로 다른 두 계정의 문서를 확인했고, B 해제 후에는 원래 A의 문서만 남았다.

변경분 수집으로 전환한 서버에서도 같은 Pixel 등록·해제 과정을 다시 실행했다. 서버는 Firestore Listen의 `read_time`에서 조회를 재개했고, 각 단계의 새 첫 페이지가 독립적인 `runQuery` 집계(1 → 2 → 1)와 일치했다. 로컬 gRPC 대역에서 최초 문서 100개를 읽은 뒤 하트 변경이 없는 10초 구간에 첫 페이지 5,000건을 보냈다. 전송 500 TPS, 구간 내 성공 496.9 TPS, 응답시간 p50 79.72 ms·p95 130.16 ms, 전체 성공 5,000건·실패 0건이었다. 변경분 확인은 205회였고 추가 전체 조회와 변경 문서 전송은 각각 0건이었다. 대역은 응답마다 45 ms를 지연시켰다. [Firestore Listen과 재개 시각](https://github.com/googleapis/googleapis/blob/master/google/firestore/v1/firestore.proto)

### DART 정정 전후 본문 연결

2026-11-29 KST에 11월 27~29일 D002 전체 이력 98건과 유효 공시 97건을 대조했다. DART 뷰어의 본문 선택 목록(`select#family`)에서 원공시와 정정본 양쪽이 같은 두 접수번호를 가리켰다. 원공시의 설치본 상세는 예상대로 `latestReceiptNo: "20261127001233"`, 정정본 상세는 null이었다. 두 상세 모두 HTTP 200, 각자 원문 주소와 11월 27일 472주 변동 한 행을 반환했다. 같은 날 무관한 접수번호 `20261127002011`은 HTTP 200, 연결 null, 거래 12행이었다. 조회 시에는 서버 수집본을 재사용한다. 다중 정정과 모호성·순환은 합성 테스트로 확인했다. [원공시](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261127000031) · [정정본](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261127001233) · [OpenDART 공시검색](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019001)

### 종류주식의 공시 발행사 검증

2026-11-26 금융위 KRX상장종목정보의 삼성전자(005930, KR7005930003)와 주식발행정보의 삼성전자우(005935, KR7005931001)는 법인등록번호 `1301110006246`이 같다. 2026-11-29 DART 기업개황 응답에서도 같은 `jurir_no`, `stock_code=005930`, `corp_code=00126380`을 확인했다. 수집기는 금융위에서 검증된 종목 중 법인등록번호가 같고 DART 고유번호 파일의 직접 연결이 한 법인으로 일치할 때만 연결을 확장한다. 기업개황 대조 표본은 삼성전자 한 곳이다. [KRX상장종목정보](https://www.data.go.kr/data/15094775/openapi.do) · [주식발행정보](https://www.data.go.kr/data/15043423/openapi.do) · [DART 고유번호](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019018) · [기업개황](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019002)

### 공시 거래 단가의 주당 기준

주식발행정보 기본조회 `getItemBasiInfo_V3`에서 날짜·ISIN을 지정해 단축코드, 보통주 분류(0101), 상장 기간, 원 단위 액면가, 발행주식수를 확인한다. 휴일도 별도로 조회한다. 같은 값이 양 끝에만 있는 경우나 주식 수 변경의 사유를 알 수 없는 경우까지 연속 구간으로 인정하지 않는다. 기본 표본은 2026-11-18~26 삼성전자와 에이엘로봇의 18개 일별 관측이다. [금융위원회 주식발행정보](https://www.data.go.kr/data/15043423/openapi.do) · [금융위원회 주식시세정보](https://www.data.go.kr/data/15094808/openapi.do)

디코딩된 `DATA_GO_KR_SERVICE_KEY`를 프로세스 환경에 설정한 뒤 아래 명령으로 날짜·주권을 선택해 별도 파일을 만들 수 있다. 요청 수는 달력 일수 × ISIN 수다. 지정 범위의 수집이 끝나면 출력 파일을 교체한다. 공시 상세 조회에서는 공급처를 호출하지 않는다.

```sh
python tools/collect-disclosure-basis.py basis.tsv 2026-11-18 2026-11-26 KR7471800003 KR7005930003
```

에이엘로봇 보통주는 액면가 500원, 발행주식수가 11월 24일 12,065,688주에서 25일 12,077,688주로 바뀌었다. 공시 변동일 25일의 매도 단가 12,233원과 26일의 12,623원을 26일 종가 9,160원과 비교하면 각각 −3,073원(−25.12%), −3,463원(−27.43%)이다. 설치본 응답에서 두 값과 변경일 이전 매도 두 행의 미확정 상태를 확인했다. 삼성전자 7월 30일 단가는 11월 관측 구간 밖이어서 11월 26일 종가 171,300원만 연결했다. 종류주식의 회차·비상장 주권·무액면주 및 기업행위별 소급 조정계수는 검증 범위 밖이다. [에이엘로봇 원문](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261125000655) · [삼성전자 원문](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260731000755)

정규 `collect-stocks`는 게시 기준일의 발행정보를 종가와 함께 누적한다. 발행정보가 목록 식별에 필수인 경우는 기존 수집 검증을 따르고, 가격 비교에만 필요한 조회가 실패하면 종가는 게시하되 당일 관측을 추가하지 않는다. 수동 TSV는 같은 단위의 기간을 보강할 수 있다. 스냅샷과 중복 날짜에 수치가 충돌하는 수동 구간은 사용하지 않는다.

흥국에프엔비(189980, KR7189980006)의 2026-11-23·24 상장종목·종가·발행정보를 금융위 API에서 각각 조회해 수집기에 재생했다. 보통주 액면가 100원과 발행주식수 40,137,827주가 이틀 모두 같았다. 설치본에서 11월 23일 공시 단가 1,022원과 24일 종가 1,031원의 차이는 예상대로 9원(0.88%)이었다. 두 종가는 유지하고 발행정보만 24일부터 수집한 경우 동일 행은 `BASIS_UNVERIFIED`였다. 이 재생은 한 주권의 두 날짜 검증이다. [DART 원문](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261124000185) · [주식발행정보](https://www.data.go.kr/data/15043423/openapi.do)

조회순은 서버가 기록한 상세 진입을 집계한다. Firebase Admin SDK로 ID 토큰의 프로젝트, 서명, 유효기간을 확인하고 로그인 제공자가 anonymous인 계정을 제외한다. [Firebase ID 토큰 검증](https://firebase.google.com/docs/auth/admin/verify-id-tokens)

## Android 회사 로고

홈과 전체 순위, 종목 상세는 토스 정적 PNG를 종목코드로 조회한다. 기존 삼성전자·SK하이닉스·현대차 에셋을 유지했다. 2026-11-30 로컬 서버의 순위에서 아래 8종의 코드와 이미지를 대조하고 HTTP 200과 PNG 디코딩을 확인해 시연 APK에 포함했다.

| 확인 화면 | 번들 원본 |
|---|---|
| 임원 매수 | [HD현대중공업 329180](https://static.toss.im/png-icons/securities/icn-sec-fill-329180.png), [SIMPAC 009160](https://static.toss.im/png-icons/securities/icn-sec-fill-009160.png) |
| 임원 매도 | [지니언스 263860](https://static.toss.im/png-icons/securities/icn-sec-fill-263860.png), [티에프이 425420](https://static.toss.im/png-icons/securities/icn-sec-fill-425420.png) |
| 거래량 | [아주IB투자 027360](https://static.toss.im/png-icons/securities/icn-sec-fill-027360.png), [깨끗한나라 004540](https://static.toss.im/png-icons/securities/icn-sec-fill-004540.png), [애드바이오텍 179530](https://static.toss.im/png-icons/securities/icn-sec-fill-179530.png), [센서뷰 321370](https://static.toss.im/png-icons/securities/icn-sec-fill-321370.png) |

나머지 종목은 같은 주소 형식에 해당 종목코드만 넣어 비동기로 읽고 Coil의 메모리·디스크 캐시를 재사용한다. 미제공 응답(403·404)은 프로세스에서 최대 512개까지 1시간 기억한다. 삼성전자우(005935)와 999999는 확인 시 HTTP 403을 반환했고, 삼성전자우 상세에서 종목명 앞 두 글자를 확인했다.

### 공시 접수일 전후의 종가

기업 상세 차트는 거래 변동일과 별도로 DART의 접수일을 표시한다. 일별 스냅샷이 시작되기 전의 종가는 같은 금융위원회 주식시세정보의 `getStockPriceInfo_V2`에서 ISIN과 기간으로 조회하고 종목코드·ISIN·거래일을 대조한다. 현대차 2026-11-16 접수 공시의 11월 13일·16일·17일 종가는 각각 269,500원·265,500원·259,000원으로 원응답과 일치했다. [금융위원회 주식시세정보](https://www.data.go.kr/data/15094808/openapi.do)

## 마이의 데이터 출처 안내

마이 → 데이터 출처에서 보여 주는 설명은 APK에 포함한다. 임원·주요주주 거래의 주당 단가와 수량은 OpenDART 공시 원문에 기재된 값이다. 종목 종가는 금융위원회 주식시세정보의 해당 거래일 값이다. 공시 접수일은 금융감독원이 보고서를 받은 날짜이므로 개별 거래일과 다를 수 있다. 코스피·코스닥은 금융위원회 일별 지수, 원/달러는 한국수출입은행 매매기준율이다. 각 공급처의 원본 링크와 표본 검증 범위는 위 ‘기업 공시·시세·환율에 사용하는 외부 서비스’ 표에 있다.

보유량 증감과 순위는 StockTrace의 계산 결과다. 보유량 증감은 직전 보고와 비교할 수 있을 때 표시한다. 거래량·등락률 순위는 일별 시세로 계산하고, 관심 등록순은 해당 종목을 관심 목록에 등록한 계정 수로 집계한다. 안내 열람 시 외부 공급처를 호출하지 않는다. [Figma 데이터 출처 화면](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/?node-id=105-1756)

## Android 기본 프로필 이미지

마이의 기본 프로필 이미지 `my_profile_avatar.png`는 StockTrace Figma 로그인 전 화면의 기본 프로필 레이어에서 직접 내보냈다. 로그인 후 계정 사진의 출처는 Firebase 사용자의 `photoUrl`이며, 사진이 없거나 로딩 중이거나 요청이 실패하면 같은 기본 이미지를 사용한다. [기본 프로필 원본 레이어](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/?node-id=103-2893)

## Android Google 로그인 버튼

비회원 하트 시트와 마이 로그인은 같은 Light 버튼을 사용한다. Google의 Android용 여백은 왼쪽 12dp, 로고와 문구 사이 10dp, 오른쪽 12dp다. 흰색 배경에 1dp 안쪽 테두리(`#747775`)와 Google Sans Medium 14sp/20sp 문구(`#1F1F1F`)를 사용한다. 기본 버튼 높이는 40dp이며 터치 영역은 최소 48dp다. [Google 로그인 브랜딩 가이드](https://developers.google.com/identity/branding-guidelines)

- **Google G**. 공식 번들의 `Android + Web/PNG @4x/Light/Theme=Light, Show text=Yes, Shape=Pill, Platform=Android+Web@4x.png`(720×160px)에서 로고 영역 (48, 40)–(128, 120)을 추출했다. 원본 픽셀을 유지한 80×80px 이미지를 xxxhdpi 리소스로 포함해 20dp로 표시한다. 로고는 Google의 브랜드 자산이며 앱에서 Google 인증을 시작하는 버튼에 브랜딩 가이드에 따라 사용한다. [공식 Android 원본 ZIP](https://developers.google.com/static/identity/images/signin-assets.zip) · [Google 브랜드 사용 지침](https://about.google/brand-resource-center/guidance/)
- **Google Sans Medium**. Google Fonts에서 제공하는 500 굵기의 정적 TTF(`GoogleSans-Medium`)를 그대로 포함했다. 이 파일에 없는 한글 글리프는 Android의 한글 대체 글꼴로 표시한다. Google Sans Project Authors의 SIL Open Font License 1.1 전문과 상표 고지를 APK의 `assets/licenses/`에 동봉했다. [공식 배포 색인](https://fonts.googleapis.com/css2?family=Google+Sans:wght@500) · [사용한 TTF 원본](https://fonts.gstatic.com/s/googlesans/v76/4Ua_rENHsxJlGDuGo1OIlJfC6l_24rlCK1Yo_Iqcsih3SAyH6cAwhX9RFD48TE63OOYKtrw2IKli.ttf) · [OFL 원문](https://github.com/google/fonts/blob/main/ofl/googlesans/OFL.txt) · [상표 고지](https://github.com/google/fonts/blob/main/ofl/googlesans/TRADEMARKS.md)

## Android 릴리스의 라이선스 표

마이의 표는 `releaseRuntimeClasspath` 루트가 직접 선택한 라이브러리 12개와 패키징한 글꼴 2개를 안내한다. Kotlin 표준 라이브러리는 Android 플러그인이 직접 추가한다. Compose와 Firebase BOM은 버전 제약을 제공하는 플랫폼이며, 테스트 의존성은 별도 구성에서 해석한다. JVM 회귀 테스트가 Gradle의 실제 루트 모듈·버전을 표와 대조한다.

| 배포 모듈 | 원문과 확인 범위 |
|---|---|
| Activity Compose 1.13.0, Material 3 1.4.0, Core KTX 1.19.1, Lifecycle Runtime Compose 2.11.0, Credentials 및 Credentials Play Services Auth 각 1.6.0 | 여섯 Android AAR의 `META-INF/androidx/**/LICENSE.txt` 바이트가 같아 Apache 전문을 공유한다. [Google Maven](https://maven.google.com/web/index.html) |
| Coil Compose 2.7.0 | POM의 Apache 선언과 Coil Contributors의 저작권이 들어간 [2.7.0 LICENSE.txt](https://github.com/coil-kt/coil/blob/2.7.0/LICENSE.txt)를 사용한다. |
| Gson 2.11.0 | 릴리스의 [LICENSE](https://github.com/google/gson/blob/gson-parent-2.11.0/LICENSE), [README 저작권](https://github.com/google/gson/tree/gson-parent-2.11.0#license), 같은 버전 소스 JAR의 저작권 고지를 포함한다. |
| Cloud Firestore 26.0.1 | [배포 POM](https://dl.google.com/dl/android/maven2/com/google/firebase/firebase-firestore/26.0.1/firebase-firestore-26.0.1.pom)이 지정한 Apache 전문과 소스 JAR의 저작권 고지를 포함한다. 이 AAR의 `third_party_licenses.txt`는 0바이트다. |
| Firebase Authentication 24.0.1 및 Google ID 1.1.1 | 두 배포 POM이 지정한 Android SDK 약관 영문(2026-04-28)과 각 AAR의 서로 다른 `third_party_licenses.txt` 전문을 별도로 동봉한다. [Auth POM](https://dl.google.com/dl/android/maven2/com/google/firebase/firebase-auth/24.0.1/firebase-auth-24.0.1.pom) · [Google ID POM](https://dl.google.com/dl/android/maven2/com/google/android/libraries/identity/googleid/googleid/1.1.1/googleid-1.1.1.pom) · [약관 원문](https://developer.android.com/studio/terms.html?hl=en) |
| Kotlin Standard Library 2.2.10 | Apache 전문, JetBrains의 저작권, 공통·JVM 표준 라이브러리에 적용되는 GWT·ThreeTenBP·Guava·Boost 저작권 및 고지를 담았다. [2.2.10 라이선스 및 적용 경로](https://github.com/JetBrains/kotlin/tree/v2.2.10/license) |

## 홈 헤더 로고

홈 헤더의 `stocktrace_home_logo.xml`은 승인된 Figma SVG의 두 경로를 담은 Android 벡터다. 195 × 41dp 뷰포트에서 심볼의 청록색(#126457)과 투명한 부분, 워드마크의 글자 윤곽과 색(#191F28)을 원본과 대조했다. [Figma 로고 원본](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=375-942)
