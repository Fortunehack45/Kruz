package com.kruz.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.kruz.app.data.KruzSupabaseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

private const val KRUZ_RTC_BASE_URL = "https://app.kruzsocial.xyz/"
private const val KRUZ_RTC_WS_BASE = "wss://kruz-production.up.railway.app/v1/rtc/ws"

/**
 * Reusable real-time WebRTC audio/video bridge backed by Android Chromium WebView.
 * Speaks the exact same `/v1/rtc/ws` signaling protocol as Web (`kruzRtcEngine.ts`),
 * enabling seamless Android <-> Android, Android <-> Web, and Web <-> Web Calls & Spaces.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun KruzRtcBridge(
    roomKey: String,
    mode: String,
    role: String,
    displayName: String,
    muted: Boolean,
    camOn: Boolean,
    speakerOn: Boolean,
    showVideoSurface: Boolean,
    modifier: Modifier = Modifier,
    facingMode: String = "user",
    layoutMode: String = "default",
    recordEnabled: Boolean = false,
    spaceId: String = "",
    stopAndUploadNonce: Int = 0,
    onConnectionChange: (connected: Boolean, peerCount: Int, statusText: String) -> Unit = { _, _, _ -> },
    onSpeakingPeersChange: (Set<String>) -> Unit = {},
    onRemoteVideoChange: (Boolean) -> Unit = {},
    onLocalVideoChange: (Boolean) -> Unit = {},
    onRecordingStateChange: (isRecording: Boolean, byteCount: Int) -> Unit = { _, _ -> },
    onRecordingFinished: (audioUrl: String?, durationSec: Int) -> Unit = { _, _ -> },
) {
    val ctx = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val audioManager = remember(ctx) { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val latestOnConn by rememberUpdatedState(onConnectionChange)
    val latestOnSpeak by rememberUpdatedState(onSpeakingPeersChange)
    val latestOnRemoteVideo by rememberUpdatedState(onRemoteVideoChange)
    val latestOnLocalVideo by rememberUpdatedState(onLocalVideoChange)
    val latestOnRecState by rememberUpdatedState(onRecordingStateChange)
    val latestOnRecDone by rememberUpdatedState(onRecordingFinished)
    val uploadExecutor = remember(roomKey) { Executors.newSingleThreadExecutor() }
    val uploadScope = remember(roomKey) { CoroutineScope(SupervisorJob() + uploadExecutor.asCoroutineDispatcher()) }

    val token = remember(roomKey) { KruzSupabaseClient.accessToken.orEmpty() }
    val uid = remember(roomKey) { KruzSupabaseClient.currentUserId.orEmpty() }

    // Configure voice communication audio routing (speakerphone vs earpiece)
    DisposableEffect(roomKey) {
        val prevMode = audioManager.mode
        @Suppress("DEPRECATION")
        val prevSpeaker = audioManager.isSpeakerphoneOn
        runCatching { audioManager.mode = AudioManager.MODE_IN_COMMUNICATION }
        onDispose {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = prevSpeaker
                }
                audioManager.mode = prevMode
            }
        }
    }

    LaunchedEffect(speakerOn, roomKey) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (speakerOn) {
                    val speaker = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) audioManager.setCommunicationDevice(speaker)
                } else {
                    val earpiece = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    if (earpiece != null) audioManager.setCommunicationDevice(earpiece)
                    else audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = speakerOn
            }
        }
    }

    val htmlPayload = remember(roomKey, mode, token, recordEnabled, spaceId) {
        val cfg = JSONObject()
            .put("wsBase", KRUZ_RTC_WS_BASE)
            .put("room", roomKey)
            .put("token", token)
            .put("userId", uid)
            .put("supabaseUrl", KruzSupabaseClient.SUPABASE_URL)
            .put("anonKey", KruzSupabaseClient.PUBLISHABLE_KEY)
            .put("recordEnabled", recordEnabled)
            .put("spaceId", spaceId)
            .put("mode", mode)
            .put("role", role)
            .put("name", displayName.take(40))
            .put("muted", muted)
            .put("camOn", camOn)
            .put("facingMode", facingMode)
            .put("layoutMode", layoutMode)
            .put("showVideo", showVideoSurface)
            .toString()
        buildRtcHtml(cfg)
    }

    LaunchedEffect(stopAndUploadNonce) {
        if (stopAndUploadNonce > 0) {
            val wv = webViewRef.value
            if (wv != null) {
                wv.evaluateJavascript("window.kruzRtc && window.kruzRtc.stopAndUploadRecording ? window.kruzRtc.stopAndUploadRecording() : (window.KruzAndroidRtc && window.KruzAndroidRtc.onRecordingDone('', 0));", null)
            } else {
                latestOnRecDone(null, 0)
            }
        }
    }

    // Push live mute / camera / role changes into active JS WebRTC engine
    LaunchedEffect(muted) {
        webViewRef.value?.evaluateJavascript(
            "window.kruzRtc && window.kruzRtc.setMuted($muted);",
            null,
        )
    }

    LaunchedEffect(camOn) {
        webViewRef.value?.evaluateJavascript(
            "window.kruzRtc && window.kruzRtc.setCamera($camOn);",
            null,
        )
    }

    LaunchedEffect(role) {
        val safeRole = JSONObject.quote(role)
        webViewRef.value?.evaluateJavascript(
            "window.kruzRtc && window.kruzRtc.setRole($safeRole);",
            null,
        )
    }

    LaunchedEffect(showVideoSurface) {
        webViewRef.value?.evaluateJavascript(
            "window.kruzRtc && window.kruzRtc.setShowVideo($showVideoSurface);",
            null,
        )
    }

    LaunchedEffect(facingMode) {
        val safeFacing = JSONObject.quote(facingMode)
        webViewRef.value?.evaluateJavascript(
            "window.kruzRtc && window.kruzRtc.setFacingMode && window.kruzRtc.setFacingMode($safeFacing);",
            null,
        )
    }

    DisposableEffect(roomKey) {
        onDispose {
            uploadScope.cancel()
            uploadExecutor.shutdownNow()
            val wv = webViewRef.value
            webViewRef.value = null
            if (wv != null) {
                runCatching {
                    wv.evaluateJavascript("window.kruzRtc && window.kruzRtc.destroy();", null)
                    wv.stopLoading()
                    wv.removeJavascriptInterface("KruzAndroidRtc")
                    (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                    wv.clearHistory()
                    wv.loadUrl("about:blank")
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { viewCtx ->
            WebView(viewCtx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(
                    if (showVideoSurface && layoutMode != "vibe-split") android.graphics.Color.parseColor("#0C0C0E")
                    else android.graphics.Color.TRANSPARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                @Suppress("DEPRECATION")
                settings.databaseEnabled = true
                settings.allowFileAccess = false

                addJavascriptInterface(
                    object {
                        private var recTempFile: File? = null
                        private var recStream: FileOutputStream? = null
                        private var recMime: String = "audio/mp4"
                        private var recExt: String = "m4a"
                        private var recDurSec: Int = 0

                        @JavascriptInterface
                        fun onStatus(connected: Boolean, peerCount: Int, statusText: String) {
                            mainHandler.post {
                                latestOnConn(connected, peerCount, statusText)
                            }
                        }

                        @JavascriptInterface
                        fun onSpeaking(csvIds: String) {
                            val ids = if (csvIds.isBlank()) {
                                emptySet()
                            } else {
                                csvIds.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                            }
                            mainHandler.post {
                                latestOnSpeak(ids)
                            }
                        }

                        @JavascriptInterface
                        fun onRemoteVideo(hasVideo: Boolean) {
                            mainHandler.post {
                                latestOnRemoteVideo(hasVideo)
                            }
                        }

                        @JavascriptInterface
                        fun onLocalVideo(hasVideo: Boolean) {
                            mainHandler.post {
                                latestOnLocalVideo(hasVideo)
                            }
                        }

                        @JavascriptInterface
                        fun onRecordingState(isRecording: Boolean, byteCount: Int) {
                            mainHandler.post {
                                latestOnRecState(isRecording, byteCount.coerceAtLeast(0))
                            }
                        }

                        @JavascriptInterface
                        fun beginRecordingTransfer(mime: String, ext: String, durationSec: Int) {
                            val safeExt = ext.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "m4a" }
                            val safeMime = mime.substringBefore(';').trim().lowercase().ifBlank { "audio/mp4" }
                            val dur = durationSec.coerceAtLeast(1)
                            uploadScope.launch {
                                runCatching { recStream?.close() }
                                runCatching { recTempFile?.delete() }
                                val f = File(ctx.cacheDir, "space_rec_${System.currentTimeMillis()}.$safeExt")
                                recTempFile = f
                                recMime = safeMime
                                recExt = safeExt
                                recDurSec = dur
                                recStream = runCatching { FileOutputStream(f) }.getOrNull()
                            }
                        }

                        @JavascriptInterface
                        fun appendRecordingChunk(base64Slice: String) {
                            if (base64Slice.isEmpty()) return
                            uploadScope.launch {
                                val out = recStream ?: return@launch
                                runCatching {
                                    val bytes = Base64.decode(base64Slice, Base64.DEFAULT)
                                    if (bytes.isNotEmpty()) out.write(bytes)
                                }
                            }
                        }

                        @JavascriptInterface
                        fun finishRecordingTransfer() {
                            uploadScope.launch {
                                val f = recTempFile
                                val out = recStream
                                val mime = recMime
                                val ext = recExt
                                val dur = recDurSec
                                recTempFile = null
                                recStream = null
                                runCatching { out?.flush() }
                                runCatching { out?.close() }
                                val uploadedUrl: String? = try {
                                    if (f != null && f.exists() && f.length() >= 64L) {
                                        val fileName = "${spaceId.ifBlank { "space" }}_${System.currentTimeMillis()}.$ext"
                                        KruzSupabaseClient.uploadMediaStream(
                                            folder = "spaces",
                                            fileName = fileName,
                                            contentType = mime,
                                            contentLength = f.length(),
                                            onProgress = null,
                                        ) { f.inputStream() }
                                    } else {
                                        null
                                    }
                                } finally {
                                    runCatching { f?.delete() }
                                }
                                mainHandler.post {
                                    latestOnRecState(false, 0)
                                    latestOnRecDone(uploadedUrl?.takeIf { it.isNotBlank() }, dur)
                                }
                            }
                        }

                        @JavascriptInterface
                        fun onRecordingDone(publicUrl: String, durationSec: Int) {
                            mainHandler.post {
                                latestOnRecState(false, 0)
                                latestOnRecDone(publicUrl.takeIf { it.isNotBlank() }, durationSec.coerceAtLeast(0))
                            }
                        }
                    },
                    "KruzAndroidRtc",
                )

                webChromeClient = object : WebChromeClient() {
                    override fun getDefaultVideoPoster(): Bitmap =
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

                    override fun onPermissionRequest(request: PermissionRequest?) {
                        if (request == null) return
                        mainHandler.post {
                            val allowed = request.resources.filter { res ->
                                res == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                                    ((mode == "call" || mode == "vibe") && res == PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                            }.toTypedArray()
                            if (allowed.isNotEmpty()) {
                                runCatching { request.grant(allowed) }
                            } else {
                                runCatching { request.deny() }
                            }
                        }
                    }
                }

                loadDataWithBaseURL(KRUZ_RTC_BASE_URL, htmlPayload, "text/html", "UTF-8", null)
                webViewRef.value = this
            }
        },
        update = { wv ->
            if (wv.layoutParams == null ||
                wv.layoutParams.width != android.view.ViewGroup.LayoutParams.MATCH_PARENT ||
                wv.layoutParams.height != android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ) {
                wv.layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            wv.setBackgroundColor(
                if (showVideoSurface && layoutMode != "vibe-split") android.graphics.Color.parseColor("#0C0C0E")
                else android.graphics.Color.TRANSPARENT,
            )
        },
    )
}

private fun buildRtcHtml(configJson: String): String = """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
<style>
  * { box-sizing: border-box; }
  html, body {
    margin: 0; padding: 0; width: 100%; height: 100%;
    background: #0C0C0E; overflow: hidden;
    font-family: -apple-system, BlinkMacSystemFont, sans-serif;
  }
  #stage {
    position: fixed; inset: 0; width: 100vw; height: 100vh; height: 100dvh;
    background: #0C0C0E; overflow: hidden;
    display: grid; gap: 8px; padding: 6px;
    grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
    align-content: center;
  }
  #stage.stage-1on1, #stage.stage-solo {
    display: block; padding: 0; gap: 0;
  }
  #stage.stage-vibe-split {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 2px;
    padding: 0;
    background: transparent;
  }
  #stage.stage-vibe-split .tile {
    border-radius: 0;
    min-height: 0;
    height: 100%;
    background: transparent;
  }
  #stage.stage-vibe-split .tile .label,
  #stage.stage-vibe-split .tile .avatar-fallback {
    display: none;
  }
  .tile {
    position: relative; width: 100%; height: 100%; min-height: 160px;
    border-radius: 18px; overflow: hidden; background: #151519;
    display: flex; align-items: center; justify-content: center;
  }
  .tile.remote-full {
    position: absolute; inset: 0; width: 100%; height: 100%; min-height: 0;
    border-radius: 0;
  }
  .tile.local-pip {
    position: absolute; top: 14px; right: 14px; width: 108px; height: 152px; min-height: 0;
    border-radius: 16px; border: 2px solid rgba(255,255,255,0.22);
    box-shadow: 0 10px 28px rgba(0,0,0,0.45); z-index: 6;
  }
  .tile video {
    width: 100%; height: 100%; object-fit: cover; background: transparent;
    opacity: 0; transition: opacity 0.16s ease;
  }
  .tile video.has-frame { opacity: 1; }
  video::-webkit-media-controls,
  video::-webkit-media-controls-panel,
  video::-webkit-media-controls-play-button,
  video::-webkit-media-controls-start-playback-button {
    display: none !important;
    -webkit-appearance: none;
    opacity: 0 !important;
    pointer-events: none;
  }
  .tile.local.mirror video { transform: scaleX(-1); }
  .label {
    position: absolute; left: 10px; bottom: 10px;
    background: rgba(0,0,0,0.62); color: #fff;
    font-size: 11px; font-weight: 700; padding: 3px 9px; border-radius: 99px;
  }
  .avatar-fallback {
    color: #fff; font-size: 20px; font-weight: 800;
    width: 60px; height: 60px; border-radius: 50%;
    background: #2E323B; display: flex; align-items: center; justify-content: center;
  }
  #audioBin { display: none; }
</style>
</head>
<body>
<div id="stage"></div>
<div id="audioBin"></div>
<script>
(function () {
  var CFG = $configJson;
  var state = {
    destroyed: false,
    connected: false,
    selfId: '',
    role: CFG.role || 'listener',
    muted: !!CFG.muted,
    camOn: !!CFG.camOn,
    facingMode: (CFG.facingMode === 'environment' ? 'environment' : 'user'),
    layoutMode: CFG.layoutMode || 'default',
    showVideo: !!CFG.showVideo,
    lastRemoteVideo: false,
    lastLocalVideo: false,
    ws: null,
    retries: 0,
    retryTimer: null,
    iceServers: [
      { urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] },
      { urls: 'stun:stun.cloudflare.com:3478' }
    ],
    localStream: null,
    peers: {},
    pcs: {},
    pendingIce: {},
    remoteStreams: {},
    audioEls: {},
    audioCtx: null,
    mixDest: null,
    mixedSources: {},
    recorder: null,
    recChunks: [],
    recBytes: 0,
    recSource: '',
    recWatchdog: null,
    recFinished: false,
    recStartMs: 0,
    analysers: {},
    speakingKey: ''
  };

  var stage = document.getElementById('stage');
  var audioBin = document.getElementById('audioBin');

  function postStatus(text) {
    var count = Object.keys(state.peers).length;
    var label = text || (!state.connected ? 'Connecting...' : count === 0 ? (CFG.mode === 'space' ? 'Audio Live' : 'Waiting for others...') : ('Connected (' + (count + 1) + ')'));
    if (window.KruzAndroidRtc && window.KruzAndroidRtc.onStatus) {
      window.KruzAndroidRtc.onStatus(!!state.connected, count, label);
    }
  }

  function computeRemoteHasVideo() {
    var peerIds = Object.keys(state.peers);
    for (var i = 0; i < peerIds.length; i++) {
      var pid = peerIds[i];
      var p = state.peers[pid];
      var stream = state.remoteStreams[pid];
      if (!stream || !stream.getVideoTracks) continue;
      var hasLive = stream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; });
      if (hasLive && (!p || p.camOn !== false)) return true;
    }
    return false;
  }

  function notifyRemoteVideo() {
    var hasVid = computeRemoteHasVideo();
    if (hasVid !== state.lastRemoteVideo) {
      state.lastRemoteVideo = hasVid;
      if (window.KruzAndroidRtc && window.KruzAndroidRtc.onRemoteVideo) {
        window.KruzAndroidRtc.onRemoteVideo(hasVid);
      }
    }
  }

  function computeLocalHasVideo() {
    return !!(state.localStream && state.camOn && state.localStream.getVideoTracks && state.localStream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; }));
  }

  function notifyLocalVideo() {
    var hasVid = computeLocalHasVideo();
    if (hasVid !== state.lastLocalVideo) {
      state.lastLocalVideo = hasVid;
      if (window.KruzAndroidRtc && window.KruzAndroidRtc.onLocalVideo) {
        window.KruzAndroidRtc.onLocalVideo(hasVid);
      }
    }
  }

  function createVideoEl(stream) {
    var v = document.createElement('video');
    v.autoplay = true;
    v.playsInline = true;
    v.setAttribute('playsinline', 'true');
    v.muted = true; // audio plays cleanly through <audio> bin
    v.controls = false;
    v.disablePictureInPicture = true;
    v.poster = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';
    v.srcObject = stream;
    var reveal = function () {
      if (v.videoWidth > 0 && v.videoHeight > 0) v.classList.add('has-frame');
    };
    v.addEventListener('loadeddata', reveal);
    v.addEventListener('playing', reveal);
    v.addEventListener('resize', reveal);
    v.onloadedmetadata = function () { reveal(); v.play().catch(function () {}); };
    return v;
  }

  function buildPeerTile(pid, extraClass) {
    var p = state.peers[pid] || {};
    var stream = state.remoteStreams[pid];
    var hasVid = stream && stream.getVideoTracks && stream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; }) && p.camOn !== false;
    var tile = document.createElement('div');
    tile.className = 'tile' + (extraClass ? (' ' + extraClass) : '');
    if (hasVid) {
      var v = createVideoEl(stream);
      tile.appendChild(v);
      v.play().catch(function () {});
    } else {
      var av = document.createElement('div');
      av.className = 'avatar-fallback';
      av.textContent = (p.displayName || 'U').slice(0, 2).toUpperCase();
      tile.appendChild(av);
    }
    var lbl = document.createElement('span');
    lbl.className = 'label';
    lbl.textContent = p.displayName || 'Caller';
    tile.appendChild(lbl);
    return tile;
  }

  function buildLocalTile(extraClass) {
    var mirrorClass = state.facingMode === 'user' ? ' mirror' : '';
    var lTile = document.createElement('div');
    lTile.className = 'tile local' + mirrorClass + (extraClass ? (' ' + extraClass) : '');
    var lHasVid = state.localStream && state.camOn && state.localStream.getVideoTracks && state.localStream.getVideoTracks().some(function (t) { return t.readyState === 'live'; });
    if (lHasVid) {
      var lv = createVideoEl(state.localStream);
      lTile.appendChild(lv);
      lv.play().catch(function () {});
    } else {
      var lav = document.createElement('div');
      lav.className = 'avatar-fallback';
      lav.textContent = 'ME';
      lTile.appendChild(lav);
    }
    var ll = document.createElement('span');
    ll.className = 'label';
    ll.textContent = 'You';
    lTile.appendChild(ll);
    return lTile;
  }

  function renderStage() {
    notifyRemoteVideo();
    notifyLocalVideo();
    if (!state.showVideo) {
      stage.style.display = 'none';
      return;
    }
    stage.innerHTML = '';
    var peerIds = Object.keys(state.peers);
    if (state.layoutMode === 'vibe-split') {
      stage.className = 'stage-vibe-split';
      stage.style.display = 'grid';
      // Left slot: matched peer video (or transparent so native avatar card shows through)
      if (peerIds.length >= 1) {
        var leftSlot = document.createElement('div');
        leftSlot.className = 'tile';
        var lp = state.peers[peerIds[0]] || {};
        var lStream = state.remoteStreams[peerIds[0]];
        var lHasVid = lStream && lStream.getVideoTracks && lStream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; }) && lp.camOn !== false;
        if (lHasVid) {
          var rv = createVideoEl(lStream);
          leftSlot.appendChild(rv);
          rv.play().catch(function () {});
        }
        stage.appendChild(leftSlot);
      } else {
        var emptyLeft = document.createElement('div');
        emptyLeft.className = 'tile';
        stage.appendChild(emptyLeft);
      }
      // Right slot: local self video (or transparent so native avatar card shows through)
      var rightSlot = document.createElement('div');
      rightSlot.className = 'tile local' + (state.facingMode === 'user' ? ' mirror' : '');
      if (computeLocalHasVideo()) {
        var lv2 = createVideoEl(state.localStream);
        rightSlot.appendChild(lv2);
        lv2.play().catch(function () {});
      }
      stage.appendChild(rightSlot);
      return;
    }
    if (CFG.mode === 'call' && peerIds.length === 0) {
      stage.className = 'stage-solo';
      stage.style.display = 'block';
      stage.appendChild(buildLocalTile('remote-full'));
    } else if (CFG.mode === 'call' && peerIds.length === 1) {
      stage.className = 'stage-1on1';
      stage.style.display = 'block';
      stage.appendChild(buildPeerTile(peerIds[0], 'remote-full'));
      if (state.camOn) {
        stage.appendChild(buildLocalTile('local-pip'));
      }
    } else {
      stage.className = 'stage-grid';
      stage.style.display = 'grid';
      peerIds.forEach(function (pid) {
        stage.appendChild(buildPeerTile(pid, ''));
      });
      if (CFG.mode === 'call' && state.camOn) {
        stage.appendChild(buildLocalTile(''));
      }
    }
  }

  function pickRecorderMime() {
    if (typeof MediaRecorder === 'undefined') return '';
    var cands = ['audio/mp4;codecs=mp4a.40.2', 'audio/mp4;codecs=aac', 'audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg'];
    for (var i = 0; i < cands.length; i++) {
      try {
        if (!MediaRecorder.isTypeSupported || MediaRecorder.isTypeSupported(cands[i])) return cands[i];
      } catch (e) {}
    }
    return '';
  }

  function startRecorderOn(recStream, sourceLabel) {
    if (!recStream || typeof MediaRecorder === 'undefined') return;
    var mime = pickRecorderMime();
    var mr = mime
      ? new MediaRecorder(recStream, { mimeType: mime, audioBitsPerSecond: 48000 })
      : new MediaRecorder(recStream);
    state.recChunks = [];
    state.recBytes = 0;
    state.recSource = sourceLabel;
    state.recFinished = false;
    mr.ondataavailable = function (ev) {
      if (ev.data && ev.data.size > 0) {
        state.recChunks.push(ev.data);
        state.recBytes += ev.data.size;
        if (window.KruzAndroidRtc && window.KruzAndroidRtc.onRecordingState) {
          window.KruzAndroidRtc.onRecordingState(true, state.recBytes);
        }
      }
    };
    mr.start(1000);
    state.recorder = mr;
    state.recStartMs = Date.now();
    if (window.KruzAndroidRtc && window.KruzAndroidRtc.onRecordingState) {
      window.KruzAndroidRtc.onRecordingState(true, 0);
    }
    if (sourceLabel === 'mix' && state.localStream) {
      if (state.recWatchdog) clearTimeout(state.recWatchdog);
      state.recWatchdog = setTimeout(function () {
        if (state.recorder === mr && state.recBytes === 0 && state.localStream && !state.destroyed) {
          try { mr.stop(); } catch (e) {}
          state.recorder = null;
          try { startRecorderOn(state.localStream, 'local'); } catch (e2) {}
        }
      }, 2500);
    }
  }

  function ensureMixAndRecord(id, stream) {
    try {
      if (CFG.mode !== 'space' || !CFG.recordEnabled || state.role !== 'speaker') return;
      if (!stream || !stream.getAudioTracks || stream.getAudioTracks().length === 0) return;
      if (typeof MediaRecorder === 'undefined') return;
      var Ctx = window.AudioContext || window.webkitAudioContext;
      if (Ctx) {
        if (!state.audioCtx) state.audioCtx = new Ctx();
        if (state.audioCtx.state === 'suspended') state.audioCtx.resume().catch(function () {});
      }
      var useMix = state.audioCtx && state.audioCtx.state === 'running';
      if (useMix) {
        if (!state.mixDest) state.mixDest = state.audioCtx.createMediaStreamDestination();
        if (!state.mixedSources[id]) {
          var mixSrc = state.audioCtx.createMediaStreamSource(stream);
          mixSrc.connect(state.mixDest);
          state.mixedSources[id] = mixSrc;
        }
      }
      if (!state.recorder) {
        var targetStream = useMix ? state.mixDest.stream : (state.localStream || stream);
        startRecorderOn(targetStream, useMix ? 'mix' : 'local');
      }
    } catch (e) {}
  }

  function attachAnalyser(id, stream) {
    try {
      if (!stream || !stream.getAudioTracks || stream.getAudioTracks().length === 0) return;
      var Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx) return;
      if (!state.audioCtx) state.audioCtx = new Ctx();
      if (state.audioCtx.state === 'suspended') state.audioCtx.resume().catch(function () {});
      var src = state.audioCtx.createMediaStreamSource(stream);
      var analyser = state.audioCtx.createAnalyser();
      analyser.fftSize = 256;
      src.connect(analyser);
      state.analysers[id] = { analyser: analyser, buf: new Uint8Array(analyser.frequencyBinCount) };
      ensureMixAndRecord(id, stream);
    } catch (e) {}
  }

  var speakTimer = setInterval(function () {
    if (state.destroyed) return;
    var active = [];
    Object.keys(state.analysers).forEach(function (id) {
      if (id === '__self__' && state.muted) return;
      var entry = state.analysers[id];
      entry.analyser.getByteTimeDomainData(entry.buf);
      var sum = 0;
      for (var i = 0; i < entry.buf.length; i++) {
        var v = (entry.buf[i] - 128) / 128;
        sum += v * v;
      }
      if (Math.sqrt(sum / entry.buf.length) > 0.032) {
        active.push(id === '__self__' ? (state.selfId || '__self__') : id);
      }
    });
    var key = active.join(',');
    if (key !== state.speakingKey) {
      state.speakingKey = key;
      if (window.KruzAndroidRtc && window.KruzAndroidRtc.onSpeaking) {
        window.KruzAndroidRtc.onSpeaking(key);
      }
    }
  }, 190);

  function ensureLocalMedia() {
    if (state.localStream) return Promise.resolve();
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) return Promise.resolve();
    return navigator.mediaDevices.getUserMedia({
      audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
      video: (CFG.mode === 'call' && state.camOn) ? { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: state.facingMode } : false
    }).then(function (stream) {
      if (state.destroyed) {
        stream.getTracks().forEach(function (t) { t.stop(); });
        return;
      }
      stream.getAudioTracks().forEach(function (t) { t.enabled = !state.muted; });
      state.localStream = stream;
      attachAnalyser('__self__', stream);
      renderStage();
    }).catch(function () {
      postStatus('Mic blocked');
    });
  }

  function sendWs(obj) {
    if (state.ws && state.ws.readyState === 1) {
      try { state.ws.send(JSON.stringify(obj)); } catch (e) {}
    }
  }

  function shouldOffer(peer) {
    if (CFG.mode === 'call') return state.selfId > peer.userId;
    var iSpeak = state.role === 'speaker';
    var theySpeak = peer.role === 'speaker';
    if (iSpeak && !theySpeak) return true;
    if (!iSpeak && theySpeak) return false;
    return state.selfId > peer.userId;
  }

  function ensureAudioEl(pid, stream) {
    var el = state.audioEls[pid];
    if (!el) {
      el = document.createElement('audio');
      el.autoplay = true;
      el.setAttribute('playsinline', 'true');
      el.muted = false;
      el.volume = 1.0;
      audioBin.appendChild(el);
      state.audioEls[pid] = el;
    }
    if (el.srcObject !== stream) {
      el.srcObject = stream;
      el.play().catch(function () {});
    }
  }

  function ensurePc(pid) {
    if (state.pcs[pid]) return state.pcs[pid];
    var pc = new RTCPeerConnection({ iceServers: state.iceServers });
    state.pcs[pid] = pc;
    if (state.localStream && (CFG.mode === 'call' || state.role === 'speaker')) {
      state.localStream.getTracks().forEach(function (t) { pc.addTrack(t, state.localStream); });
    }
    pc.onicecandidate = function (ev) {
      if (ev.candidate) sendWs({ type: 'ice', to: pid, candidate: ev.candidate });
    };
    pc.ontrack = function (ev) {
      var stream = (ev.streams && ev.streams[0]) ? ev.streams[0] : new MediaStream([ev.track]);
      state.remoteStreams[pid] = stream;
      if (ev.track && ev.track.kind === 'video') {
        ev.track.onunmute = function () { renderStage(); };
        ev.track.onmute = function () { renderStage(); };
        ev.track.onended = function () { renderStage(); };
      }
      ensureAudioEl(pid, stream);
      attachAnalyser(pid, stream);
      renderStage();
      postStatus();
    };
    pc.onconnectionstatechange = function () {
      if (pc.connectionState === 'failed' && state.peers[pid] && shouldOffer(state.peers[pid])) {
        sendOffer(pid, true);
      }
    };
    return pc;
  }

  function sendOffer(pid, iceRestart) {
    var pc = ensurePc(pid);
    pc.createOffer({
      offerToReceiveAudio: true,
      offerToReceiveVideo: CFG.mode === 'call',
      iceRestart: !!iceRestart
    }).then(function (offer) {
      return pc.setLocalDescription(offer).then(function () {
        sendWs({ type: 'offer', to: pid, sdp: pc.localDescription });
      });
    }).catch(function () {});
  }

  function flushIce(pid) {
    var pc = state.pcs[pid];
    var list = state.pendingIce[pid];
    if (!pc || !pc.remoteDescription || !list || !list.length) return;
    delete state.pendingIce[pid];
    list.forEach(function (c) {
      pc.addIceCandidate(new RTCIceCandidate(c)).catch(function () {});
    });
  }

  function removePeer(pid) {
    delete state.peers[pid];
    delete state.pendingIce[pid];
    delete state.remoteStreams[pid];
    delete state.analysers[pid];
    if (state.pcs[pid]) {
      try { state.pcs[pid].close(); } catch (e) {}
      delete state.pcs[pid];
    }
    if (state.audioEls[pid]) {
      try { state.audioEls[pid].pause(); state.audioEls[pid].srcObject = null; state.audioEls[pid].remove(); } catch (e) {}
      delete state.audioEls[pid];
    }
    renderStage();
  }

  function handleSignal(msg) {
    var type = msg.type || '';
    if (type === 'room-peers') {
      state.selfId = msg.selfId || '';
      if (Array.isArray(msg.iceServers) && msg.iceServers.length > 0) state.iceServers = msg.iceServers;
      state.peers = {};
      (msg.peers || []).forEach(function (p) {
        if (!p || !p.userId || p.userId === state.selfId) return;
        state.peers[p.userId] = p;
        if (shouldOffer(p)) sendOffer(p.userId, false);
      });
      renderStage();
      postStatus();
    } else if (type === 'peer-joined') {
      if (!msg.userId || msg.userId === state.selfId) return;
      var p = { userId: msg.userId, role: msg.role || 'listener', displayName: msg.displayName || 'Caller', muted: !!msg.muted, camOn: !!msg.camOn };
      state.peers[p.userId] = p;
      if (shouldOffer(p)) sendOffer(p.userId, false);
      renderStage();
      postStatus();
    } else if (type === 'peer-left') {
      removePeer(msg.userId);
      postStatus();
    } else if (type === 'media-state') {
      if (state.peers[msg.from]) {
        state.peers[msg.from].muted = !!msg.muted;
        state.peers[msg.from].camOn = !!msg.camOn;
        renderStage();
      }
    } else if (type === 'role-change') {
      if (state.peers[msg.from]) {
        state.peers[msg.from].role = msg.role;
      }
    } else if (type === 'offer') {
      var pc = ensurePc(msg.from);
      pc.setRemoteDescription(new RTCSessionDescription(msg.sdp)).then(function () {
        flushIce(msg.from);
        return pc.createAnswer();
      }).then(function (ans) {
        return pc.setLocalDescription(ans).then(function () {
          sendWs({ type: 'answer', to: msg.from, sdp: pc.localDescription });
        });
      }).catch(function () {});
    } else if (type === 'answer') {
      var apc = state.pcs[msg.from];
      if (!apc) return;
      apc.setRemoteDescription(new RTCSessionDescription(msg.sdp)).then(function () {
        flushIce(msg.from);
      }).catch(function () {});
    } else if (type === 'ice') {
      var ipc = state.pcs[msg.from];
      if (ipc && ipc.remoteDescription) {
        ipc.addIceCandidate(new RTCIceCandidate(msg.candidate)).catch(function () {});
      } else {
        if (!state.pendingIce[msg.from]) state.pendingIce[msg.from] = [];
        state.pendingIce[msg.from].push(msg.candidate);
      }
    }
  }

  function connectWs() {
    if (state.destroyed || !CFG.token) {
      if (!CFG.token) postStatus('Sign in required');
      return;
    }
    var url = CFG.wsBase
      + '?room=' + encodeURIComponent(CFG.room)
      + '&token=' + encodeURIComponent(CFG.token)
      + '&role=' + encodeURIComponent(state.role)
      + '&name=' + encodeURIComponent(CFG.name || 'Kruz')
      + '&muted=' + (state.muted ? '1' : '0')
      + '&cam=' + (state.camOn ? '1' : '0');
    try {
      var ws = new WebSocket(url);
      state.ws = ws;
      ws.onopen = function () {
        if (state.destroyed) { ws.close(); return; }
        state.connected = true;
        state.retries = 0;
        postStatus();
      };
      ws.onmessage = function (ev) {
        if (state.destroyed) return;
        try { handleSignal(JSON.parse(ev.data || '{}')); } catch (e) {}
      };
      ws.onerror = function () {
        state.connected = false;
        postStatus('Reconnecting...');
      };
      ws.onclose = function () {
        state.connected = false;
        state.ws = null;
        if (!state.destroyed && state.retries < 5) {
          state.retries += 1;
          state.retryTimer = setTimeout(connectWs, Math.min(8000, state.retries * 1200));
          postStatus('Reconnecting...');
        }
      };
    } catch (e) {
      postStatus('Connection failed');
    }
  }

  window.kruzRtc = {
    setMuted: function (m) {
      state.muted = !!m;
      if (state.localStream) {
        state.localStream.getAudioTracks().forEach(function (t) { t.enabled = !state.muted; });
      }
      sendWs({ type: 'media-state', muted: state.muted, camOn: state.camOn });
    },
    setCamera: function (c) {
      state.camOn = !!c;
      if (CFG.mode !== 'call') return;
      var vt = state.localStream && state.localStream.getVideoTracks ? state.localStream.getVideoTracks().find(function (t) { return t.readyState === 'live'; }) : null;
      if (state.camOn) {
        state.showVideo = true;
        if (vt) {
          vt.enabled = true;
          Object.keys(state.pcs).forEach(function (pid) {
            var pc = state.pcs[pid];
            var sender = pc.getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
            if (sender) {
              sender.replaceTrack(vt).catch(function () {});
            } else {
              pc.addTrack(vt, state.localStream);
              sendOffer(pid, false);
            }
          });
          renderStage();
        } else if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
          navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: state.facingMode } })
            .then(function (vs) {
              if (!state.camOn || state.destroyed) {
                vs.getTracks().forEach(function (t) { t.stop(); });
                return;
              }
              var nt = vs.getVideoTracks()[0];
              if (!nt) return;
              if (!state.localStream) state.localStream = vs;
              else state.localStream.addTrack(nt);
              Object.keys(state.pcs).forEach(function (pid) {
                var pc = state.pcs[pid];
                var sender = pc.getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
                if (sender) {
                  sender.replaceTrack(nt).catch(function () {});
                } else {
                  pc.addTrack(nt, state.localStream);
                }
                sendOffer(pid, false);
              });
              renderStage();
            }).catch(function () {
              state.camOn = false;
              renderStage();
            });
        }
      } else {
        if (state.localStream && state.localStream.getVideoTracks) {
          state.localStream.getVideoTracks().forEach(function (t) {
            t.stop();
            state.localStream.removeTrack(t);
          });
        }
        Object.keys(state.pcs).forEach(function (pid) {
          var sender = state.pcs[pid].getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
          if (sender) sender.replaceTrack(null).catch(function () {});
        });
        renderStage();
      }
      sendWs({ type: 'media-state', muted: state.muted, camOn: state.camOn });
    },
    setFacingMode: function (mode) {
      var next = mode === 'environment' ? 'environment' : 'user';
      if (state.facingMode === next) return;
      state.facingMode = next;
      if (!state.camOn || CFG.mode !== 'call' || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        renderStage();
        return;
      }
      if (state.localStream && state.localStream.getVideoTracks) {
        state.localStream.getVideoTracks().forEach(function (t) {
          t.stop();
          state.localStream.removeTrack(t);
        });
      }
      navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: state.facingMode } })
        .then(function (vs) {
          if (!state.camOn || state.destroyed) {
            vs.getTracks().forEach(function (t) { t.stop(); });
            return;
          }
          var nt = vs.getVideoTracks()[0];
          if (!nt) return;
          if (!state.localStream) state.localStream = vs;
          else state.localStream.addTrack(nt);
          Object.keys(state.pcs).forEach(function (pid) {
            var pc = state.pcs[pid];
            var sender = pc.getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
            if (sender) sender.replaceTrack(nt).catch(function () {});
            else { pc.addTrack(nt, state.localStream); sendOffer(pid, false); }
          });
          renderStage();
        }).catch(function () { renderStage(); });
    },
    setRole: function (nextRole) {
      if (CFG.mode !== 'space' || state.role === nextRole) return;
      state.role = nextRole;
      sendWs({ type: 'role-change', role: nextRole });
      if (nextRole === 'speaker') {
        ensureLocalMedia().then(function () {
          var at = state.localStream && state.localStream.getAudioTracks()[0];
          if (!at) return;
          Object.keys(state.pcs).forEach(function (pid) {
            var pc = state.pcs[pid];
            var sender = pc.getSenders().find(function (s) { return s.track && s.track.kind === 'audio'; });
            if (sender) sender.replaceTrack(at);
            else pc.addTrack(at, state.localStream);
            if (state.peers[pid] && shouldOffer(state.peers[pid])) sendOffer(pid, false);
          });
        });
      } else if (state.localStream) {
        state.localStream.getTracks().forEach(function (t) { t.stop(); });
        state.localStream = null;
        delete state.analysers['__self__'];
        state.muted = true;
      }
    },
    setShowVideo: function (show) {
      state.showVideo = !!show;
      renderStage();
    },
    stopAndUploadRecording: function () {
      if (state.recFinished) return;
      state.recFinished = true;
      if (state.recWatchdog) { clearTimeout(state.recWatchdog); state.recWatchdog = null; }
      var done = function (url, dur) {
        if (window.KruzAndroidRtc && window.KruzAndroidRtc.onRecordingDone) {
          window.KruzAndroidRtc.onRecordingDone(url || '', dur || 0);
        }
      };
      var mr = state.recorder;
      if (!mr || !CFG.spaceId) {
        done('', 0);
        return;
      }
      state.recorder = null;
      var durSec = state.recStartMs > 0 ? Math.max(1, Math.round((Date.now() - state.recStartMs) / 1000)) : 1;
      var finishUpload = function () {
        if (state.recStartMs > 0) {
          durSec = Math.max(durSec, Math.round((Date.now() - state.recStartMs) / 1000));
        }
        var fullMime = String(mr.mimeType || '').toLowerCase();
        var cleanMime = 'audio/mp4';
        var ext = 'm4a';
        if (fullMime.indexOf('webm') >= 0) {
          cleanMime = 'audio/webm';
          ext = 'webm';
        } else if (fullMime.indexOf('ogg') >= 0) {
          cleanMime = 'audio/ogg';
          ext = 'ogg';
        } else if (fullMime.indexOf('mpeg') >= 0 || fullMime.indexOf('mp3') >= 0) {
          cleanMime = 'audio/mpeg';
          ext = 'mp3';
        } else if (fullMime.indexOf('mp4a') >= 0 || fullMime.indexOf('aac') >= 0 || (fullMime.indexOf('mp4') >= 0 && fullMime.indexOf('opus') < 0)) {
          cleanMime = 'audio/mp4';
          ext = 'm4a';
        } else {
          cleanMime = 'audio/mp4';
          ext = 'm4a';
        }
        var blob = new Blob(state.recChunks || [], { type: cleanMime });
        if (blob.size < 64) {
          done('', 0);
          return;
        }
        var bridge = window.KruzAndroidRtc;
        if (bridge && bridge.beginRecordingTransfer && bridge.appendRecordingChunk && bridge.finishRecordingTransfer && typeof FileReader !== 'undefined') {
          try {
            var reader = new FileReader();
            reader.onload = function () {
              try {
                var dataUrl = String(reader.result || '');
                var commaIdx = dataUrl.indexOf(',');
                var b64 = commaIdx >= 0 ? dataUrl.slice(commaIdx + 1) : '';
                if (!b64) { done('', 0); return; }
                bridge.beginRecordingTransfer(cleanMime, ext, durSec);
                var sliceSize = 262144;
                for (var off = 0; off < b64.length; off += sliceSize) {
                  bridge.appendRecordingChunk(b64.slice(off, off + sliceSize));
                }
                bridge.finishRecordingTransfer();
              } catch (e) {
                done('', 0);
              }
            };
            reader.onerror = function () { done('', 0); };
            reader.readAsDataURL(blob);
            return;
          } catch (e) {}
        }
        if (!CFG.token || !CFG.supabaseUrl || !CFG.userId) {
          done('', 0);
          return;
        }
        var path = CFG.userId + '/spaces/' + CFG.spaceId + '_' + Date.now() + '.' + ext;
        var uploadUrl = CFG.supabaseUrl + '/storage/v1/object/kruz-media/' + path;
        fetch(uploadUrl, {
          method: 'POST',
          headers: {
            'apikey': CFG.anonKey,
            'Authorization': 'Bearer ' + CFG.token,
            'Content-Type': cleanMime,
            'x-upsert': 'true'
          },
          body: blob
        }).then(function (res) {
          if (res.ok) {
            done(CFG.supabaseUrl + '/storage/v1/object/public/kruz-media/' + path, durSec);
          } else {
            done('', 0);
          }
        }).catch(function () {
          done('', 0);
        });
      };
      try {
        if (mr.state !== 'inactive') {
          mr.onstop = finishUpload;
          try { if (mr.requestData) mr.requestData(); } catch (e0) {}
          mr.stop();
        } else {
          finishUpload();
        }
      } catch (e) {
        done('', 0);
      }
    },
    destroy: function () {
      state.destroyed = true;
      clearInterval(speakTimer);
      if (state.retryTimer) clearTimeout(state.retryTimer);
      if (state.ws) { try { state.ws.close(); } catch (e) {} state.ws = null; }
      Object.keys(state.pcs).forEach(removePeer);
      if (state.localStream) {
        state.localStream.getTracks().forEach(function (t) { t.stop(); });
        state.localStream = null;
      }
      if (state.audioCtx) {
        try { state.audioCtx.close(); } catch (e) {}
        state.audioCtx = null;
      }
    }
  };

  renderStage();
  if (CFG.mode === 'call' || state.role === 'speaker') {
    ensureLocalMedia().then(connectWs);
  } else {
    connectWs();
  }
})();
</script>
</body>
</html>
""".trimIndent()
