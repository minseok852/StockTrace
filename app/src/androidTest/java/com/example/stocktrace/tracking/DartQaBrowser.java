package com.example.stocktrace.tracking;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Test-APK browser profile for reading a public filing without configuring personal Chrome. */
public final class DartQaBrowser extends Activity {
    private WebView filing;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        String receipt = getIntent().getStringExtra("receipt");
        if (receipt == null || !receipt.matches("[0-9]{14}")) {
            finish();
            return;
        }
        filing = new WebView(this);
        WebSettings settings = filing.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptCookie(false);
        filing.setWebViewClient(new WebViewClient());
        setContentView(filing);
        filing.loadUrl("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
    }

    @Override
    protected void onDestroy() {
        if (filing != null) {
            filing.destroy();
        }
        super.onDestroy();
    }
}
