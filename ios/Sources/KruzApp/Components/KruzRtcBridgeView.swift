import SwiftUI

#if canImport(WebKit)
import WebKit
#endif
#if canImport(AVFoundation)
import AVFoundation
#endif
#if canImport(CallKit)
import CallKit
#endif

/// CallKit + AVAudioSession coordinator for iOS voice/video/VibeMatch calls.
public final class KruzCallSessionCoordinator: NSObject {
    public static let shared = KruzCallSessionCoordinator()

    #if canImport(CallKit)
    private lazy var callController = CXCallController()
    #endif

    private override init() {
        super.init()
    }

    public func configureAudioSession(speakerOn: Bool) {
        #if canImport(AVFoundation)
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(
                .playAndRecord,
                mode: .voiceChat,
                options: [.allowBluetooth, .allowBluetoothA2DP, .defaultToSpeaker]
            )
            try session.setActive(true)
            try session.overrideOutputAudioPort(speakerOn ? .speaker : .none)
        } catch {
            // Audio session unavailable on simulator/non-iOS host
        }
        #endif
    }

    public func deactivateAudioSession() {
        #if canImport(AVFoundation)
        try? AVAudioSession.sharedInstance().setActive(false, options: [.notifyOthersOnDeactivation])
        #endif
    }

    public func startCallKitTransaction(callUUID: UUID, handle: String, hasVideo: Bool) {
        #if canImport(CallKit)
        let cxHandle = CXHandle(type: .generic, value: handle.isEmpty ? "Kruz Call" : handle)
        let startAction = CXStartCallAction(call: callUUID, handle: cxHandle)
        startAction.isVideo = hasVideo
        let tx = CXTransaction(action: startAction)
        callController.request(tx) { _ in }
        #endif
    }

    public func endCallKitTransaction(callUUID: UUID) {
        #if canImport(CallKit)
        let endAction = CXEndCallAction(call: callUUID)
        let tx = CXTransaction(action: endAction)
        callController.request(tx) { _ in }
        #endif
    }
}

/// Real-time WebRTC audio/video bridge backed by WKWebView speaking the exact `/v1/rtc/ws`
/// signaling protocol (`call:`, `vibe:`, `space:`), with inline media playback & mic/cam grants.
#if canImport(WebKit) && canImport(UIKit)
import UIKit
struct KruzRtcBridgeView: UIViewRepresentable {
    var roomKey: String
    let mode: String // "call" | "space"
    let role: String // "caller" | "speaker" | "listener"
    let displayName: String
    let muted: Bool
    let camOn: Bool
    let speakerOn: Bool
    let showVideoSurface: Bool
    var layoutMode: String = "default"
    var facingMode: String = "user"
    var recordEnabled: Bool = false
    var spaceId: String = ""
    var stopAndUploadNonce: Int = 0
    var onConnectionChange: (_ connected: Bool, _ peerCount: Int, _ statusText: String) -> Void = { _, _, _ -> Void in }
    var onSpeakingPeersChange: (_ ids: Set<String>) -> Void = { _ in }
    var onRemoteVideoChange: (_ hasVideo: Bool) -> Void = { _ in }
    var onLocalVideoChange: (_ hasVideo: Bool) -> Void = { _ in }
    var onRecordingFinished: (_ audioUrl: String?, _ durationSec: Int) -> Void = { _, _ in }

    func makeCoordinator() -> Coordinator {
        Coordinator(parent: self)
    }

