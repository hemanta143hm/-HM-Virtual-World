// Owner Dashboard Client v3 — holds Bearer token strictly in memory (never persisted in localStorage)
let ownerToken = null;
let canClaimMode = false;
let currentMaintenance = false;

const el = (id) => document.getElementById(id);

function getBaseUrl() {
  return el('workerUrlInput').value.trim().replace(/\/+$/, '');
}

function showBanner(msg) {
  const b = el('statusBanner');
  b.textContent = msg;
  b.classList.remove('hidden');
}

async function apiFetch(path, options = {}) {
  const base = getBaseUrl();
  if (!base) throw new Error('Enter your Cloudflare Worker URL first.');
  const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
  if (ownerToken) {
    headers['Authorization'] = `Bearer ${ownerToken}`;
  }
  const resp = await fetch(`${base}${path}`, { ...options, headers });
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok) {
    throw new Error(data.error || `HTTP ${resp.status}`);
  }
  return data;
}

async function checkServerStatus() {
  try {
    const status = await apiFetch('/api/owner/status', { method: 'GET' });
    canClaimMode = Boolean(status.canClaimFirstRun);
    el('totpFieldWrap').classList.toggle('hidden', !status.totpEnabled);
    if (canClaimMode) {
      el('authTitle').textContent = 'First-Run Owner Setup';
      el('authSubtitle').textContent = 'No Worker Secret configured yet. Claim ownership once with a strong 10+ char password.';
      el('ownerSubmitBtn').textContent = 'Claim Owner Access';
    } else {
      el('authTitle').textContent = 'Owner Sign In';
      el('authSubtitle').textContent = 'Sign in with your configured Owner password.';
      el('ownerSubmitBtn').textContent = 'Sign In as Owner';
    }
    showBanner('Server reachable and verified.');
  } catch (err) {
    showBanner(`Server check failed: ${err.message}`);
  }
}

async function handleAuthSubmit(evt) {
  evt.preventDefault();
  try {
    const password = el('ownerPasswordInput').value;
    const totpCode = el('ownerTotpInput').value.trim();
    const path = canClaimMode ? '/api/owner/claim' : '/api/owner/login';
    const data = await apiFetch(path, {
      method: 'POST',
      body: JSON.stringify({ password, totpCode })
    });
    ownerToken = data.ownerToken;
    el('ownerPasswordInput').value = '';
    el('authCard').classList.add('hidden');
    el('dashboardWrap').classList.remove('hidden');
    showBanner('Owner session authenticated in memory.');
    await loadDashboard();
  } catch (err) {
    showBanner(`Auth failed: ${err.message}`);
  }
}

async function inspectPlayer(playerId) {
  try {
    const data = await apiFetch(`/api/owner/players/${encodeURIComponent(playerId)}`, { method: 'GET' });
    const p = data.profile;
    el('inspectorTitle').textContent = `Inspect: ${p.display_name} (${p.player_id})`;
    const body = el('inspectorBody');
    body.replaceChildren();

    const lines = [
      `Account Type: ${p.account_type || 'GUEST'}${data.email ? ` • Email: ${data.email}` : ''}`,
      `Level ${p.level} • XP ${p.xp} • Coins: ${p.coins} • District: ${p.active_district}`,
      `Vehicles Owned: ${(data.vehicles || []).length} • Inventory Items: ${(data.inventory || []).length}`,
      `Missions Tracked: ${(data.missions || []).length} • Achievements: ${(data.achievements || []).length}`,
      `Status: ${p.is_banned ? `BANNED (${p.ban_reason || ''})` : Number(p.muted_until_ms || 0) > Date.now() ? 'MUTED' : 'ACTIVE'}`
    ];
    for (const line of lines) {
      const div = document.createElement('div');
      div.textContent = line;
      body.appendChild(div);
    }
    el('inspectorCard').classList.remove('hidden');
  } catch (err) {
    showBanner(`Inspect failed: ${err.message}`);
  }
}

