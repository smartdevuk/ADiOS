package com.ivor.ivormusic.tv

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ivor.ivormusic.BuildConfig
import com.ivor.ivormusic.data.ConnectionRefusal
import com.ivor.ivormusic.data.ThemePreferences
import kotlinx.coroutines.delay

/** No WebView or external intent until the viewer chooses one. */
@Composable
internal fun TvPlaybackOptions(
    id: String,
    title: String,
    positionMs: Long,
    refusal: ConnectionRefusal?,
    onRetry: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val options = remember(id) {
        youtubeOptions(id, positionMs, ThemePreferences.isLocalOnly(context))
    }
    var embedded by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    if (embedded && options != null) {
        BackHandler { embedded = false }
        EmbeddedPlayer(options) {
            failure = it
            embedded = false
        }
        return
    }

    BackHandler(onBack = onExit)
    val first = remember { FocusRequester() }
    val message = failure ?: when (refusal) {
        ConnectionRefusal.BOT_CHECK -> "YouTube needs verification on this TV. Try the YouTube app to sign in."
        ConnectionRefusal.RATE_LIMITED -> "YouTube is limiting requests. Wait a few minutes before retrying."
        ConnectionRefusal.STREAM_REFUSED -> "YouTube refused this video stream on the TV (403)."
        null -> "ADiOS couldn’t play this video."
    }
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(horizontal = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = colors.onSurface, fontSize = 23.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(message, color = colors.onSurfaceVariant, fontSize = 17.sp, textAlign = TextAlign.Center)
        val button = Modifier.width(318.dp)
        if (options != null) {
            DialogChoice("Play here with YouTube", button.focusRequester(first)) {
                failure = null
                embedded = true
            }
            DialogChoice("Open in YouTube", button) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(options.watchUrl))
                if (runCatching { context.startActivity(intent) }.isFailure) {
                    failure = "No YouTube app or browser is available on this TV."
                }
            }
        }
        DialogChoice("Retry in ADiOS", if (options == null) button.focusRequester(first) else button, onClick = onRetry)
        if (options != null) {
            Text("YouTube’s player may show ads. You can also choose Watch on TV on your phone.",
                fontSize = 14.sp, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

internal data class YoutubeOptions(val id: String, val seconds: Long) {
    val watchUrl = "https://www.youtube.com/watch?v=$id&t=${seconds}s"
}

internal fun youtubeOptions(id: String, ms: Long, localOnly: Boolean): YoutubeOptions? {
    if (localOnly || !id.matches(Regex("[a-zA-Z0-9_-]{11}"))) return null
    return YoutubeOptions(id, ms.coerceAtLeast(0) / 1000)
}

internal fun embedCommand(code: Int): String? = when (code) {
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "toggle"
    KeyEvent.KEYCODE_MEDIA_PLAY -> "play"
    KeyEvent.KEYCODE_MEDIA_PAUSE -> "pause"
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> "rewind"
    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "forward"
    else -> null
}

// The base URL identifies the TV application to the official IFrame API.
// No JavaScript interface, account data or media URLs are passed to the page.
internal fun youtubePage(video: YoutubeOptions, origin: String): String = """
    <!doctype html><html><head>
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <style>body{margin:0;background:black;color:white;font:20px sans-serif}
    #player{position:fixed;inset:0;top:0;left:0;width:100%;height:100%;border:0}</style></head>
    <body><div id="player">Opening YouTube…</div>
    <script>
    var player, statusCode=0;
    function onYouTubeIframeAPIReady(){
      player=new YT.Player('player',{videoId:'${video.id}',width:'100%',height:'100%',
        playerVars:{origin:'$origin',playsinline:1,controls:1,start:${video.seconds},autoplay:1,fs:0},
        events:{onReady:function(e){statusCode=1;e.target.playVideo()},
                onError:function(e){statusCode=-e.data},
                onStateChange:function(e){if(e.data===1)statusCode=1}}});
    }
    function remote(key){
      if(statusCode!==1)return;
      if(key==='toggle')key=[1,3].indexOf(player.getPlayerState())>=0?'pause':'play';
      if(key==='pause')player.pauseVideo();
      if(key==='play')player.playVideo();
      if(key==='rewind'||key==='forward')
        player.seekTo(Math.max(0,player.getCurrentTime()+(key==='forward'?10:-10)),true);
    }
    </script><script src="https://www.youtube.com/iframe_api"></script></body></html>
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EmbeddedPlayer(video: YoutubeOptions, fail: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    var browser by remember { mutableStateOf<WebView?>(null) }
    val unavailable = "The YouTube player couldn’t start here. Try Open in YouTube."
    val origin = "https://${BuildConfig.APPLICATION_ID}"
    AndroidView(
        modifier = Modifier.fillMaxSize().focusRequester(focus).onPreviewKeyEvent {
            val event = it.nativeKeyEvent
            val key = embedCommand(event.keyCode) ?: return@onPreviewKeyEvent false
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount % 5 == 0 &&
                (event.repeatCount == 0 || key == "rewind" || key == "forward")) {
                browser?.evaluateJavascript("window.remote && remote('$key')", null)
            }
            true
        }.focusable(),
        factory = { context ->
            FrameLayout(context).apply {
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                keepScreenOn = true
                try {
                    val web = WebView(context)
                    browser = web
                    web.settings.apply {
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        mediaPlaybackRequiresUserGesture = false
                        domStorageEnabled = true
                        javaScriptEnabled = true
                    }
                    web.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            request.isForMainFrame || request.url.scheme != "https"

                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            removeView(view)
                            view.destroy()
                            if (browser === view) {
                                browser = null
                                fail(unavailable)
                            }
                            return true
                        }
                    }
                    addView(web, FrameLayout.LayoutParams(-1, -1))
                    web.loadDataWithBaseURL("$origin/", youtubePage(video, origin), "text/html", "UTF-8", null)
                } catch (_: Exception) {
                    post { fail(unavailable) }
                }
            }
        },
        onRelease = { container ->
            container.removeAllViews()
            val web = browser
            browser = null
            web?.destroy()
        },
    )
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                browser?.evaluateJavascript("window.remote && remote('pause')", null)
                browser?.onPause()
            } else if (event == Lifecycle.Event.ON_RESUME) browser?.onResume()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        val start = android.os.SystemClock.elapsedRealtime()
        var ready = false
        while (true) {
            delay(if (ready) 1500 else 500)
            if (!ready && android.os.SystemClock.elapsedRealtime() - start > 20_000) {
                fail(unavailable)
                break
            }
            val web = browser ?: continue
            web.evaluateJavascript("window.statusCode || 0") { result ->
                if (browser !== web) return@evaluateJavascript
                val code = result?.toIntOrNull() ?: return@evaluateJavascript
                if (code == 1) ready = true
                if (code < 0) fail("YouTube’s embedded player returned error ${-code}. Try Open in YouTube.")
            }
        }
    }
}
