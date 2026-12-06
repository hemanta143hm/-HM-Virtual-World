import {
  CHAT_MAX_CHARS,
  CHAT_RATE_MAX_MSGS,
  CHAT_RATE_WINDOW_MS,
  DEFAULT_ROOM_CAPACITY,
  sanitizeAvatarObject,
  sanitizeChatText,
  validateWorldMovement
} from './security.js';

const NEARBY_CHAT_RADIUS = 48;

function supportsPassenger(vehicleType) {
  return vehicleType === 'CAR' || vehicleType === 'JEEP' || vehicleType === 'AUTO_RICKSHAW';
}

export class DistrictRoomDO {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.roomKey = 'city-1:CITY_CENTRE:room-1';
    this.instanceId = 'city-1';
    this.districtId = 'CITY_CENTRE';
    this.roomNumber = 1;
    this.capacity = DEFAULT_ROOM_CAPACITY;
    this.players = new Map(); // playerId -> player state
    this.vehicles = new Map(); // vehicleId -> { vehicleId, type, color, driverId, passengerIds: [], x, y, z, rotY, speed }
    this.seats = new Map(); // seatId -> { seatId, playerId, displayName, x, y, z, rotY }
    this.cricketMatch = this.createEmptyCricketMatch();
    this.chatBuckets = new Map(); // playerId -> [ts]
    this.rehydrated = false;
  }

  createEmptyCricketMatch() {
    return {
      status: 'LOBBY', // LOBBY | ACTIVE | FINISHED
      hostId: null,
      players: new Map(), // playerId -> { playerId, displayName, team, runs, balls }
      winnerTeam: null,
      lastPlayText: 'Pick Team Saffron or Team Teal to start a Bagh Garden match!'
    };
  }

  serializeCricketMatch() {
    let saffronRuns = 0;
    let tealRuns = 0;
    const players = Array.from(this.cricketMatch.players.values()).map((p) => {
      if (p.team === 'SAFFRON') saffronRuns += p.runs;
      else tealRuns += p.runs;
      return {
        playerId: p.playerId,
        displayName: p.displayName,
        team: p.team,
        runs: p.runs,
        balls: p.balls
      };
    });
    return {
      status: this.cricketMatch.status,
      hostId: this.cricketMatch.hostId,
      players,
      saffronRuns,
      tealRuns,
      winnerTeam: this.cricketMatch.winnerTeam,
      lastPlayText: this.cricketMatch.lastPlayText
    };
  }

  rehydrateFromSockets() {
    if (this.rehydrated || typeof this.ctx.getWebSockets !== 'function') return;
    this.rehydrated = true;
    for (const ws of this.ctx.getWebSockets()) {
      const att = typeof ws.deserializeAttachment === 'function' ? ws.deserializeAttachment() : null;
      if (att && att.playerId) {
        this.roomKey = att.roomKey || this.roomKey;
        this.instanceId = att.instanceId || this.instanceId;
        this.districtId = att.districtId || this.districtId;
        this.roomNumber = att.roomNumber || this.roomNumber;
        this.capacity = att.capacity || this.capacity;
        this.players.set(att.playerId, {
          playerId: att.playerId,
          displayName: att.displayName,
          accountType: att.accountType || 'GUEST',
          districtId: this.districtId,
          x: att.x ?? 0,
          y: att.y ?? 0,
          z: att.z ?? 0,
          rotY: att.rotY ?? 0,
          speed: 0,
          anim: att.anim || 'IDLE',
          vehId: att.vehId || null,
          avatar: att.avatar || {},
          mutedUntilMs: att.mutedUntilMs || 0,
          lastMoveMs: att.lastMoveMs || 0
        });
      }
    }
  }

  async fetch(request) {
    this.rehydrateFromSockets();
    const url = new URL(request.url);

    if (url.pathname.endsWith('/internal/control') && request.method === 'POST') {
      const body = await request.json();
      return this.handleInternalControl(body);
    }

    if (url.pathname.endsWith('/internal/stats')) {
      return Response.json({
        roomKey: this.roomKey,
        instanceId: this.instanceId,
        districtId: this.districtId,
        roomNumber: this.roomNumber,
        capacity: this.capacity,
        playerCount: this.players.size,
        players: Array.from(this.players.values()).map((p) => ({
          playerId: p.playerId,
          displayName: p.displayName,
          accountType: p.accountType,
          x: p.x,
          z: p.z,
          vehId: p.vehId
        }))
      });
    }

    if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
      return new Response('Expected WebSocket upgrade', { status: 426 });
    }

    const roomKey = url.searchParams.get('roomKey') || this.roomKey;
    const instanceId = url.searchParams.get('instanceId') || 'city-1';
    const districtId = url.searchParams.get('districtId') || 'CITY_CENTRE';
    const roomNumber = Math.max(1, Number(url.searchParams.get('roomNumber') || '1'));
    const capacity = Math.max(2, Number(url.searchParams.get('capacity') || String(DEFAULT_ROOM_CAPACITY)));
    const playerId = url.searchParams.get('playerId');
    const displayName = url.searchParams.get('displayName') || 'Citizen';
    const accountType = url.searchParams.get('accountType') || 'GUEST';
    const mutedUntilMs = Number(url.searchParams.get('mutedUntilMs') || '0');
    let avatar = {};
    try {
      avatar = sanitizeAvatarObject(JSON.parse(url.searchParams.get('avatar') || '{}'));
    } catch {
      avatar = sanitizeAvatarObject({});
    }

    if (!playerId) return new Response('Missing playerId', { status: 400 });

    // Authoritative Room Capacity Enforcement
    if (!this.players.has(playerId) && this.players.size >= capacity) {
      return Response.json(
        { error: 'This district room is full. Reassigning to another room.', roomFull: true, roomKey },
        { status: 409 }
      );
    }

    this.roomKey = roomKey;
    this.instanceId = instanceId;
    this.districtId = districtId;
    this.roomNumber = roomNumber;
    this.capacity = capacity;

    // Close any stale socket held by same playerId in this room (clean reconnect)
    for (const sock of this.getActiveSockets()) {
      const sAtt = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
      if (sAtt && sAtt.playerId === playerId) {
        try {
          sock.close(1000, 'Reconnected');
        } catch {}
      }
    }

    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];

    const playerState = {
      playerId,
      displayName,
      accountType,
      districtId,
      x: 0,
      y: 0,
      z: 0,
      rotY: 0,
      speed: 0,
      anim: 'IDLE',
      vehId: null,
      avatar,
      mutedUntilMs,
      lastMoveMs: 0
    };

    if (typeof this.ctx.acceptWebSocket === 'function') {
      this.ctx.acceptWebSocket(server);
      if (typeof server.serializeAttachment === 'function') {
        server.serializeAttachment({
          playerId,
          displayName,
          accountType,
          roomKey,
          instanceId,
          districtId,
          roomNumber,
          capacity,
          avatar,
          mutedUntilMs
        });
      }
    } else if (typeof server.accept === 'function') {
      server.accept();
    }

    this.players.set(playerId, playerState);

    // Send current authoritative snapshot to joining client
    this.sendToSocket(server, {
      type: 'room_snapshot',
      serverMs: Date.now(),
      roomKey: this.roomKey,
      instanceId: this.instanceId,
      districtId: this.districtId,
      roomNumber: this.roomNumber,
      capacity: this.capacity,
      players: Array.from(this.players.values()).filter((p) => p.playerId !== playerId),
      vehicles: Array.from(this.vehicles.values()),
      seats: Array.from(this.seats.values()),
      cricket: this.serializeCricketMatch()
    });

    // Notify existing room members
    this.broadcast(
      {
        type: 'player_join',
        roomKey: this.roomKey,
        player: this.publicPlayerView(playerState)
      },
      playerId
    );

    await this.syncCountToGlobalHub();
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
      this.sendToSocket(ws, { type: 'error', message: 'Malformed JSON frame' });
      return;
    }

    const nowMs = Date.now();
    switch (msg.type) {
      case 'ping':
        this.sendToSocket(ws, { type: 'pong', ts: msg.ts || nowMs, serverMs: nowMs, roomKey: this.roomKey });
        break;

      case 'player_state': {
        const x = Number(msg.x);
        const y = Number(msg.y ?? 0);
        const z = Number(msg.z);
        const rotY = Number(msg.rotY ?? 0);
        const speed = Number(msg.speed ?? 0);
        const check = validateWorldMovement(player, x, y, z, nowMs);
        if (!check.ok) {
          this.sendToSocket(ws, {
            type: 'anticheat_correct',
            reason: check.reason,
            x: player.x,
            y: player.y,
            z: player.z
          });
          return;
        }
        player.x = x;
        player.y = y;
        player.z = z;
        player.rotY = Number.isFinite(rotY) ? rotY : player.rotY;
        player.speed = Number.isFinite(speed) ? speed : 0;
        player.anim = String(msg.anim || 'IDLE').slice(0, 24);
        if (msg.avatar && typeof msg.avatar === 'object') {
          player.avatar = sanitizeAvatarObject(msg.avatar);
        }
        player.lastMoveMs = nowMs;

        // Release seat automatically if player stands up / walks away
        for (const [sid, seat] of this.seats.entries()) {
          if (seat.playerId === player.playerId && (player.anim !== 'SIT' || Math.hypot(player.x - seat.x, player.z - seat.z) > 1.8)) {
            this.seats.delete(sid);
            this.broadcast({ type: 'seat_update', seats: Array.from(this.seats.values()) });
            break;
          }
        }

        if (typeof ws.serializeAttachment === 'function') {
          ws.serializeAttachment({
            ...att,
            x: player.x,
            y: player.y,
            z: player.z,
            rotY: player.rotY,
            anim: player.anim,
            vehId: player.vehId,
            avatar: player.avatar,
            mutedUntilMs: player.mutedUntilMs,
            lastMoveMs: nowMs
          });
        }
        this.broadcast(
          {
            type: 'player_update',
            roomKey: this.roomKey,
            player: this.publicPlayerView(player)
          },
          player.playerId
        );
        break;
      }

      case 'emote': {
        const anim = String(msg.anim || 'WAVE').slice(0, 24);
        player.anim = anim;
        this.broadcast({
          type: 'emote_event',
          playerId: player.playerId,
          displayName: player.displayName,
          anim,
          districtId: this.districtId
        });
        break;
      }

      case 'seat_occupy': {
        const seatId = String(msg.seatId || '').trim().slice(0, 48);
        if (!seatId) return;
        const x = Number(msg.x ?? player.x);
        const y = Number(msg.y ?? 0);
        const z = Number(msg.z ?? player.z);
        const rotY = Number(msg.rotY ?? player.rotY);

        const existing = this.seats.get(seatId);
        if (existing && existing.playerId !== player.playerId) {
          this.sendToSocket(ws, {
            type: 'seat_lock_result',
            ok: false,
            seatId,
            occupiedBy: existing.displayName,
            reason: `Seat occupied by ${existing.displayName}`
          });
          return;
        }
        // Release any previous seat held by this player
        this.releasePlayerSeat(player.playerId, false);
        this.seats.set(seatId, {
          seatId,
          playerId: player.playerId,
          displayName: player.displayName,
          x,
          y,
          z,
          rotY
        });
        player.x = x;
        player.y = y;
        player.z = z;
        player.rotY = rotY;
        player.anim = 'SIT';
        this.sendToSocket(ws, { type: 'seat_lock_result', ok: true, seatId, x, y, z, rotY });
        this.broadcast({ type: 'seat_update', seats: Array.from(this.seats.values()) });
        this.broadcast({ type: 'player_update', roomKey: this.roomKey, player: this.publicPlayerView(player) }, player.playerId);
        break;
      }

      case 'seat_release': {
        this.releasePlayerSeat(player.playerId, true);
        if (player.anim === 'SIT') player.anim = 'IDLE';
        break;
      }

      case 'cricket_lobby_action': {
        const action = String(msg.action || '').trim();
        if (action === 'join_team') {
          const team = msg.team === 'TEAL' ? 'TEAL' : 'SAFFRON';
          if (this.cricketMatch.status === 'FINISHED') {
            this.cricketMatch = this.createEmptyCricketMatch();
          }
          if (!this.cricketMatch.hostId) {
            this.cricketMatch.hostId = player.playerId;
          }
          this.cricketMatch.players.set(player.playerId, {
            playerId: player.playerId,
            displayName: player.displayName,
            team,
            runs: this.cricketMatch.players.get(player.playerId)?.runs || 0,
            balls: this.cricketMatch.players.get(player.playerId)?.balls || 0
          });
          this.cricketMatch.lastPlayText = `${player.displayName} joined Team ${team === 'SAFFRON' ? 'Saffron' : 'Teal'}!`;
          this.broadcast({ type: 'cricket_state', cricket: this.serializeCricketMatch() });
        } else if (action === 'start_match') {
          if (this.cricketMatch.players.size === 0) {
            this.cricketMatch.players.set(player.playerId, {
              playerId: player.playerId,
              displayName: player.displayName,
              team: 'SAFFRON',
              runs: 0,
              balls: 0
            });
          }
          this.cricketMatch.status = 'ACTIVE';
          this.cricketMatch.winnerTeam = null;
          for (const p of this.cricketMatch.players.values()) {
            p.runs = 0;
            p.balls = 0;
          }
          this.cricketMatch.lastPlayText = `Match started by ${player.displayName}! 6 balls per player.`;
          this.broadcast({ type: 'cricket_state', cricket: this.serializeCricketMatch() });
        } else if (action === 'play_shot') {
          if (this.cricketMatch.status !== 'ACTIVE') return;
          const entry = this.cricketMatch.players.get(player.playerId);
          if (!entry || entry.balls >= 6) return;
          const requestedRuns = Number(msg.runs ?? -1);
          const allowedRuns = [0, 1, 2, 3, 4, 6];
          const shotRuns = allowedRuns.includes(requestedRuns)
            ? requestedRuns
            : [1, 2, 4, 6][Math.floor(Math.random() * 4)];
          entry.runs += shotRuns;
          entry.balls += 1;
          this.cricketMatch.lastPlayText = `${player.displayName} (${entry.team}) scored ${shotRuns} run${shotRuns === 1 ? '' : 's'}!`;

          const allDone = Array.from(this.cricketMatch.players.values()).every((p) => p.balls >= 6);
          if (allDone) {
            this.cricketMatch.status = 'FINISHED';
            const snap = this.serializeCricketMatch();
            this.cricketMatch.winnerTeam =
              snap.saffronRuns > snap.tealRuns
                ? 'TEAM SAFFRON WINS!'
                : snap.tealRuns > snap.saffronRuns
                  ? 'TEAM TEAL WINS!'
                  : 'SUPER OVER TIE!';
            this.cricketMatch.lastPlayText = `${this.cricketMatch.winnerTeam} (${snap.saffronRuns} vs ${snap.tealRuns})`;
          }
          this.broadcast({ type: 'cricket_state', cricket: this.serializeCricketMatch() });
        } else if (action === 'leave_lobby') {
          this.cricketMatch.players.delete(player.playerId);
          if (this.cricketMatch.players.size === 0) {
            this.cricketMatch = this.createEmptyCricketMatch();
          } else {
            this.cricketMatch.lastPlayText = `${player.displayName} left the cricket pitch.`;
          }
          this.broadcast({ type: 'cricket_state', cricket: this.serializeCricketMatch() });
        } else if (action === 'reset_lobby') {
          this.cricketMatch = this.createEmptyCricketMatch();
          this.broadcast({ type: 'cricket_state', cricket: this.serializeCricketMatch() });
        }
        break;
      }

      case 'chat': {
        if (player.mutedUntilMs > nowMs) {
          this.sendToSocket(ws, {
            type: 'error',
            message: 'You are currently muted by server moderation.'
          });
          return;
        }
        if (!this.allowChat(player.playerId, nowMs)) {
          this.sendToSocket(ws, { type: 'error', message: 'Chat rate limit reached. Please slow down.' });
          return;
        }
        const checked = sanitizeChatText(msg.text, CHAT_MAX_CHARS);
        if (!checked.ok) {
          this.sendToSocket(ws, { type: 'error', message: checked.error });
          return;
        }
        const channel = msg.channel === 'NEARBY' ? 'NEARBY' : 'DISTRICT';
        const packet = {
          type: 'chat_msg',
          id: `${nowMs}-${player.playerId}`,
          channel,
          districtId: this.districtId,
          roomKey: this.roomKey,
          senderId: player.playerId,
          senderName: player.displayName,
          text: checked.text,
          ts: nowMs
        };

        if (channel === 'NEARBY') {
          for (const sock of this.getActiveSockets()) {
            const sAtt = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
            const target = sAtt ? this.players.get(sAtt.playerId) : null;
            if (target && Math.hypot(target.x - player.x, target.z - player.z) <= NEARBY_CHAT_RADIUS) {
              this.sendToSocket(sock, packet);
            }
          }
        } else {
          this.broadcast(packet);
        }
        break;
      }

      case 'veh_enter': {
        const vehicleId = String(msg.vehicleId || '').slice(0, 64);
        if (!vehicleId) return;
        const vType = String(msg.vehicleType || 'CAR').slice(0, 24);
        const color = Number(msg.color || 0xFFFF9F1C);
        const x = Number(msg.x ?? player.x);
        const z = Number(msg.z ?? player.z);
        const rotY = Number(msg.rotY ?? player.rotY);

        let veh = this.vehicles.get(vehicleId);
        if (!veh) {
          veh = {
            vehicleId,
            type: vType,
            color,
            driverId: player.playerId,
            driverName: player.displayName,
            passengerIds: [],
            x,
            y: 0,
            z,
            rotY,
            speed: 0
          };
          this.vehicles.set(vehicleId, veh);
          player.vehId = vehicleId;
          this.sendToSocket(ws, { type: 'veh_lock_result', ok: true, vehicleId, seat: 'DRIVER' });
          this.broadcast({ type: 'veh_update', vehicle: veh });
        } else if (!veh.driverId || veh.driverId === player.playerId) {
          veh.driverId = player.playerId;
          veh.driverName = player.displayName;
          veh.passengerIds = veh.passengerIds.filter((id) => id !== player.playerId);
          player.vehId = vehicleId;
          this.sendToSocket(ws, { type: 'veh_lock_result', ok: true, vehicleId, seat: 'DRIVER' });
          this.broadcast({ type: 'veh_update', vehicle: veh });
        } else if (supportsPassenger(veh.type) && veh.passengerIds.length < 2) {
          if (!veh.passengerIds.includes(player.playerId)) {
            veh.passengerIds.push(player.playerId);
          }
          player.vehId = vehicleId;
          this.sendToSocket(ws, {
            type: 'veh_lock_result',
            ok: true,
            vehicleId,
            seat: 'PASSENGER',
            driverName: veh.driverName
          });
          this.broadcast({ type: 'veh_update', vehicle: veh });
        } else {
          this.sendToSocket(ws, {
            type: 'veh_lock_result',
            ok: false,
            vehicleId,
            seat: 'DENIED',
            reason: `Driver seat occupied by ${veh.driverName || veh.driverId}`
          });
        }
        break;
      }

      case 'veh_exit': {
        const vehicleId = String(msg.vehicleId || player.vehId || '');
        this.releasePlayerFromVehicle(player.playerId, vehicleId);
        break;
      }

      case 'veh_state': {
        const vehicleId = String(msg.vehicleId || '');
        const veh = this.vehicles.get(vehicleId);
        if (!veh || veh.driverId !== player.playerId) {
          return;
        }
        const x = Number(msg.x);
        const y = Number(msg.y ?? 0);
        const z = Number(msg.z);
        const check = validateWorldMovement({ x: veh.x, z: veh.z, lastMoveMs: veh.lastMoveMs || 0 }, x, y, z, nowMs);
        if (!check.ok) return;
        veh.x = x;
        veh.y = y;
        veh.z = z;
        veh.rotY = Number(msg.rotY ?? veh.rotY);
        veh.speed = Number(msg.speed ?? 0);
        veh.lastMoveMs = nowMs;
        if (msg.color != null) veh.color = Number(msg.color);
        this.broadcast({ type: 'veh_update', vehicle: veh }, player.playerId);
        break;
      }

      case 'veh_horn': {
        this.broadcast({
          type: 'veh_horn_event',
          playerId: player.playerId,
          vehicleId: String(msg.vehicleId || ''),
          x: player.x,
          z: player.z
        });
        break;
      }

      case 'activity_invite': {
        const targetId = String(msg.targetPlayerId || '');
        const activity = String(msg.activity || 'Cricket').slice(0, 32);
        this.sendToPlayer(targetId, {
          type: 'activity_invite',
          fromPlayerId: player.playerId,
          fromName: player.displayName,
          districtId: this.districtId,
          roomKey: this.roomKey,
          activity,
          x: player.x,
          z: player.z
        });
        break;
      }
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
    const pid = att.playerId;
    this.players.delete(pid);
    this.releasePlayerFromVehicle(pid, att.vehId);
    this.releasePlayerSeat(pid, true);
    if (this.cricketMatch.players.delete(pid)) {
      if (this.cricketMatch.players.size === 0) {
        this.cricketMatch = this.createEmptyCricketMatch();
      } else {
        this.broadcast({ type: 'cricket_state', cricket: this.serializeCricketMatch() });
      }
    }
    if (this.players.size === 0) {
      // Empty room cleanup in DO memory
      this.vehicles.clear();
      this.seats.clear();
      this.chatBuckets.clear();
      this.cricketMatch = this.createEmptyCricketMatch();
    } else {
      this.broadcast({ type: 'player_leave', playerId: pid, districtId: this.districtId, roomKey: this.roomKey });
    }
    this.syncCountToGlobalHub();
  }

  releasePlayerSeat(playerId, shouldBroadcast = true) {
    let removed = false;
    for (const [sid, seat] of this.seats.entries()) {
      if (seat.playerId === playerId) {
        this.seats.delete(sid);
        removed = true;
      }
    }
    if (removed && shouldBroadcast) {
      this.broadcast({ type: 'seat_update', seats: Array.from(this.seats.values()) });
    }
  }

  releasePlayerFromVehicle(playerId, preferredVehId = null) {
    const p = this.players.get(playerId);
    if (p) p.vehId = null;
    for (const [vid, veh] of this.vehicles.entries()) {
      if (preferredVehId && vid !== preferredVehId) continue;
      let changed = false;
      if (veh.driverId === playerId) {
        veh.driverId = null;
        veh.driverName = null;
        veh.speed = 0;
        changed = true;
      }
      const nextPax = veh.passengerIds.filter((id) => id !== playerId);
      if (nextPax.length !== veh.passengerIds.length) {
        veh.passengerIds = nextPax;
        changed = true;
      }
      if (changed) {
        if (!veh.driverId && veh.passengerIds.length === 0) {
          this.vehicles.delete(vid);
          this.broadcast({ type: 'veh_removed', vehicleId: vid });
        } else {
          this.broadcast({ type: 'veh_update', vehicle: veh });
        }
      }
    }
  }

  async handleInternalControl(body) {
    if (body.action === 'kick_or_ban') {
      const targetId = body.targetPlayerId;
      for (const sock of this.getActiveSockets()) {
        const att = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
        if (att && att.playerId === targetId) {
          this.sendToSocket(sock, {
            type: 'system_notice',
            severity: 'CRITICAL',
            message: body.reason || 'Disconnected by server moderation.'
          });
          try {
            sock.close(4003, body.reason || 'Moderation action');
          } catch {}
        }
      }
      this.players.delete(targetId);
      this.releasePlayerFromVehicle(targetId);
      this.releasePlayerSeat(targetId, true);
      this.broadcast({ type: 'player_leave', playerId: targetId, districtId: this.districtId, roomKey: this.roomKey });
      await this.syncCountToGlobalHub();
      return Response.json({ ok: true });
    }

    if (body.action === 'mute_update') {
      const targetId = body.targetPlayerId;
      const p = this.players.get(targetId);
      if (p) {
        p.mutedUntilMs = Number(body.mutedUntilMs || 0);
      }
      this.sendToPlayer(targetId, {
        type: 'system_notice',
        severity: 'WARN',
        message: p && p.mutedUntilMs > Date.now() ? 'You have been muted by server moderation.' : 'Your mute has been lifted.'
      });
      return Response.json({ ok: true });
    }

    if (body.action === 'maintenance_kick') {
      for (const sock of this.getActiveSockets()) {
        this.sendToSocket(sock, {
          type: 'system_notice',
          severity: 'MAINTENANCE',
          message: body.message || 'Server entering maintenance mode.'
        });
        try {
          sock.close(1012, 'Maintenance mode');
        } catch {}
      }
      this.players.clear();
      this.vehicles.clear();
      await this.syncCountToGlobalHub();
      return Response.json({ ok: true });
    }

    return Response.json({ ok: false }, { status: 400 });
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

  publicPlayerView(p) {
    return {
      playerId: p.playerId,
      displayName: p.displayName,
      accountType: p.accountType || 'GUEST',
      districtId: p.districtId,
      x: p.x,
      y: p.y,
      z: p.z,
      rotY: p.rotY,
      speed: p.speed,
      anim: p.anim,
      vehId: p.vehId,
      avatar: p.avatar
    };
  }

  getActiveSockets() {
    if (typeof this.ctx.getWebSockets === 'function') {
      return this.ctx.getWebSockets();
    }
    return [];
  }

  sendToSocket(ws, obj) {
    try {
      ws.send(JSON.stringify(obj));
    } catch {}
  }

  sendToPlayer(playerId, obj) {
    for (const sock of this.getActiveSockets()) {
      const att = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
      if (att && att.playerId === playerId) {
        this.sendToSocket(sock, obj);
      }
    }
  }

  broadcast(obj, excludePlayerId = null) {
    const payload = JSON.stringify(obj);
    for (const sock of this.getActiveSockets()) {
      const att = typeof sock.deserializeAttachment === 'function' ? sock.deserializeAttachment() : null;
      if (excludePlayerId && att && att.playerId === excludePlayerId) continue;
      try {
        sock.send(payload);
      } catch {}
    }
  }

  async syncCountToGlobalHub() {
    try {
      if (!this.env?.GLOBAL_HUB) return;
      const stub = this.env.GLOBAL_HUB.get(this.env.GLOBAL_HUB.idFromName('global_v1'));
      await stub.fetch('https://global-hub/internal/room-update', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          roomKey: this.roomKey,
          instanceId: this.instanceId,
          districtId: this.districtId,
          roomNumber: this.roomNumber,
          capacity: this.capacity,
          count: this.players.size
        })
      });
    } catch {}
  }
}
