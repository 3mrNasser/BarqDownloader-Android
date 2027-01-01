package com.amrnasser.barq.ui.dialogs

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.amrnasser.barq.data.WebCookieExporter
import com.amrnasser.barq.ui.theme.LocalBarqPalette

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CookieLoginDialog(
    lang: String,
    onSaved: (path: String, count: Int, userAgent: String) -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val context = LocalContext.current
    val isAr = lang != "en"

    var selectedSite by remember { mutableStateOf(WebCookieExporter.sites.first()) }
    var currentUrl by remember { mutableStateOf(selectedSite.loginUrl) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var localError by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = pal.bg,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.surface)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = pal.text)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) "تسجيل الدخول وحفظ الكوكيز" else "Sign In & Save Cookies",
                            color = pal.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (isAr) "سجّل دخولك حتى تفتح الصفحة الرئيسية ثم اضغط حفظ" else "Log in until home loads, then tap Save",
                            color = pal.textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    Button(
                        onClick = {
                            localError = null
                            val ua = webViewRef?.settings?.userAgentString.orEmpty()
                            WebCookieExporter.exportCookiesForSite(context, selectedSite, currentUrl, isAr)
                                .onSuccess { (path, count) -> onSaved(path, count, ua) }
                                .onFailure { err ->
                                    val msg = err.message ?: "Failed to save cookies"
                                    localError = msg
                                    onError(msg)
                                }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isAr) "حفظ الكوكيز" else "Save", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.surface)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(WebCookieExporter.sites, key = { it.id }) { site ->
                        FilterChip(
                            selected = selectedSite.id == site.id,
                            onClick = {
                                localError = null
                                selectedSite = site
                                currentUrl = site.loginUrl
                                webViewRef?.loadUrl(site.loginUrl)
                            },
                            label = { Text(if (isAr) site.arName else site.enName, fontSize = 12.sp) }
                        )
                    }
                }

                if (!localError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = pal.dangerBg,
                        border = BorderStroke(1.dp, pal.dangerBorder),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = localError!!,
                            color = pal.dangerText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        color = pal.accent,
                        trackColor = pal.progBg,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    HorizontalDivider(color = pal.border)
                }

                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.userAgentString = settings.userAgentString.replace("; wv", "")

                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    CookieManager.getInstance().flush()
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageProgress = newProgress
                                }
                            }
                            loadUrl(selectedSite.loginUrl)
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}