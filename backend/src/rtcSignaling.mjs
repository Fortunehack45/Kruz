import crypto from 'node:crypto';

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
const MAX_FRAME_BYTES = 256 * 1024;
const MAX_PEERS_PER_ROOM = 64;
const MAX_WRITABLE_BYTES = 512 * 1024;
const PONG_TIMEOUT_MS = 60_000;
const ROOM_RE = /^(call|space|vibe|game):[A-Za-z0-9_-]{4,80}$/;
const ALLOWED_SIGNAL_KEYS = new Set([
  'type',
  'to',
  'sdp',
  'candidate',
  'muted',
  'camOn',
  'emoji',
  'reaction',
  'handRaised',
  'move',
  'gameState',
  'rematch',
  'clockSync',
  'drawOffer',
]);

/**
 * Returns public STUN servers plus optional TURN servers from Railway env vars
 * (`TURN_URLS`, `TURN_USERNAME`, `TURN_CREDENTIAL`).
 */
export function getIceServers() {
  const servers = [
    { urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] },
    { urls: 'stun:stun.cloudflare.com:3478' },
  ];
  const turnRaw = String(process.env.TURN_URLS || '').trim();
  const turnUser = String(process.env.TURN_USERNAME || '').trim();
  const turnCred = String(process.env.TURN_CREDENTIAL || '').trim();
  if (turnRaw && turnUser && turnCred) {
    const urls = turnRaw.split(',').map((s) => s.trim()).filter(Boolean);
    if (urls.length > 0) {
      servers.push({
        urls,
        username: turnUser,
        credential: turnCred,
      });
    }
  }
  return servers;
}

function encodeWsFrame(payload, opcode = 0x1) {
  const buf = Buffer.isBuffer(payload) ? payload : Buffer.from(String(payload), 'utf8');
  const len = buf.length;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[0] = 0x80 | opcode;
    header[1] = len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x80 | opcode;
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x80 | opcode;
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([header, buf]);
}

function sendJsonWs(conn, obj) {
  if (!conn || conn.closed || !conn.socket.writable) return;
  if (conn.socket.writableLength > MAX_WRITABLE_BYTES) {
    closeSocket(conn, 1008);
    return;
  }
  try {
    conn.socket.write(encodeWsFrame(JSON.stringify(obj), 0x1));
  } catch {
    // socket closing
  }
}

function closeSocket(conn, code = 1000) {
  if (!conn || conn.closed) return;
  conn.closed = true;
  try {
    const payload = Buffer.alloc(2);
    payload.writeUInt16BE(code, 0);
    if (conn.socket.writable) {
      conn.socket.write(encodeWsFrame(payload, 0x8));
    }
    conn.socket.end();
  } catch {
    // ignore
  }
}

function rejectUpgrade(socket, statusCode, message) {
  try {
    socket.write(
      `HTTP/1.1 ${statusCode} ${message}\r\n` +
      `Content-Type: text/plain\r\n` +
      `Connection: close\r\n\r\n${message}`,
    );
    socket.destroy();
  } catch {
    // ignore
  }
}

/**
 * Zero-dependency RFC 6455 WebSocket signaling relay attached to the existing Node HTTP server.
 * Endpoint: `wss://<host>/v1/rtc/ws?room=(call|space):<id>&token=<jwt>&role=(caller|speaker|listener)&name=<name>`
 */
