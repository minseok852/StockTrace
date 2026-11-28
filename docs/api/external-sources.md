# StockTrace 외부 데이터·API 출처

2026-11-27 기준. 앱의 ‘데이터 출처’ 화면과 기말 보고서에서 원자료 발행기관과 실제 사용한 가공 자료의 작성자를 함께 표기하기 위한 목록이다.

## 국회의원 보유 주식에 사용한 자료

| 공개 연도 | 원자료 | StockTrace가 실제로 읽은 자료 | 로컬 산출물 |
|---|---|---|---|
| 2025 | 국회공직자윤리위원회, 2025-03-27 공개, 2024-12-31 기준. [국회공보 제2025-51호](https://www.assembly.go.kr/portal/cnts/cntsCont/dataA.do?cntsDivCd=NAMGZN&menuNo=601019&pdfClsCd=CPR&pdfId=379578) | 정보공개센터가 국회공보를 정리한 Google Sheets의 `상세` 탭. [저장소 opengirok/congress_asset_disclosure](https://github.com/opengirok/congress_asset_disclosure) · [사용한 시트](https://docs.google.com/spreadsheets/d/182m4MFFj4Ho2cICo3PGy8RyxHZ3vwNklyo5yM4M5M4Q/edit#gid=1164580719) | 상장주식 신고 254행. [2025년 CSV](../assembly-data/2025-listed-stock-rows.csv) |
| 2026 | 국회공직자윤리위원회, 2026-03-26 공개, 2025-12-31 기준. [국회공보 제2026-54호](https://www.assembly.go.kr/portal/cnts/cntsCont/dataA.do?cntsDivCd=NAMGZN&menuNo=601019&pdfClsCd=CPR&pdfId=379837) | GitHub 사용자 `yongkyu4803`가 국회공보를 파싱한 `data/source/재산공개_파싱.csv`. [저장소 yongkyu4803/NA_AssetReview](https://github.com/yongkyu4803/NA_AssetReview) · [사용한 커밋의 CSV](https://github.com/yongkyu4803/NA_AssetReview/blob/52f081965bbf0e96ea076661c84c6ef7e720b976/data/source/재산공개_파싱.csv) | 상장주식 신고 247행. [2026년 CSV](../assembly-data/2026-listed-stock-rows.csv) |

**보고서용 표기 문구**

> 국회의원 보유 주식의 원자료는 국회공직자윤리위원회의 2025년·2026년 정기 재산공개다. StockTrace는 2025년 공개분에 정보공개센터의 국회고위공직자 재산정보 공개 시트를, 2026년 공개분에 yongkyu4803의 NA_AssetReview CSV를 사용했다. 각 자료에서 국회의장·부의장·국회의원의 상장주식 신고 행을 추출했다.

두 CSV는 로컬 검증용으로 Git 추적에서 제외했다. 2025년 시트 안내에는 출처 표시와 비영리 이용, 2차적 저작물 작성 제한이 기재돼 있다. 2026년 CSV의 재배포 허락은 확인되지 않았다. [2025년 시트 이용 안내](https://docs.google.com/spreadsheets/d/182m4MFFj4Ho2cICo3PGy8RyxHZ3vwNklyo5yM4M5M4Q/edit#gid=438404318) · [표본 대조와 검증 범위](./assembly-data-check.md)

## 기업 공시·시세·환율에 사용하는 외부 서비스

| 제공기관과 자료 | 용도 | 현재 상태 |
|---|---|---|
| 금융감독원 OpenDART · [공시서류 원본](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019003) | 임원·주요주주의 거래 사유, 수량, 주당 단가 | 공시 표본 10건의 대표 행 14개 대조. [검증 기록](./공시-단가-검증.md) |
| 금융감독원 OpenDART · [고유번호](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019018) · [공시검색](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019001) · [임원·주요주주 소유보고](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS004&apiId=2019022) | 발행사와 종목 연결, D002 접수 목록과 보고 수량 수집 | 수집 설계에 반영. 시장 전체 집계 검증 예정 |
| 금융위원회 · [KRX상장종목정보](https://www.data.go.kr/data/15094775/openapi.do) · [주식시세정보](https://www.data.go.kr/data/15094808/openapi.do) · [지수시세정보](https://www.data.go.kr/data/15094807/openapi.do) | 국내 종목 검색, 최근 30일 종가 차트, 거래량·등락률 순위, 코스피·코스닥 지수 | 선정 완료, 인증 응답 검증 예정 |
| 한국수출입은행 · [현재환율 API](https://www.data.go.kr/data/3068846/openapi.do) | 홈의 원/달러 매매기준율과 직전 고시일 대비 차이 | 선정 완료, 인증 응답 검증 예정 |
| 국회사무처 · [역대 국회의원 인적사항](https://www.data.go.kr/data/79931/linkedData.do) | 의원 식별과 공개 당시 정당 대조 | 연도별 명단 연결 후보 |

요청 경로, 필드 매핑과 오류 처리 기준은 [내부·외부 API 명세](./api-design.md)에 있다.

종목 수집기는 금융위원회 KRX상장종목정보와 주식시세정보의 V2 JSON 응답을 읽는다. 공급처 대역으로 기준일 선택, 페이지 끝까지 읽기, 정확한 단축코드 선택, 실패 시 이전 게시본 보존을 검증했다. 2026-09-29 인증 응답에서 상장종목정보 2,757개(KOSPI 830, KOSDAQ 1,820, KONEX 107)의 단축코드·ISIN과 당일 종가·등락액·등락률·거래량을 전수 대조했다. 같은 날 시세 2,872개 중 상장종목정보에 없는 코드가 115개였다. 이 범위에는 우선주가 포함되며, 전체 상장 주식 커버리지는 추가 대조 중이다. 2026-11-29 한국 날짜로 실행한 실제 상세·차트에서 삼성전자와 덴티스는 각각 19개 거래일의 공급처 종가와 일치했다. [KRX상장종목정보](https://www.data.go.kr/data/15094775/openapi.do) · [주식시세정보](https://www.data.go.kr/data/15094808/openapi.do)

9월 29일 검증용 목록은 2,872종목이다. 추가 115종목 중 114개는 금융위 주식발행정보에서 기준일·ISIN·단축코드·상장 기간과 발행법인번호를 대조했고, 발행법인번호로 기본 목록의 시장을 확인했다. 외국주권 엘브이엠씨홀딩스(900140, KYG5307W1015)는 당일 KOSPI 시세와 거래소 공시의 발행사·회사코드·발행주식수로 확인했다. 같은 날짜의 발행정보에서 상장 기간만 적용했을 때 두 목록에 없는 127개 단축코드는 금융투자협회 K-OTC 127개 코드와 정확히 일치했다. 이 보완 목록은 날짜를 고정한 검증 자료다. [주식발행정보](https://www.data.go.kr/data/15043423/openapi.do) · [엘브이엠씨홀딩스 발행사 공시](https://kind.krx.co.kr/external/2026/07/24/000720/20260724001524/00636.htm) · [K-OTC 일자별 시가총액 순위](https://www.k-otc.or.kr/public/invest/rankList)
