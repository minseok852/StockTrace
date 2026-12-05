package com.example.stocktrace.home.ui

import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import coil.compose.SubcomposeAsyncImage
import coil.network.HttpException
import com.example.stocktrace.R
import com.example.stocktrace.ui.design.StockTraceColors
import com.example.stocktrace.ui.design.StockTraceLayout

private val securityCode = Regex("[0-9A-Z]{6}")
internal fun stockLogoUrl(code: String): String? = if (securityCode.matches(code))
    "https://static.toss.im/png-icons/securities/icn-sec-fill-$code.png" else null

// Coil shares successful images across screens. Remember missing CDN objects for an hour.
private val unavailableSince = LruCache<String, Long>(512)

@Composable
internal fun StockLogo(code: String, name: String, size: Dp = StockTraceLayout.logoSize) = key(code) {
    val bundled = when (code) {
        "005930" -> R.drawable.stock_samsung
        "000660" -> R.drawable.stock_hynix
        "005380" -> R.drawable.stock_hyundai
        "066570" -> R.drawable.stock_lg_electronics
        "329180" -> R.drawable.stock_329180
        "009160" -> R.drawable.stock_009160
        "263860" -> R.drawable.stock_263860
        "425420" -> R.drawable.stock_425420
        "027360" -> R.drawable.stock_027360
        "004540" -> R.drawable.stock_004540
        "179530" -> R.drawable.stock_179530
        "321370" -> R.drawable.stock_321370
        else -> null
    }
    val modifier = Modifier.size(size).clip(CircleShape)
    if (bundled != null) {
        Image(painterResource(bundled), null, modifier, contentScale = ContentScale.Fit)
    } else {
        val url = stockLogoUrl(code)
        val missing = unavailableSince.get(code)?.let { SystemClock.elapsedRealtime() - it < 3_600_000L } == true
        if (url == null || missing) LogoInitials(name, modifier)
        else SubcomposeAsyncImage(
            model = url, contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit,
            loading = { LogoInitials(name, modifier) },
            error = { LogoInitials(name, modifier) },
            onError = { state ->
                val status = (state.result.throwable as? HttpException)?.response?.code
                if (status == 403 || status == 404) unavailableSince.put(code, SystemClock.elapsedRealtime())
            }
        )
    }
}

@Composable
private fun LogoInitials(name: String, modifier: Modifier) {
    Box(modifier.background(StockTraceColors.card), contentAlignment = Alignment.Center) { Note(name.take(2)) }
}