    func makeUIView(context: Context) -> WKWebView {
        KruzCallSessionCoordinator.shared.configureAudioSession(speakerOn: speakerOn)

        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        let contentController = WKUserContentController()
        contentController.add(context.coordinator, name: "KruzIosRtc")
        config.userContentController = contentController

        let wv = WKWebView(frame: .zero, configuration: config)
        wv.isOpaque = false
        wv.backgroundColor = (showVideoSurface && layoutMode != "vibe-split") ? UIColor(red: 0.047, green: 0.047, blue: 0.055, alpha: 1) : .clear
        wv.scrollView.isScrollEnabled = false
        wv.uiDelegate = context.coordinator

        let cfgObj: [String: Any] = [
            "wsBase": "wss://kruz-production.up.railway.app/v1/rtc/ws",
            "room": roomKey,
            "token": KruzBackendClient.shared.accessToken ?? "",
            "userId": KruzBackendClient.shared.currentUserId ?? "",
            "supabaseUrl": KruzBackendClient.shared.supabaseURL,
            "anonKey": KruzBackendClient.shared.supabasePublishableKey,
            "recordEnabled": recordEnabled,
            "spaceId": spaceId,
            "mode": mode,
            "role": role,
            "name": String(displayName.prefix(40)),
            "muted": muted,
            "camOn": camOn,
            "facingMode": facingMode,
            "layoutMode": layoutMode,
            "showVideo": showVideoSurface,
        ]
        if let jsonData = try? JSONSerialization.data(withJSONObject: cfgObj),
           let cfgJson = String(data: jsonData, encoding: .utf8) {
            let html = Self.buildRtcHtml(configJson: cfgJson)
            wv.loadHTMLString(html, baseURL: URL(string: "https://app.kruzsocial.xyz/"))
        }
        context.coordinator.webView = wv
        context.coordinator.lastRoomKey = roomKey
        context.coordinator.lastMuted = muted
        context.coordinator.lastCamOn = camOn
        context.coordinator.lastRole = role
        context.coordinator.lastShowVideo = showVideoSurface
        context.coordinator.lastFacingMode = facingMode
        context.coordinator.lastStopNonce = stopAndUploadNonce
        return wv
    }

