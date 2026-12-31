import { KRUZ_API_URL } from './monetizationApi';
import { supabase } from './supabase';

export interface RtcPeerInfo {
  userId: string;
  role: 'caller' | 'speaker' | 'listener';
  displayName: string;
  muted: boolean;
  camOn: boolean;
}

export interface KruzRtcState {
  connected: boolean;
  peerCount: number;
  statusText: string;
  speakingIds: string[];
  remoteStreams: Map<string, MediaStream>;
  localStream: MediaStream | null;
  error: string | null;
}

interface KruzRtcOptions {
  room: string;
  mode: 'call' | 'space';
  role: 'caller' | 'speaker' | 'listener';
  displayName: string;
  initialMuted: boolean;
  initialCamOn: boolean;
  onStateChange?: (state: KruzRtcState) => void;
}

const DEFAULT_ICE_SERVERS: RTCIceServer[] = [
  { urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] },
  { urls: 'stun:stun.cloudflare.com:3478' },
];

export class KruzRtcSession {
  private readonly room: string;
  private readonly mode: 'call' | 'space';
  private role: 'caller' | 'speaker' | 'listener';
  private readonly displayName: string;
  private muted: boolean;
  private camOn: boolean;
  private readonly onStateChange?: (state: KruzRtcState) => void;

  private destroyed = false;
  private connected = false;
  private selfId = '';
  private ws: WebSocket | null = null;
  private reconnectAttempts = 0;
  private reconnectTimer: number | null = null;
  private iceServers: RTCIceServer[] = DEFAULT_ICE_SERVERS;

  private localStream: MediaStream | null = null;
  private peers = new Map<string, RtcPeerInfo>();
  private pcs = new Map<string, RTCPeerConnection>();
  private pendingIce = new Map<string, RTCIceCandidateInit[]>();
  private remoteStreams = new Map<string, MediaStream>();
  private audioEls = new Map<string, HTMLAudioElement>();
  private audioCtx: AudioContext | null = null;
  private analysers = new Map<string, { analyser: AnalyserNode; buf: Uint8Array<ArrayBuffer> }>();
  private speakingIds: string[] = [];
  private speakingTimer: number | null = null;
  private lastError: string | null = null;

  constructor(opts: KruzRtcOptions) {
    this.room = opts.room;
    this.mode = opts.mode;
    this.role = opts.role;
    this.displayName = (opts.displayName || 'Kruz User').slice(0, 40);
    this.muted = opts.initialMuted;
    this.camOn = opts.initialCamOn;
    this.onStateChange = opts.onStateChange;

    this.speakingTimer = window.setInterval(() => this.sampleSpeaking(), 180);
    void this.start();
  }

  private emit(statusText?: string) {
    if (this.destroyed || !this.onStateChange) return;
    const count = this.peers.size;
    const computedStatus =
      statusText ||
      (!this.connected
        ? 'Connecting...'
        : count === 0
          ? this.mode === 'space'
            ? 'Audio Live'
            : 'Waiting for others...'
          : `Connected (${count + 1})`);
    this.onStateChange({
      connected: this.connected,
      peerCount: count,
      statusText: computedStatus,
      speakingIds: [...this.speakingIds],
      remoteStreams: new Map(this.remoteStreams),
      localStream: this.localStream,
      error: this.lastError,
    });
  }

  private async start() {
    if (this.destroyed) return;
    // Acquire mic only for calls or space speakers (never prompt listeners!)
    if (this.mode === 'call' || this.role === 'speaker') {
      await this.ensureLocalMedia();
    }
    if (this.destroyed) return;
    await this.connectWs();
  }

