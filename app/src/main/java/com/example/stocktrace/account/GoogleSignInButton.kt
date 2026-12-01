package com.example.stocktrace.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.R
import com.example.stocktrace.ui.design.StockTraceLayout

private val googleLabel = TextStyle(
    color = Color(0xFF1F1F1F),
    fontFamily = FontFamily(Font(R.font.google_sans_medium, weight = FontWeight.Medium)),
    fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp
)

@Composable
internal fun GoogleSignInButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = StockTraceLayout.touchTarget)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Row(Modifier.alpha(if (enabled) 1f else 0.55f)
            .heightIn(min = 40.dp).background(Color.White, CircleShape).border(1.dp, Color(0xFF747775), CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.google_signin_g), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = googleLabel)
        }
    }
}
