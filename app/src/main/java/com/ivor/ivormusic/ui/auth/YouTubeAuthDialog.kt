package com.ivor.ivormusic.ui.auth

import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ivor.ivormusic.R
import com.ivor.ivormusic.data.AccountSwitcher
import com.ivor.ivormusic.data.SessionManager

private val failedRenderer = Any()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeAuthDialog(
    onDismiss: () -> Unit,
    onAuthSuccess: () -> Unit,
    addAsNewProfile: Boolean = false
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sessionManager = remember(context) { SessionManager(context) }
    val accountSwitcher = remember(context) { AccountSwitcher(context) }
    var activeView by remember { mutableStateOf<WebView?>(null) }
    var committedView by remember { mutableStateOf<WebView?>(null) }
    var completed by remember { mutableStateOf(false) }
    var entryUrl by remember { mutableStateOf(YOUTUBE_LOGIN_URL) }
    var blockedHost by remember { mutableStateOf<String?>(null) }
    var loginError by remember { mutableStateOf<Int?>(null) }
    var freshAttempt by remember { mutableIntStateOf(0) }
    var cookieJarReady by remember(freshAttempt) { mutableStateOf(false) }
    var pageHost by remember { mutableStateOf("accounts.google.com") }

    // This app has a single WebView, dedicated to sign-in. Clear its own jar
    // before every entry point, and discard Google sign-in data on exit. The
    // system browser and the separately encrypted YouTube profile are untouched.
    DisposableEffect(freshAttempt) {
        val cookies = CookieManager.getInstance()
        var open = true
        cookies.removeAllCookies { if (open) cookieJarReady = true }
        onDispose {
            open = false
            cookies.removeAllCookies { cookies.flush() }
            WebStorage.getInstance().deleteAllData()
        }
    }

    LaunchedEffect(committedView, loginError, lifecycle) {
        val view = committedView ?: return@LaunchedEffect
        if (loginError != null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val atYouTubePage = {
                !completed && activeView === view && committedView === view &&
                    loginError == null && isYouTubeLoginResult(view.url)
            }
            val cookies = awaitYouTubeSession(
                atYouTubePage = atYouTubePage,
                readCookies = { CookieManager.getInstance().getCookie(YOUTUBE_COOKIE_ORIGIN) },
            )
            if (cookies == null) {
                if (atYouTubePage()) loginError = R.string.au_sign_in_no_session
                return@repeatOnLifecycle
            }
            completed = true
            if (addAsNewProfile) accountSwitcher.addYouTubeProfileAndSwitch(cookies)
            else sessionManager.startSession(cookies)
            onAuthSuccess()
        }
    }

    fun blockNavigation(view: WebView, url: String?) {
        if (activeView !== view || completed) return
        blockedHost = signInTargetHost(url)
        committedView = null
        loginError = if (entryUrl == YOUTUBE_SIGN_IN_PAGE) R.string.au_sign_in_return_blocked
            else R.string.au_sign_in_external_page
    }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = SecureFlagPolicy.SecureOn,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.au_sign_in_title),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = pageHost,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // WebView
                Box(modifier = Modifier.weight(1f)) {
                    val error = loginError
                    if (error != null) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(error),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            blockedHost?.let { host ->
                                Text(text = host, style = MaterialTheme.typography.labelSmall)
                            }
                            androidx.compose.foundation.layout.Spacer(Modifier.padding(8.dp))
                            val startFresh = error == R.string.au_sign_in_no_session || error == R.string.au_sign_in_return_blocked
                            Button(onClick = {
                                if (startFresh) {
                                    entryUrl = YOUTUBE_LOGIN_URL
                                    freshAttempt++
                                } else if (error == R.string.au_sign_in_external_page) {
                                    // Keep this attempt's Google approval for the first recovery.
                                    entryUrl = YOUTUBE_SIGN_IN_PAGE
                                }
                                blockedHost = null
                                loginError = null
                            }) {
                                val label = when {
                                    startFresh -> R.string.au_restart_sign_in
                                    error == R.string.au_sign_in_external_page -> R.string.au_return_to_youtube
                                    else -> R.string.action_try_again
                                }
                                Text(stringResource(label))
                            }
                        }
                    } else if (cookieJarReady) {
                        AndroidView(
                            factory = { ctx ->
                                WebView.setWebContentsDebuggingEnabled(false)
                                WebView(ctx).apply {
                                    activeView = this
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): Boolean {
                                            if (request.isForMainFrame && signInHost(request.url.toString()) == null) {
                                                blockNavigation(view, request.url.toString())
                                                return true
                                            }
                                            return false
                                        }

                                        // shouldOverrideUrlLoading is not called for POSTs.
                                        override fun shouldInterceptRequest(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): WebResourceResponse? =
                                            if (request.isForMainFrame && signInHost(request.url.toString()) == null) {
                                                view.post { blockNavigation(view, request.url.toString()) }
                                                WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), null)
                                            } else null

                                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                            if (activeView !== view) return
                                            committedView = null
                                            val host = signInHost(url)
                                            if (host == null) {
                                                view.stopLoading()
                                                blockNavigation(view, url)
                                            } else pageHost = host
                                        }

                                        private fun pageReached(view: WebView, url: String?) {
                                            if (activeView === view && loginError == null &&
                                                isYouTubeLoginResult(url) && isYouTubeLoginResult(view.url)
                                            ) committedView = view
                                        }

                                        override fun onPageCommitVisible(view: WebView, url: String?) = pageReached(view, url)

                                        override fun onPageFinished(view: WebView, url: String?) = pageReached(view, url)

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            // A WebView whose renderer exited is permanently
                                            // unusable. Remove and destroy it before Compose
                                            // creates a replacement; returning true prevents
                                            // WebView's default process-killing behaviour.
                                            view?.let { deadView ->
                                                (deadView.parent as? ViewGroup)?.removeView(deadView)
                                                deadView.tag = failedRenderer
                                                deadView.destroy()
                                            }
                                            if (activeView === view) {
                                                committedView = null
                                                blockedHost = null
                                                loginError = R.string.au_sign_in_renderer_failed
                                            }
                                            return true
                                        }
                                    }
                                    loadUrl(entryUrl)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                            onRelease = { webView ->
                                if (activeView === webView) activeView = null
                                if (committedView === webView) committedView = null
                                if (webView.tag !== failedRenderer) {
                                    webView.stopLoading()
                                    webView.clearHistory()
                                    webView.clearCache(true)
                                    webView.removeAllViews()
                                    webView.destroy()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