function renderPlayers(players) {
  const container = el('playersList');
  container.replaceChildren();
  if (!players || players.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'muted';
    empty.textContent = 'No matching players found.';
    container.appendChild(empty);
    return;
  }
  for (const p of players) {
    const row = document.createElement('div');
    row.className = 'list-item';

    const info = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = `${p.display_name} (${p.player_id})`;
    const meta = document.createElement('div');
    meta.className = 'muted';
    const isMuted = Number(p.muted_until_ms || 0) > Date.now();
    const acct = p.account_type === 'PERMANENT' ? 'Perm' : 'Guest';
    const status = p.is_banned ? `BANNED: ${p.ban_reason || ''}` : isMuted ? 'MUTED' : 'Active';
    meta.textContent = `${acct} • Lvl ${p.level || 1} • ${p.coins || 0}c • ${status}`;
    info.append(title, meta);

    const actions = document.createElement('div');
    actions.className = 'row';

    const inspectBtn = document.createElement('button');
    inspectBtn.type = 'button';
    inspectBtn.textContent = 'Inspect';
    inspectBtn.addEventListener('click', () => inspectPlayer(p.player_id));

    const muteBtn = document.createElement('button');
    muteBtn.type = 'button';
    muteBtn.textContent = isMuted ? 'Unmute' : 'Mute';
    muteBtn.addEventListener('click', () => moderatePlayer(p.player_id, isMuted ? 'unmute' : 'mute'));

    const banBtn = document.createElement('button');
    banBtn.type = 'button';
    banBtn.className = 'danger';
    banBtn.textContent = p.is_banned ? 'Unban' : 'Ban';
    banBtn.addEventListener('click', () => moderatePlayer(p.player_id, p.is_banned ? 'unban' : 'ban'));

    actions.append(inspectBtn, muteBtn, banBtn);
    row.append(info, actions);
    container.appendChild(row);
  }
}

function renderRooms(rooms) {
  const container = el('roomsList');
  container.replaceChildren();
  if (!rooms || rooms.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'muted';
    empty.textContent = 'No active multiplayer rooms running right now.';
    container.appendChild(empty);
    return;
  }
  for (const r of rooms) {
    const row = document.createElement('div');
    row.className = 'list-item';
    const left = document.createElement('strong');
    left.textContent = r.roomKey;
    const right = document.createElement('span');
    right.className = 'muted';
    right.textContent = `${r.count} / ${r.capacity} players`;
    row.append(left, right);
    container.appendChild(row);
  }
}

function renderReports(reports) {
  const container = el('reportsList');
  container.replaceChildren();
  if (!reports || reports.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'muted';
    empty.textContent = 'No abuse reports submitted.';
    container.appendChild(empty);
    return;
  }
  for (const r of reports) {
    const row = document.createElement('div');
    row.className = 'list-item';

    const info = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = `${r.target_player_id} • ${r.status}`;
    const meta = document.createElement('div');
    meta.className = 'muted';
    meta.textContent = `${r.reason}${r.message_excerpt ? ` — "${r.message_excerpt}"` : ''}`;
    info.append(title, meta);

    const resolveBtn = document.createElement('button');
    resolveBtn.type = 'button';
    resolveBtn.textContent = 'Resolve';
    resolveBtn.disabled = r.status !== 'OPEN';
    resolveBtn.addEventListener('click', async () => {
      await apiFetch('/api/owner/reports/resolve', {
        method: 'POST',
        body: JSON.stringify({ reportId: r.report_id, status: 'RESOLVED' })
      });
      await loadDashboard();
    });

    row.append(info, resolveBtn);
    container.appendChild(row);
  }
}

function renderErrors(errors) {
  const container = el('errorsList');
  container.replaceChildren();
  if (!errors || errors.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'muted';
    empty.textContent = 'No recent backend errors logged.';
    container.appendChild(empty);
    return;
  }
  for (const e of errors) {
    const row = document.createElement('div');
    row.className = 'list-item';
    const left = document.createElement('span');
    left.textContent = `${e.route}: ${e.error_message}`;
    const right = document.createElement('span');
    right.className = 'muted';
    right.textContent = new Date(e.created_at_ms).toLocaleTimeString();
    row.append(left, right);
    container.appendChild(row);
  }
}

function renderAudit(logs) {
  const container = el('auditList');
  container.replaceChildren();
  for (const item of logs || []) {
    const row = document.createElement('div');
    row.className = 'list-item';
    const left = document.createElement('span');
    left.textContent = `${item.action} ${item.target_id || ''}`;
    const right = document.createElement('span');
    right.className = 'muted';
    right.textContent = new Date(item.created_at_ms).toLocaleString();
    row.append(left, right);
    container.appendChild(row);
  }
}

async function moderatePlayer(targetPlayerId, action) {
  try {
    await apiFetch('/api/owner/moderate', {
      method: 'POST',
      body: JSON.stringify({ targetPlayerId, action, reason: `Owner ${action}` })
    });
    showBanner(`Applied ${action} to ${targetPlayerId}.`);
    await loadDashboard();
  } catch (err) {
    showBanner(`Moderation error: ${err.message}`);
  }
}