export function attachRtcSignaling(server, { verifyBearerUser }) {
  /** @type {Map<string, Map<string, any>>} */
  const rooms = new Map();

  const pingInterval = setInterval(() => {
    const now = Date.now();
    for (const [roomName, peers] of rooms.entries()) {
      for (const [peerId, conn] of peers.entries()) {
        if (conn.closed || !conn.socket.writable || now - conn.lastPongAt > PONG_TIMEOUT_MS) {
          closeSocket(conn, 1001);
          peers.delete(peerId);
          for (const other of peers.values()) {
            sendJsonWs(other, { type: 'peer-left', userId: peerId });
          }
          if (peers.size === 0) rooms.delete(roomName);
          continue;
        }
        try {
          conn.socket.write(encodeWsFrame(Buffer.alloc(0), 0x9));
        } catch {
          // handled by close event
        }
      }
    }
  }, 25_000);
  if (typeof pingInterval.unref === 'function') pingInterval.unref();

  server.on('close', () => {
    clearInterval(pingInterval);
    for (const peers of rooms.values()) {
      for (const conn of peers.values()) closeSocket(conn, 1001);
    }
    rooms.clear();
  });

  server.on('upgrade', async (req, socket, head) => {
    try {
      let url;
      try {
        url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
      } catch {
        rejectUpgrade(socket, 400, 'Bad Request');
        return;
      }
      if (url.pathname !== '/v1/rtc/ws') return;

      const wsKey = req.headers['sec-websocket-key'];
      if (!wsKey || typeof wsKey !== 'string') {
        rejectUpgrade(socket, 400, 'Missing WebSocket Key');
        return;
      }

      const room = String(url.searchParams.get('room') || '').trim();
      if (!ROOM_RE.test(room)) {
        rejectUpgrade(socket, 400, 'Invalid room');
        return;
      }

      const token = String(url.searchParams.get('token') || '').trim();
      if (!token) {
        rejectUpgrade(socket, 401, 'Unauthorized');
        return;
      }

      let aborted = false;
      const onAbort = () => {
        aborted = true;
      };
      socket.once('close', onAbort);
      socket.once('end', onAbort);
      socket.once('error', onAbort);

      let user;
      try {
        const bearerHeader = token.startsWith('Bearer ') ? token : `Bearer ${token}`;
        const auth = await verifyBearerUser(bearerHeader);
        user = auth?.user || auth;
        if (!user?.id) {
          socket.off('close', onAbort);
          socket.off('end', onAbort);
          socket.off('error', onAbort);
          if (!aborted && !socket.destroyed && socket.writable) {
            rejectUpgrade(socket, 401, 'Unauthorized');
          } else {
            socket.destroy();
          }
          return;
        }
      } catch {
        socket.off('close', onAbort);
        socket.off('end', onAbort);
        socket.off('error', onAbort);
        if (!aborted && !socket.destroyed && socket.writable) {
          rejectUpgrade(socket, 401, 'Unauthorized');
        } else {
          socket.destroy();
        }
        return;
      }

      socket.off('close', onAbort);
      socket.off('end', onAbort);
      socket.off('error', onAbort);

      if (aborted || socket.closed || socket.destroyed || socket.readableEnded || socket.writableEnded || !socket.writable) {
        socket.destroy();
        return;
      }

      const userId = String(user.id);
      let roomMap = rooms.get(room);
      if (roomMap && !roomMap.has(userId) && roomMap.size >= MAX_PEERS_PER_ROOM) {
        rejectUpgrade(socket, 429, 'Room full');
        return;
      }

      const rawRole = String(url.searchParams.get('role') || 'listener').trim();
      const role = rawRole === 'caller' || rawRole === 'speaker' ? rawRole : 'listener';
      const displayName = String(url.searchParams.get('name') || 'Kruz User').trim().slice(0, 40) || 'Kruz User';
      const initialMuted = url.searchParams.get('muted') === '1' || url.searchParams.get('muted') === 'true';
      const initialCamOn = url.searchParams.get('cam') === '1' || url.searchParams.get('cam') === 'true';

      const accept = crypto
        .createHash('sha1')
        .update(wsKey + WS_GUID)
        .digest('base64');

      socket.write(
        'HTTP/1.1 101 Switching Protocols\r\n' +
        'Upgrade: websocket\r\n' +
        'Connection: Upgrade\r\n' +
        `Sec-WebSocket-Accept: ${accept}\r\n\r\n`,
      );
      socket.setNoDelay(true);

      const conn = {
        userId,
        room,
        role,
        displayName,
        muted: initialMuted,
        camOn: initialCamOn,
        socket,
        closed: false,
        lastPongAt: Date.now(),
      };

      if (!roomMap) {
        roomMap = new Map();
        rooms.set(room, roomMap);
      }

      // Evict stale duplicate connection for the same user in the same room
      const prev = roomMap.get(userId);
      if (prev && prev !== conn) {
        closeSocket(prev, 1000);
        roomMap.delete(userId);
      }

      const existingPeers = [];
      for (const peer of roomMap.values()) {
        existingPeers.push({
          userId: peer.userId,
          role: peer.role,
          displayName: peer.displayName,
          muted: peer.muted,
          camOn: peer.camOn,
        });
      }
      roomMap.set(userId, conn);

      // Send current room peer snapshot + ICE config to the joining client
      sendJsonWs(conn, {
        type: 'room-peers',
        selfId: userId,
        iceServers: getIceServers(),
        peers: existingPeers,
      });

      // Notify everyone else in the room
      for (const peer of roomMap.values()) {
        if (peer.userId !== userId) {
          sendJsonWs(peer, {
            type: 'peer-joined',
            userId,
            role: conn.role,
            displayName: conn.displayName,
            muted: conn.muted,
            camOn: conn.camOn,
          });
        }
      }

      let rxBuf = head && head.length > 0 ? Buffer.from(head) : Buffer.alloc(0);
      let fragChunks = [];

      const handleTextMessage = (rawText) => {
        let msg;
        try {
          msg = JSON.parse(rawText);
        } catch {
          return;
        }
        if (!msg || typeof msg !== 'object' || Array.isArray(msg)) return;
        const curRoom = rooms.get(room);
        if (!curRoom) return;

        const type = String(msg.type || '');
        if (type === 'offer' || type === 'answer' || type === 'ice') {
          const toId = String(msg.to || '').trim();
          const target = curRoom.get(toId);
          if (target && target.userId !== userId) {
            const safeMsg = { from: userId };
            for (const key of ALLOWED_SIGNAL_KEYS) {
              if (Object.prototype.hasOwnProperty.call(msg, key)) {
                safeMsg[key] = msg[key];
              }
            }
            sendJsonWs(target, safeMsg);
          }
          return;
        }

        if (type === 'media-state') {
          if (typeof msg.muted === 'boolean') conn.muted = msg.muted;
          if (typeof msg.camOn === 'boolean') conn.camOn = msg.camOn;
          for (const peer of curRoom.values()) {
            if (peer.userId !== userId) {
              sendJsonWs(peer, {
                type: 'media-state',
                from: userId,
                muted: conn.muted,
                camOn: conn.camOn,
              });
            }
          }
          return;
        }

        if (type === 'role-change') {
          const nextRole = String(msg.role || '');
          if (nextRole === 'speaker' || nextRole === 'listener' || nextRole === 'caller') {
            conn.role = nextRole;
            for (const peer of curRoom.values()) {
              if (peer.userId !== userId) {
                sendJsonWs(peer, {
                  type: 'role-change',
                  from: userId,
                  role: conn.role,
                });
              }
            }
          }
        }
      };

      const parseBuffer = () => {
        while (rxBuf.length >= 2) {
          const byte0 = rxBuf[0];
          const byte1 = rxBuf[1];
          const fin = (byte0 & 0x80) !== 0;
          const opcode = byte0 & 0x0f;
          const masked = (byte1 & 0x80) !== 0;
          let payloadLen = byte1 & 0x7f;
          let offset = 2;

          if (payloadLen === 126) {
            if (rxBuf.length < 4) return;
            payloadLen = rxBuf.readUInt16BE(2);
            offset = 4;
          } else if (payloadLen === 127) {
            if (rxBuf.length < 10) return;
            const bigLen = rxBuf.readBigUInt64BE(2);
            if (bigLen > BigInt(MAX_FRAME_BYTES)) {
              closeSocket(conn, 1009);
              return;
            }
            payloadLen = Number(bigLen);
            offset = 10;
          }

          if (payloadLen > MAX_FRAME_BYTES) {
            closeSocket(conn, 1009);
            return;
          }

          const maskLen = masked ? 4 : 0;
          const totalFrameLen = offset + maskLen + payloadLen;
          if (rxBuf.length < totalFrameLen) return;

          let maskKey = null;
          if (masked) {
            maskKey = rxBuf.subarray(offset, offset + 4);
            offset += 4;
          }
          const payload = Buffer.from(rxBuf.subarray(offset, offset + payloadLen));
          rxBuf = totalFrameLen < rxBuf.length
            ? Buffer.from(rxBuf.subarray(totalFrameLen))
            : Buffer.alloc(0);

          if (maskKey) {
            for (let i = 0; i < payload.length; i += 1) {
              payload[i] ^= maskKey[i & 3];
            }
          }

          conn.lastPongAt = Date.now();

          if (opcode === 0x8) {
            closeSocket(conn, 1000);
            return;
          }
          if (opcode === 0x9) {
            if (!conn.closed && socket.writable) {
              try {
                socket.write(encodeWsFrame(payload, 0xA));
              } catch {
                // ignore
              }
            }
            continue;
          }
          if (opcode === 0xA) continue; // pong

          if (opcode === 0x1 || opcode === 0x0) {
            fragChunks.push(payload);
            const totalFrag = fragChunks.reduce((s, c) => s + c.length, 0);
            if (totalFrag > MAX_FRAME_BYTES) {
              fragChunks = [];
              closeSocket(conn, 1009);
              return;
            }
            if (fin) {
              const full = Buffer.concat(fragChunks);
              fragChunks = [];
              handleTextMessage(full.toString('utf8'));
            }
          }
        }
      };

      const cleanup = () => {
        if (conn.closed && rooms.get(room)?.get(userId) !== conn) return;
        conn.closed = true;
        const curRoom = rooms.get(room);
        if (curRoom && curRoom.get(userId) === conn) {
          curRoom.delete(userId);
          for (const peer of curRoom.values()) {
            sendJsonWs(peer, { type: 'peer-left', userId });
          }
          if (curRoom.size === 0) rooms.delete(room);
        }
      };

      socket.on('data', (chunk) => {
        if (conn.closed) return;
        if (rxBuf.length + chunk.length > MAX_FRAME_BYTES * 2) {
          rxBuf = Buffer.alloc(0);
          fragChunks = [];
          closeSocket(conn, 1009);
          return;
        }
        rxBuf = rxBuf.length === 0 ? Buffer.from(chunk) : Buffer.concat([rxBuf, chunk]);
        try {
          parseBuffer();
        } catch {
          rxBuf = Buffer.alloc(0);
          fragChunks = [];
          closeSocket(conn, 1002);
        }
      });
      socket.on('close', cleanup);
      socket.on('end', cleanup);
      socket.on('error', cleanup);

      if (rxBuf.length > 0) {
        try {
          parseBuffer();
        } catch {
          rxBuf = Buffer.alloc(0);
          fragChunks = [];
          closeSocket(conn, 1002);
        }
      }
    } catch {
      try {
        socket.destroy();
      } catch {
        // ignore
      }
    }
  });
}
