package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DistrictId
import com.example.multiplayer.ChatChannel
import com.example.multiplayer.ChatMessagePacket
import com.example.multiplayer.ConnectionStatus
import com.example.ui.theme.CoralCrimson
import com.example.ui.theme.EmeraldHealth
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.IndigoCard
import com.example.ui.theme.IndigoNight
import com.example.ui.theme.SaffronGold
import com.example.ui.theme.TealBazaar
import com.example.viewmodel.GameModal
import com.example.viewmodel.HmWorldViewModel

@Composable
fun MultiplayerChatModal(viewModel: HmWorldViewModel) {
    val status by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val guest by viewModel.guestIdentity.collectAsStateWithLifecycle()
    val messages by viewModel.visibleChatMessages.collectAsStateWithLifecycle()
    val directory by viewModel.onlineDirectory.collectAsStateWithLifecycle()
    val remoteCfg by viewModel.remoteConfig.collectAsStateWithLifecycle()

    var selectedChannel by remember { mutableStateOf(ChatChannel.DISTRICT) }
    var draftText by remember { mutableStateOf("") }
    var dmTargetId by remember { mutableStateOf("") }
    var reportTarget by remember { mutableStateOf<ChatMessagePacket?>(null) }

    val filteredMsgs = remember(messages, selectedChannel, dmTargetId) {
        messages.filter { msg ->
            when (selectedChannel) {
                ChatChannel.GLOBAL -> msg.channel == ChatChannel.GLOBAL
                ChatChannel.DISTRICT -> msg.channel == ChatChannel.DISTRICT
                ChatChannel.NEARBY -> msg.channel == ChatChannel.NEARBY
                ChatChannel.PRIVATE -> msg.channel == ChatChannel.PRIVATE && (
                    dmTargetId.isBlank() ||
                        msg.senderId == dmTargetId.trim() ||
                        msg.targetPlayerId == dmTargetId.trim()
                    )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader(
            title = "Live World Chat",
            subtitle = "${status.label} • ID: ${guest.playerId.ifBlank { "Offline" }}",
            onClose = { viewModel.closeModal() }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChatChannel.entries.forEach { ch ->
                    FilterChip(
                        selected = selectedChannel == ch,
                        onClick = { selectedChannel = ch },
                        label = { Text(ch.label) }
                    )
                }
            }

            if (selectedChannel == ChatChannel.PRIVATE) {
                OutlinedTextField(
                    value = dmTargetId,
                    onValueChange = { if (it.length <= 16) dmTargetId = it },
                    label = { Text("Recipient Player ID (e.g. HM-8X29K)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val otherPlayers = directory.filter { it.playerId != guest.playerId }
                if (otherPlayers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        otherPlayers.take(8).forEach { p ->
                            FilterChip(
                                selected = dmTargetId == p.playerId,
                                onClick = { dmTargetId = p.playerId },
                                label = { Text("${p.displayName} (${p.playerId})") }
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .border(1.dp, IndigoBorder, RoundedCornerShape(12.dp))
                    .background(IndigoNight.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredMsgs.isEmpty()) {
                    item {
                        Text(
                            text = if (status == ConnectionStatus.ONLINE) {
                                "No messages in ${selectedChannel.label} yet. Say Namaste!"
                            } else {
                                "Currently offline. Connect online to chat with real players."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(filteredMsgs, key = { it.id }) { msg ->
                        val isMine = msg.senderId == guest.playerId
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isMine) TealBazaar.copy(alpha = 0.16f) else IndigoCard
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${msg.senderName} (${msg.senderId})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isMine) TealBazaar else SaffronGold
                                    )
                                    if (!isMine && msg.senderId.isNotBlank()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            IconButton(
                                                onClick = { viewModel.toggleLocalMutePlayer(msg.senderId) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = "Mute", tint = Color.Gray, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = { viewModel.toggleLocalBlockPlayer(msg.senderId) },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Filled.Block, contentDescription = "Block", tint = CoralCrimson, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = { reportTarget = msg },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Filled.Flag, contentDescription = "Report", tint = SaffronGold, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                                Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { if (it.length <= remoteCfg.maxChatChars) draftText = it },
                    placeholder = { Text("Message ${selectedChannel.label}...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("chat_message_input")
                )
                Button(
                    onClick = {
                        viewModel.sendChat(selectedChannel, draftText, dmTargetId.ifBlank { null })
                        draftText = ""
                    },
                    enabled = status == ConnectionStatus.ONLINE && draftText.isNotBlank(),
                    modifier = Modifier.height(52.dp).testTag("send_chat_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }

    if (reportTarget != null) {
        val target = reportTarget!!
        var reason by remember { mutableStateOf("Abusive chat / Spam") }
        AlertDialog(
            onDismissRequest = { reportTarget = null },
            title = { Text("Report ${target.senderName}") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.submitPlayerReport(target.senderId, reason, target.text)
                    reportTarget = null
                }) { Text("Submit Report") }
            },
            dismissButton = {
                TextButton(onClick = { reportTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun OnlinePlayersModal(viewModel: HmWorldViewModel) {
    val status by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val guest by viewModel.guestIdentity.collectAsStateWithLifecycle()
    val latency by viewModel.latencyMs.collectAsStateWithLifecycle()
    val roomKey by viewModel.activeRoomKey.collectAsStateWithLifecycle()
    val remotePlayers by viewModel.remotePlayers.collectAsStateWithLifecycle()
    val directory by viewModel.onlineDirectory.collectAsStateWithLifecycle()
    val districtCounts by viewModel.districtCounts.collectAsStateWithLifecycle()
    val announcements by viewModel.announcements.collectAsStateWithLifecycle()
    val serverEvents by viewModel.serverEvents.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader(
            title = "Online Players & Districts",
            subtitle = "${status.label}${if (latency > 0) " • ${latency}ms" else ""}${if (roomKey.isNotBlank()) " • $roomKey" else ""} • ${guest.displayName} (${guest.playerId.ifBlank { "Offline" }})",
            onClose = { viewModel.closeModal() }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (guest.isAuthenticated && guest.isGuest) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = IndigoCard),
                        modifier = Modifier.fillMaxWidth().border(1.dp, TealBazaar.copy(alpha = 0.55f), MaterialTheme.shapes.medium)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Playing as Guest (${guest.playerId})", style = MaterialTheme.typography.titleSmall, color = SaffronGold)
                                Text("Upgrade now to save coins & garage permanently!", style = MaterialTheme.typography.bodySmall, color = Color.White)
                            }
                            Button(
                                onClick = { viewModel.openModal(GameModal.ACCOUNT_UPGRADE) },
                                colors = ButtonDefaults.buttonColors(containerColor = TealBazaar, contentColor = IndigoNight)
                            ) {
                                Icon(Icons.Filled.Upgrade, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Upgrade")
                            }
                        }
                    }
                }
            }
            if (announcements.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SaffronGold.copy(alpha = 0.14f)),
                        modifier = Modifier.fillMaxWidth().border(1.dp, SaffronGold.copy(alpha = 0.5f), MaterialTheme.shapes.medium)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Campaign, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(18.dp))
                                Text(announcements.first().title, style = MaterialTheme.typography.titleMedium, color = SaffronGold)
                            }
                            Text(announcements.first().body, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        }
                    }
                }
            }

            if (serverEvents.isNotEmpty()) {
                item {
                    val evt = serverEvents.first()
                    Card(
                        colors = CardDefaults.cardColors(containerColor = TealBazaar.copy(alpha = 0.14f)),
                        modifier = Modifier.fillMaxWidth().border(1.dp, TealBazaar.copy(alpha = 0.5f), MaterialTheme.shapes.medium)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Celebration, contentDescription = null, tint = TealBazaar, modifier = Modifier.size(18.dp))
                                Text("Live Event: ${evt.title}", style = MaterialTheme.typography.titleMedium, color = TealBazaar)
                            }
                            Text("${evt.description} (${evt.district.displayName})", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        }
                    }
                }
            }

            item {
                Text("Players in Current District (${remotePlayers.size})", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
            }

            if (remotePlayers.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = IndigoCard),
                        modifier = Modifier.fillMaxWidth().testTag("empty_online_players_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Group, contentDescription = null, tint = TealBazaar)
                            Text(
                                text = "No other players are currently online.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                items(remotePlayers.values.toList(), key = { it.playerId }) { rp ->
                    Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("${rp.displayName} (${rp.playerId})", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text("${rp.district.displayName} • ${rp.animState.name}", style = MaterialTheme.typography.bodySmall, color = TealBazaar)
                                }
                                IconButton(onClick = { viewModel.submitPlayerReport(rp.playerId, "Player behavior report") }) {
                                    Icon(Icons.Filled.Flag, contentDescription = "Report Player", tint = CoralCrimson)
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(onClick = { viewModel.invitePlayerToActivity(rp.playerId, "Wave & Meet") }) {
                                    Icon(Icons.Filled.PanTool, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Invite")
                                }
                                OutlinedButton(onClick = { viewModel.invitePlayerToActivity(rp.playerId, "Gully Cricket") }) {
                                    Icon(Icons.Filled.SportsCricket, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cricket")
                                }
                                OutlinedButton(onClick = { viewModel.invitePlayerToActivity(rp.playerId, "Football") }) {
                                    Icon(Icons.Filled.SportsSoccer, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Football")
                                }
                                OutlinedButton(onClick = { viewModel.toggleLocalMutePlayer(rp.playerId) }) {
                                    Text("Mute")
                                }
                                OutlinedButton(onClick = { viewModel.toggleLocalBlockPlayer(rp.playerId) }) {
                                    Text("Block", color = CoralCrimson)
                                }
                            }
                        }
                    }
                }
            }

            if (directory.size > 1) {
                item {
                    Text("City Directory (${directory.size} online)", style = MaterialTheme.typography.titleMedium, color = TealBazaar)
                }
            }

            item {
                Text("12 District Rooms (Live Counts)", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
            }

            items(DistrictId.entries) { d ->
                val count = districtCounts[d] ?: 0
                Surface(
                    color = IndigoCard,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(d.displayName, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        Text(
                            text = "$count online",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (count > 0) EmeraldHealth else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OwnerConsoleModal(viewModel: HmWorldViewModel) {
    val prefs by viewModel.onlinePreferences.collectAsStateWithLifecycle()
    val ownerToken by viewModel.ownerToken.collectAsStateWithLifecycle()
    val ownerStatus by viewModel.ownerStatus.collectAsStateWithLifecycle()
    val dashboard by viewModel.ownerDashboard.collectAsStateWithLifecycle()
    val searchedPlayers by viewModel.ownerSearchPlayers.collectAsStateWithLifecycle()
    val inspectedPlayer by viewModel.inspectedPlayer.collectAsStateWithLifecycle()
    val busy by viewModel.ownerBusy.collectAsStateWithLifecycle()

    var serverUrl by remember(prefs.effectiveServerUrl) { mutableStateOf(prefs.effectiveServerUrl) }
    var showStagingUrlField by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var totpCode by remember { mutableStateOf("") }
    var playerSearchQuery by remember { mutableStateOf("") }

    var annTitle by remember { mutableStateOf("") }
    var annBody by remember { mutableStateOf("") }
    var evtTitle by remember { mutableStateOf("") }
    var evtDesc by remember { mutableStateOf("") }
    var evtDistrict by remember { mutableStateOf(DistrictId.CITY_CENTRE) }
    var motdDraft by remember(dashboard?.config?.motd) { mutableStateOf(dashboard?.config?.motd ?: "") }
    var weatherMode by remember(dashboard?.config?.weatherMode) { mutableStateOf(dashboard?.config?.weatherMode ?: "AUTO") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader(
            title = "Owner Admin Console",
            subtitle = "Production endpoint configured • RAM Bearer session",
            onClose = { viewModel.closeModal() }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (ownerToken == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Endpoint: ${if (prefs.ownerOverrideBaseUrl.isBlank()) "Production" else "Custom Override"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TealBazaar
                    )
                    TextButton(onClick = { showStagingUrlField = !showStagingUrlField }) {
                        Text(if (showStagingUrlField) "Hide Staging URL" else "Custom Staging Endpoint")
                    }
                }
                if (showStagingUrlField) {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Staging Worker URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("owner_server_url_input")
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.checkOwnerServerStatus(serverUrl) },
                    enabled = !busy && serverUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Check Server Auth Mode")
                }

                if (ownerStatus.canClaimFirstRun) {
                    Text(
                        "First-Run Claim available: choose a 10+ character Owner password.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SaffronGold
                    )
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Owner Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("owner_password_input")
                )

                if (ownerStatus.totpEnabled) {
                    OutlinedTextField(
                        value = totpCode,
                        onValueChange = { if (it.length <= 6) totpCode = it },
                        label = { Text("2FA TOTP Code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = {
                        viewModel.ownerAuthenticate(serverUrl, password, totpCode, ownerStatus.canClaimFirstRun)
                        password = ""
                    },
                    enabled = !busy && serverUrl.isNotBlank() && password.length >= 4,
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("owner_login_submit_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = IndigoNight)
                    } else {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (ownerStatus.canClaimFirstRun) "Claim Owner Access" else "Sign In as Owner")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Online: ${dashboard?.totalOnline ?: 0} • Rooms: ${dashboard?.connectedRoomCount ?: 0} • Reports: ${dashboard?.reports?.count { it.status == "OPEN" } ?: 0}",
                        style = MaterialTheme.typography.titleSmall,
                        color = TealBazaar,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.refreshOwnerDashboard(serverUrl) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                }

                // Registration & Server Health Telemetry
                val reg = dashboard?.registrationStats
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Server Telemetry & Registrations", style = MaterialTheme.typography.titleSmall, color = SaffronGold)
                        Text(
                            text = "Registered: ${reg?.permanentAccounts ?: 0} • Guests: ${reg?.guestAccounts ?: 0} • Upgraded: ${reg?.convertedGuests ?: 0}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                        Text(
                            text = "D1 Health: ${if (dashboard?.d1Reachable != false) "Connected" else "Degraded"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (dashboard?.d1Reachable != false) EmeraldHealth else CoralCrimson
                        )
                    }
                }

                // Active Rooms List
                if (!dashboard?.rooms.isNullOrEmpty()) {
                    Text("Connected District Rooms (${dashboard!!.rooms.size})", style = MaterialTheme.typography.titleMedium, color = TealBazaar)
                    dashboard!!.rooms.take(8).forEach { rm ->
                        Surface(color = IndigoCard, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(rm.roomKey, style = MaterialTheme.typography.bodySmall, color = Color.White)
                                Text("${rm.count}/${rm.capacity}", style = MaterialTheme.typography.labelMedium, color = SaffronGold)
                            }
                        }
                    }
                }

                // Maintenance & Remote Config
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val maintOn = dashboard?.config?.maintenanceMode == true
                        Text("Remote Config & Maintenance", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
                        OutlinedTextField(
                            value = motdDraft,
                            onValueChange = { motdDraft = it },
                            label = { Text("World MOTD") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("AUTO", "CLEAR", "RAIN").forEach { mode ->
                                FilterChip(
                                    selected = weatherMode == mode,
                                    onClick = { weatherMode = mode },
                                    label = { Text(mode) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.ownerUpdateConfig(motdDraft, weatherMode) },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Push Config") }
                            OutlinedButton(
                                onClick = { viewModel.ownerToggleMaintenance(!maintOn) },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text(if (maintOn) "Disable Maint." else "Enable Maint.", color = CoralCrimson)
                            }
                        }
                    }
                }

                // Announcements
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Publish World Announcement", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
                        OutlinedTextField(
                            value = annTitle,
                            onValueChange = { annTitle = it },
                            label = { Text("Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = annBody,
                            onValueChange = { annBody = it },
                            label = { Text("Message") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.ownerPublishAnnouncement(annTitle, annBody)
                                annTitle = ""
                                annBody = ""
                            },
                            enabled = annTitle.isNotBlank() && annBody.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Broadcast Announcement") }
                    }
                }

                // Schedule Event
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Launch Live City Event", style = MaterialTheme.typography.titleMedium, color = TealBazaar)
                        OutlinedTextField(
                            value = evtTitle,
                            onValueChange = { evtTitle = it },
                            label = { Text("Event Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = evtDesc,
                            onValueChange = { evtDesc = it },
                            label = { Text("Description") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                DistrictId.CITY_CENTRE,
                                DistrictId.INDIAN_BAZAAR,
                                DistrictId.ENTERTAINMENT,
                                DistrictId.VEHICLE_DISTRICT,
                                DistrictId.RIVERFRONT
                            ).forEach { d ->
                                FilterChip(selected = evtDistrict == d, onClick = { evtDistrict = d }, label = { Text(d.displayName) })
                            }
                        }
                        Button(
                            onClick = {
                                viewModel.ownerScheduleEvent(evtTitle, evtDesc, evtDistrict, 250)
                                evtTitle = ""
                                evtDesc = ""
                            },
                            enabled = evtTitle.isNotBlank() && evtDesc.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Schedule Live Event") }
                    }
                }

                // Players Search & Inspection
                Text("Player Search, Inspector & Moderation", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = playerSearchQuery,
                        onValueChange = { playerSearchQuery = it },
                        label = { Text("Search name, HM-G/HM-P ID, or email") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("owner_player_search_input")
                    )
                    Button(
                        onClick = { viewModel.searchOwnerPlayers(playerSearchQuery) },
                        modifier = Modifier.height(52.dp).testTag("owner_player_search_button")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                }

                inspectedPlayer?.let { insp ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = IndigoCard),
                        modifier = Modifier.fillMaxWidth().border(1.dp, SaffronGold, MaterialTheme.shapes.medium)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Inspect: ${insp.displayName} (${insp.playerId})", fontWeight = FontWeight.Bold, color = SaffronGold)
                                TextButton(onClick = { viewModel.clearInspectedPlayer() }) { Text("Close") }
                            }
                            Text("Type: ${insp.accountType}${if (!insp.email.isNullOrBlank()) " • ${insp.email}" else ""}", style = MaterialTheme.typography.bodySmall, color = TealBazaar)
                            Text("Level ${insp.level} (${insp.xp} XP) • ${insp.coins} Coins • District: ${insp.activeDistrict}", style = MaterialTheme.typography.bodySmall, color = Color.White)
                            Text("Vehicles: ${insp.vehiclesOwnedCount} • Items: ${insp.inventoryCount} • Missions: ${insp.missionsCount}", style = MaterialTheme.typography.bodySmall, color = Color.White)
                        }
                    }
                }

                val playersList = searchedPlayers ?: dashboard?.recentPlayers ?: emptyList()
                playersList.take(15).forEach { p ->
                    Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${p.displayName} (${p.playerId})", fontWeight = FontWeight.SemiBold, color = Color.White)
                                Text(
                                    text = "${p.accountType} • Lvl ${p.level} • ${p.coins}c • " +
                                        if (p.isBanned) "BANNED" else if (p.mutedUntilMs > System.currentTimeMillis()) "MUTED" else "Active",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (p.isBanned) CoralCrimson else TealBazaar
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = { viewModel.inspectOwnerPlayer(p.playerId) }) { Text("Inspect") }
                                val isMuted = p.mutedUntilMs > System.currentTimeMillis()
                                OutlinedButton(onClick = {
                                    viewModel.ownerModeratePlayer(p.playerId, if (isMuted) "unmute" else "mute")
                                }) { Text(if (isMuted) "Unmute" else "Mute") }
                                OutlinedButton(onClick = {
                                    viewModel.ownerModeratePlayer(p.playerId, if (p.isBanned) "unban" else "ban")
                                }) { Text(if (p.isBanned) "Unban" else "Ban", color = CoralCrimson) }
                            }
                        }
                    }
                }

                // Reports
                if (!dashboard?.reports.isNullOrEmpty()) {
                    Text("Abuse Reports", style = MaterialTheme.typography.titleMedium, color = CoralCrimson)
                    dashboard!!.reports.take(10).forEach { r ->
                        Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${r.targetPlayerId} (${r.status})", color = SaffronGold)
                                    Text(r.reason, style = MaterialTheme.typography.bodySmall, color = Color.White)
                                }
                                if (r.status == "OPEN") {
                                    Button(onClick = { viewModel.ownerResolveReport(r.reportId) }) { Text("Resolve") }
                                }
                            }
                        }
                    }
                }

                // Backend Error Log Monitor
                if (!dashboard?.recentErrors.isNullOrEmpty()) {
                    Text("Recent Backend Errors", style = MaterialTheme.typography.titleMedium, color = CoralCrimson)
                    dashboard!!.recentErrors.take(8).forEach { errItem ->
                        Surface(color = IndigoCard, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(errItem.route, style = MaterialTheme.typography.labelSmall, color = SaffronGold)
                                Text(errItem.errorMessage, style = MaterialTheme.typography.bodySmall, color = Color.White)
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { viewModel.ownerLogout() },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Log Out Owner Session", color = CoralCrimson)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