async function loadDashboard() {
  try {
    const data = await apiFetch('/api/owner/dashboard', { method: 'GET' });
    currentMaintenance = Boolean(data.config?.maintenanceMode);
    const stats = data.registrationStats || {};
    el('kpiOnlineCount').textContent = String(data.totalOnline || 0);
    el('kpiConnectedRooms').textContent = String(data.connectedRoomCount || 0);
    el('kpiPermanentCount').textContent = String(stats.permanentAccounts || 0);
    el('kpiGuestCount').textContent = `${stats.guestAccounts || 0} (${stats.convertedGuests || 0})`;
    el('kpiOpenReports').textContent = String((data.reports || []).filter((r) => r.status === 'OPEN').length);
    el('kpiMaintenance').textContent = `${data.serverHealth?.d1Reachable ? 'OK' : 'WARN'} • ${currentMaintenance ? 'ON' : 'OFF'}`;
    el('kpiWeather').textContent = data.config?.weatherMode || 'AUTO';
    el('motdInput').value = data.config?.motd || '';
    el('weatherSelect').value = data.config?.weatherMode || 'AUTO';

    renderPlayers(data.recentPlayers || []);
    renderRooms(data.rooms || []);
    renderReports(data.reports || []);
    renderErrors(data.recentErrors || []);
    renderAudit(data.auditLogs || []);
  } catch (err) {
    showBanner(`Dashboard error: ${err.message}`);
  }
}

el('checkServerBtn').addEventListener('click', checkServerStatus);
el('ownerAuthForm').addEventListener('submit', handleAuthSubmit);
el('refreshDashBtn').addEventListener('click', loadDashboard);
el('closeInspectorBtn').addEventListener('click', () => el('inspectorCard').classList.add('hidden'));

el('playerSearchBtn').addEventListener('click', async () => {
  try {
    const q = el('playerSearchInput').value.trim();
    const res = await apiFetch(`/api/owner/players?q=${encodeURIComponent(q)}`, { method: 'GET' });
    renderPlayers(res.players || []);
  } catch (err) {
    showBanner(`Search error: ${err.message}`);
  }
});

el('publishAnnBtn').addEventListener('click', async () => {
  try {
    await apiFetch('/api/owner/announce', {
      method: 'POST',
      body: JSON.stringify({
        title: el('annTitleInput').value.trim(),
        body: el('annBodyInput').value.trim(),
        ttlMinutes: 120
      })
    });
    el('annTitleInput').value = '';
    el('annBodyInput').value = '';
    showBanner('Announcement published to all districts.');
    await loadDashboard();
  } catch (err) {
    showBanner(err.message);
  }
});

el('saveConfigBtn').addEventListener('click', async () => {
  try {
    await apiFetch('/api/owner/config', {
      method: 'POST',
      body: JSON.stringify({
        motd: el('motdInput').value.trim(),
        weatherMode: el('weatherSelect').value
      })
    });
    showBanner('Remote config saved and pushed.');
    await loadDashboard();
  } catch (err) {
    showBanner(err.message);
  }
});

el('toggleMaintBtn').addEventListener('click', async () => {
  try {
    await apiFetch('/api/owner/maintenance', {
      method: 'POST',
      body: JSON.stringify({ enabled: !currentMaintenance })
    });
    showBanner(`Maintenance mode ${!currentMaintenance ? 'ENABLED' : 'DISABLED'}.`);
    await loadDashboard();
  } catch (err) {
    showBanner(err.message);
  }
});

el('scheduleEvtBtn').addEventListener('click', async () => {
  try {
    await apiFetch('/api/owner/events', {
      method: 'POST',
      body: JSON.stringify({
        title: el('evtTitleInput').value.trim(),
        description: el('evtDescInput').value.trim(),
        districtId: el('evtDistrictSelect').value,
        rewardCoins: Number(el('evtCoinsInput').value || 250),
        durationMinutes: 60
      })
    });
    el('evtTitleInput').value = '';
    el('evtDescInput').value = '';
    showBanner('City event scheduled and broadcast.');
    await loadDashboard();
  } catch (err) {
    showBanner(err.message);
  }
});

el('logoutBtn').addEventListener('click', () => {
  ownerToken = null;
  el('dashboardWrap').classList.add('hidden');
  el('authCard').classList.remove('hidden');
  showBanner('Logged out cleanly.');
});
