package com.example.stocktrace.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.stocktrace.R
import com.example.stocktrace.ui.design.*

internal enum class ServiceGuide(val title: String, val sections: List<Pair<String, String>>) {
    INTRO("서비스 소개", listOf(
        "StockTrace로 보는 정보" to
            "종목 가격과 임원·주요주주의 거래 공시를 함께 확인할 수 있어요.",
        "종목에서 공시까지" to
            "기업명이나 종목코드로 검색한 뒤, 최근 공시에서 보고자와 거래 단가, 수량을 확인하세요."
    )),
    FAQ("자주 묻는 질문 (FAQ)", listOf(
        "시세와 공시 단가가 왜 다른가요?" to
            "종목 상세의 주가는 표시된 거래일의 종가예요. 공시 단가는 보고자가 해당 거래에서 신고한 주당 가격이에요.",
        "기업의 공시는 어디에서 확인하나요?" to
            "종목 상세의 ‘임원·주요주주 거래 내역’에서 확인하세요. 등록된 공시가 없으면 ‘이 기업에 등록된 공시가 없어요.’라고 표시돼요.",
        "관심 종목은 어디서 추가하나요?" to
            "홈이나 검색 결과에서 종목 옆 하트를 누르세요. 로그인 후 관심 종목 탭에서 확인할 수 있어요."
    )),
    SOURCES("데이터 출처", listOf(
        "임원·주요주주 보고" to
            "금융감독원 전자공시시스템(DART)의 공개 보고서를 OpenDART로 수집해요. 거래 수량과 주당 단가는 공시 원문에 신고된 값이에요.",
        "주가·지수·환율" to
            "거래일별 종가와 코스피·코스닥 지수는 금융위원회 시세 자료를 사용해요. 원/달러 환율은 한국수출입은행의 고시일별 매매기준율이에요.",
        "보유 수량 변화" to
            "같은 보고자와 종목의 직전 보고를 비교해요. 비교 자료가 없을 때는 증감을 표시하지 않아요.",
        "종목 순위" to
            "거래량과 등락률 순위는 일별 시세로 계산해요. ‘많이 본 종목’은 최근 7일 동안 각 종목의 상세를 본 서로 다른 로그인 계정 수로 정해요. 관심 등록순은 그 종목을 관심 목록에 담은 계정 수를 기준으로 해요."
    )),
    TERMS("이용약관", listOf(
        "서비스 범위 · 시안" to
            "공개된 주식 거래 공시와 시세를 조회하고 관심 종목을 관리하는 서비스예요.",
        "정보의 기준" to
            "공시의 접수일과 실제 변동일은 다를 수 있어요. 개별 거래의 단가와 수량은 공시 원문에서 확인할 수 있어요.",
        "정식 약관" to
            "정식 약관과 시행일은 서비스 공개 전에 확정할 예정이에요."
    )),
    PRIVACY("개인정보처리방침", listOf(
        "계정과 관심 종목 · 시안" to
            "Google에서 선택한 계정으로 Firebase Authentication에 로그인해요. 내 정보에 계정의 이름, 이메일, 프로필 사진을 표시해요.",
        "관심 종목 저장과 삭제" to
            "관심 종목은 Firebase 사용자 ID별로 Firestore에 저장해요. 하트를 다시 눌러 삭제할 수 있어요. 로그아웃 후에도 계정에 저장된 목록은 유지돼요.",
        "종목 상세 조회 기록" to
            "로그인한 계정으로 종목 상세를 열면 서버에 Firebase 사용자 ID와 종목코드, 마지막 조회 시각을 기록해요. ‘많이 본 종목’ 순위에서는 최근 7일 동안 같은 종목을 여러 번 본 계정도 한 번만 세요. 7일은 순위의 집계 기간이에요.",
        "공개 전 확정 사항" to
            "처리 항목, 보관 기간, 삭제 요청 방법과 문의처는 정식 방침에 기재할 예정이에요."
    )),
    LICENSES("오픈소스 라이선스", listOf(
        "앱에서 사용하는 라이브러리" to
            "AndroidX Activity Compose, Compose Material 3, Core KTX, Lifecycle Runtime Compose를 사용해요.",
        "라이선스 고지 · 시안" to
            "배포 버전을 기준으로 라이브러리별 버전과 라이선스 전문을 제공할 예정이에요.",
        "글꼴과 상표 고지" to
            "Noto Sans KR과 Google Sans의 SIL Open Font License 1.1 전문과 Google Sans 상표 고지를 아래에서 확인할 수 있어요."
    ))
}

internal val LocalOpenServiceGuide = staticCompositionLocalOf<(ServiceGuide) -> Unit> { {} }

@Composable
internal fun ServiceGuideScreen(guide: ServiceGuide, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.stock_back), "뒤로가기", Modifier.size(20.dp))
            }
            Text(guide.title, Modifier.semantics { heading() }, style = StockTraceType.stockName)
        }
        HorizontalDivider(color = StockTraceColors.divider)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = StockTraceLayout.pageInset)
            .padding(top = 24.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)) {
            guide.sections.forEach { (heading, body) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(heading, Modifier.semantics { heading() }, style = StockTraceType.stateTitle)
                    Text(body, style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
                }
            }
            if (guide == ServiceGuide.LICENSES) FontNotices()
        }
    }
}

@Composable
private fun FontNotices() {
    val assets = LocalContext.current.assets
    listOf("Noto Sans KR 라이선스" to "NotoSansKR-OFL.txt",
        "Google Sans 라이선스" to "GoogleSans-OFL.txt",
        "Google Sans 상표 고지" to "GoogleSans-TRADEMARKS.md").forEach { (label, file) ->
        var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        Column {
            TextButton(onClick = { expanded = !expanded },
                modifier = Modifier.semantics { stateDescription = if (expanded) "펼쳐짐" else "접힘" }) { Text(label) }
            if (expanded) {
                val notice = remember(file) { assets.open("licenses/$file").bufferedReader().use { it.readText() } }
                Text(notice, style = StockTraceType.stateBody)
            }
        }
    }
}
