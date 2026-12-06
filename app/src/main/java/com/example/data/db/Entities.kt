package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "player_profile")
data class PlayerProfileEntity(
    @PrimaryKey val id: Int = 1,
    val playerName: String = "Aarav",
    val level: Int = 1,
    val xp: Int = 0,
    val coins: Int = 500,
    val health: Int = 100,
    val maxHealth: Int = 100,
    val posX: Float = -115f,
    val posY: Float = 0f,
    val posZ: Float = -84f,
    val rotY: Float = 0f,
    val activeDistrict: String = "RESIDENTIAL",
    val activeVehicleId: String? = null,
    val timeOfDayHours: Float = 10.5f,
    val totalMissionsCompleted: Int = 0,
    val totalDeliveries: Int = 0,
    val totalKnockouts: Int = 0,
    val duelsWon: Int = 0,
    val distanceDrivenMeters: Float = 0f,
    val lastDailyRewardEpochDay: Long = -1L,
    val dailyStreak: Int = 0,
    val hasStartedGame: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // v2 upgrade fields
    val parkourBestSec: Float? = null,
    val cricketHighScore: Int = 0,
    val footballHighScore: Int = 0
)

@Entity(tableName = "avatar_config")
data class AvatarConfigEntity(
    @PrimaryKey val id: Int = 1,
    val gender: String = "MALE", // MALE or FEMALE
    val skinToneIndex: Int = 2, // 0..4
    val hairStyleIndex: Int = 1, // 0..5
    val hairColorHex: Long = 0xFF1E1B18,
    val outfitId: String = "outfit_kurta_saffron",
    val outfitPrimaryColor: Long = 0xFFFF9F1C,
    val outfitSecondaryColor: Long = 0xFF1E293B,
    val shoeStyleIndex: Int = 0, // 0..2
    val accessoryId: String = "acc_none",
    // v2 upgrade fields
    val bodyType: String = "ATHLETIC", // SLIM, ATHLETIC, HEAVY
    val facialExpression: String = "HAPPY", // HAPPY, NEUTRAL, DETERMINED, SURPRISED
    // v3 human character redesign fields
    val faceStyleIndex: Int = 0, // 0..3
    val eyeColorHex: Long = 0xFF2E1E16
)

@Entity(tableName = "inventory_items")
data class InventoryItemEntity(
    @PrimaryKey val itemId: String,
    val name: String,
    val category: String,
    val description: String,
    val quantity: Int = 1,
    val isEquipped: Boolean = false,
    val priceCoins: Int = 0,
    val unlockedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey val vehicleId: String,
    val name: String,
    val type: String,
    val primaryColor: Long,
    val isOwned: Boolean,
    val priceCoins: Int,
    val topSpeed: Float,
    val acceleration: Float,
    val handling: Float,
    val durability: Int = 100,
    val posX: Float,
    val posZ: Float,
    val rotY: Float = 0f,
    val isParkedInWorld: Boolean = true,
    // v2 upgrade fields
    val engineLevel: Int = 1,
    val armorLevel: Int = 1,
    val fuel: Float = 100f
)

@Entity(tableName = "mission_progress")
data class MissionProgressEntity(
    @PrimaryKey val missionId: String,
    val status: String, // LOCKED, AVAILABLE, ACTIVE, COMPLETED
    val currentStep: Int = 0,
    val progressCount: Int = 0,
    val targetCount: Int = 1,
    val bestTimeSeconds: Float? = null,
    val completedCount: Int = 0,
    val lastUpdated: Long = System.currentTimeMillis()
)

@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val achievementId: String,
    val title: String,
    val description: String,
    val rewardCoins: Int,
    val rewardXp: Int,
    val progress: Int = 0,
    val target: Int = 1,
    val isUnlocked: Boolean = false,
    val unlockedAt: Long? = null
)

@Entity(tableName = "collectibles")
data class CollectibleEntity(
    @PrimaryKey val collectibleId: String,
    val districtId: String,
    val title: String,
    val posX: Float,
    val posZ: Float,
    val isCollected: Boolean = false,
    val collectedAt: Long? = null
)
