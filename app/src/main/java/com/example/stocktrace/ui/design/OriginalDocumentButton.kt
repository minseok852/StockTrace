package com.example.stocktrace.ui.design

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

@Composable
internal fun OriginalDocumentButton(url: String, label: String, modifier: Modifier = Modifier, textStyle: TextStyle? = null) {
    val context = LocalContext.current
    var linkError by remember(url) { mutableStateOf(false) }
    if (linkError) {
        Text("원문을 열 수 있는 앱을 확인해 주세요.", style = StockTraceType.supporting, color = StockTraceColors.secondaryText)
    }
    Button(onClick = {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            linkError = false
        } catch (_: ActivityNotFoundException) {
            linkError = true
        }
    }, modifier = modifier.fillMaxWidth().heightIn(min = 54.dp)) {
        Text(label, style = textStyle ?: LocalTextStyle.current)
        Text("↗", Modifier.padding(start = 8.dp).clearAndSetSemantics { })
    }
}
