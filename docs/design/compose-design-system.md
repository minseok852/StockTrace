# StockTrace Compose 디자인 시스템

기준은 Figma의 [StockTrace · 전체 앱 프로토타입](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=87-874)이다. 화면 목차와 12개 기능 섹션을 포함한다. 홈 개발을 먼저 진행해도 검색, 종목 상세, 관심 종목, 마이, 서비스 안내, 기업 거래 추적, 공시 상세·조회 상태, 국회의원 화면에 같은 이름과 규칙을 적용한다.

## 코드에서 사용하는 값

공통 정의는 [ui/design](../../app/src/main/java/com/example/stocktrace/ui/design)에 있다. Compose 화면은 `StockTraceTheme` 아래에서 그린다. 같은 역할의 색·문자 스타일·터치 영역은 화면마다 새로 선언하지 않는다.

| 파일 | 공통 규칙 |
|---|---|
| `StockTraceTokens.kt` | 흰 바탕, 카드 `#F4F6F8`, 본문 `#191F28`, 보조 글자 `#4B5563`. 선택은 글자·아이콘 `#126457`과 배경 `#E6F5F1`을 함께 사용한다. 하단 관심 탭을 선택하면 하트 아이콘은 등록 하트의 원본 색 `#E34864`로 채운다. 주요 동작 배경은 `#242424`다. |
| `StockTraceType.kt` | Figma에 이름이 붙은 종목명, 목록·상세 현재가, 등락률, 보조 정보, 상태 제목·설명과 공통 제목·조작 라벨을 제공한다. 글자 크기와 행간은 sp, 자간은 0이다. |
| `StockTraceTheme.kt` | 프로토타입의 밝은 화면을 Material 3의 색, 글자, 모서리 역할에 연결한다. |
| `StockTraceFilterChip.kt` | 한 항목을 선택하는 필터 탭. 선택 여부를 접근성 트리에 제공하고 보이는 알약 바깥까지 최소 48dp 터치 영역을 확보한다. |
| `AccountHeart` | 관심 종목 하트는 미등록이면 회색 윤곽선(`#777777`), 등록되면 분홍색 채움(`#E34864`)으로 표시한다. 두 상태 모두 아이콘은 22dp, 터치 영역은 48dp다. [관심 하트 시안](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=103-2696) |

| 글자 역할 | 크기 / 행간(sp) | 굵기 |
|---|---|---|
| 종목명 | 16 / 23 | Bold |
| 목록 현재가 · 상세 현재가 | 22 / 29 · 32 / 42 | Bold |
| 등락률 | 14 / 20 | Medium |
| 보조 정보 | 12 / 17 | Regular |
| 상태 제목 · 상태 설명 | 18 / 26 · 14 / 22 | Bold · Regular |

Android 8.0(API 26) 이상에서는 앱에 포함한 **Noto Sans KR**의 400·500·700 굵기를 사용한다. Android 7.x에서는 시스템 sans-serif의 한글 대체 글꼴을 사용한다. 글꼴 파일과 라이선스는 앱에 함께 배포한다. [글꼴 원본](https://github.com/google/fonts/tree/main/ofl/notosanskr) · [라이선스](../../app/src/main/assets/licenses/NotoSansKR-OFL.txt)

## 화면에 적용하는 방법

- 화면 가장자리에서 본문까지 24dp, 시장 지표 카드 사이 8dp, 카드와 전환 버튼 모서리 12dp를 기준으로 한다. 검색창은 52dp 높이, 하단 탭은 시스템 내비게이션 여백을 제외하고 68dp다. 고정된 프레임 폭 대신 가용 폭을 사용한다. 상태 표시줄·제스처 핸들은 Android 시스템 인셋으로 처리한다. [홈](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=87-875) · [종목 검색](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=87-977)
- 상승은 `rising`(`#C73545`), 하락은 `falling`(`#245BC2`)을 사용한다. 부호와 단위를 텍스트로도 제공한다. 보합은 확인된 0일 때만 표시한다. 수치·거래일·자료 상태는 서버 응답을 따른다. 정당·기업 로고는 각 시안의 개별 에셋으로 취급한다. [종목 상세](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=87-1080) · [국회의원](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=131-7469)
- 빈 결과, 첫 조회 실패, 추가 페이지 실패, 오프라인 저장 자료는 다른 상태다. 목록 추가 조회 실패 시 기존 행을 유지한다. 재시도·검색·하트·뒤로 가기는 화면상의 조작 의미와 접근성 라벨을 일치시킨다. [공시 조회 상태](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=178-2845) · [관심 종목](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=178-2827)
- 홈과 전체 보기의 ‘많이 본 종목’ 탭에는 조회순(`MOST_VIEWED`) 응답의 `viewerCount`를 ‘최근 7일 조회 N명’으로 표시한다. 순위는 누구나 열람할 수 있다. 로그인한 계정이 종목 상세를 열면 최근 168시간 동안 해당 종목에서 한 명으로 집계된다. 재방문은 마지막 조회 시각을 갱신한다. 관심 등록순(`MOST_FAVORITED`)의 `favoriteCount`는 해당 종목에 하트를 등록한 계정 수다. 숨겨진 레이어와 예시 배지는 실제 화면에 표시하지 않는다. [홈 조회순](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=103-911) · [전체 보기](https://www.figma.com/design/vffh5rjHdioDiQrClJd0XX/StockTrace?node-id=103-1118) · [API 명세](../api/api-design.md)

## 검증

화면 담당은 해당 프레임의 실제 렌더와 보이는 텍스트·선택 상태·여백을 대조한다. QA 담당은 같은 프레임을 기준으로 에뮬레이터 캡처, 시스템 인셋, 좁은 폭, 큰 글꼴, 선택·비선택 접근성, 실데이터·오류 응답을 검증한다. 공통 필터의 터치 영역과 선택 전환은 [Compose 계측 테스트](../../app/src/androidTest/java/com/example/stocktrace/ui/design/StockTraceDesignTest.kt)로 확인한다.
