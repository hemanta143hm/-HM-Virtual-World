package com.example.multiplayer

import com.example.BuildConfig
import com.example.data.db.AvatarConfigEntity
import com.example.model.AnimState
import com.example.model.DistrictId
import com.example.model.VehicleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

sealed class ApiOutcome<out T> {
    data class Ok<T>(val data: T) : ApiOutcome<T>()
    data class Err(val message: String, val code: Int = 0) : ApiOutcome<Nothing>()
}

class CloudflareMultiplayerClient(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : WorldAuthorityGateway {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.OFFLINE)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _latencyMs = MutableStateFlow(0)
    val latencyMs: StateFlow<Int> = _latencyMs.asStateFlow()

    private val _activeRoomKey = MutableStateFlow("")
    val activeRoomKey: StateFlow<String> = _activeRoomKey.asStateFlow()

    private val _connectedRoomsCount = MutableStateFlow(0)
    val connectedRoomsCount: StateFlow<Int> = _connectedRoomsCount.asStateFlow()

    private val _remotePlayers = MutableStateFlow<Map<String, RemotePlayerState>>(emptyMap())
    val remotePlayers: StateFlow<Map<String, RemotePlayerState>> = _remotePlayers.asStateFlow()

    private val _remoteVehicles = MutableStateFlow<Map<String, RemoteVehicleState>>(emptyMap())
    val remoteVehicles: StateFlow<Map<String, RemoteVehicleState>> = _remoteVehicles.asStateFlow()

    private val _districtCounts = MutableStateFlow<Map<DistrictId, Int>>(emptyMap())
    val districtCounts: StateFlow<Map<DistrictId, Int>> = _districtCounts.asStateFlow()

    private val _totalOnlineCount = MutableStateFlow(0)
    val totalOnlineCount: StateFlow<Int> = _totalOnlineCount.asStateFlow()

    private val _onlineDirectory = MutableStateFlow<List<OnlineDirectoryPlayer>>(emptyList())
    val onlineDirectory: StateFlow<List<OnlineDirectoryPlayer>> = _onlineDirectory.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessagePacket>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessagePacket>> = _chatMessages.asStateFlow()

    private val _announcements = MutableStateFlow<List<WorldAnnouncement>>(emptyList())
    val announcements: StateFlow<List<WorldAnnouncement>> = _announcements.asStateFlow()

    private val _serverEvents = MutableStateFlow<List<ServerEventDef>>(emptyList())
    val serverEvents: StateFlow<List<ServerEventDef>> = _serverEvents.asStateFlow()

    private val _remoteConfig = MutableStateFlow(RemoteWorldConfig())
    val remoteConfig: StateFlow<RemoteWorldConfig> = _remoteConfig.asStateFlow()

    private val _incomingInvite = MutableStateFlow<ActivityInvitePacket?>(null)
    val incomingInvite: StateFlow<ActivityInvitePacket?> = _incomingInvite.asStateFlow()

    private val _uiAlerts = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val uiAlerts: SharedFlow<String> = _uiAlerts.asSharedFlow()

    private val _vehicleLockResult = MutableSharedFlow<Triple<Boolean, String, String>>(extraBufferCapacity = 8)
    val vehicleLockResult: SharedFlow<Triple<Boolean, String, String>> = _vehicleLockResult.asSharedFlow()

    private val _seatOccupancies = MutableStateFlow<Map<String, SeatOccupancy>>(emptyMap())
    val seatOccupancies: StateFlow<Map<String, SeatOccupancy>> = _seatOccupancies.asStateFlow()

    private val _seatLockResult = MutableSharedFlow<SeatLockOutcome>(extraBufferCapacity = 8)
    val seatLockResult: SharedFlow<SeatLockOutcome> = _seatLockResult.asSharedFlow()

    private val _multiplayerCricketState = MutableStateFlow(MultiplayerCricketState())
    val multiplayerCricketState: StateFlow<MultiplayerCricketState> = _multiplayerCricketState.asStateFlow()

    val clockSync = com.example.game.ServerClockSync()

    @Volatile
    private var baseUrl: String = BuildConfig.PRODUCTION_API_URL

    @Volatile
    private var identity: GuestIdentity = GuestIdentity()

    @Volatile
    private var currentDistrict: DistrictId = DistrictId.RESIDENTIAL

    @Volatile
    private var currentRoomKey: String = ""

    @Volatile
    private var blockedIds: Set<String> = emptySet()

    @Volatile
    private var shouldStayConnected: Boolean = false

    private var globalSocket: WebSocket? = null
    private var districtSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var pingJob: Job? = null
    private var reconnectAttempt = 0

    private var lastSentX = Float.NaN
    private var lastSentY = Float.NaN
    private var lastSentZ = Float.NaN
    private var lastSentRot = Float.NaN
    private var lastSentAnim: AnimState? = null
    private var lastSentTimeMs = 0L

    override val isConnectedOnline: Boolean
        get() = _connectionStatus.value == ConnectionStatus.ONLINE

    fun updateBlockedPlayers(blocked: Set<String>) {
        blockedIds = blocked
        if (blocked.isNotEmpty()) {
            _chatMessages.value = _chatMessages.value.filterNot { blocked.contains(it.senderId) }
        }
    }

    fun dismissInvite() {
        _incomingInvite.value = null
    }

    fun configureServerUrl(url: String) {
        baseUrl = url.trim().trimEnd('/').ifBlank { BuildConfig.PRODUCTION_API_URL }
    }

    private fun resolveUrl(overrideUrl: String? = null): String {
        val chosen = overrideUrl?.trim()?.trimEnd('/')?.ifBlank { null } ?: baseUrl.ifBlank { BuildConfig.PRODUCTION_API_URL }
        baseUrl = chosen
        return chosen
    }

    suspend fun fetchWorldTime(serverUrlOverride: String? = null): ApiOutcome<Long> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val reqStart = System.currentTimeMillis()
            val req = Request.Builder().url("$cleanUrl/api/world/time").get().build()
            client.newCall(req).execute().use { resp ->
                val rtt = (System.currentTimeMillis() - reqStart).coerceIn(0L, 4000L)
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) {
                    return@withContext ApiOutcome.Err(j.optString("error", "Time sync error (${resp.code})"), resp.code)
                }
                val serverMs = j.optLong("serverTimeMs", 0L)
                if (serverMs > 0L) {
                    clockSync.syncFromServer(serverMs, rtt)
                    ApiOutcome.Ok(serverMs)
                } else {
                    ApiOutcome.Err("Invalid serverTimeMs")
                }
            }
        }.getOrElse { ApiOutcome.Err(it.message ?: "World time unreachable") }
    }

    suspend fun enterGuest(
        displayName: String,
        avatar: AvatarConfigEntity,
        existingToken: String? = null,
        existingRefreshToken: String? = null,
        preferredRoomKey: String? = null,
        serverUrlOverride: String? = null
    ): ApiOutcome<AuthEntryResponse> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val payload = JSONObject().apply {
                put("displayName", displayName.trim())
                put("avatar", avatarToJson(avatar))
                if (!existingToken.isNullOrBlank()) put("existingToken", existingToken)
                if (!existingRefreshToken.isNullOrBlank()) put("existingRefreshToken", existingRefreshToken)
                if (!preferredRoomKey.isNullOrBlank()) put("preferredRoomKey", preferredRoomKey)
            }
            val req = Request.Builder()
                .url("$cleanUrl/api/guest/enter")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                parseAuthResponse(resp)
            }
        }.getOrElse { ex ->
            ApiOutcome.Err("Cannot reach HM World server: ${ex.message ?: "Check internet connection"}")
        }
    }

    suspend fun registerPermanentAccount(
        displayName: String,
        email: String,
        password: String,
        confirmPassword: String,
        avatar: AvatarConfigEntity,
        serverUrlOverride: String? = null
    ): ApiOutcome<AuthEntryResponse> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val payload = JSONObject().apply {
                put("displayName", displayName.trim())
                put("email", email.trim())
                put("password", password)
                put("confirmPassword", confirmPassword)
                put("avatar", avatarToJson(avatar))
            }
            val req = Request.Builder()
                .url("$cleanUrl/api/auth/register")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                parseAuthResponse(resp)
            }
        }.getOrElse { ex ->
            ApiOutcome.Err("Registration unreachable: ${ex.message ?: "Offline"}")
        }
    }

    suspend fun loginPermanentAccount(
        email: String,
        password: String,
        preferredRoomKey: String? = null,
        serverUrlOverride: String? = null
    ): ApiOutcome<AuthEntryResponse> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val payload = JSONObject().apply {
                put("email", email.trim())
                put("password", password)
                if (!preferredRoomKey.isNullOrBlank()) put("preferredRoomKey", preferredRoomKey)
            }
            val req = Request.Builder()
                .url("$cleanUrl/api/auth/login")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                parseAuthResponse(resp)
            }
        }.getOrElse { ex ->
            ApiOutcome.Err("Login unreachable: ${ex.message ?: "Offline"}")
        }
    }

    suspend fun upgradeGuestAccount(
        accessToken: String,
        displayName: String,
        email: String,
        password: String,
        confirmPassword: String,
        serverUrlOverride: String? = null
    ): ApiOutcome<AuthEntryResponse> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val payload = JSONObject().apply {
                put("displayName", displayName.trim())
                put("email", email.trim())
                put("password", password)
                put("confirmPassword", confirmPassword)
            }
            val req = Request.Builder()
                .url("$cleanUrl/api/auth/upgrade-guest")
                .header("Authorization", "Bearer $accessToken")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                parseAuthResponse(resp)
            }
        }.getOrElse { ex ->
            ApiOutcome.Err("Upgrade unreachable: ${ex.message ?: "Offline"}")
        }
    }

    suspend fun forgotPassword(
        email: String,
        serverUrlOverride: String? = null
    ): ApiOutcome<String> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val payload = JSONObject().apply { put("email", email.trim()) }
            val req = Request.Builder()
                .url("$cleanUrl/api/auth/forgot-password")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) {
                    return@withContext ApiOutcome.Err(json.optString("error", "Recovery unavailable (${resp.code})"), resp.code)
                }
                ApiOutcome.Ok(json.optString("message", "Password reset instructions dispatched if email exists."))
            }
        }.getOrElse { ApiOutcome.Err("Cannot reach server for password reset.") }
    }

    suspend fun refreshSessionToken(
        refreshToken: String,
        serverUrlOverride: String? = null
    ): ApiOutcome<GuestIdentity> = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            val payload = JSONObject().apply { put("refreshToken", refreshToken) }
            val req = Request.Builder()
                .url("$cleanUrl/api/auth/refresh")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) {
                    return@withContext ApiOutcome.Err(json.optString("error", "Session expired"), resp.code)
                }
                val newId = identity.copy(
                    playerId = json.getString("playerId"),
                    displayName = json.getString("displayName"),
                    accountType = if (json.optString("accountType") == "PERMANENT") AccountType.PERMANENT else AccountType.GUEST,
                    sessionToken = json.getString("accessToken"),
                    refreshToken = json.getString("refreshToken"),
                    expiresAtMs = json.optLong("expiresAtMs", 0L)
                )
                identity = newId
                ApiOutcome.Ok(newId)
            }
        }.getOrElse { ApiOutcome.Err("Token refresh unreachable") }
    }

    suspend fun fetchFullPlayerState(accessToken: String, serverUrlOverride: String? = null): ApiOutcome<ServerPlayerSnapshot> =
        withContext(Dispatchers.IO) {
            val cleanUrl = resolveUrl(serverUrlOverride)
            runCatching {
                val req = Request.Builder()
                    .url("$cleanUrl/api/player/state")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                    if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "State fetch error"), resp.code)
                    ApiOutcome.Ok(parsePlayerSnapshot(j))
                }
            }.getOrElse { ApiOutcome.Err(it.message ?: "Network error") }
        }

    suspend fun logoutSession(accessToken: String, serverUrlOverride: String? = null) = withContext(Dispatchers.IO) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        runCatching {
            if (accessToken.isNotBlank()) {
                val req = Request.Builder()
                    .url("$cleanUrl/api/auth/logout")
                    .header("Authorization", "Bearer $accessToken")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().close()
            }
        }
        identity = GuestIdentity()
        currentRoomKey = ""
        _activeRoomKey.value = ""
        disconnect("Logged out")
    }

    // --- SERVER-AUTHORITATIVE PROGRESSION SYNC ---
    suspend fun syncAvatarToServer(avatar: AvatarConfigEntity): ApiOutcome<Unit> = withContext(Dispatchers.IO) {
        if (!identity.isAuthenticated) return@withContext ApiOutcome.Err("Offline")
        runCatching {
            val payload = JSONObject().apply { put("avatar", avatarToJson(avatar)) }
            val req = Request.Builder()
                .url("$baseUrl/api/player/sync-avatar")
                .header("Authorization", "Bearer ${identity.sessionToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err("Sync avatar failed (${resp.code})", resp.code)
                ApiOutcome.Ok(Unit)
            }
        }.getOrElse { ApiOutcome.Err("Offline") }
    }

    suspend fun syncShopBuyServer(itemId: String): ApiOutcome<Int> = withContext(Dispatchers.IO) {
        if (!identity.isAuthenticated) return@withContext ApiOutcome.Err("Offline")
        runCatching {
            val payload = JSONObject().apply { put("itemId", itemId) }
            val req = Request.Builder()
                .url("$baseUrl/api/gameplay/shop/buy")
                .header("Authorization", "Bearer ${identity.sessionToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Purchase failed"), resp.code)
                ApiOutcome.Ok(j.optInt("coins", 0))
            }
        }.getOrElse { ApiOutcome.Err("Offline") }
    }

    suspend fun syncVehicleBuyServer(vehicleId: String): ApiOutcome<Int> = withContext(Dispatchers.IO) {
        if (!identity.isAuthenticated) return@withContext ApiOutcome.Err("Offline")
        runCatching {
            val payload = JSONObject().apply { put("vehicleId", vehicleId) }
            val req = Request.Builder()
                .url("$baseUrl/api/gameplay/vehicle/buy")
                .header("Authorization", "Bearer ${identity.sessionToken}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Vehicle purchase failed"), resp.code)
                ApiOutcome.Ok(j.optInt("coins", 0))
            }
        }.getOrElse { ApiOutcome.Err("Offline") }
    }

    suspend fun syncMissionCompleteServer(missionId: String, elapsedSec: Float): ApiOutcome<ServerProgressionResult> =
        withContext(Dispatchers.IO) {
            if (!identity.isAuthenticated) return@withContext ApiOutcome.Err("Offline")
            runCatching {
                val payload = JSONObject().apply {
                    put("missionId", missionId)
                    put("elapsedSeconds", elapsedSec.toDouble())
                }
                val req = Request.Builder()
                    .url("$baseUrl/api/gameplay/mission/complete")
                    .header("Authorization", "Bearer ${identity.sessionToken}")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                    if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Mission sync failed"), resp.code)
                    ApiOutcome.Ok(
                        ServerProgressionResult(
                            level = j.optInt("level", 1),
                            xp = j.optInt("xp", 0),
                            coins = j.optInt("coins", 500),
                            health = j.optInt("health", 100),
                            maxHealth = j.optInt("maxHealth", 100),
                            rewardCoins = j.optInt("rewardCoins", 0),
                            rewardXp = j.optInt("rewardXp", 0)
                        )
                    )
                }
            }.getOrElse { ApiOutcome.Err("Offline") }
        }

    suspend fun syncDailyRewardServer(): ApiOutcome<ServerProgressionResult> = withContext(Dispatchers.IO) {
        if (!identity.isAuthenticated) return@withContext ApiOutcome.Err("Offline")
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/api/gameplay/daily-reward")
                .header("Authorization", "Bearer ${identity.sessionToken}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Daily reward error"), resp.code)
                ApiOutcome.Ok(
                    ServerProgressionResult(
                        level = j.optInt("level", 1),
                        xp = j.optInt("xp", 0),
                        coins = j.optInt("coins", 500),
                        health = j.optInt("health", 100),
                        maxHealth = j.optInt("maxHealth", 100),
                        streak = j.optInt("streak", 1),
                        rewardCoins = j.optInt("rewardCoins", 150),
                        rewardXp = j.optInt("rewardXp", 75)
                    )
                )
            }
        }.getOrElse { ApiOutcome.Err("Offline") }
    }

    suspend fun submitPlayerReport(
        targetPlayerId: String,
        reason: String,
        messageExcerpt: String,
        district: DistrictId
    ): ApiOutcome<String> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank() || !identity.isAuthenticated) {
            return@withContext ApiOutcome.Err("Connect online first to submit reports.")
        }
        runCatching {
            val body = JSONObject().apply {
                put("targetPlayerId", targetPlayerId)
                put("reason", reason)
                put("messageExcerpt", messageExcerpt)
                put("districtId", district.name)
                if (currentRoomKey.isNotBlank()) put("roomKey", currentRoomKey)
            }
            val req = Request.Builder()
                .url("$baseUrl/api/report")
                .header("Authorization", "Bearer ${identity.sessionToken}")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(json.optString("error", "Failed (${resp.code})"))
                ApiOutcome.Ok(json.optString("reportId", "Submitted"))
            }
        }.getOrElse { ApiOutcome.Err(it.message ?: "Failed to submit report") }
    }

    fun connectWorldSockets(
        playerIdentity: GuestIdentity,
        district: DistrictId,
        serverUrlOverride: String? = null
    ) {
        val cleanUrl = resolveUrl(serverUrlOverride)
        if (cleanUrl.isBlank() || !playerIdentity.isAuthenticated) {
            _connectionStatus.value = ConnectionStatus.OFFLINE
            return
        }
        identity = playerIdentity
        currentDistrict = district
        if (playerIdentity.assignedRoomKey.isNotBlank() && playerIdentity.assignedDistrict == district) {
            currentRoomKey = playerIdentity.assignedRoomKey
            _activeRoomKey.value = currentRoomKey
        }
        shouldStayConnected = true
        reconnectAttempt = 0
        openSocketsNow()
    }

    fun switchDistrict(newDistrict: DistrictId) {
        if (currentDistrict == newDistrict) return
        currentDistrict = newDistrict
        currentRoomKey = ""
        if (!shouldStayConnected || baseUrl.isBlank() || !identity.isAuthenticated) return

        _remotePlayers.value = emptyMap()
        _remoteVehicles.value = emptyMap()
        globalSocket?.send(JSONObject().apply {
            put("type", "district_change")
            put("districtId", newDistrict.name)
        }.toString())
        reopenDistrictSocketOnly()
    }

    fun disconnect(reason: String = "Offline") {
        shouldStayConnected = false
        reconnectJob?.cancel()
        pingJob?.cancel()
        globalSocket?.close(1000, reason)
        districtSocket?.close(1000, reason)
        globalSocket = null
        districtSocket = null
        clockSync.markOffline()
        _remotePlayers.value = emptyMap()
        _remoteVehicles.value = emptyMap()
        _seatOccupancies.value = emptyMap()
        _multiplayerCricketState.value = MultiplayerCricketState()
        _onlineDirectory.value = emptyList()
        _totalOnlineCount.value = 0
        _connectionStatus.value = ConnectionStatus.OFFLINE
        _statusMessage.value = reason
    }

    private fun openSocketsNow() {
        val wsBase = toWebSocketBase(baseUrl)
        val encodedToken = URLEncoder.encode(identity.sessionToken, "UTF-8")
        _connectionStatus.value = if (reconnectAttempt == 0) ConnectionStatus.CONNECTING else ConnectionStatus.RECONNECTING

        globalSocket?.close(1000, "Reconnect")
        val roomParam = if (currentRoomKey.isNotBlank()) "&roomKey=${URLEncoder.encode(currentRoomKey, "UTF-8")}" else ""
        val gReq = Request.Builder().url("$wsBase/ws/global?token=$encodedToken$roomParam").build()
        globalSocket = client.newWebSocket(gReq, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempt = 0
                startPingLoop()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                parseGlobalFrame(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handleSocketLoss(t.message ?: "Global connection lost", response?.code)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code == 4003) {
                    shouldStayConnected = false
                    _connectionStatus.value = ConnectionStatus.OFFLINE
                    _statusMessage.value = reason.ifBlank { "Banned by moderation" }
                    _uiAlerts.tryEmit(_statusMessage.value ?: "Banned")
                } else if (shouldStayConnected && code != 1000) {
                    handleSocketLoss(reason, code)
                }
            }
        })

        reopenDistrictSocketOnly()
    }

    private fun reopenDistrictSocketOnly() {
        val wsBase = toWebSocketBase(baseUrl)
        val encodedToken = URLEncoder.encode(identity.sessionToken, "UTF-8")
        val roomParam = if (currentRoomKey.isNotBlank()) "&roomKey=${URLEncoder.encode(currentRoomKey, "UTF-8")}" else ""
        districtSocket?.close(1000, "District switch")
        val dReq = Request.Builder().url("$wsBase/ws/district/${currentDistrict.name}?token=$encodedToken$roomParam").build()
        districtSocket = client.newWebSocket(dReq, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connectionStatus.value = ConnectionStatus.ONLINE
                _statusMessage.value = "Connected • ${currentDistrict.displayName}"
                reconnectAttempt = 0
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                parseDistrictFrame(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handleSocketLoss(t.message ?: "District room dropped", response?.code)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code == 1012) {
                    _connectionStatus.value = ConnectionStatus.MAINTENANCE
                    _statusMessage.value = "Server in maintenance mode"
                    shouldStayConnected = false
                } else if (shouldStayConnected && code != 1000 && code != 4003) {
                    handleSocketLoss(reason, code)
                }
            }
        })
    }

    private fun handleSocketLoss(reason: String, httpCode: Int?) {
        if (!shouldStayConnected) return
        if (httpCode == 503) {
            _connectionStatus.value = ConnectionStatus.MAINTENANCE
            _statusMessage.value = "Server in maintenance mode"
            return
        }
        _connectionStatus.value = ConnectionStatus.RECONNECTING
        _statusMessage.value = "Reconnecting... ($reason)"
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            reconnectAttempt++
            // If rejected with 401 and we have a refresh token, attempt automatic silent rotation
            if (httpCode == 401 && identity.refreshToken.isNotBlank()) {
                when (val ref = refreshSessionToken(identity.refreshToken)) {
                    is ApiOutcome.Ok -> identity = ref.data
                    is ApiOutcome.Err -> {
                        shouldStayConnected = false
                        _connectionStatus.value = ConnectionStatus.OFFLINE
                        _statusMessage.value = "Session expired — please log in again"
                        return@launch
                    }
                }
            }
            val backoffMs = (1500L * reconnectAttempt).coerceAtMost(15_000L)
            delay(backoffMs)
            if (shouldStayConnected) openSocketsNow()
        }
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (shouldStayConnected) {
                val ts = System.currentTimeMillis()
                districtSocket?.send(JSONObject().apply {
                    put("type", "ping")
                    put("ts", ts)
                }.toString())
                delay(5_000L)
            }
        }
    }

    override fun publishPlayerState(state: PlayerNetState) {
        if (!isConnectedOnline) return
        val now = System.currentTimeMillis()
        val moved = lastSentX.isNaN() ||
            abs(state.x - lastSentX) > 0.08f ||
            abs(state.y - lastSentY) > 0.05f ||
            abs(state.z - lastSentZ) > 0.08f ||
            abs(state.rotY - lastSentRot) > 0.06f ||
            state.animState != lastSentAnim
        if (!moved && now - lastSentTimeMs < 3500L) return
        if (moved && now - lastSentTimeMs < 85L) return

        lastSentX = state.x
        lastSentY = state.y
        lastSentZ = state.z
        lastSentRot = state.rotY
        lastSentAnim = state.animState
        lastSentTimeMs = now

        val msg = JSONObject().apply {
            put("type", "player_state")
            put("x", state.x.toDouble())
            put("y", state.y.toDouble())
            put("z", state.z.toDouble())
            put("rotY", state.rotY.toDouble())
            put("speed", state.speed.toDouble())
            put("anim", state.animState.name)
            put("avatar", avatarToJson(state.avatar))
        }
        districtSocket?.send(msg.toString())
    }

    override fun publishVehicleState(state: VehicleNetState) {
        if (!isConnectedOnline) return
        val msg = JSONObject().apply {
            put("type", "veh_state")
            put("vehicleId", state.vehicleId)
            put("vehicleType", state.type.name)
            put("color", state.primaryColor)
            put("x", state.x.toDouble())
            put("y", state.y.toDouble())
            put("z", state.z.toDouble())
            put("rotY", state.rotY.toDouble())
            put("speed", state.speed.toDouble())
        }
        districtSocket?.send(msg.toString())
    }

    override fun dispatchWorldEvent(event: WorldEventPacket) {
        if (!isConnectedOnline) return
        when (event) {
            is WorldEventPacket.EmoteBroadcast -> {
                districtSocket?.send(JSONObject().apply {
                    put("type", "emote")
                    put("anim", event.emote.name)
                }.toString())
            }
            is WorldEventPacket.VehicleHorn -> {
                districtSocket?.send(JSONObject().apply {
                    put("type", "veh_horn")
                    put("vehicleId", event.vehicleId)
                    put("x", event.x.toDouble())
                    put("z", event.z.toDouble())
                }.toString())
            }
            is WorldEventPacket.MissionCompleted -> Unit
        }
    }

    fun requestVehicleEnter(vehicleId: String, type: VehicleType, color: Long, x: Float, z: Float, rotY: Float) {
        if (!isConnectedOnline) return
        districtSocket?.send(JSONObject().apply {
            put("type", "veh_enter")
            put("vehicleId", vehicleId)
            put("vehicleType", type.name)
            put("color", color)
            put("x", x.toDouble())
            put("z", z.toDouble())
            put("rotY", rotY.toDouble())
        }.toString())
    }

    fun notifyVehicleExit(vehicleId: String) {
        if (!isConnectedOnline) return
        districtSocket?.send(JSONObject().apply {
            put("type", "veh_exit")
            put("vehicleId", vehicleId)
        }.toString())
    }

    fun sendActivityInvite(targetPlayerId: String, activity: String) {
        if (!isConnectedOnline) return
        districtSocket?.send(JSONObject().apply {
            put("type", "activity_invite")
            put("targetPlayerId", targetPlayerId)
            put("activity", activity)
        }.toString())
    }

    fun requestSeatOccupy(seatId: String, x: Float, y: Float, z: Float, rotY: Float) {
        if (!isConnectedOnline) return
        districtSocket?.send(JSONObject().apply {
            put("type", "seat_occupy")
            put("seatId", seatId)
            put("x", x.toDouble())
            put("y", y.toDouble())
            put("z", z.toDouble())
            put("rotY", rotY.toDouble())
        }.toString())
    }

    fun releaseSeat() {
        if (!isConnectedOnline) return
        districtSocket?.send(JSONObject().apply {
            put("type", "seat_release")
        }.toString())
    }

    fun sendCricketAction(action: String, team: String? = null, runs: Int? = null) {
        if (!isConnectedOnline) return
        districtSocket?.send(JSONObject().apply {
            put("type", "cricket_lobby_action")
            put("action", action)
            if (team != null) put("team", team)
            if (runs != null) put("runs", runs)
        }.toString())
    }

    fun sendChatMessage(channel: ChatChannel, text: String, targetPlayerId: String? = null) {
        if (!isConnectedOnline) {
            _uiAlerts.tryEmit("You are currently offline.")
            return
        }
        val clean = text.trim()
        if (clean.isEmpty()) return
        when (channel) {
            ChatChannel.GLOBAL, ChatChannel.PRIVATE -> {
                val payload = JSONObject().apply {
                    put("type", "chat")
                    put("channel", channel.name)
                    put("text", clean)
                    if (channel == ChatChannel.PRIVATE && !targetPlayerId.isNullOrBlank()) {
                        put("targetPlayerId", targetPlayerId.trim())
                    }
                }
                globalSocket?.send(payload.toString())
            }
            ChatChannel.DISTRICT, ChatChannel.NEARBY -> {
                val payload = JSONObject().apply {
                    put("type", "chat")
                    put("channel", channel.name)
                    put("text", clean)
                }
                districtSocket?.send(payload.toString())
            }
        }
    }

    override fun remotePlayersSnapshot(): List<PlayerNetState> {
        if (!isConnectedOnline) return emptyList()
        return _remotePlayers.value.values.map { rp ->
            PlayerNetState(
                playerId = rp.playerId,
                displayName = rp.displayName,
                district = rp.district,
                x = rp.x,
                y = rp.y,
                z = rp.z,
                rotY = rp.rotY,
                animState = rp.animState,
                speed = rp.speed,
                activeVehicleId = rp.activeVehicleId,
                avatar = rp.avatar
            )
        }
    }

    // --- OWNER ADMIN REST CALLS (Never stores owner password or token in DataStore) ---
    suspend fun fetchOwnerStatus(serverUrl: String): ApiOutcome<OwnerStatusInfo> = withContext(Dispatchers.IO) {
        val clean = resolveUrl(serverUrl)
        runCatching {
            val req = Request.Builder().url("$clean/api/owner/status").get().build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Status error"))
                ApiOutcome.Ok(
                    OwnerStatusInfo(
                        configured = j.optBoolean("configured", false),
                        canClaimFirstRun = j.optBoolean("canClaimFirstRun", false),
                        totpEnabled = j.optBoolean("totpEnabled", false)
                    )
                )
            }
        }.getOrElse { ApiOutcome.Err(it.message ?: "Server unreachable") }
    }

    suspend fun ownerLoginOrClaim(
        serverUrl: String,
        password: String,
        totpCode: String,
        isClaim: Boolean
    ): ApiOutcome<String> = withContext(Dispatchers.IO) {
        val clean = resolveUrl(serverUrl)
        val endpoint = if (isClaim) "/api/owner/claim" else "/api/owner/login"
        runCatching {
            val body = JSONObject().apply {
                put("password", password)
                if (totpCode.isNotBlank()) put("totpCode", totpCode.trim())
            }
            val req = Request.Builder()
                .url("$clean$endpoint")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Login failed"))
                ApiOutcome.Ok(j.getString("ownerToken"))
            }
        }.getOrElse { ApiOutcome.Err(it.message ?: "Network error") }
    }

    suspend fun fetchOwnerDashboard(serverUrl: String, ownerToken: String): ApiOutcome<OwnerDashboardData> =
        withContext(Dispatchers.IO) {
            val clean = resolveUrl(serverUrl)
            runCatching {
                val req = Request.Builder()
                    .url("$clean/api/owner/dashboard")
                    .header("Authorization", "Bearer $ownerToken")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                    if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Auth expired"), resp.code)
                    val counts = parseDistrictCountsJson(j.optJSONObject("districtCounts"))
                    val cfg = j.optJSONObject("config")?.let { parseConfigJson(it) } ?: RemoteWorldConfig()
                    val reports = buildList {
                        val arr = j.optJSONArray("reports") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val r = arr.getJSONObject(i)
                            add(
                                OwnerReportItem(
                                    reportId = r.getString("report_id"),
                                    reporterId = r.getString("reporter_id"),
                                    targetPlayerId = r.getString("target_player_id"),
                                    reason = r.getString("reason"),
                                    messageExcerpt = r.optString("message_excerpt", ""),
                                    status = r.optString("status", "OPEN"),
                                    createdAtMs = r.optLong("created_at_ms", 0L)
                                )
                            )
                        }
                    }
                    val players = parseOwnerPlayerList(j.optJSONArray("recentPlayers"))
                    val audits = buildList {
                        val arr = j.optJSONArray("auditLogs") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val a = arr.getJSONObject(i)
                            add(
                                OwnerAuditItem(
                                    id = a.getString("id"),
                                    action = a.getString("action"),
                                    targetId = a.optString("target_id", "").ifBlank { null },
                                    createdAtMs = a.optLong("created_at_ms", 0L)
                                )
                            )
                        }
                    }
                    val rooms = buildList {
                        val arr = j.optJSONArray("rooms") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val rm = arr.getJSONObject(i)
                            add(
                                RoomSummaryItem(
                                    roomKey = rm.optString("roomKey", ""),
                                    instanceId = rm.optString("instanceId", "city-1"),
                                    districtId = rm.optString("districtId", "RESIDENTIAL"),
                                    roomNumber = rm.optInt("roomNumber", 1),
                                    count = rm.optInt("count", 0),
                                    capacity = rm.optInt("capacity", 20)
                                )
                            )
                        }
                    }
                    val regJson = j.optJSONObject("registrationStats")
                    val regStats = RegistrationStatsInfo(
                        permanentAccounts = regJson?.optInt("permanentAccounts", 0) ?: 0,
                        guestAccounts = regJson?.optInt("guestAccounts", 0) ?: 0,
                        convertedGuests = regJson?.optInt("convertedGuests", 0) ?: 0
                    )
                    val errors = buildList {
                        val arr = j.optJSONArray("recentErrors") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val er = arr.getJSONObject(i)
                            add(
                                BackendErrorItem(
                                    id = er.optString("id", ""),
                                    route = er.optString("route", ""),
                                    errorMessage = er.optString("error_message", ""),
                                    createdAtMs = er.optLong("created_at_ms", 0L)
                                )
                            )
                        }
                    }
                    ApiOutcome.Ok(
                        OwnerDashboardData(
                            totalOnline = j.optInt("totalOnline", 0),
                            connectedRoomCount = j.optInt("connectedRoomCount", rooms.size),
                            rooms = rooms,
                            registrationStats = regStats,
                            d1Reachable = j.optJSONObject("serverHealth")?.optBoolean("d1Reachable", true) ?: true,
                            districtCounts = counts,
                            config = cfg,
                            reports = reports,
                            recentPlayers = players,
                            auditLogs = audits,
                            recentErrors = errors
                        )
                    )
                }
            }.getOrElse { ApiOutcome.Err(it.message ?: "Failed to load dashboard") }
        }

    suspend fun searchOwnerPlayers(serverUrl: String, ownerToken: String, query: String): ApiOutcome<List<OwnerPlayerRecord>> =
        withContext(Dispatchers.IO) {
            val clean = resolveUrl(serverUrl)
            runCatching {
                val enc = URLEncoder.encode(query.trim(), "UTF-8")
                val req = Request.Builder()
                    .url("$clean/api/owner/players?q=$enc")
                    .header("Authorization", "Bearer $ownerToken")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                    if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Search failed"), resp.code)
                    ApiOutcome.Ok(parseOwnerPlayerList(j.optJSONArray("players")))
                }
            }.getOrElse { ApiOutcome.Err(it.message ?: "Search network error") }
        }

    suspend fun inspectOwnerPlayer(serverUrl: String, ownerToken: String, playerId: String): ApiOutcome<OwnerPlayerInspection> =
        withContext(Dispatchers.IO) {
            val clean = resolveUrl(serverUrl)
            runCatching {
                val enc = URLEncoder.encode(playerId.trim(), "UTF-8")
                val req = Request.Builder()
                    .url("$clean/api/owner/players/$enc")
                    .header("Authorization", "Bearer $ownerToken")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                    if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Player not found"), resp.code)
                    val p = j.getJSONObject("profile")
                    ApiOutcome.Ok(
                        OwnerPlayerInspection(
                            playerId = p.getString("player_id"),
                            displayName = p.getString("display_name"),
                            accountType = p.optString("account_type", "GUEST"),
                            email = j.optString("email", "").ifBlank { null },
                            level = p.optInt("level", 1),
                            xp = p.optInt("xp", 0),
                            coins = p.optInt("coins", 500),
                            activeDistrict = p.optString("active_district", "RESIDENTIAL"),
                            vehiclesOwnedCount = (j.optJSONArray("vehicles") ?: JSONArray()).length(),
                            inventoryCount = (j.optJSONArray("inventory") ?: JSONArray()).length(),
                            missionsCount = (j.optJSONArray("missions") ?: JSONArray()).length(),
                            isBanned = p.optInt("is_banned", 0) == 1,
                            banReason = p.optString("ban_reason", "").ifBlank { null },
                            mutedUntilMs = p.optLong("muted_until_ms", 0L)
                        )
                    )
                }
            }.getOrElse { ApiOutcome.Err(it.message ?: "Inspect network error") }
        }

    suspend fun ownerPostAction(
        serverUrl: String,
        ownerToken: String,
        path: String,
        payload: JSONObject
    ): ApiOutcome<JSONObject> = withContext(Dispatchers.IO) {
        val clean = resolveUrl(serverUrl)
        runCatching {
            val req = Request.Builder()
                .url("$clean$path")
                .header("Authorization", "Bearer $ownerToken")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                if (!resp.isSuccessful) return@withContext ApiOutcome.Err(j.optString("error", "Action failed"), resp.code)
                ApiOutcome.Ok(j)
            }
        }.getOrElse { ApiOutcome.Err(it.message ?: "Network error") }
    }

    // --- PUBLIC PARSERS FOR WEBSOCKET FRAMES & AUTH RESPONSES ---
    fun parseAuthResponse(resp: Response): ApiOutcome<AuthEntryResponse> {
        val text = resp.body?.string().orEmpty()
        val json = JSONObject(text.ifBlank { "{}" })
        if (!resp.isSuccessful) {
            if (resp.code == 503 && json.optBoolean("maintenanceMode", false)) {
                _connectionStatus.value = ConnectionStatus.MAINTENANCE
            }
            return ApiOutcome.Err(json.optString("error", "Server error (${resp.code})"), resp.code)
        }
        val roomObj = json.optJSONObject("assignedRoom")
        val roomKey = roomObj?.optString("roomKey", "").orEmpty()
        val distStr = roomObj?.optString("districtId", "")
            ?: json.optJSONObject("profile")?.optString("active_district", "RESIDENTIAL")
            ?: "RESIDENTIAL"
        val district = DistrictId.entries.firstOrNull { it.name == distStr } ?: DistrictId.RESIDENTIAL
        val acct = if (json.optString("accountType") == "PERMANENT") AccountType.PERMANENT else AccountType.GUEST

        val newId = GuestIdentity(
            playerId = json.getString("playerId"),
            displayName = json.getString("displayName"),
            accountType = acct,
            email = json.optString("email", "").ifBlank { null },
            sessionToken = json.optString("accessToken").ifBlank { json.optString("sessionToken") },
            refreshToken = json.optString("refreshToken", ""),
            expiresAtMs = json.optLong("expiresAtMs", 0L),
            assignedRoomKey = roomKey,
            assignedDistrict = district,
            mutedUntilMs = json.optLong("mutedUntilMs", 0L)
        )
        identity = newId
        currentRoomKey = roomKey
        _activeRoomKey.value = roomKey
        val serverTimeMs = json.optLong("serverTimeMs", 0L)
        if (serverTimeMs > 0L) clockSync.syncFromServer(serverTimeMs, 0L)
        json.optJSONObject("config")?.let { _remoteConfig.value = parseConfigJson(it) }
        json.optJSONArray("announcements")?.let { _announcements.value = parseAnnouncementsArray(it) }
        json.optJSONArray("events")?.let { _serverEvents.value = parseEventsArray(it) }
        val snapshot = parsePlayerSnapshot(json)
        return ApiOutcome.Ok(AuthEntryResponse(newId, snapshot))
    }

    fun parsePlayerSnapshot(j: JSONObject): ServerPlayerSnapshot {
        val prof = j.optJSONObject("profile") ?: JSONObject()
        val stats = j.optJSONObject("statistics") ?: JSONObject()
        val rw = j.optJSONObject("rewards") ?: JSONObject()
        val avObj = j.optJSONObject("avatar")
        val acct = if (prof.optString("account_type", j.optString("accountType")) == "PERMANENT") {
            AccountType.PERMANENT
        } else {
            AccountType.GUEST
        }
        val distName = prof.optString("active_district", "RESIDENTIAL")
        val district = DistrictId.entries.firstOrNull { it.name == distName } ?: DistrictId.RESIDENTIAL

        val invList = buildList {
            val arr = j.optJSONArray("inventory") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val it = arr.getJSONObject(i)
                add(
                    ServerInventorySync(
                        itemId = it.getString("item_id"),
                        quantity = it.optInt("quantity", 1),
                        isEquipped = it.optInt("is_equipped", 0) == 1
                    )
                )
            }
        }
        val vehList = buildList {
            val arr = j.optJSONArray("vehicles") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val v = arr.getJSONObject(i)
                add(
                    ServerVehicleSync(
                        vehicleId = v.getString("vehicle_id"),
                        primaryColor = v.optLong("primary_color", 0xFF16A34A),
                        engineLevel = v.optInt("engine_level", 1),
                        armorLevel = v.optInt("armor_level", 1),
                        isOwned = v.optInt("is_owned", 1) == 1
                    )
                )
            }
        }
        val missList = buildList {
            val arr = j.optJSONArray("missions") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                add(
                    ServerMissionSync(
                        missionId = m.getString("mission_id"),
                        status = m.optString("status", "COMPLETED"),
                        currentStep = m.optInt("current_step", 1),
                        progressCount = m.optInt("progress_count", 1),
                        completedCount = m.optInt("completed_count", 1),
                        bestTimeSeconds = if (m.isNull("best_time_seconds")) null else m.optDouble("best_time_seconds", 30.0).toFloat()
                    )
                )
            }
        }
        val avatar = if (avObj != null) {
            AvatarConfigEntity(
                gender = avObj.optString("gender", "MALE"),
                skinToneIndex = avObj.optInt("skin_tone_index", avObj.optInt("skinToneIndex", 2)),
                hairStyleIndex = avObj.optInt("hair_style_index", avObj.optInt("hairStyleIndex", 1)),
                hairColorHex = avObj.optLong("hair_color_hex", avObj.optLong("hairColorHex", 0xFF1E1B18)),
                outfitId = avObj.optString("outfit_id", avObj.optString("outfitId", "outfit_kurta_saffron")),
                outfitPrimaryColor = avObj.optLong("outfit_primary_color", avObj.optLong("outfitPrimaryColor", 0xFFFF9F1C)),
                outfitSecondaryColor = avObj.optLong("outfit_secondary_color", avObj.optLong("outfitSecondaryColor", 0xFF1E293B)),
                shoeStyleIndex = avObj.optInt("shoe_style_index", avObj.optInt("shoeStyleIndex", 0)),
                accessoryId = avObj.optString("accessory_id", avObj.optString("accessoryId", "acc_none")),
                bodyType = avObj.optString("body_type", avObj.optString("bodyType", "ATHLETIC")),
                facialExpression = avObj.optString("facial_expression", avObj.optString("facialExpression", "HAPPY")),
                faceStyleIndex = avObj.optInt("face_style_index", avObj.optInt("faceStyleIndex", 0)).coerceIn(0, 3),
                eyeColorHex = avObj.optLong("eye_color_hex", avObj.optLong("eyeColorHex", 0xFF2E1E16))
            )
        } else {
            AvatarConfigEntity()
        }

        return ServerPlayerSnapshot(
            displayName = prof.optString("display_name", j.optString("displayName", "Citizen")),
            accountType = acct,
            email = j.optString("email", "").ifBlank { null },
            level = prof.optInt("level", 1),
            xp = prof.optInt("xp", 0),
            coins = prof.optInt("coins", 500),
            health = prof.optInt("health", 100),
            maxHealth = prof.optInt("max_health", 100),
            activeDistrict = district,
            totalMissionsCompleted = stats.optInt("total_missions_completed", 0),
            totalDeliveries = stats.optInt("total_deliveries", 0),
            totalKnockouts = stats.optInt("total_knockouts", 0),
            duelsWon = stats.optInt("duels_won", 0),
            distanceDrivenMeters = stats.optDouble("distance_driven_meters", 0.0).toFloat(),
            cricketHighScore = stats.optInt("cricket_high_score", 0),
            footballHighScore = stats.optInt("football_high_score", 0),
            parkourBestSec = if (stats.isNull("parkour_best_sec")) null else stats.optDouble("parkour_best_sec", 0.0).toFloat(),
            lastDailyEpochDay = rw.optLong("last_daily_epoch_day", -1L),
            dailyStreak = rw.optInt("daily_streak", 0),
            avatar = avatar,
            inventory = invList,
            vehicles = vehList,
            missions = missList
        )
    }

    private fun parseOwnerPlayerList(arr: JSONArray?): List<OwnerPlayerRecord> = buildList {
        val list = arr ?: JSONArray()
        for (i in 0 until list.length()) {
            val p = list.getJSONObject(i)
            add(
                OwnerPlayerRecord(
                    playerId = p.getString("player_id"),
                    displayName = p.getString("display_name"),
                    accountType = p.optString("account_type", "GUEST"),
                    level = p.optInt("level", 1),
                    coins = p.optInt("coins", 500),
                    isBanned = p.optInt("is_banned", 0) == 1,
                    banReason = p.optString("ban_reason", "").ifBlank { null },
                    mutedUntilMs = p.optLong("muted_until_ms", 0L)
                )
            )
        }
    }

    fun parseDistrictFrame(rawJson: String) {
        val j = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        when (j.optString("type")) {
            "pong" -> {
                val sent = j.optLong("ts", 0L)
                val rtt = if (sent > 0L) (System.currentTimeMillis() - sent).coerceIn(1L, 9999L) else 0L
                if (sent > 0L) {
                    _latencyMs.value = rtt.toInt()
                }
                val serverMs = j.optLong("serverMs", 0L)
                if (serverMs > 0L) {
                    clockSync.syncFromServer(serverMs, rtt)
                }
            }
            "room_snapshot" -> {
                val rk = j.optString("roomKey", "")
                if (rk.isNotBlank()) {
                    currentRoomKey = rk
                    _activeRoomKey.value = rk
                }
                val serverMs = j.optLong("serverMs", 0L)
                if (serverMs > 0L) {
                    clockSync.syncFromServer(serverMs, _latencyMs.value.toLong())
                }
                val map = LinkedHashMap<String, RemotePlayerState>()
                val arr = j.optJSONArray("players") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val rp = parseRemotePlayer(arr.getJSONObject(i))
                    if (rp.playerId != identity.playerId) map[rp.playerId] = rp
                }
                _remotePlayers.value = map

                val vMap = LinkedHashMap<String, RemoteVehicleState>()
                val vArr = j.optJSONArray("vehicles") ?: JSONArray()
                for (i in 0 until vArr.length()) {
                    val rv = parseRemoteVehicle(vArr.getJSONObject(i))
                    vMap[rv.vehicleId] = rv
                }
                _remoteVehicles.value = vMap

                _seatOccupancies.value = parseSeatsArray(j.optJSONArray("seats"))
                j.optJSONObject("cricket")?.let { _multiplayerCricketState.value = parseCricketJson(it) }
            }
            "player_join", "player_update" -> {
                val pObj = j.optJSONObject("player") ?: return
                val rp = parseRemotePlayer(pObj)
                if (rp.playerId == identity.playerId) return
                _remotePlayers.value = _remotePlayers.value + (rp.playerId to rp)
            }
            "player_leave" -> {
                val pid = j.optString("playerId")
                _remotePlayers.value = _remotePlayers.value - pid
                _seatOccupancies.value = _seatOccupancies.value.filterValues { it.playerId != pid }
            }
            "emote_event" -> {
                val pid = j.optString("playerId")
                val anim = AnimState.entries.firstOrNull { it.name == j.optString("anim") } ?: AnimState.WAVE
                val existing = _remotePlayers.value[pid] ?: return
                _remotePlayers.value = _remotePlayers.value + (pid to existing.copy(animState = anim))
            }
            "seat_lock_result" -> {
                val ok = j.optBoolean("ok", false)
                val seatId = j.optString("seatId", "")
                val outcome = SeatLockOutcome(
                    ok = ok,
                    seatId = seatId,
                    x = j.optDouble("x", 0.0).toFloat(),
                    y = j.optDouble("y", 0.0).toFloat(),
                    z = j.optDouble("z", 0.0).toFloat(),
                    rotY = j.optDouble("rotY", 0.0).toFloat(),
                    reason = j.optString("reason", "").ifBlank { null }
                )
                _seatLockResult.tryEmit(outcome)
                if (!ok && outcome.reason != null) {
                    _uiAlerts.tryEmit(outcome.reason)
                }
            }
            "seat_update" -> {
                _seatOccupancies.value = parseSeatsArray(j.optJSONArray("seats"))
            }
            "cricket_state" -> {
                j.optJSONObject("cricket")?.let { _multiplayerCricketState.value = parseCricketJson(it) }
            }
            "veh_lock_result" -> {
                val ok = j.optBoolean("ok", false)
                val vid = j.optString("vehicleId", "")
                val seat = j.optString("seat", "")
                _vehicleLockResult.tryEmit(Triple(ok, vid, seat))
                if (!ok) {
                    _uiAlerts.tryEmit(j.optString("reason", "Vehicle seat unavailable"))
                }
            }
            "veh_update" -> {
                val vObj = j.optJSONObject("vehicle") ?: return
                val rv = parseRemoteVehicle(vObj)
                _remoteVehicles.value = _remoteVehicles.value + (rv.vehicleId to rv)
            }
            "veh_removed" -> {
                val vid = j.optString("vehicleId")
                _remoteVehicles.value = _remoteVehicles.value - vid
            }
            "veh_horn_event" -> {
                val pid = j.optString("playerId")
                if (pid != identity.playerId) _uiAlerts.tryEmit("Nearby player honked!")
            }
            "chat_msg" -> appendChatPacket(j)
            "activity_invite" -> {
                val fromId = j.optString("fromPlayerId")
                if (blockedIds.contains(fromId)) return
                val dist = DistrictId.entries.firstOrNull { it.name == j.optString("districtId") } ?: currentDistrict
                _incomingInvite.value = ActivityInvitePacket(
                    fromPlayerId = fromId,
                    fromName = j.optString("fromName", "Player"),
                    district = dist,
                    activity = j.optString("activity", "Race"),
                    x = j.optDouble("x", 0.0).toFloat(),
                    z = j.optDouble("z", 0.0).toFloat()
                )
            }
            "anticheat_correct" -> {
                _uiAlerts.tryEmit("Position synced with server (${j.optString("reason")})")
            }
            "error" -> _uiAlerts.tryEmit(j.optString("message", "Server message"))
            "system_notice" -> _uiAlerts.tryEmit(j.optString("message", "Server notice"))
        }
    }

    fun parseGlobalFrame(rawJson: String) {
        val j = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        when (j.optString("type")) {
            "pong" -> {
                val serverMs = j.optLong("serverMs", 0L)
                if (serverMs > 0L) clockSync.syncFromServer(serverMs, _latencyMs.value.toLong())
            }
            "global_hello", "district_counts" -> {
                val serverMs = j.optLong("serverMs", 0L)
                if (serverMs > 0L) clockSync.syncFromServer(serverMs, 0L)
                _totalOnlineCount.value = j.optInt("totalOnline", 0)
                _connectedRoomsCount.value = j.optInt("connectedRooms", 0)
                val counts = parseDistrictCountsJson(j.optJSONObject("counts"))
                if (counts.isNotEmpty()) _districtCounts.value = counts
                j.optJSONArray("onlinePlayers")?.let { arr ->
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            add(
                                OnlineDirectoryPlayer(
                                    playerId = o.getString("playerId"),
                                    displayName = o.getString("displayName"),
                                    district = DistrictId.entries.firstOrNull { it.name == o.optString("districtId") }
                                        ?: DistrictId.CITY_CENTRE
                                )
                            )
                        }
                    }
                    _onlineDirectory.value = list
                }
            }
            "chat_msg" -> appendChatPacket(j)
            "announcement" -> {
                val a = j.optJSONObject("announcement") ?: return
                val ann = parseAnnouncementJson(a)
                _announcements.value = (listOf(ann) + _announcements.value).distinctBy { it.id }.take(10)
                _uiAlerts.tryEmit("Announcement: ${ann.title}")
            }
            "world_event" -> {
                val e = j.optJSONObject("event") ?: return
                val evt = parseEventJson(e)
                _serverEvents.value = (listOf(evt) + _serverEvents.value).distinctBy { it.eventId }.take(10)
                _uiAlerts.tryEmit("Live Event: ${evt.title} (${evt.district.displayName})")
            }
            "config_updated" -> {
                j.optJSONObject("config")?.let { _remoteConfig.value = parseConfigJson(it) }
                _uiAlerts.tryEmit("World settings updated live by Owner")
            }
            "maintenance" -> {
                _connectionStatus.value = ConnectionStatus.MAINTENANCE
                _uiAlerts.tryEmit(j.optString("message", "Server in maintenance mode"))
            }
            "banned" -> {
                _uiAlerts.tryEmit(j.optString("reason", "Banned from online server"))
                disconnect("Banned")
            }
            "error" -> _uiAlerts.tryEmit(j.optString("message", "Chat error"))
        }
    }

    private fun appendChatPacket(j: JSONObject) {
        val senderId = j.optString("senderId", "")
        if (blockedIds.contains(senderId)) return
        val channel = ChatChannel.entries.firstOrNull { it.name == j.optString("channel") } ?: ChatChannel.GLOBAL
        val packet = ChatMessagePacket(
            id = j.optString("id", "${System.currentTimeMillis()}-$senderId"),
            channel = channel,
            senderId = senderId,
            senderName = j.optString("senderName", "Player"),
            districtId = j.optString("districtId", "").ifBlank { null },
            targetPlayerId = j.optString("targetPlayerId", "").ifBlank { null },
            text = j.optString("text", ""),
            timestampMs = j.optLong("ts", System.currentTimeMillis())
        )
        _chatMessages.value = (_chatMessages.value + packet).takeLast(120)
    }

    private fun parseRemotePlayer(j: JSONObject): RemotePlayerState {
        val dist = DistrictId.entries.firstOrNull { it.name == j.optString("districtId") } ?: currentDistrict
        val anim = AnimState.entries.firstOrNull { it.name == j.optString("anim") } ?: AnimState.IDLE
        val av = j.optJSONObject("avatar")?.let { jsonToAvatar(it) } ?: AvatarConfigEntity()
        return RemotePlayerState(
            playerId = j.getString("playerId"),
            displayName = j.optString("displayName", "Citizen"),
            district = dist,
            x = j.optDouble("x", 0.0).toFloat(),
            y = j.optDouble("y", 0.0).toFloat(),
            z = j.optDouble("z", 0.0).toFloat(),
            rotY = j.optDouble("rotY", 0.0).toFloat(),
            speed = j.optDouble("speed", 0.0).toFloat(),
            animState = anim,
            activeVehicleId = j.optString("vehId", "").ifBlank { null },
            avatar = av
        )
    }

    private fun parseRemoteVehicle(j: JSONObject): RemoteVehicleState {
        val type = VehicleType.entries.firstOrNull { it.name == j.optString("type") } ?: VehicleType.CAR
        val paxArr = j.optJSONArray("passengerIds") ?: JSONArray()
        val pax = buildList {
            for (i in 0 until paxArr.length()) add(paxArr.getString(i))
        }
        return RemoteVehicleState(
            vehicleId = j.getString("vehicleId"),
            type = type,
            primaryColor = j.optLong("color", 0xFFFF9F1C),
            driverId = j.optString("driverId", "").ifBlank { null },
            driverName = j.optString("driverName", "").ifBlank { null },
            passengerIds = pax,
            x = j.optDouble("x", 0.0).toFloat(),
            y = j.optDouble("y", 0.0).toFloat(),
            z = j.optDouble("z", 0.0).toFloat(),
            rotY = j.optDouble("rotY", 0.0).toFloat(),
            speed = j.optDouble("speed", 0.0).toFloat()
        )
    }

    private fun parseSeatsArray(arr: JSONArray?): Map<String, SeatOccupancy> {
        if (arr == null) return emptyMap()
        val map = LinkedHashMap<String, SeatOccupancy>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val seatId = o.optString("seatId", "")
            if (seatId.isBlank()) continue
            map[seatId] = SeatOccupancy(
                seatId = seatId,
                playerId = o.optString("playerId", ""),
                displayName = o.optString("displayName", "Citizen"),
                x = o.optDouble("x", 0.0).toFloat(),
                y = o.optDouble("y", 0.0).toFloat(),
                z = o.optDouble("z", 0.0).toFloat(),
                rotY = o.optDouble("rotY", 0.0).toFloat()
            )
        }
        return map
    }

    private fun parseCricketJson(j: JSONObject): MultiplayerCricketState {
        val arr = j.optJSONArray("players") ?: JSONArray()
        val players = buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                add(
                    CricketPlayerScore(
                        playerId = p.optString("playerId", ""),
                        displayName = p.optString("displayName", "Player"),
                        team = p.optString("team", "SAFFRON"),
                        runs = p.optInt("runs", 0),
                        balls = p.optInt("balls", 0)
                    )
                )
            }
        }
        return MultiplayerCricketState(
            status = j.optString("status", "LOBBY"),
            hostId = j.optString("hostId", "").ifBlank { null },
            players = players,
            saffronRuns = j.optInt("saffronRuns", 0),
            tealRuns = j.optInt("tealRuns", 0),
            winnerTeam = j.optString("winnerTeam", "").ifBlank { null },
            lastPlayText = j.optString("lastPlayText", "Pick a team to begin!")
        )
    }

    private fun parseDistrictCountsJson(obj: JSONObject?): Map<DistrictId, Int> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<DistrictId, Int>()
        for (d in DistrictId.entries) {
            if (obj.has(d.name)) map[d] = obj.optInt(d.name, 0)
        }
        return map
    }

    private fun parseConfigJson(j: JSONObject) = RemoteWorldConfig(
        maintenanceMode = j.optBoolean("maintenanceMode", false),
        motd = j.optString("motd", "Welcome to HM City Online!"),
        weatherMode = j.optString("weatherMode", "AUTO"),
        maxChatChars = j.optInt("maxChatChars", 180)
    )

    private fun parseAnnouncementsArray(arr: JSONArray): List<WorldAnnouncement> = buildList {
        for (i in 0 until arr.length()) add(parseAnnouncementJson(arr.getJSONObject(i)))
    }

    private fun parseAnnouncementJson(j: JSONObject) = WorldAnnouncement(
        id = j.optString("id", "ann"),
        title = j.optString("title", "Announcement"),
        body = j.optString("body", ""),
        createdAtMs = j.optLong("created_at_ms", 0L),
        expiresAtMs = j.optLong("expires_at_ms", 0L)
    )

    private fun parseEventsArray(arr: JSONArray): List<ServerEventDef> = buildList {
        for (i in 0 until arr.length()) add(parseEventJson(arr.getJSONObject(i)))
    }

    private fun parseEventJson(j: JSONObject) = ServerEventDef(
        eventId = j.optString("event_id", "evt"),
        title = j.optString("title", "City Event"),
        description = j.optString("description", ""),
        district = DistrictId.entries.firstOrNull { it.name == j.optString("district_id") } ?: DistrictId.CITY_CENTRE,
        rewardCoins = j.optInt("reward_coins", 150),
        startsAtMs = j.optLong("starts_at_ms", 0L),
        endsAtMs = j.optLong("ends_at_ms", 0L)
    )

    private fun avatarToJson(a: AvatarConfigEntity) = JSONObject().apply {
        put("gender", a.gender)
        put("skinToneIndex", a.skinToneIndex)
        put("hairStyleIndex", a.hairStyleIndex)
        put("hairColorHex", a.hairColorHex)
        put("outfitId", a.outfitId)
        put("outfitPrimaryColor", a.outfitPrimaryColor)
        put("outfitSecondaryColor", a.outfitSecondaryColor)
        put("shoeStyleIndex", a.shoeStyleIndex)
        put("accessoryId", a.accessoryId)
        put("bodyType", a.bodyType)
        put("facialExpression", a.facialExpression)
        put("faceStyleIndex", a.faceStyleIndex)
        put("eyeColorHex", a.eyeColorHex)
    }

    private fun jsonToAvatar(j: JSONObject) = AvatarConfigEntity(
        gender = j.optString("gender", "MALE"),
        skinToneIndex = j.optInt("skinToneIndex", 2),
        hairStyleIndex = j.optInt("hairStyleIndex", 1),
        hairColorHex = j.optLong("hairColorHex", 0xFF1E1B18),
        outfitId = j.optString("outfitId", "outfit_kurta_saffron"),
        outfitPrimaryColor = j.optLong("outfitPrimaryColor", 0xFFFF9F1C),
        outfitSecondaryColor = j.optLong("outfitSecondaryColor", 0xFF1E293B),
        shoeStyleIndex = j.optInt("shoeStyleIndex", 0),
        accessoryId = j.optString("accessoryId", "acc_none"),
        bodyType = j.optString("bodyType", "ATHLETIC"),
        facialExpression = j.optString("facialExpression", "HAPPY"),
        faceStyleIndex = j.optInt("faceStyleIndex", 0).coerceIn(0, 3),
        eyeColorHex = j.optLong("eyeColorHex", 0xFF2E1E16)
    )

    private fun toWebSocketBase(httpUrl: String): String = when {
        httpUrl.startsWith("https://") -> "wss://" + httpUrl.removePrefix("https://")
        httpUrl.startsWith("http://") -> "ws://" + httpUrl.removePrefix("http://")
        else -> "wss://$httpUrl"
    }
}
