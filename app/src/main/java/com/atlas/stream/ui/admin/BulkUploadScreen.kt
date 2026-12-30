package com.atlas.stream.ui.admin

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.atlas.stream.ui.components.GlassIconButton
import com.atlas.stream.ui.theme.Ivory
import com.atlas.stream.ui.theme.Obsidian

/**
 * Interactive bulk upload page served by Supabase (`web` edge function).
 * The page picks files, uploads them to Cloudflare R2 through signed URLs,
 * and creates the catalog rows with the admin API.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BulkUploadScreen(url: String, onBack: () -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pendingChooser by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        pendingChooser?.onReceiveValue(uris.takeIf { it.isNotEmpty() }?.toTypedArray())
        pendingChooser = null
    }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = {
                    val view = webView
                    if (view != null && view.canGoBack()) view.goBack() else onBack()
                },
                size = 42.dp,
                iconSize = 20.dp,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Bulk upload",
                style = MaterialTheme.typography.titleLarge,
                color = Ivory,
            )
        }

        if (url.isBlank()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "The upload page is not configured (atlas.catalogEndpoint).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ivory,
                    modifier = Modifier.padding(24.dp),
                )
            }
            return@Column
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    webViewClient = WebViewClient()
                    webChromeClient = object : WebChromeClient() {
                        override fun onShowFileChooser(
                            view: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?,
                        ): Boolean {
                            pendingChooser?.onReceiveValue(null)
                            pendingChooser = filePathCallback
                            val mimeTypes = fileChooserParams?.acceptTypes
                                ?.flatMap { it.split(',') }
                                ?.map { it.trim() }
                                ?.filter { it.contains("/") }
                                ?.toTypedArray()
                                ?.takeIf { it.isNotEmpty() }
                                ?: arrayOf("video/*", "image/*")
                            runCatching { fileLauncher.launch(mimeTypes) }
                                .onFailure {
                                    pendingChooser?.onReceiveValue(null)
                                    pendingChooser = null
                                }
                            return true
                        }
                    }
                    loadUrl(url)
                    webView = this
                }
            },
        )
    }
}