    func updateUIView(_ wv: WKWebView, context: Context) {
        context.coordinator.parent = self
        KruzCallSessionCoordinator.shared.configureAudioSession(speakerOn: speakerOn)

        if context.coordinator.lastMuted != muted {
            context.coordinator.lastMuted = muted
            wv.evaluateJavaScript("window.kruzRtc && window.kruzRtc.setMuted(\(muted));", completionHandler: nil)
        }
        if context.coordinator.lastCamOn != camOn {
            context.coordinator.lastCamOn = camOn
            wv.evaluateJavaScript("window.kruzRtc && window.kruzRtc.setCamera(\(camOn));", completionHandler: nil)
        }
        if context.coordinator.lastRole != role {
            context.coordinator.lastRole = role
            wv.evaluateJavaScript("window.kruzRtc && window.kruzRtc.setRole('\(role)');", completionHandler: nil)
        }
        if context.coordinator.lastShowVideo != showVideoSurface {
            context.coordinator.lastShowVideo = showVideoSurface
            wv.evaluateJavaScript("window.kruzRtc && window.kruzRtc.setShowVideo(\(showVideoSurface));", completionHandler: nil)
        }
        if context.coordinator.lastFacingMode != facingMode {
            context.coordinator.lastFacingMode = facingMode
            wv.evaluateJavaScript("window.kruzRtc && window.kruzRtc.setFacingMode && window.kruzRtc.setFacingMode('\(facingMode)');", completionHandler: nil)
        }
        if stopAndUploadNonce > 0 && context.coordinator.lastStopNonce != stopAndUploadNonce {
            context.coordinator.lastStopNonce = stopAndUploadNonce
            wv.evaluateJavaScript("window.kruzRtc && window.kruzRtc.stopAndUploadRecording && window.kruzRtc.stopAndUploadRecording();", completionHandler: nil)
        }
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.evaluateJavaScript("window.kruzRtc && window.kruzRtc.destroy && window.kruzRtc.destroy();", completionHandler: nil)
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "KruzIosRtc")
        KruzCallSessionCoordinator.shared.deactivateAudioSession()
    }

    final class Coordinator: NSObject, WKScriptMessageHandler, WKUIDelegate {
        var parent: KruzRtcBridgeView
        weak var webView: WKWebView?
        var lastRoomKey = ""
        var lastMuted = false
        var lastCamOn = false
        var lastRole = ""
        var lastShowVideo = false
        var lastFacingMode = "user"
        var lastStopNonce = 0

        init(parent: KruzRtcBridgeView) {
            self.parent = parent
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any],
                  let event = body["event"] as? String else { return }
            DispatchQueue.main.async { [weak self] in
                guard let self else { return }
                switch event {
                case "status":
                    let connected = (body["connected"] as? Bool) ?? false
                    let peerCount = (body["peerCount"] as? Int) ?? 0
                    let text = (body["statusText"] as? String) ?? "Connecting..."
                    self.parent.onConnectionChange(connected, peerCount, text)
                case "speaking":
                    let csv = (body["csv"] as? String) ?? ""
                    let ids = Set(csv.split(separator: ",").map { String($0).trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty })
                    self.parent.onSpeakingPeersChange(ids)
                case "remoteVideo":
                    self.parent.onRemoteVideoChange((body["hasVideo"] as? Bool) ?? false)
                case "localVideo":
                    self.parent.onLocalVideoChange((body["hasVideo"] as? Bool) ?? false)
                case "recordingDone":
                    let url = (body["url"] as? String).flatMap { $0.isEmpty ? nil : $0 }
                    let dur = (body["durationSec"] as? Int) ?? 0
                    self.parent.onRecordingFinished(url, max(0, dur))
                default:
                    break
                }
            }
        }

        @available(iOS 15.0, *)
        func webView(
            _ webView: WKWebView,
            requestMediaCapturePermissionFor origin: WKSecurityOrigin,
            initiatedByFrame frame: WKFrameInfo,
            type: WKMediaCaptureType,
            decisionHandler: @escaping (WKPermissionDecision) -> Void
        ) {
            decisionHandler(.grant)
        }
    }

    private static func buildRtcHtml(configJson: String) -> String {
        """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
        <style>
          * { box-sizing: border-box; }
          html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #0C0C0E; overflow: hidden; font-family: -apple-system, sans-serif; }
          #stage { position: fixed; inset: 0; width: 100vw; height: 100vh; height: 100dvh; background: #0C0C0E; overflow: hidden; display: grid; gap: 8px; padding: 6px; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); align-content: center; }
          #stage.stage-1on1, #stage.stage-solo { display: block; padding: 0; gap: 0; }
          #stage.stage-vibe-split { display: grid; grid-template-columns: 1fr 1fr; gap: 2px; padding: 0; background: transparent; }
          #stage.stage-vibe-split .tile { border-radius: 0; min-height: 0; height: 100%; background: transparent; }
          #stage.stage-vibe-split .tile .label, #stage.stage-vibe-split .tile .avatar-fallback { display: none; }
          #stage.stage-vibe-split .tile.local.mirror video { transform: scaleX(-1); }
          #stage.stage-vibe-split .tile.local:not(.mirror) video { transform: none; }
          .tile { position: relative; width: 100%; height: 100%; min-height: 150px; border-radius: 18px; overflow: hidden; background: #151519; display: flex; align-items: center; justify-content: center; }
          .tile.remote-full { position: absolute; inset: 0; width: 100%; height: 100%; min-height: 0; border-radius: 0; }
          .tile.local-pip { position: absolute; top: 14px; right: 14px; width: 108px; height: 152px; min-height: 0; border-radius: 16px; border: 2px solid rgba(255,255,255,0.22); box-shadow: 0 10px 28px rgba(0,0,0,0.45); z-index: 6; }
          .tile video { width: 100%; height: 100%; object-fit: cover; background: transparent; opacity: 0; transition: opacity 0.16s ease; }
          .tile video.has-frame { opacity: 1; }
          video::-webkit-media-controls, video::-webkit-media-controls-panel, video::-webkit-media-controls-play-button, video::-webkit-media-controls-start-playback-button { display: none !important; -webkit-appearance: none; opacity: 0 !important; pointer-events: none; }
          .tile.local video { transform: scaleX(-1); }
          .label { position: absolute; left: 10px; bottom: 10px; background: rgba(0,0,0,0.62); color: #fff; font-size: 11px; font-weight: 700; padding: 3px 9px; border-radius: 99px; }
          .avatar-fallback { color: #fff; font-size: 20px; font-weight: 800; width: 60px; height: 60px; border-radius: 50%; background: #2E323B; display: flex; align-items: center; justify-content: center; }
          #audioBin { display: none; }
        </style>
        </head>
        <body>
        <div id="stage"></div>
        <div id="audioBin"></div>
        <script>
        (function () {
          var CFG = \(configJson);
          var state = {
            destroyed: false, connected: false, selfId: '', role: CFG.role || 'listener',
            muted: !!CFG.muted, camOn: !!CFG.camOn, facingMode: (CFG.facingMode === 'environment' ? 'environment' : 'user'),
            layoutMode: CFG.layoutMode || 'default', showVideo: !!CFG.showVideo,
            lastRemoteVideo: false, lastLocalVideo: false,
            ws: null, retries: 0, retryTimer: null,
            iceServers: [{ urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] }, { urls: 'stun:stun.cloudflare.com:3478' }],
            localStream: null, peers: {}, pcs: {}, pendingIce: {}, remoteStreams: {}, audioEls: {},
            audioCtx: null, mixDest: null, mixedSources: {}, recorder: null, recChunks: [], recStartMs: 0, analysers: {}, speakingKey: ''
          };
          var stage = document.getElementById('stage');
          var audioBin = document.getElementById('audioBin');
          function postNative(payload) {
            try { window.webkit.messageHandlers.KruzIosRtc.postMessage(payload); } catch (e) {}
          }
          function postStatus(text) {
            var count = Object.keys(state.peers).length;
            var label = text || (!state.connected ? 'Connecting...' : count === 0 ? (CFG.mode === 'space' ? 'Audio Live' : 'Waiting for others...') : ('Connected (' + (count + 1) + ')'));
            postNative({ event: 'status', connected: !!state.connected, peerCount: count, statusText: label });
          }
          function createVideoEl(stream) {
            var v = document.createElement('video');
            v.autoplay = true; v.playsInline = true; v.setAttribute('playsinline', 'true'); v.muted = true;
            v.controls = false;
            v.disablePictureInPicture = true;
            v.poster = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';
            v.srcObject = stream;
            var reveal = function () { if (v.videoWidth > 0 && v.videoHeight > 0) v.classList.add('has-frame'); };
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
            if (hasVid) { var v = createVideoEl(stream); tile.appendChild(v); v.play().catch(function () {}); }
            else { var av = document.createElement('div'); av.className = 'avatar-fallback'; av.textContent = (p.displayName || 'U').slice(0, 2).toUpperCase(); tile.appendChild(av); }
            var lbl = document.createElement('span'); lbl.className = 'label'; lbl.textContent = p.displayName || 'Caller'; tile.appendChild(lbl);
            return tile;
          }
          function buildLocalTile(extraClass) {
            var lTile = document.createElement('div'); lTile.className = 'tile local' + (extraClass ? (' ' + extraClass) : '');
            var lHasVid = state.localStream && state.camOn && state.localStream.getVideoTracks && state.localStream.getVideoTracks().some(function (t) { return t.readyState === 'live'; });
            if (lHasVid) { var lv = createVideoEl(state.localStream); lTile.appendChild(lv); lv.play().catch(function () {}); }
            else { var lav = document.createElement('div'); lav.className = 'avatar-fallback'; lav.textContent = 'ME'; lTile.appendChild(lav); }
            var ll = document.createElement('span'); ll.className = 'label'; ll.textContent = 'You'; lTile.appendChild(ll);
            return lTile;
          }
          function notifyMediaFlags() {
            var rHas = false;
            var pids = Object.keys(state.peers);
            for (var i = 0; i < pids.length; i++) {
              var s = state.remoteStreams[pids[i]], p = state.peers[pids[i]];
              if (s && s.getVideoTracks && s.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; }) && (!p || p.camOn !== false)) { rHas = true; break; }
            }
            if (rHas !== state.lastRemoteVideo) { state.lastRemoteVideo = rHas; postNative({ event: 'remoteVideo', hasVideo: rHas }); }
            var lHas = !!(state.localStream && state.camOn && state.localStream.getVideoTracks && state.localStream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; }));
            if (lHas !== state.lastLocalVideo) { state.lastLocalVideo = lHas; postNative({ event: 'localVideo', hasVideo: lHas }); }
          }
          function renderStage() {
            notifyMediaFlags();
            if (!state.showVideo) { stage.style.display = 'none'; return; }
            stage.innerHTML = '';
            var peerIds = Object.keys(state.peers);
            if (state.layoutMode === 'vibe-split') {
              stage.className = 'stage-vibe-split'; stage.style.display = 'grid';
              var leftSlot = document.createElement('div'); leftSlot.className = 'tile';
              if (peerIds.length >= 1) {
                var lp = state.peers[peerIds[0]] || {}, lStream = state.remoteStreams[peerIds[0]];
                var lHasVid = lStream && lStream.getVideoTracks && lStream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; }) && lp.camOn !== false;
                if (lHasVid) { var rv = createVideoEl(lStream); leftSlot.appendChild(rv); rv.play().catch(function () {}); }
              }
              stage.appendChild(leftSlot);
              var rightSlot = document.createElement('div'); rightSlot.className = 'tile local' + (state.facingMode === 'user' ? ' mirror' : '');
              if (state.localStream && state.camOn && state.localStream.getVideoTracks && state.localStream.getVideoTracks().some(function (t) { return t.enabled && t.readyState === 'live'; })) {
                var lv2 = createVideoEl(state.localStream); rightSlot.appendChild(lv2); lv2.play().catch(function () {});
              }
              stage.appendChild(rightSlot);
              return;
            }
            if (CFG.mode === 'call' && peerIds.length === 0) {
              stage.className = 'stage-solo'; stage.style.display = 'block';
              stage.appendChild(buildLocalTile('remote-full'));
            } else if (CFG.mode === 'call' && peerIds.length === 1) {
              stage.className = 'stage-1on1'; stage.style.display = 'block';
              stage.appendChild(buildPeerTile(peerIds[0], 'remote-full'));
              if (state.camOn) stage.appendChild(buildLocalTile('local-pip'));
            } else {
              stage.className = 'stage-grid'; stage.style.display = 'grid';
              peerIds.forEach(function (pid) { stage.appendChild(buildPeerTile(pid, '')); });
              if (CFG.mode === 'call' && state.camOn) stage.appendChild(buildLocalTile(''));
            }
          }
    var recState = { isRecording: false, byteCount: 0, source: '', watchdog: null, finished: false };
    var ensureMixAndRecord = function (id, stream) {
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
          var pickMime = function () {
            var cands = ['audio/mp4;codecs=mp4a.40.2', 'audio/mp4', 'audio/webm;codecs=opus', 'audio/webm', 'audio/ogg'];
            for (var i = 0; i < cands.length; i++) {
              try {
                if (!MediaRecorder.isTypeSupported || MediaRecorder.isTypeSupported(cands[i])) return cands[i];
              } catch (e) {}
            }
            return '';
          };
          var targetStream = useMix ? state.mixDest.stream : (state.localStream || stream);
          var startRec = function (recStream, sourceLabel) {
            var mime = pickMime();
            var mr = mime
              ? new MediaRecorder(recStream, { mimeType: mime, audioBitsPerSecond: 48000 })
              : new MediaRecorder(recStream);
            state.recChunks = [];
            state.recBytes = 0;
            recState.source = sourceLabel;
            recState.isRecording = true;
            mr.ondataavailable = function (ev) {
              if (ev.data && ev.data.size > 0) {
                state.recChunks.push(ev.data);
                state.recBytes += ev.data.size;
                postNative({ event: 'recordingState', isRecording: true, byteCount: state.recBytes });
              }
            };
            mr.start(1000);
            state.recorder = mr;
            state.recStartMs = Date.now();
            postNative({ event: 'recordingState', isRecording: true, byteCount: 0 });
            if (sourceLabel === 'mix' && state.localStream) {
              if (recState.watchdog) clearTimeout(recState.watchdog);
              recState.watchdog = setTimeout(function () {
                if (state.recorder === mr && state.recBytes === 0 && state.localStream && !state.destroyed) {
                  try { mr.stop(); } catch (e) {}
                  state.recorder = null;
                  try { startRec(state.localStream, 'local'); } catch (e2) {}
                }
              }, 2500);
            }
          };
          startRec(targetStream, useMix ? 'mix' : 'local');
        }
      } catch (e) {}
    };
          function attachAnalyser(id, stream) {
            try {
              if (!stream || !stream.getAudioTracks || stream.getAudioTracks().length === 0) return;
              var Ctx = window.AudioContext || window.webkitAudioContext;
              if (!Ctx) return;
              if (!state.audioCtx) state.audioCtx = new Ctx();
              if (state.audioCtx.state === 'suspended') state.audioCtx.resume().catch(function () {});
              var src = state.audioCtx.createMediaStreamSource(stream);
              var analyser = state.audioCtx.createAnalyser(); analyser.fftSize = 256; src.connect(analyser);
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
              for (var i = 0; i < entry.buf.length; i++) { var v = (entry.buf[i] - 128) / 128; sum += v * v; }
              if (Math.sqrt(sum / entry.buf.length) > 0.032) active.push(id === '__self__' ? (state.selfId || '__self__') : id);
            });
            var key = active.join(',');
            if (key !== state.speakingKey) { state.speakingKey = key; postNative({ event: 'speaking', csv: key }); }
          }, 200);
          function ensureLocalMedia() {
            if (state.localStream) return Promise.resolve();
            if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) return Promise.resolve();
            return navigator.mediaDevices.getUserMedia({
              audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
              video: (CFG.mode === 'call' && state.camOn) ? { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' } : false
            }).then(function (stream) {
              if (state.destroyed) { stream.getTracks().forEach(function (t) { t.stop(); }); return; }
              stream.getAudioTracks().forEach(function (t) { t.enabled = !state.muted; });
              state.localStream = stream;
              attachAnalyser('__self__', stream);
              renderStage();
            }).catch(function () { postStatus('Mic blocked'); });
          }
          function sendWs(obj) { if (state.ws && state.ws.readyState === 1) try { state.ws.send(JSON.stringify(obj)); } catch (e) {} }
          function shouldOffer(peer) {
            if (CFG.mode === 'call') return state.selfId > peer.userId;
            var iSpeak = state.role === 'speaker', theySpeak = peer.role === 'speaker';
            if (iSpeak && !theySpeak) return true;
            if (!iSpeak && theySpeak) return false;
            return state.selfId > peer.userId;
          }
          function ensureAudioEl(pid, stream) {
            var el = state.audioEls[pid];
            if (!el) {
              el = document.createElement('audio'); el.autoplay = true; el.setAttribute('playsinline', 'true'); el.muted = false; el.volume = 1.0;
              audioBin.appendChild(el); state.audioEls[pid] = el;
            }
            if (el.srcObject !== stream) { el.srcObject = stream; el.play().catch(function () {}); }
          }
          function ensurePc(pid) {
            if (state.pcs[pid]) return state.pcs[pid];
            var pc = new RTCPeerConnection({ iceServers: state.iceServers });
            state.pcs[pid] = pc;
            if (state.localStream && (CFG.mode === 'call' || state.role === 'speaker')) {
              state.localStream.getTracks().forEach(function (t) { pc.addTrack(t, state.localStream); });
            }
            pc.onicecandidate = function (ev) { if (ev.candidate) sendWs({ type: 'ice', to: pid, candidate: ev.candidate }); };
            pc.ontrack = function (ev) {
              var stream = (ev.streams && ev.streams[0]) ? ev.streams[0] : new MediaStream([ev.track]);
              state.remoteStreams[pid] = stream; ensureAudioEl(pid, stream); attachAnalyser(pid, stream); renderStage(); postStatus();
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
            pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: CFG.mode === 'call', iceRestart: !!iceRestart })
              .then(function (offer) { return pc.setLocalDescription(offer).then(function () { sendWs({ type: 'offer', to: pid, sdp: pc.localDescription }); }); })
              .catch(function () {});
          }
          function flushIce(pid) {
            var pc = state.pcs[pid], list = state.pendingIce[pid];
            if (!pc || !pc.remoteDescription || !list || !list.length) return;
            delete state.pendingIce[pid];
            list.forEach(function (c) { pc.addIceCandidate(new RTCIceCandidate(c)).catch(function () {}); });
          }
          function removePeer(pid) {
            delete state.peers[pid]; delete state.pendingIce[pid]; delete state.remoteStreams[pid]; delete state.analysers[pid];
            if (state.pcs[pid]) { try { state.pcs[pid].close(); } catch (e) {} delete state.pcs[pid]; }
            if (state.audioEls[pid]) { try { state.audioEls[pid].pause(); state.audioEls[pid].srcObject = null; state.audioEls[pid].remove(); } catch (e) {} delete state.audioEls[pid]; }
            renderStage();
          }
          function handleSignal(msg) {
            var type = msg.type || '';
            if (type === 'room-peers') {
              state.selfId = msg.selfId || '';
              if (Array.isArray(msg.iceServers) && msg.iceServers.length > 0) state.iceServers = msg.iceServers;
              state.peers = {};
              (msg.peers || []).forEach(function (p) { if (p && p.userId && p.userId !== state.selfId) { state.peers[p.userId] = p; if (shouldOffer(p)) sendOffer(p.userId, false); } });
              renderStage(); postStatus();
            } else if (type === 'peer-joined') {
              if (!msg.userId || msg.userId === state.selfId) return;
              var p = { userId: msg.userId, role: msg.role || 'listener', displayName: msg.displayName || 'Caller', muted: !!msg.muted, camOn: !!msg.camOn };
              state.peers[p.userId] = p; if (shouldOffer(p)) sendOffer(p.userId, false); renderStage(); postStatus();
            } else if (type === 'peer-left') { removePeer(msg.userId); postStatus(); }
            else if (type === 'media-state') {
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
              pc.setRemoteDescription(new RTCSessionDescription(msg.sdp)).then(function () { flushIce(msg.from); return pc.createAnswer(); })
                .then(function (ans) { return pc.setLocalDescription(ans).then(function () { sendWs({ type: 'answer', to: msg.from, sdp: pc.localDescription }); }); }).catch(function () {});
            } else if (type === 'answer') {
              var apc = state.pcs[msg.from]; if (!apc) return;
              apc.setRemoteDescription(new RTCSessionDescription(msg.sdp)).then(function () { flushIce(msg.from); }).catch(function () {});
            } else if (type === 'ice') {
              var ipc = state.pcs[msg.from];
              if (ipc && ipc.remoteDescription) ipc.addIceCandidate(new RTCIceCandidate(msg.candidate)).catch(function () {});
              else { if (!state.pendingIce[msg.from]) state.pendingIce[msg.from] = []; state.pendingIce[msg.from].push(msg.candidate); }
            }
          }
          function connectWs() {
            if (state.destroyed || !CFG.token) { if (!CFG.token) postStatus('Sign in required'); return; }
            var url = CFG.wsBase + '?room=' + encodeURIComponent(CFG.room) + '&token=' + encodeURIComponent(CFG.token) + '&role=' + encodeURIComponent(state.role) + '&name=' + encodeURIComponent(CFG.name || 'Kruz') + '&muted=' + (state.muted ? '1' : '0') + '&cam=' + (state.camOn ? '1' : '0');
            var ws = new WebSocket(url); state.ws = ws;
            ws.onopen = function () { if (state.destroyed) { ws.close(); return; } state.connected = true; state.retries = 0; postStatus(); };
            ws.onmessage = function (ev) { if (!state.destroyed) try { handleSignal(JSON.parse(ev.data || '{}')); } catch (e) {} };
            ws.onclose = function () { state.connected = false; state.ws = null; if (!state.destroyed && state.retries < 5) { state.retries += 1; state.retryTimer = setTimeout(connectWs, state.retries * 1200); postStatus('Reconnecting...'); } };
          }
          window.kruzRtc = {
            setMuted: function (m) {
              state.muted = !!m;
              if (state.localStream) state.localStream.getAudioTracks().forEach(function (t) { t.enabled = !state.muted; });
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
                    if (sender) { sender.replaceTrack(vt).catch(function () {}); }
                    else { pc.addTrack(vt, state.localStream); sendOffer(pid, false); }
                  });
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
                        if (sender) { sender.replaceTrack(nt).catch(function () {}); }
                        else { pc.addTrack(nt, state.localStream); }
                        sendOffer(pid, false);
                      });
                      renderStage();
                    }).catch(function () {});
                }
              } else {
                if (state.localStream && state.localStream.getVideoTracks) {
                  state.localStream.getVideoTracks().forEach(function (t) { t.stop(); state.localStream.removeTrack(t); });
                }
                Object.keys(state.pcs).forEach(function (pid) {
                  var sender = state.pcs[pid].getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
                  if (sender) sender.replaceTrack(null).catch(function () {});
                });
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
            setShowVideo: function (s) { state.showVideo = !!s; renderStage(); },
            setFacingMode: function (mode) {
              var next = mode === 'environment' ? 'environment' : 'user';
              if (state.facingMode === next) return;
              state.facingMode = next;
              if (!state.camOn || CFG.mode !== 'call' || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { renderStage(); return; }
              if (state.localStream && state.localStream.getVideoTracks) {
                state.localStream.getVideoTracks().forEach(function (t) { t.stop(); state.localStream.removeTrack(t); });
              }
              navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: state.facingMode } })
                .then(function (vs) {
                  var nt = vs.getVideoTracks()[0]; if (!nt) return;
                  if (!state.localStream) state.localStream = vs; else state.localStream.addTrack(nt);
                  Object.keys(state.pcs).forEach(function (pid) {
                    var pc = state.pcs[pid], sender = pc.getSenders().find(function (s) { return s.track && s.track.kind === 'video'; });
                    if (sender) sender.replaceTrack(nt).catch(function () {}); else { pc.addTrack(nt, state.localStream); sendOffer(pid, false); }
                  });
                  renderStage();
                }).catch(function () { renderStage(); });
            },
            stopAndUploadRecording: function () {
              var done = function (url, dur) {
                postNative({ event: 'recordingDone', url: url || '', durationSec: dur || 0 });
              };
              var mr = state.recorder;
              if (!mr || !CFG.token || !CFG.supabaseUrl || !CFG.userId || !CFG.spaceId) {
                done('', 0);
                return;
              }
              state.recorder = null;
              var durSec = state.recStartMs > 0 ? Math.max(1, Math.round((Date.now() - state.recStartMs) / 1000)) : 1;
              var finishUpload = function () {
                var rawMime = ((mr.mimeType || 'audio/mp4').split(';')[0] || 'audio/mp4').trim();
                var cleanMime = (rawMime === 'audio/mp4' || rawMime === 'audio/webm' || rawMime === 'audio/ogg' || rawMime === 'audio/mpeg') ? rawMime : 'audio/mp4';
                var ext = cleanMime.indexOf('mp4') >= 0 ? 'm4a' : (cleanMime.indexOf('ogg') >= 0 ? 'ogg' : 'webm');
                var blob = new Blob(state.recChunks || [], { type: cleanMime });
                if (blob.size < 64) {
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
              if (state.localStream) { state.localStream.getTracks().forEach(function (t) { t.stop(); }); state.localStream = null; }
              if (state.audioCtx) { try { state.audioCtx.close(); } catch (e) {} state.audioCtx = null; }
            }
          };
          if (CFG.mode === 'call' || state.role === 'speaker') ensureLocalMedia().then(connectWs);
          else connectWs();
        })();
        </script>
        </body>
        </html>
        """
    }
}
#else
struct KruzRtcBridgeView: View {
    let roomKey: String
    let mode: String
    let role: String
    let displayName: String
    let muted: Bool
    let camOn: Bool
    let speakerOn: Bool
    let showVideoSurface: Bool
    var recordEnabled: Bool = false
    var spaceId: String = ""
    var stopAndUploadNonce: Int = 0
    var onConnectionChange: (_ connected: Bool, _ peerCount: Int, _ statusText: String) -> Void = { _, _, _ -> Void in }
    var onSpeakingPeersChange: (_ ids: Set<String>) -> Void = { _ in }
    var onRecordingFinished: (_ audioUrl: String?, _ durationSec: Int) -> Void = { _, _ in }

    var body: some View {
        Color(hex: 0x0C0C0E)
    }
}
#endif
