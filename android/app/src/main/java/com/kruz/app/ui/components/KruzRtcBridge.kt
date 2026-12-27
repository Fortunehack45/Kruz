package com.kruz.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.kruz.app.data.KruzSupabaseClient
import org.json.JSONObject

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
    recordEnabled: Boolean = false,
    spaceId: String = "",
    stopAndUploadNonce: Int = 0,
    onConnectionChange: (connected: Boolean, peerCount: Int, statusText: String) -> Unit = { _, _, _ -> },
    onSpeakingPeersChange: (Set<String>) -> Unit = {},
    onRecordingFinished: (audioUrl: String?, durationSec: Int) -> Unit = { _, _ -> },
) {
    val ctx = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val audioManager = remember(ctx) { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val latestOnConn by rememberUpdatedState(onConnectionChange)
    val latestOnSpeak by rememberUpdatedState(onSpeakingPeersChange)
    val latestOnRecDone by rememberUpdatedState(onRecordingFinished)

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

    DisposableEffect(roomKey) {
        onDispose {
            val wv = webViewRef.value
            webViewRef.value = null
            if (wv != null) {
                runCatching {
                    wv.evaluateJavascript("window.kruzRtc && window.kruzRtc.destroy();", null)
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
                setBackgroundColor(if (showVideoSurface) android.graphics.Color.parseColor("#0C0C0E") else android.graphics.Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                @Suppress("DEPRECATION")
                settings.databaseEnabled = true
                settings.allowFileAccess = false

                addJavascriptInterface(
                    object {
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
                        fun onRecordingDone(publicUrl: String, durationSec: Int) {
                            mainHandler.post {
                                latestOnRecDone(publicUrl.takeIf { it.isNotBlank() }, durationSec.coerceAtLeast(0))
                            }
                        }
                    },
                    "KruzAndroidRtc",
                )

                webChromeClient = object : WebChromeClient() {
                    override fun onPermissionRequest(request: PermissionRequest?) {
                        if (request == null) return
                        mainHandler.post {
                            val allowed = request.resources.filter { res ->
                                res == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                                    (mode == "call" && res == PermissionRequest.RESOURCE_VIDEO_CAPTURE)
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
            wv.setBackgroundColor(if (showVideoSurface) android.graphics.Color.parseColor("#0C0C0E") else android.graphics.Color.TRANSPARENT)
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
    position: relative; width: 100%; height: 100%;
    display: grid; gap: 8px; padding: 6px;
    grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
    align-content: center;
  }
  .tile {
    position: relative; width: 100%; height: 100%; min-height: 160px;
    border-radius: 18px; overflow: hidden; background: #151519;
    display: flex; align-items: center; justify-content: center;
  }
  .tile video {
    width: 100%; height: 100%; object-fit: cover; background: #000;
  }
  .tile.local video { transform: scaleX(-1); }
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
    showVideo: !!CFG.showVideo,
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

  function renderStage() {
    if (!state.showVideo) {
      stage.style.display = 'none';
      return;
    }
    stage.style.display = 'grid';
    stage.innerHTML = '';
    var peerIds = Object.keys(state.peers);
    peerIds.forEach(function (pid) {
      var p = state.peers[pid];
      var stream = state.remoteStreams[pid];
      var hasVid = stream && stream.getVideoTracks && stream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; });
      var tile = document.createElement('div');
      tile.className = 'tile';
      if (hasVid) {
        var v = document.createElement('video');
        v.autoplay = true;
        v.playsInline = true;
        v.muted = true; // audio plays cleanly through <audio> bin
        v.srcObject = stream;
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
      stage.appendChild(tile);
    });

    if (CFG.mode === 'call') {
      var lTile = document.createElement('div');
      lTile.className = 'tile local';
      var lHasVid = state.localStream && state.camOn && state.localStream.getVideoTracks().length > 0;
      if (lHasVid) {
        var lv = document.createElement('video');
        lv.autoplay = true;
        lv.playsInline = true;
        lv.muted = true;
        lv.srcObject = state.localStream;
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
      stage.appendChild(lTile);
    }
  }

  function ensureMixAndRecord(id, stream) {
    try {
      if (CFG.mode !== 'space' || !CFG.recordEnabled || state.role !== 'speaker') return;
      if (!stream || !stream.getAudioTracks || stream.getAudioTracks().length === 0) return;
      var Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx || typeof MediaRecorder === 'undefined') return;
      if (!state.audioCtx) state.audioCtx = new Ctx();
      if (state.audioCtx.state === 'suspended') state.audioCtx.resume().catch(function () {});
      if (!state.mixDest) state.mixDest = state.audioCtx.createMediaStreamDestination();
      if (!state.mixedSources[id]) {
        var mixSrc = state.audioCtx.createMediaStreamSource(stream);
        mixSrc.connect(state.mixDest);
        state.mixedSources[id] = mixSrc;
      }
      if (!state.recorder) {
        var mime = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
          ? 'audio/webm;codecs=opus'
          : (MediaRecorder.isTypeSupported('audio/mp4') ? 'audio/mp4' : '');
        var mr = mime
          ? new MediaRecorder(state.mixDest.stream, { mimeType: mime, audioBitsPerSecond: 48000 })
          : new MediaRecorder(state.mixDest.stream);
        state.recChunks = [];
        mr.ondataavailable = function (ev) {
          if (ev.data && ev.data.size > 0) state.recChunks.push(ev.data);
        };
        mr.start(1000);
        state.recorder = mr;
        state.recStartMs = Date.now();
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
      video: (CFG.mode === 'call' && state.camOn) ? { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' } : false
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
      var vt = state.localStream && state.localStream.getVideoTracks ? state.localStream.getVideoTracks()[0] : null;
      if (state.camOn) {
        if (vt) {
          vt.enabled = true;
          renderStage();
        } else if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
          navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' } })
            .then(function (vs) {
              var nt = vs.getVideoTracks()[0];
              if (!nt) return;
              if (!state.localStream) state.localStream = vs;
              else state.localStream.addTrack(nt);
              Object.keys(state.pcs).forEach(function (pid) {
                var pc = state.pcs[pid];
                var sender = pc.getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
                if (sender) sender.replaceTrack(nt);
                else { pc.addTrack(nt, state.localStream); sendOffer(pid, false); }
              });
              renderStage();
            }).catch(function () {});
        }
      } else if (vt) {
        vt.enabled = false;
        renderStage();
      }
      sendWs({ type: 'media-state', muted: state.muted, camOn: state.camOn });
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
      var done = function (url, dur) {
        if (window.KruzAndroidRtc && window.KruzAndroidRtc.onRecordingDone) {
          window.KruzAndroidRtc.onRecordingDone(url || '', dur || 0);
        }
      };
      var mr = state.recorder;
      if (!mr || !CFG.token || !CFG.supabaseUrl || !CFG.userId || !CFG.spaceId) {
        done('', 0);
        return;
      }
      state.recorder = null;
      var durSec = state.recStartMs > 0 ? Math.max(1, Math.round((Date.now() - state.recStartMs) / 1000)) : 1;
      var finishUpload = function () {
        var rawMime = ((mr.mimeType || 'audio/webm').split(';')[0] || 'audio/webm').trim();
        var cleanMime = (rawMime === 'audio/mp4' || rawMime === 'audio/webm' || rawMime === 'audio/ogg' || rawMime === 'audio/mpeg') ? rawMime : 'audio/webm';
        var ext = cleanMime.indexOf('mp4') >= 0 ? 'm4a' : 'webm';
        var blob = new Blob(state.recChunks || [], { type: cleanMime });
        if (blob.size < 256) {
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
