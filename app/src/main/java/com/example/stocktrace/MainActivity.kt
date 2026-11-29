package com.example.stocktrace

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.stocktrace.account.AccountScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { StockTraceApp(this) }
    }
}

@Composable
private fun StockTraceApp(activity: MainActivity) {
    val accountOpen = rememberSaveable { mutableStateOf(false) }
    BackHandler(accountOpen.value) { accountOpen.value = false }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                if (accountOpen.value) AccountScreen(activity)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.welcome_message), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { accountOpen.value = true }) { Text("마이 · 관심 종목") }
                }
            }
        }
    }
}
