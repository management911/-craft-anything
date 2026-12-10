package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveBreakpointWebView(
    title: String,
    url: String? = null,
    htmlContent: String? = null,
    breakpointWidthPx: Int,
    onBreakpointSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val breakpoints = listOf(
        375 to "Mobile 375px",
        768 to "Tablet 768px",
        1280 to "Desktop 1280px"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${breakpointWidthPx}px",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                breakpoints.forEach { (width, label) ->
                    FilterChip(
                        selected = breakpointWidthPx == width,
                        onClick = { onBreakpointSelected(width) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("breakpoint_$width")
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.TopCenter
            ) {
                val frameWidth = if (breakpointWidthPx <= 420) {
                    minOf(maxWidth, 340.dp)
                } else {
                    maxWidth
                }
                val initialScalePercent = when {
                    breakpointWidthPx >= 1200 -> 45
                    breakpointWidthPx >= 700 -> 65
                    else -> 100
                }

                Box(
                    modifier = Modifier
                        .width(frameWidth)
                        .height(300.dp)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewClient = WebViewClient()
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            }
                        },
                        update = { webView ->
                            webView.setInitialScale(initialScalePercent)
                            if (!htmlContent.isNullOrBlank()) {
                                val key = "html:${htmlContent.hashCode()}:${htmlContent.length}"
                                if (webView.tag != key) {
                                    webView.tag = key
                                    webView.loadDataWithBaseURL(
                                        "https://craft.local/",
                                        htmlContent,
                                        "text/html",
                                        "utf-8",
                                        null
                                    )
                                }
                            } else if (!url.isNullOrBlank()) {
                                val key = "url:$url"
                                if (webView.tag != key) {
                                    webView.tag = key
                                    webView.loadUrl(url)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
