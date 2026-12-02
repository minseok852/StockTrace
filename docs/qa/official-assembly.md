# 국회공보 후보의 로컬 QA

공식 후보는 게시 담당자가 지정한 호스트 루프백 검사 포트에서 읽는다. 기기용 앱과 장애 대역은 시연 서버의 가상 의원만 받는다. 원본 CSV·공보 PDF·실명 스냅샷·기기 캡처는 로컬 `build/official-assembly-qa/`에 둔다.

## 호스트

양년 공식 공보를 `2025.pdf`, `2026.pdf`로 준비한다. 서버가 실행 중일 때 다음 명령으로 개인 신고, 연도별 소속, 정당·종목 집계, 커서와 원문 쪽을 검사한다. 미리 만든 독립 PDF 쪽 인덱스가 없으면 Python의 `pypdf`로 원문을 읽는다.

```powershell
python docs/qa/official-assembly-check.py --port 18779 --snapshot ../home-api/build/official-assembly/snapshot.json --party ../pr-compose-design/build/official-assembly/verified-party.csv
```

## Pixel

일반 앱 API 주소는 `http://127.0.0.1:18778/api/v1`이다. 가상 의원이 있는 두 연도 `EXAMPLE` 서버를 사용한다. 기기별 설정과 로그인에 영향을 주지 않도록 Pixel_10_Pro의 임시 Android 사용자 `StockTrace-QA`에서 일반 앱과 로그아웃된 Chrome을 실행한다.

```powershell
python docs/qa/official-assembly-fixture.py cover
```

별도 창에서 다음 명령으로 정상 런처의 주식 추적 → 국회의원 → 연도 → 정당 → 가상 의원 → 원문 열기 → PDF → 동일 신고와 명단 복귀를 확인한다. 출력은 로컬 QA 폴더에 저장된다. 브라우저가 PDF를 먼저 내려받으면 해당 연도의 다운로드를 선택한다. 이 흐름은 기기의 영어 Chrome 메뉴와 한국어 StockTrace 문구를 사용한다.

```powershell
python docs/qa/official-assembly-launcher.py 2025
python docs/qa/official-assembly-launcher.py 2026
```

`AssemblyLauncherQaTest.memberSourceFollowsTheChosenEditionAndMember`는 `assemblyQa`가 `example-source`, `missing-source`, `synthetic-source` 중 하나일 때 실행한다. 첫 번째는 18778로, 두 번째는 인수 없이 실행한 대역 18881로, 세 번째는 `cover` 대역 18882로 기기 18778 포트를 연결한다. `year`는 공개 연도다. 계측에서는 외부 앱을 여는 인텐트의 URI와 누락 상태를 검사하고, 실제 PDF 렌더링은 위 런처 검사에서 확인한다.
