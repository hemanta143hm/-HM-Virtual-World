package com.example.multiplayer

import com.example.data.db.AvatarConfigEntity
import com.example.model.AnimState
import com.example.model.DistrictId
import com.example.model.VehicleType

enum class ConnectionStatus(val label: String) {
    OFFLINE("Offline"),
    CONNECTING("Connecting"),
    ONLINE("Online"),
    RECONNECTING("Reconnecting"),
    MAINTENANCE("Maintenance")
}

enum class ChatChannel(val label: String) {
    GLOBAL("Global"),
    DISTRICT("District"),
    NEARBY("Nearby"),
    PRIVATE("Private DM")
}

enum class AccountType(val label: String) {
    GUEST("Guest"),
    PERMANENT("Registered Account")
}

data class GuestIdentity(
    val playerId: String = "",
    val displayName: String = "",
    val accountType: AccountType = AccountType.GUEST,
    val email: String? = null,
    val sessionToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val assignedRoomKey: String = "",
    val assignedDistrict: DistrictId = DistrictId.RESIDENTIAL,
    val mutedUntilMs: Long = 0L
) {
    val isAuthenticated: Boolean
        get() = playerId.isNotBlank() && sessionToken.isNotBlank()
    val isGuest: Boolean
        get() = accountType == AccountType.GUEST
}

data class ServerMissionSync(
    val missionId: String,
    val status: String,
    val currentStep: Int,
    val progressCount: Int,
    val completedCount: Int,
    val bestTimeSeconds: Float?
)

data class ServerVehicleSync(
    val vehicleId: String,
    val primaryColor: Long,
    val engineLevel: Int,
    val armorLevel: Int,
    val isOwned: Boolean
)

data class ServerInventorySync(
    val itemId: String,
    val quantity: Int,
    val isEquipped: Boolean
)

data class ServerPlayerSnapshot(
    val displayName: String,
    val accountType: AccountType,
    val email: String? = null,
    val level: Int = 1,
    val xp: Int = 0,
    val coins: Int = 500,
    val health: Int = 100,
    val maxHealth: Int = 100,
    val activeDistrict: DistrictId = DistrictId.RESIDENTIAL,
    val totalMissionsCompleted: Int = 0,
    val totalDeliveries: Int = 0,
    val totalKnockouts: Int = 0,
    val duelsWon: Int = 0,
    val distanceDrivenMeters: Float = 0f,
    val cricketHighScore: Int = 0,
    val footballHighScore: Int = 0,
    val parkourBestSec: Float? = null,
    val lastDailyEpochDay: Long = -1L,
    val dailyStreak: Int = 0,
    val avatar: AvatarConfigEntity = AvatarConfigEntity(),
    val inventory: List<ServerInventorySync> = emptyList(),
    val vehicles: List<ServerVehicleSync> = emptyList(),
    val missions: List<ServerMissionSync> = emptyList()
)

data class AuthEntryResponse(
    val identity: GuestIdentity,
    val snapshot: ServerPlayerSnapshot
)

data class ServerProgressionResult(
    val level: Int,
    val xp: Int,
    val coins: Int,
    val health: Int,
    val maxHealth: Int,
    val streak: Int = 0,
    val rewardCoins: Int = 0,
    val rewardXp: Int = 0
)

