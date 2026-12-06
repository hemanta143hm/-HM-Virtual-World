import {
  CHAT_MAX_CHARS,
  CHAT_RATE_MAX_MSGS,
  CHAT_RATE_WINDOW_MS,
  DEFAULT_MAX_INSTANCES,
  DEFAULT_ROOM_CAPACITY,
  VALID_DISTRICTS,
  sanitizeChatText
} from './security.js';

export class GlobalHubDO {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.players = new Map(); // playerId -> { playerId, displayName, accountType, districtId, roomKey, instanceId, mutedUntilMs }
    this.rooms = new Map(); // roomKey -> { roomKey, instanceId, districtId, roomNumber, capacity, count, updatedAtMs }
    this.districtCounts = {};
    for (const d of VALID_DISTRICTS) this.districtCounts[d] = 0;
    this.chatBuckets = new Map();
    this.rehydrated = false;
  }

  rehydrateFromSockets() {
    if (this.rehydrated || typeof this.ctx.getWebSockets !== 'function') return;
    this.rehydrated = true;
    for (const ws of this.ctx.getWebSockets()) {
      const att = typeof ws.deserializeAttachment === 'function' ? ws.deserializeAttachment() : null;
      if (att && att.playerId) {
        this.players.set(att.playerId, {
          playerId: att.playerId,
          displayName: att.displayName,
          accountType: att.accountType || 'GUEST',
          districtId: att.districtId || 'RESIDENTIAL',
          roomKey: att.roomKey || 'city-1:RESIDENTIAL:room-1',
          instanceId: att.instanceId || 'city-1',
          mutedUntilMs: att.mutedUntilMs || 0
        });
      }
    }
  }

  recomputeDistrictCounts() {
    for (const d of VALID_DISTRICTS) this.districtCounts[d] = 0;
    for (const room of this.rooms.values()) {
      if (VALID_DISTRICTS.has(room.districtId)) {
        this.districtCounts[room.districtId] = (this.districtCounts[room.districtId] || 0) + room.count;
      }
    }
  }

  allocateRoomForDistrict(districtId, preferredRoomKey, capacity, maxInstances) {
    const cleanDistrict = VALID_DISTRICTS.has(districtId) ? districtId : 'RESIDENTIAL';
    const maxRoomsPerDistrict = 8;

    // 1. Honor reconnection to preferredRoomKey if same district and not full
    if (preferredRoomKey) {
      const parts = String(preferredRoomKey).split(':');
      if (parts.length === 3 && parts[1] === cleanDistrict) {
        const existing = this.rooms.get(preferredRoomKey);
        if (!existing || existing.count < existing.capacity) {
          const roomNum = Math.max(1, Number(parts[2].replace('room-', '')) || 1);
          return {
            ok: true,
            roomKey: preferredRoomKey,
            instanceId: parts[0],
            districtId: cleanDistrict,
            roomNumber: roomNum,
            capacity
          };
        }
      }
    }

    // 2. Find an existing room with available capacity or allocate next room / city instance
    for (let inst = 1; inst <= maxInstances; inst++) {
      const instanceId = `city-${inst}`;
      for (let r = 1; r <= maxRoomsPerDistrict; r++) {
        const key = `${instanceId}:${cleanDistrict}:room-${r}`;
        const existing = this.rooms.get(key);
        if (!existing) {
          this.rooms.set(key, {
            roomKey: key,
            instanceId,
            districtId: cleanDistrict,
            roomNumber: r,
            capacity,
            count: 0,
            updatedAtMs: Date.now()
          });
          return {
            ok: true,
            roomKey: key,
            instanceId,
            districtId: cleanDistrict,
            roomNumber: r,
            capacity
          };
        }
        if (existing.count < (existing.capacity || capacity)) {
          return {
            ok: true,
            roomKey: existing.roomKey,
            instanceId: existing.instanceId,
            districtId: cleanDistrict,
            roomNumber: existing.roomNumber,
            capacity: existing.capacity || capacity
          };
        }
      }
    }

    return {
      ok: false,
      error: 'All city district instances are temporarily full. Please try again in a moment.'
    };
  }

  async fetch(request) {
    this.rehydrateFromSockets();
    const url = new URL(request.url);

    if (url.pathname.endsWith('/internal/allocate-room') && request.method === 'POST') {
      const body = await request.json();
      const capacity = Math.max(2, Number(body.capacity || this.env?.MAX_ROOM_CAPACITY || DEFAULT_ROOM_CAPACITY));
      const maxInst = Math.max(1, Number(body.maxInstances || this.env?.MAX_CITY_INSTANCES || DEFAULT_MAX_INSTANCES));
      const result = this.allocateRoomForDistrict(body.districtId, body.preferredRoomKey, capacity, maxInst);
      return Response.json(result, { status: result.ok ? 200 : 503 });
    }

    if ((url.pathname.endsWith('/internal/room-update') || url.pathname.endsWith('/internal/district-count')) && request.method === 'POST') {
      const body = await request.json();
      const nowMs = Date.now();
      if (body.roomKey && VALID_DISTRICTS.has(body.districtId)) {
        const count = Math.max(0, Number(body.count || 0));
        if (count === 0) {
          this.rooms.delete(body.roomKey);
        } else {
          this.rooms.set(body.roomKey, {
            roomKey: body.roomKey,
            instanceId: body.instanceId || 'city-1',
            districtId: body.districtId,
            roomNumber: Math.max(1, Number(body.roomNumber || 1)),
            capacity: Math.max(2, Number(body.capacity || DEFAULT_ROOM_CAPACITY)),
            count,
            updatedAtMs: nowMs
          });
        }
        this.recomputeDistrictCounts();
      } else if (body.districtId && VALID_DISTRICTS.has(body.districtId)) {
        this.districtCounts[body.districtId] = Math.max(0, Number(body.count || 0));
      }

      const activeRooms = Array.from(this.rooms.values()).filter((r) => r.count > 0);
      this.broadcast({
        type: 'district_counts',
        counts: this.districtCounts,
        connectedRooms: activeRooms.length,
        totalOnline: this.players.size
      });
      return Response.json({ ok: true });
    }

    if (url.pathname.endsWith('/internal/summary')) {
      const activeRooms = Array.from(this.rooms.values()).filter((r) => r.count > 0);
      return Response.json({
        totalOnline: this.players.size,
        connectedRoomCount: activeRooms.length,
        rooms: activeRooms,
        districtCounts: this.districtCounts,
        onlinePlayers: Array.from(this.players.values())
      });
    }

    if (url.pathname.endsWith('/internal/broadcast') && request.method === 'POST') {
      const body = await request.json();
      if (body.action === 'announcement') {
        this.broadcast({ type: 'announcement', announcement: body.announcement });
      } else if (body.action === 'world_event') {
        this.broadcast({ type: 'world_event', event: body.event });
      } else if (body.action === 'config_updated') {
        this.broadcast({ type: 'config_updated', config: body.config });
      } else if (body.action === 'mute_update') {
        const p = this.players.get(body.targetPlayerId);
        if (p) p.mutedUntilMs = Number(body.mutedUntilMs || 0);
      } else if (body.action === 'kick_or_ban') {
        const targetId = body.targetPlayerId;
        for (const sock of this.getActiveSockets()) {
          const att = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
          if (att && att.playerId === targetId) {
            this.sendToSocket(sock, {
              type: 'banned',
              reason: body.reason || 'Disconnected by owner moderation.'
            });
            try {
              sock.close(4003, body.reason || 'Banned');
            } catch {}
          }
        }
        this.players.delete(targetId);
      } else if (body.action === 'maintenance_kick') {
        this.broadcast({
          type: 'maintenance',
          enabled: true,
          message: body.message || 'Server entering maintenance mode.'
        });
        for (const sock of this.getActiveSockets()) {
          try {
            sock.close(1012, 'Maintenance');
          } catch {}
        }
        this.players.clear();
        this.rooms.clear();
        this.recomputeDistrictCounts();
      }
      return Response.json({ ok: true });
    }

    if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
      return new Response('Expected WebSocket upgrade', { status: 426 });
    }

    const playerId = url.searchParams.get('playerId');
    const displayName = url.searchParams.get('displayName') || 'Citizen';
    const accountType = url.searchParams.get('accountType') || 'GUEST';
    const districtId = url.searchParams.get('districtId') || 'RESIDENTIAL';
    const roomKey = url.searchParams.get('roomKey') || `city-1:${districtId}:room-1`;
    const instanceId = url.searchParams.get('instanceId') || 'city-1';
    const mutedUntilMs = Number(url.searchParams.get('mutedUntilMs') || '0');
    if (!playerId) return new Response('Missing playerId', { status: 400 });

    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];

    if (typeof this.ctx.acceptWebSocket === 'function') {
      this.ctx.acceptWebSocket(server);
      if (typeof server.serializeAttachment === 'function') {
        server.serializeAttachment({ playerId, displayName, accountType, districtId, roomKey, instanceId, mutedUntilMs });
      }
    } else if (typeof server.accept === 'function') {
      server.accept();
    }

    this.players.set(playerId, { playerId, displayName, accountType, districtId, roomKey, instanceId, mutedUntilMs });
    const activeRooms = Array.from(this.rooms.values()).filter((r) => r.count > 0);

    const nowMs = Date.now();
    this.sendToSocket(server, {
      type: 'global_hello',
      serverMs: nowMs,
      totalOnline: this.players.size,
      connectedRooms: activeRooms.length,
      districtCounts: this.districtCounts,
      onlinePlayers: Array.from(this.players.values()).map((p) => ({
        playerId: p.playerId,
        displayName: p.displayName,
        accountType: p.accountType,
        districtId: p.districtId,
        roomKey: p.roomKey
      }))
    });

    this.broadcast({
      type: 'district_counts',
      counts: this.districtCounts,
      connectedRooms: activeRooms.length,
      totalOnline: this.players.size,
      onlinePlayers: Array.from(this.players.values()).map((p) => ({
        playerId: p.playerId,
        displayName: p.displayName,
        accountType: p.accountType,
        districtId: p.districtId,
        roomKey: p.roomKey
      }))
    });

    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, rawMessage) {
    this.rehydrateFromSockets();
    const att = typeof ws.deserializeAttachment === 'function' ? ws.deserializeAttachment() : null;
    if (!att || !att.playerId) return;
    const player = this.players.get(att.playerId);
    if (!player) return;

    let msg;
    try {
      msg = JSON.parse(typeof rawMessage === 'string' ? rawMessage : new TextDecoder().decode(rawMessage));
    } catch {
      return;
    }
    const nowMs = Date.now();

    if (msg.type === 'ping') {
      this.sendToSocket(ws, { type: 'pong', ts: msg.ts || nowMs, serverMs: nowMs });
      return;
    }

    if (msg.type === 'district_change' && VALID_DISTRICTS.has(msg.districtId)) {
      player.districtId = msg.districtId;
      if (msg.roomKey) player.roomKey = String(msg.roomKey);
      if (typeof ws.serializeAttachment === 'function') {
        ws.serializeAttachment({ ...att, districtId: player.districtId, roomKey: player.roomKey });
      }
      return;
    }

    if (msg.type === 'chat') {
      if (player.mutedUntilMs > nowMs) {
        this.sendToSocket(ws, { type: 'error', message: 'You are currently muted.' });
        return;
      }
      if (!this.allowChat(player.playerId, nowMs)) {
        this.sendToSocket(ws, { type: 'error', message: 'Chat rate limit reached. Slow down.' });
        return;
      }
      const checked = sanitizeChatText(msg.text, CHAT_MAX_CHARS);
      if (!checked.ok) {
        this.sendToSocket(ws, { type: 'error', message: checked.error });
        return;
      }

      if (msg.channel === 'PRIVATE') {
        const targetId = String(msg.targetPlayerId || '').trim();
        if (!targetId) {
          this.sendToSocket(ws, { type: 'error', message: 'Target player ID required for DM.' });
          return;
        }
        const packet = {
          type: 'chat_msg',
          id: `${nowMs}-${player.playerId}-dm`,
          channel: 'PRIVATE',
          senderId: player.playerId,
          senderName: player.displayName,
          targetPlayerId: targetId,
          text: checked.text,
          ts: nowMs
        };
        let delivered = false;
        for (const sock of this.getActiveSockets()) {
          const sAtt = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
          if (sAtt && (sAtt.playerId === targetId || sAtt.playerId === player.playerId)) {
            this.sendToSocket(sock, packet);
            if (sAtt.playerId === targetId) delivered = true;
          }
        }
        if (!delivered) {
          this.sendToSocket(ws, { type: 'error', message: `Player ${targetId} is not currently online.` });
        }
        return;
      }

      this.broadcast({
        type: 'chat_msg',
        id: `${nowMs}-${player.playerId}-g`,
        channel: 'GLOBAL',
        senderId: player.playerId,
        senderName: player.displayName,
        districtId: player.districtId,
        text: checked.text,
        ts: nowMs
      });
    }
  }

  async webSocketClose(ws) {
    this.handleDisconnect(ws);
  }

  async webSocketError(ws) {
    this.handleDisconnect(ws);
  }

  handleDisconnect(ws) {
    this.rehydrateFromSockets();
    const att = typeof ws.deserializeAttachment === 'function' ? ws.deserializeAttachment() : null;
    if (!att || !att.playerId) return;
    this.players.delete(att.playerId);
    const activeRooms = Array.from(this.rooms.values()).filter((r) => r.count > 0);
    this.broadcast({
      type: 'district_counts',
      counts: this.districtCounts,
      connectedRooms: activeRooms.length,
      totalOnline: this.players.size,
      onlinePlayers: Array.from(this.players.values()).map((p) => ({
        playerId: p.playerId,
        displayName: p.displayName,
        accountType: p.accountType,
        districtId: p.districtId,
        roomKey: p.roomKey
      }))
    });
  }

  allowChat(playerId, nowMs) {
    const arr = this.chatBuckets.get(playerId) || [];
    const cutoff = nowMs - CHAT_RATE_WINDOW_MS;
    while (arr.length > 0 && arr[0] < cutoff) arr.shift();
    if (arr.length >= CHAT_RATE_MAX_MSGS) {
      this.chatBuckets.set(playerId, arr);
      return false;
    }
    arr.push(nowMs);
    this.chatBuckets.set(playerId, arr);
    return true;
  }

  getActiveSockets() {
    return typeof this.ctx.getWebSockets === 'function' ? this.ctx.getWebSockets() : [];
  }

  sendToSocket(ws, obj) {
    try {
      ws.send(JSON.stringify(obj));
    } catch {}
  }

  broadcast(obj) {
    const payload = JSON.stringify(obj);
    for (const sock of this.getActiveSockets()) {
      try {
        sock.send(payload);
      } catch {}
    }
  }
}