  private async ensureLocalMedia() {
    if (this.localStream || typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) return;
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true,
        },
        video:
          this.mode === 'call' && this.camOn
            ? { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' }
            : false,
      });
      if (this.destroyed) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      stream.getAudioTracks().forEach((t) => {
        t.enabled = !this.muted;
      });
      this.localStream = stream;
      this.attachAnalyser('__self__', stream);
      this.emit();
    } catch {
      this.lastError = 'Microphone permission denied';
      this.emit('Mic blocked');
    }
  }

  private attachAnalyser(id: string, stream: MediaStream) {
    if (stream.getAudioTracks().length === 0) return;
    try {
      if (!this.audioCtx) {
        const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
        if (!Ctx) return;
        this.audioCtx = new Ctx();
      }
      if (this.audioCtx.state === 'suspended') {
        void this.audioCtx.resume().catch(() => {});
      }
      const src = this.audioCtx.createMediaStreamSource(stream);
      const analyser = this.audioCtx.createAnalyser();
      analyser.fftSize = 256;
      src.connect(analyser);
      const buf = new Uint8Array(new ArrayBuffer(analyser.frequencyBinCount));
      this.analysers.set(id, { analyser, buf });
    } catch {
      // ignore if AudioContext unavailable
    }
  }

  private sampleSpeaking() {
    if (this.destroyed) return;
    const next: string[] = [];
    for (const [id, entry] of this.analysers.entries()) {
      if (id === '__self__' && this.muted) continue;
      entry.analyser.getByteTimeDomainData(entry.buf);
      let sum = 0;
      for (let i = 0; i < entry.buf.length; i += 1) {
        const v = (entry.buf[i] - 128) / 128;
        sum += v * v;
      }
      const rms = Math.sqrt(sum / entry.buf.length);
      if (rms > 0.032) {
        next.push(id === '__self__' ? this.selfId || '__self__' : id);
      }
    }
    const prevKey = this.speakingIds.join(',');
    const nextKey = next.join(',');
    if (prevKey !== nextKey) {
      this.speakingIds = next;
      this.emit();
    }
  }

  private async connectWs() {
    if (this.destroyed) return;
    const { data } = await supabase.auth.getSession();
    const token = data.session?.access_token;
    if (!token) {
      this.lastError = 'Sign in required for live audio';
      this.emit('Sign in required');
      return;
    }

    const wsBase = KRUZ_API_URL.replace(/^http/i, 'ws');
    const qs = new URLSearchParams({
      room: this.room,
      token,
      role: this.role,
      name: this.displayName,
      muted: this.muted ? '1' : '0',
      cam: this.camOn ? '1' : '0',
    });

    try {
      const ws = new WebSocket(`${wsBase}/v1/rtc/ws?${qs.toString()}`);
      this.ws = ws;

      ws.onopen = () => {
        if (this.destroyed) {
          ws.close();
          return;
        }
        this.connected = true;
        this.reconnectAttempts = 0;
        this.lastError = null;
        this.emit();
      };

      ws.onmessage = (ev) => {
        if (this.destroyed) return;
        let msg: Record<string, any>;
        try {
          msg = JSON.parse(String(ev.data || '{}'));
        } catch {
          return;
        }
        void this.handleSignal(msg);
      };

      ws.onerror = () => {
        this.connected = false;
        this.emit('Reconnecting...');
      };

      ws.onclose = () => {
        this.connected = false;
        this.ws = null;
        if (!this.destroyed && this.reconnectAttempts < 5) {
          this.reconnectAttempts += 1;
          const delayMs = Math.min(8000, 1000 * this.reconnectAttempts);
          this.reconnectTimer = window.setTimeout(() => void this.connectWs(), delayMs);
          this.emit('Reconnecting...');
        }
      };
    } catch {
      this.connected = false;
      this.emit('Connection failed');
    }
  }

  private sendWs(payload: Record<string, any>) {
    if (!this.ws || this.ws.readyState !== WebSocket.OPEN) return;
    try {
      this.ws.send(JSON.stringify(payload));
    } catch {
      // ignore
    }
  }

  private shouldInitiateOffer(peer: RtcPeerInfo): boolean {
    if (this.mode === 'call') {
      return this.selfId > peer.userId;
    }
    const iSpeak = this.role === 'speaker';
    const theySpeak = peer.role === 'speaker';
    if (iSpeak && !theySpeak) return true;
    if (!iSpeak && theySpeak) return false;
    return this.selfId > peer.userId;
  }

  private ensurePc(peerId: string): RTCPeerConnection {
    const existing = this.pcs.get(peerId);
    if (existing) return existing;

    const pc = new RTCPeerConnection({ iceServers: this.iceServers });
    this.pcs.set(peerId, pc);

    if (this.localStream && (this.mode === 'call' || this.role === 'speaker')) {
      for (const track of this.localStream.getTracks()) {
        pc.addTrack(track, this.localStream);
      }
    }

    pc.onicecandidate = (ev) => {
      if (ev.candidate) {
        this.sendWs({ type: 'ice', to: peerId, candidate: ev.candidate });
      }
    };

    pc.ontrack = (ev) => {
      const stream = ev.streams?.[0] || new MediaStream([ev.track]);
      this.remoteStreams.set(peerId, stream);
      this.ensureAudioElement(peerId, stream);
      this.attachAnalyser(peerId, stream);
      this.emit();
    };

    pc.onconnectionstatechange = () => {
      if (pc.connectionState === 'failed') {
        const peer = this.peers.get(peerId);
        if (peer && this.shouldInitiateOffer(peer)) {
          void this.createAndSendOffer(peerId, true);
        }
      }
    };

    return pc;
  }

  private ensureAudioElement(peerId: string, stream: MediaStream) {
    let el = this.audioEls.get(peerId);
    if (!el) {
      el = document.createElement('audio');
      el.autoplay = true;
      el.setAttribute('playsinline', 'true');
      el.muted = false;
      el.volume = 1.0;
      el.style.display = 'none';
      document.body.appendChild(el);
      this.audioEls.set(peerId, el);
    }
    if (el.srcObject !== stream) {
      el.srcObject = stream;
      void el.play().catch(() => {});
    }
  }

  private async createAndSendOffer(peerId: string, iceRestart = false) {
    const pc = this.ensurePc(peerId);
    try {
      const offer = await pc.createOffer({
        offerToReceiveAudio: true,
        offerToReceiveVideo: this.mode === 'call',
        iceRestart,
      });
      await pc.setLocalDescription(offer);
      this.sendWs({ type: 'offer', to: peerId, sdp: pc.localDescription });
    } catch {
      // ignore negotiation race
    }
  }

  private async flushIce(peerId: string) {
    const pc = this.pcs.get(peerId);
    const list = this.pendingIce.get(peerId);
    if (!pc || !pc.remoteDescription || !list?.length) return;
    this.pendingIce.delete(peerId);
    for (const c of list) {
      try {
        await pc.addIceCandidate(new RTCIceCandidate(c));
      } catch {
        // ignore stale candidate
      }
    }
  }

  private async handleSignal(msg: Record<string, any>) {
    const type = String(msg.type || '');

    if (type === 'room-peers') {
      this.selfId = String(msg.selfId || '');
      if (Array.isArray(msg.iceServers) && msg.iceServers.length > 0) {
        this.iceServers = msg.iceServers;
      }
      const list = Array.isArray(msg.peers) ? msg.peers : [];
      this.peers.clear();
      for (const p of list as RtcPeerInfo[]) {
        if (!p?.userId || p.userId === this.selfId) continue;
        this.peers.set(p.userId, p);
        if (this.shouldInitiateOffer(p)) {
          await this.createAndSendOffer(p.userId);
        }
      }
      this.emit();
      return;
    }

    if (type === 'peer-joined') {
      const peer: RtcPeerInfo = {
        userId: String(msg.userId || ''),
        role: msg.role === 'caller' || msg.role === 'speaker' ? msg.role : 'listener',
        displayName: String(msg.displayName || 'Kruz User'),
        muted: Boolean(msg.muted),
        camOn: Boolean(msg.camOn),
      };
      if (!peer.userId || peer.userId === this.selfId) return;
      this.peers.set(peer.userId, peer);
      if (this.shouldInitiateOffer(peer)) {
        await this.createAndSendOffer(peer.userId);
      }
      this.emit();
      return;
    }

    if (type === 'peer-left') {
      const uid = String(msg.userId || '');
      this.removePeer(uid);
      this.emit();
      return;
    }

    if (type === 'media-state') {
      const from = String(msg.from || '');
      const existing = this.peers.get(from);
      if (existing) {
        existing.muted = Boolean(msg.muted);
        existing.camOn = Boolean(msg.camOn);
        this.emit();
      }
      return;
    }

    if (type === 'role-change') {
      const from = String(msg.from || '');
      const existing = this.peers.get(from);
      if (existing && (msg.role === 'speaker' || msg.role === 'listener' || msg.role === 'caller')) {
        existing.role = msg.role;
        this.emit();
      }
      return;
    }

    if (type === 'offer') {
      const from = String(msg.from || '');
      if (!from) return;
      const pc = this.ensurePc(from);
      try {
        await pc.setRemoteDescription(new RTCSessionDescription(msg.sdp));
        await this.flushIce(from);
        const answer = await pc.createAnswer();
        await pc.setLocalDescription(answer);
        this.sendWs({ type: 'answer', to: from, sdp: pc.localDescription });
      } catch {
        // ignore glare error
      }
      return;
    }

    if (type === 'answer') {
      const from = String(msg.from || '');
      const pc = this.pcs.get(from);
      if (!pc) return;
      try {
        await pc.setRemoteDescription(new RTCSessionDescription(msg.sdp));
        await this.flushIce(from);
      } catch {
        // ignore
      }
      return;
    }

    if (type === 'ice') {
      const from = String(msg.from || '');
      if (!from || !msg.candidate) return;
      const pc = this.pcs.get(from);
      if (pc && pc.remoteDescription) {
        try {
          await pc.addIceCandidate(new RTCIceCandidate(msg.candidate));
        } catch {
          // ignore
        }
      } else {
        const list = this.pendingIce.get(from) || [];
        list.push(msg.candidate);
        this.pendingIce.set(from, list.slice(-64));
      }
    }
  }

  private removePeer(userId: string) {
    this.peers.delete(userId);
    this.pendingIce.delete(userId);
    this.remoteStreams.delete(userId);
    this.analysers.delete(userId);
    const pc = this.pcs.get(userId);
    if (pc) {
      try { pc.close(); } catch { /* ignore */ }
      this.pcs.delete(userId);
    }
    const el = this.audioEls.get(userId);
    if (el) {
      try { el.pause(); el.srcObject = null; el.remove(); } catch { /* ignore */ }
      this.audioEls.delete(userId);
    }
  }

  setMuted(muted: boolean) {
    this.muted = muted;
    this.localStream?.getAudioTracks().forEach((t) => {
      t.enabled = !muted;
    });
    this.sendWs({ type: 'media-state', muted: this.muted, camOn: this.camOn });
  }

  async setCamera(camOn: boolean) {
    this.camOn = camOn;
    if (this.mode !== 'call') return;

    const existingVideo = this.localStream?.getVideoTracks()?.[0];
    if (camOn) {
      if (existingVideo) {
        existingVideo.enabled = true;
      } else if (typeof navigator !== 'undefined' && navigator.mediaDevices?.getUserMedia) {
        try {
          const camStream = await navigator.mediaDevices.getUserMedia({
            video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' },
          });
          const vTrack = camStream.getVideoTracks()[0];
          if (!vTrack) return;
          if (!this.localStream) {
            this.localStream = camStream;
          } else {
            this.localStream.addTrack(vTrack);
          }
          for (const [peerId, pc] of this.pcs.entries()) {
            const sender = pc.getSenders().find((s) => s.track?.kind === 'video');
            if (sender) {
              await sender.replaceTrack(vTrack);
            } else {
              pc.addTrack(vTrack, this.localStream);
              await this.createAndSendOffer(peerId);
            }
          }
          this.emit();
        } catch {
          this.lastError = 'Camera permission denied';
          this.emit();
        }
      }
    } else if (existingVideo) {
      existingVideo.enabled = false;
    }
    this.sendWs({ type: 'media-state', muted: this.muted, camOn: this.camOn });
  }

  async setFacingMode(facing: 'user' | 'environment') {
    if (this.mode !== 'call' || !this.camOn) return;
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) return;
    try {
      const nextStream = await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: facing },
      });
      const nextTrack = nextStream.getVideoTracks()[0];
      if (!nextTrack) {
        nextStream.getTracks().forEach((t) => t.stop());
        return;
      }
      if (this.destroyed) {
        nextTrack.stop();
        return;
      }
      const oldTracks = this.localStream?.getVideoTracks() ?? [];
      if (!this.localStream) {
        this.localStream = nextStream;
      } else {
        oldTracks.forEach((t) => {
          this.localStream?.removeTrack(t);
          t.stop();
        });
        this.localStream.addTrack(nextTrack);
      }
      for (const [peerId, pc] of this.pcs.entries()) {
        const sender = pc.getSenders().find((s) => s.track?.kind === 'video');
        if (sender) {
          await sender.replaceTrack(nextTrack);
        } else {
          pc.addTrack(nextTrack, this.localStream);
          await this.createAndSendOffer(peerId);
        }
      }
      this.emit();
    } catch {
      this.lastError = 'Could not switch camera';
      this.emit();
    }
  }

  async setRole(nextRole: 'speaker' | 'listener') {
    if (this.mode !== 'space' || this.role === nextRole) return;
    this.role = nextRole;
    this.sendWs({ type: 'role-change', role: nextRole });

    if (nextRole === 'speaker') {
      await this.ensureLocalMedia();
      if (this.localStream) {
        const audioTrack = this.localStream.getAudioTracks()[0];
        if (audioTrack) {
          for (const [peerId, pc] of this.pcs.entries()) {
            const sender = pc.getSenders().find((s) => s.track?.kind === 'audio');
            if (sender) {
              await sender.replaceTrack(audioTrack);
            } else {
              pc.addTrack(audioTrack, this.localStream);
            }
            const peer = this.peers.get(peerId);
            if (peer && this.shouldInitiateOffer(peer)) {
              await this.createAndSendOffer(peerId);
            }
          }
        }
      }
    } else {
      // Demoted to listener: release microphone cleanly
      if (this.localStream) {
        this.localStream.getTracks().forEach((t) => t.stop());
        this.localStream = null;
        this.analysers.delete('__self__');
      }
      this.muted = true;
    }
    this.emit();
  }

  destroy() {
    if (this.destroyed) return;
    this.destroyed = true;
    if (this.speakingTimer !== null) {
      window.clearInterval(this.speakingTimer);
      this.speakingTimer = null;
    }
    if (this.reconnectTimer !== null) {
      window.clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.ws) {
      try { this.ws.close(); } catch { /* ignore */ }
      this.ws = null;
    }
    for (const peerId of Array.from(this.pcs.keys())) {
      this.removePeer(peerId);
    }
    if (this.localStream) {
      this.localStream.getTracks().forEach((t) => t.stop());
      this.localStream = null;
    }
    if (this.audioCtx) {
      void this.audioCtx.close().catch(() => {});
      this.audioCtx = null;
    }
    this.analysers.clear();
  }
}
