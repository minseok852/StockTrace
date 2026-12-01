package com.example.stocktrace.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.stocktrace.R
import com.example.stocktrace.ui.design.*

@Composable
internal fun GuestFavoriteLoginSheet(onDismiss: () -> Unit, onContinue: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        val view = LocalView.current
        SideEffect {
            val window = (view.parent as DialogWindowProvider).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        Box(Modifier.fillMaxSize().background(StockTraceColors.page).safeDrawingPadding(),
            contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().background(Color(0xFFE5E5E5))
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            Surface(modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = StockTraceColors.page) {
                Column(Modifier.verticalScroll(rememberScrollState())
                    .padding(start = StockTraceLayout.pageInset, end = StockTraceLayout.pageInset, top = 28.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Image(painterResource(R.drawable.stock_google_g), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("계정을 선택하세요", modifier = Modifier.semantics { heading() },
                        style = StockTraceType.sectionTitle.copy(fontSize = 24.sp, lineHeight = 34.sp), textAlign = TextAlign.Center)
                    Text("StockTrace에 사용할 Google 계정", color = StockTraceColors.secondaryText,
                        style = StockTraceType.stateBody.copy(fontSize = 15.sp, lineHeight = 21.sp), textAlign = TextAlign.Center)
                    Surface(onClick = onContinue, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, StockTraceColors.divider),
                        color = StockTraceColors.page) {
                        Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
                            Text("Google 계정으로 계속하기", style = StockTraceType.stockName, textAlign = TextAlign.Center)
                        }
                    }
                    Surface(onClick = onDismiss, modifier = Modifier.heightIn(min = StockTraceLayout.touchTarget),
                        shape = StockTraceShapes.pill, border = BorderStroke(1.dp, Color(0xFFBDBDBD)), color = StockTraceColors.page) {
                        Box(Modifier.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                            Text("취소", style = StockTraceType.optionLabel)
                        }
                    }
                }
            }
        }
    }
}