data class RemotePlayerState(
    val playerId: String,
    val displayName: String,
    val district: DistrictId,
    val x: Float,
    val y: Float,
    val z: Float,
    val rotY: Float,
    val speed: Float = 0f,
    val animState: AnimState = AnimState.IDLE,
    val activeVehicleId: String? = null,
    val avatar: AvatarConfigEntity = AvatarConfigEntity(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class RemoteVehicleState(
    val vehicleId: String,
    val type: VehicleType,
    val primaryColor: Long,
    val driverId: String?,
    val driverName: String?,
    val passengerIds: List<String> = emptyList(),
    val x: Float,
    val y: Float,
    val z: Float,
    val rotY: Float,
    val speed: Float
)

data class OnlineDirectoryPlayer(
    val playerId: String,
    val displayName: String,
    val district: DistrictId
)

data class ChatMessagePacket(
    val id: String,
    val channel: ChatChannel,
    val senderId: String,
    val senderName: String,
    val districtId: String? = null,
    val targetPlayerId: String? = null,
    val text: String,
    val timestampMs: Long
)

data class WorldAnnouncement(
    val id: String,
    val title: String,
    val body: String,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

data class ServerEventDef(
    val eventId: String,
    val title: String,
    val description: String,
    val district: DistrictId,
    val rewardCoins: Int,
    val startsAtMs: Long,
    val endsAtMs: Long
)

data class RemoteWorldConfig(
    val maintenanceMode: Boolean = false,
    val motd: String = "Explore HM City offline or connect to live servers.",
    val weatherMode: String = "AUTO",
    val maxChatChars: Int = 180
)

data class ActivityInvitePacket(
    val fromPlayerId: String,
    val fromName: String,
    val district: DistrictId,
    val activity: String,
    val x: Float,
    val z: Float,
    val receivedAtMs: Long = System.currentTimeMillis()
)

data class SeatOccupancy(
    val seatId: String,
    val playerId: String,
    val displayName: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val rotY: Float
)

data class SeatLockOutcome(
    val ok: Boolean,
    val seatId: String,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val rotY: Float = 0f,
    val reason: String? = null
)

data class CricketPlayerScore(
    val playerId: String,
    val displayName: String,
    val team: String,
    val runs: Int,
    val balls: Int
)

data class MultiplayerCricketState(
    val status: String = "LOBBY",
    val hostId: String? = null,
    val players: List<CricketPlayerScore> = emptyList(),
    val saffronRuns: Int = 0,
    val tealRuns: Int = 0,
    val winnerTeam: String? = null,
    val lastPlayText: String = "Pick Team Saffron or Team Teal to start a Bagh Garden match!"
)

data class ActiveSpeechBubble(
    val playerId: String,
    val senderName: String,
    val text: String,
    val expiresAtElapsedMs: Long
)

data class OwnerReportItem(
    val reportId: String,
    val reporterId: String,
    val targetPlayerId: String,
    val reason: String,
    val messageExcerpt: String,
    val status: String,
    val createdAtMs: Long
)

data class OwnerPlayerRecord(
    val playerId: String,
    val displayName: String,
    val accountType: String = "GUEST",
    val level: Int = 1,
    val coins: Int = 500,
    val isBanned: Boolean,
    val banReason: String?,
    val mutedUntilMs: Long
)

data class OwnerPlayerInspection(
    val playerId: String,
    val displayName: String,
    val accountType: String,
    val email: String?,
    val level: Int,
    val xp: Int,
    val coins: Int,
    val activeDistrict: String,
    val vehiclesOwnedCount: Int,
    val inventoryCount: Int,
    val missionsCount: Int,
    val isBanned: Boolean,
    val banReason: String?,
    val mutedUntilMs: Long
)

data class OwnerAuditItem(
    val id: String,
    val action: String,
    val targetId: String?,
    val createdAtMs: Long
)

data class RoomSummaryItem(
    val roomKey: String,
    val instanceId: String,
    val districtId: String,
    val roomNumber: Int,
    val count: Int,
    val capacity: Int
)

data class RegistrationStatsInfo(
    val permanentAccounts: Int = 0,
    val guestAccounts: Int = 0,
    val convertedGuests: Int = 0
)

data class BackendErrorItem(
    val id: String,
    val route: String,
    val errorMessage: String,
    val createdAtMs: Long
)

data class OwnerStatusInfo(
    val configured: Boolean = false,
    val canClaimFirstRun: Boolean = false,
    val totpEnabled: Boolean = false
)

data class OwnerDashboardData(
    val totalOnline: Int = 0,
    val connectedRoomCount: Int = 0,
    val rooms: List<RoomSummaryItem> = emptyList(),
    val registrationStats: RegistrationStatsInfo = RegistrationStatsInfo(),
    val d1Reachable: Boolean = true,
    val districtCounts: Map<DistrictId, Int> = emptyMap(),
    val config: RemoteWorldConfig = RemoteWorldConfig(),
    val reports: List<OwnerReportItem> = emptyList(),
    val recentPlayers: List<OwnerPlayerRecord> = emptyList(),
    val auditLogs: List<OwnerAuditItem> = emptyList(),
    val recentErrors: List<BackendErrorItem> = emptyList()
)

data class PlayerNetState(
    val playerId: String,
    val displayName: String,
    val district: DistrictId,
    val x: Float,
    val y: Float,
    val z: Float,
    val rotY: Float,
    val animState: AnimState,
    val speed: Float = 0f,
    val activeVehicleId: String? = null,
    val avatar: AvatarConfigEntity = AvatarConfigEntity(),
    val sequenceTick: Long = 0L
)

data class VehicleNetState(
    val vehicleId: String,
    val type: VehicleType,
    val ownerPlayerId: String?,
    val primaryColor: Long = 0xFFFF9F1C,
    val x: Float,
    val y: Float,
    val z: Float,
    val rotY: Float,
    val speed: Float,
    val fuel: Float
)

sealed class WorldEventPacket {
    data class MissionCompleted(val playerId: String, val missionId: String, val elapsedSec: Float) : WorldEventPacket()
    data class EmoteBroadcast(val playerId: String, val emote: AnimState, val district: DistrictId) : WorldEventPacket()
    data class VehicleHorn(val playerId: String, val vehicleId: String, val x: Float, val z: Float) : WorldEventPacket()
}

interface WorldAuthorityGateway {
    val isConnectedOnline: Boolean
    fun publishPlayerState(state: PlayerNetState)
    fun publishVehicleState(state: VehicleNetState)
    fun dispatchWorldEvent(event: WorldEventPacket)
    fun remotePlayersSnapshot(): List<PlayerNetState>
}

/**
 * Strictly offline fallback adapter.
 * Records outgoing ticks locally and NEVER fabricates fake remote players.
 */
class LocalOfflineAuthority : WorldAuthorityGateway {
    override val isConnectedOnline: Boolean = false

    private var lastPlayerState: PlayerNetState? = null
    private var lastVehicleState: VehicleNetState? = null
    private val localEventLog = mutableListOf<WorldEventPacket>()

    override fun publishPlayerState(state: PlayerNetState) {
        lastPlayerState = state
    }

    override fun publishVehicleState(state: VehicleNetState) {
        lastVehicleState = state
    }

    override fun dispatchWorldEvent(event: WorldEventPacket) {
        localEventLog.add(event)
        if (localEventLog.size > 64) {
            localEventLog.removeAt(0)
        }
    }

    override fun remotePlayersSnapshot(): List<PlayerNetState> = emptyList()

    fun getLastPublishedPlayer(): PlayerNetState? = lastPlayerState
    fun getLastPublishedVehicle(): VehicleNetState? = lastVehicleState
    fun getEventHistoryCount(): Int = localEventLog.size
}
