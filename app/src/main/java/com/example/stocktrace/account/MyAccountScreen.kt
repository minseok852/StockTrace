package com.example.stocktrace.account

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.stocktrace.R
import com.example.stocktrace.ui.design.*

@Composable
internal fun MyAccountScreen(state: MyAccountState, onLogin: () -> Unit, onLogout: () -> Unit) {
    val openGuide = LocalOpenServiceGuide.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = StockTraceLayout.pageInset, vertical = 16.dp)) {
        Text("내 정보", Modifier.semantics { heading() }, style = StockTraceType.brand.copy(lineHeight = 35.sp))
        Spacer(Modifier.height(20.dp))
        val card = Modifier.fillMaxWidth().background(StockTraceColors.card, RoundedCornerShape(20.dp))
        if (state.signedIn) {
            SignedInCard(state, card, onLogout)
        } else {
            Column(card.padding(vertical = 24.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.my_profile_avatar), null, Modifier.size(64.dp))
                Text("로그인해 주세요", style = StockTraceType.sectionTitle.copy(fontSize = 21.sp, lineHeight = 30.sp))
                Text("관심 종목을 내 계정에 저장할 수 있어요.", style = StockTraceType.stateBody.copy(lineHeight = 20.sp),
                    color = StockTraceColors.secondaryText, textAlign = TextAlign.Center)
                GoogleSignInButton(stringResource(R.string.sign_in_with_google), state.loginEnabled, onLogin)
            }
        }
        state.error?.let { Text(it, Modifier.padding(top = 8.dp), style = StockTraceType.stateBody) }
        Spacer(Modifier.height(20.dp))
        ServiceGuide.entries.forEachIndexed { index, guide ->
            Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { openGuide(guide) }) {
                Row(Modifier.fillMaxWidth().align(Alignment.Center).padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(guide.title, Modifier.weight(1f), style = StockTraceType.body.copy(lineHeight = 24.sp),
                        fontWeight = FontWeight.Medium)
                    Image(painterResource(R.drawable.stock_next), null, Modifier.size(18.dp),
                        colorFilter = ColorFilter.tint(Color(0xFF777777)))
                }
                if (index < ServiceGuide.entries.lastIndex) HorizontalDivider(Modifier.align(Alignment.BottomCenter),
                    thickness = 1.dp, color = Color(0xFFE8E8E8))
            }
        }
    }
}

@Composable
private fun SignedInCard(state: MyAccountState, modifier: Modifier, onLogout: () -> Unit) {
    BoxWithConstraints(modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
        val photo: @Composable () -> Unit = {
            val fallback = painterResource(R.drawable.my_profile_avatar)
            AsyncImage(state.photoUrl, null, Modifier.size(72.dp).clip(CircleShape),
                placeholder = fallback, error = fallback, fallback = fallback, contentScale = ContentScale.Crop)
        }
        val identity: @Composable (Modifier) -> Unit = { contentModifier ->
            Column(contentModifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(state.displayName?.takeIf { it.isNotBlank() } ?: "내 계정",
                    style = StockTraceType.listPrice.copy(fontSize = 23.sp, lineHeight = 33.sp))
                state.email?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = StockTraceType.stateBody.copy(lineHeight = 20.sp), color = StockTraceColors.secondaryText)
                }
                Text("Google 계정", style = StockTraceType.supporting, fontWeight = FontWeight.Medium,
                    color = StockTraceColors.secondaryText)
            }
        }
        val logout: @Composable () -> Unit = {
            TextButton(onClick = onLogout, modifier = Modifier.widthIn(min = 64.dp).heightIn(min = StockTraceLayout.touchTarget),
                contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("로그아웃", style = StockTraceType.optionLabel.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = StockTraceColors.secondaryText)
            }
        }
        val spaceForName = maxWidth - 72.dp - 64.dp - 32.dp
        if (spaceForName < with(LocalDensity.current) { 90.sp.toDp() }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) { photo(); logout() }
                identity(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                photo()
                identity(Modifier.weight(1f))
                logout()
            }
        }
    }
}
