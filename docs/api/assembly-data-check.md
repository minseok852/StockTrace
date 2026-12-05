# 국회의원 정기 재산공개 CSV 연결 검증

2026-11-27 기준으로 2025·2026년 정기공개 자료를 로컬 CSV로 읽었다. 국회의장·부의장·국회의원의 상장주식 신고만 추출했다. 재산 기준일, 공개일과 원천 레코드 번호를 각 행에 보존했다. 정기공개는 연 1회이며 신규·퇴직 등의 수시공개는 별도 회차다. [공직윤리시스템](https://www.peti.go.kr/prptOptp.do)

| 공개 연도 | 재산 기준일 / 공개일 | 직접 읽은 자료 | 상장주식 신고 행 | 본인 행 |
|---|---|---|---:|---:|
| 2025 | 2024-12-31 / 2025-03-27 | 정보공개센터 GitHub가 연결한 공개 시트의 `상세` 탭. 헤더를 제외한 6,416행의 직위·이름·재산구분·명의·종류·권리 명세를 조회 | 254 | 60 |
| 2026 | 2025-12-31 / 2026-03-26 | 국회공보 제2026-54호를 파싱한 GitHub CSV. 헤더를 제외한 6,498개 레코드를 읽음 | 247 | 58 |

2025년 자료는 [정보공개센터 저장소](https://github.com/opengirok/congress_asset_disclosure), [공개 시트 상세 탭](https://docs.google.com/spreadsheets/d/182m4MFFj4Ho2cICo3PGy8RyxHZ3vwNklyo5yM4M5M4Q/edit#gid=1164580719), [국회사무처 발표](https://lnp.nanet.go.kr/policy/assemblyBodo/detail.do?controlNo=168626)에서 출처를 확인할 수 있다. 2026년 자료는 [원천 CSV의 고정 버전](https://github.com/yongkyu4803/NA_AssetReview/blob/52f081965bbf0e96ea076661c84c6ef7e720b976/data/source/재산공개_파싱.csv)과 [수집 메타데이터](https://github.com/yongkyu4803/NA_AssetReview/blob/52f081965bbf0e96ea076661c84c6ef7e720b976/data/source/metadata.json)를 사용했다. CSV의 Git blob SHA는 `9134e05647bed9235174c23983566c539669fdda`다.

### 실제 대조 결과

국회도서관의 국회사무처 공식 공개목록 PDF에서 직위가 국회의장·국회부의장·국회의원인 신고서의 성명을 전수 추출했다. 2025년 299명과 2026년 287명 모두 각 연도의 가공 전 원천 시트·CSV 명단과 일치했다. 이름 중복과 양방향 차집합은 연도별 0건이었다. 이는 해당 정기공개의 신고자 명단이며, 공개 당일 재적 의원 전원의 명단은 별도로 확인해야 한다. 아래 표의 보유 수량은 각 연도 4건을 공식 PDF에서도 확인했다. [2025년 공개목록 PDF](https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=168626&fileNum=3) · [2026년 공개목록 PDF](https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3)

공개목록의 소속 열은 ‘국회’다. 공개 당일 국회도서관에 수록된 의원실 보도자료 중 의원 이름과 정당이 본문에 함께 명시된 경우를 대조했다. 2025년 고유 6명, 2026년 7명을 확인했고, 위성곤 의원은 두 공개일 모두 더불어민주당으로 확인했다. 나머지 의원의 당시 정당과 가공 데이터 재제공 허락은 미확인이다. 서버 기본값은 `EXAMPLE`이다. [2025년 위성곤 의원실](https://lnp.nanet.go.kr/policy/assemblyBodo/detail.do?controlNo=168674) · [2026년 위성곤 의원실](https://lnp.nanet.go.kr/policy/assemblyBodo/detail.do?controlNo=188004)

각 공개분에서 의원·명의 관계·종목을 맞춘 뒤 권리 명세의 보유 수량을 읽었다. 한 명의 서로 다른 종목이 한 셀에 담기는 사례, 괄호 안에 증가·감소 수량이 따로 적힌 사례가 있다. `sourceRecord`는 헤더를 1로 세는 시트 행 또는 CSV 레코드 번호다.

| 의원 | 명의 | 종목 | 2025 수량 | 2026 수량 | 차이 | 원천 위치 2025 → 2026 |
|---|---|---|---:|---:|---:|---|
| 안철수 | 본인 | 안랩 053800 | 1,860,000 | 1,860,000 | 0 | 3089 → 3137 |
| 고동진 | 본인 | 삼성전자 005930 | 48,500 | 36,000 | −12,500 | 245 → 233 |
| 고동진 | 배우자 | 삼성전자 005930 | 13,433 | 13,683 | +250 | 246 → 234 |
| 고동진 | 차남 | 삼성전자 005930 | 11,853 | 12,073 | +220 | 247 → 235 |

고동진 의원 한 사람이 2026년 삼성전자 본인 보유 집계에 기여하는 값은 **1명·36,000주**다. 세 신고 관계를 모두 더한 61,756주는 이 집계에 쓸 수 없다. 배우자 행에는 브로드컴과 삼성전자가 함께 있고, 2025년에는 보유가 0주로 표시된 종목도 있다. 원자료 행 수로 종목 수나 보유 의원 수를 계산하면 잘못된 결과가 나온다. 두 공개 당시 두 의원의 국민의힘 소속은 당시 보도로 교차 확인했다. 전 의원의 연도별 소속 연결은 별도 작업이다. [2025년 공개 당시 보도](https://www.news1.kr/politics/general-politics/5732817) · [2026년 고동진](https://www.news1.kr/politics/assembly/6114139) · [2026년 안철수](https://www.newsis.com/view/NISX20260325_0003564070)

### 로컬 사용과 갱신

연도별 파일은 [2025년 CSV](../assembly-data/2025-listed-stock-rows.csv)와 [2026년 CSV](../assembly-data/2026-listed-stock-rows.csv)다. UTF-8 BOM CSV이며 공통 열은 `publicYear, referenceDate, publishedOn, sourceRecord, memberName, position, reportedRelationship, reportedListedStocks`다. 마지막 열은 복수 종목, 외국 주식, 0주, 괄호 안 변동량을 그대로 유지한다. 원자료의 직위·증권 분류를 적용한 결과이며 parser가 놓친 신고까지 포함하는지는 미검증이다.

연도별 CSV를 다시 만들 때는 해당 연도 GitHub 원천 CSV 또는 공개 시트의 상세 탭을 CSV로 내려받아 다음과 같이 실행한다. 매년 새 자료의 헤더, 공개일, 기준일을 먼저 확인한다.

```powershell
python tools/import-assembly-stocks.py annual-source.csv docs/assembly-data/2026-listed-stock-rows.csv --published-on 2026-03-26 --reference-date 2025-12-31
```

초기 검증에서 국회공보 상세 페이지가 HTTP 400을 반환했다. 2026-12-02 재검증에서는 위 국회도서관의 공식 공개목록 PDF 두 파일을 직접 내려받아 표 전체를 대조했다.

정보공개센터의 2025 공개 시트는 안내 탭에 출처 표시 및 비영리·2차적 저작물 작성 제한을 명시한다. 2026 저장소에서 데이터 재배포 허락은 확인하지 못했다. 내려받은 파일은 로컬 검증용으로 두고 Git 추적에서 제외했다. 공식 자료 이용에는 공직자윤리법 제13조의 목적 외 이용 제한도 적용된다. [2025 공개 시트 안내](https://docs.google.com/spreadsheets/d/182m4MFFj4Ho2cICo3PGy8RyxHZ3vwNklyo5yM4M5M4Q/edit#gid=438404318) · [공직자윤리법 제13조](https://www.law.go.kr/LSW/lsLinkCommonInfo.do?chrClsCd=010202&lsJoLnkSeq=1031723011)

### 공식 PDF와 로컬 후보 스냅샷 검증 (2026-12-02)

| 확인 대상 | 2025년 공개 | 2026년 공개 |
|---|---:|---:|
| PDF 물리 쪽수 / 정기공개 의원 신고자 | 958 / 299 | 893 / 287 |
| PDF 상장주식 표 칸 / CSV 원천 행 | 256 / 254 | 247 / 247 |
| 의원·명의 관계로 모아 대조한 명세 / 문자 불일치 | 254 / 0 | 235 / 0 |
| 종목 명세가 연결된 신고자 / 자료 미연결 | 164 / 135 | 151 / 136 |
| PDF에서 분리한 종목 명세 / 기준일 국내 코드 확인 | 1,746 / 966 | 1,735 / 826 |
| 명시된 0주 / 정수 수량 미확인·소수 수량 | 545 / 80 | 455 / 64 |
| 공개 당일 소속을 대조한 신고자 / 소속 미확인 | 50 / 249 | 45 / 242 |

PDF 표의 명의·재산 종류·권리 명세 열을 경계선으로 나누어 읽었다. 다음 쪽에 이어지는 명세를 붙이고, 원천 501행을 신고자와 명의 관계별로 모아 공백을 제외한 문자 전체를 대조했다. 위 코드 확인 수는 주식 종목이 등장한 횟수다. 공시된 수량은 주 단위 정수만 저장하고, 괄호의 증감 수량은 현재 보유에 더하지 않는다. 명의별 종목을 비교할 근거가 없으면 직전 수량·차이는 미확인으로 남긴다. 배우자나 자녀는 두 신고에서 동일 명의인을 확인한 대조표가 있을 때만 연도를 넘어 연결한다.

금융위원회 주식시세정보에서 재산 기준일 직전 거래일인 2024-12-30의 2,866개, 2025-12-30의 2,903개 증권 응답을 받았다. 해당 연도의 시장·종목명·단축코드·ISIN을 확인하며 공백을 제외한 명칭이 유일하게 일치할 때 코드를 연결한다. 외국주식, 옛 명칭, 유사 이름, 불명확한 주식 종류는 원문 명칭과 `code=null`을 남긴다. 0주로 명시한 행은 `quantity=0`이다. 상장주식 명세를 연결할 수 없는 신고자는 `holdings=null`이다. [금융위원회 주식시세정보](https://www.data.go.kr/data/15094808/openapi.do)

연도별 신고자 성명·직위 집합은 가공 전 시트·CSV와 양방향 일치했다. 별도 임기 대조 결과 공개 당일 재적은 각각 300명·295명이다. 이 후보는 **해당 정기공개 신고자**를 모집단으로 사용한다. 열린국회 의원 이력과 대조한 의원 ID는 299명·287명 모두 연결했다. 당시 정당에 근거가 없는 신고자는 `party=null`로 두며 정당 집계에서 제외한다. 종목 전체의 본인 합계에는 소속 미확인 신고자의 확인 수량도 들어갈 수 있다.

#### 신고서의 괄호 안 주 수 증감

`tools/assembly_roster_sources.py`의 기존 `--verified-holdings` 호출에 `--reported-rows-dir <연도별 CSV 폴더>`를 추가하면, PDF에서 읽은 명의별 전체 상장주식 명세와 같은 연도·명의의 CSV 명세를 대조한다. 이번 보유 수량 뒤 괄호에 증가·감소가 있고 하나의 종목 행으로 확인될 때만 직접 증감을 기록한다. 정정·이전 연도와의 비교에 쓰는 필드는 별개다.

| 공개 연도 | 이번 구조화 행 | 원문 증가 | 원문 감소 | 직접 증감 미제공 | 소수 증감 |
|---|---:|---:|---:|---:|---:|
| 2025 | 1,746 | 576 | 612 | 558 | 56 |
| 2026 | 1,735 | 784 | 559 | 392 | 68 |

2026년 PDF 224쪽(신고 시작 223쪽)과 CSV 레코드 1562의 본인 WK켈로그에는 현재 0주와 4.167491주 감소가 함께 적혀 있다. 기준일은 2025-12-31, 공개일은 2026-03-26이다. 2025년 PDF 251쪽(시작 250쪽)과 CSV 1618은 2024-12-31 기준 4.167491주만 기재한다. 2026년 자료에는 종목명·수량의 경계가 불명확한 다른 행 1개가 있어 그 행의 괄호 수량을 보류했다. 양년 정본에서 명시적인 변동 0주는 발견되지 않아 가상 입력으로 검증했다. [2025년 원문 해당 쪽](https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=168626&fileNum=3#page=251) · [2026년 원문 해당 쪽](https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3#page=224)

#### 재현

Python 3.13, PyMuPDF 2.2, JDK 21을 사용했다. 로컬의 Git 제외 디렉터리(예: `build/official-assembly`)에 아래 입력을 준비한다.

- `2025.pdf`, `2026.pdf`는 위 공식 공개목록 다운로드 원본이다. 변환기가 두 원본의 SHA-256을 대조한다.
- `roster-source-2025.csv`는 2025년 상세 탭을 CSV로 내보낸 파일이다. `roster-source-2026.csv`는 위 고정 커밋의 원천 CSV다. 전체 신고자 명단 대조에 사용한다.
- `--rows-dir`에는 `2025-listed-stock-rows.csv`, `2026-listed-stock-rows.csv`를 둔다. 위 추출 명령으로 재생성할 수 있다.
- `--identities`는 연도별 `year,memberName,assemblyId,sourceUrl`, `--parties`는 `year,memberName,partyId,sourceUrl` CSV다. `--owners`는 양년 동일 명의인 근거를 확인한 `year,memberName,relation,ownerId,sourceUrl` CSV다. 각 대조표는 검증한 행만 입력한다. 소속·명의 대조표가 없으면 그 연결은 생략한다.

```powershell
# DATA_GO_KR_SERVICE_KEY는 실행 환경에서 주입한다.
python -B tools/collect_assembly_master.py build/official-assembly 2025
python -B tools/collect_assembly_master.py build/official-assembly 2026
python -B -m unittest discover -s tools -p test_assembly_snapshot.py
python -B tools/assembly_snapshot.py --inputs build/official-assembly --rows-dir docs/assembly-data --identities identities-2025.csv identities-2026.csv --parties verified-party.csv --owners owners.csv --output build/official-assembly/snapshot.json --audit build/official-assembly/audit.json
./gradlew.bat --offline -p backend test --tests '*AssemblyTest' installDist
```

대조 기록에는 명의별 PDF 쪽과 CSV 레코드 번호, 코드·수량 미확인 종목, 대조에서 제외한 신고 사유가 남는다. 신고 상세의 원문 주소는 의원 신고가 시작되는 PDF 물리 쪽을 `#page=N`으로 가리킨다. 로컬 검증 후보의 SHA-256은 `e21b0b044d6254b53db61af06983ded7da5e71651eba8b0782e540a09afcfe77`이다. 검증용 서버에서 양년 586명 신고 상세 및 본인 보유가 확인된 156개·121개 종목의 집계를 대조했다. 공식 원문과의 대조에 사용한 후보이며, 시연 배포나 재제공 허용 여부는 별도 확인 대상이다.

QA는 `127.0.0.1:18779`에서 최종 후보의 당적 확인 수 50명·45명, 미확인 수 249명·242명과 6개 그룹의 양년 집계를 확인했다. 두 연도 모두 ‘그 외·무소속’의 보유 집계 상태는 `UNAVAILABLE`이었다. QA 완료 후 검증 서버를 종료하고 포트 해제를 확인했다. 별도 시연 서버 18778과 시연 기기는 기존 상태를 유지했다.

이후 개인 로컬 과제 시연에 위 SHA-256의 공식 PDF 추출본을 연결했다. 2025년 299명과 2026년 287명은 모두 의원별 원문 시작 쪽을 가진다. 구조화한 수량 행이 있는 신고자는 각각 164명과 151명이다. 나머지 135명과 136명은 보유 자료 미연결 상태로 원문을 열 수 있다. 시연용 명단에 복사하는 명의·종목·수량은 PDF에서 읽어 검증본에 보관한 행이다. 정수형에 담을 수 없던 행을 공식 PDF로 재대조해 2025년 80행, 2026년 63행의 소수 수량을 정확한 십진 문자열로 연결했다. 기존 정수 필드는 null이다. 2026년 1행은 원문에서 종목명과 수량의 구분을 확정하지 못해 두 필드 모두 null이다. [로컬 생성 절차](../../backend/README.md#국회의원-재산공개-스냅샷)
