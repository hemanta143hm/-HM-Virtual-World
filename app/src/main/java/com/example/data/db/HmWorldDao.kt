package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HmWorldDao {
    // Profile
    @Query("SELECT * FROM player_profile WHERE id = 1")
    fun observeProfile(): Flow<PlayerProfileEntity?>

    @Query("SELECT * FROM player_profile WHERE id = 1")
    suspend fun getProfileOnce(): PlayerProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: PlayerProfileEntity)

    // Avatar
    @Query("SELECT * FROM avatar_config WHERE id = 1")
    fun observeAvatar(): Flow<AvatarConfigEntity?>

    @Query("SELECT * FROM avatar_config WHERE id = 1")
    suspend fun getAvatarOnce(): AvatarConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAvatar(avatar: AvatarConfigEntity)

    // Inventory
    @Query("SELECT * FROM inventory_items ORDER BY category, name")
    fun observeInventory(): Flow<List<InventoryItemEntity>>

    @Query("SELECT * FROM inventory_items ORDER BY category, name")
    suspend fun getInventoryOnce(): List<InventoryItemEntity>

    @Query("SELECT * FROM inventory_items WHERE itemId = :itemId")
    suspend fun getInventoryItem(itemId: String): InventoryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInventoryItem(item: InventoryItemEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInventoryAll(items: List<InventoryItemEntity>)

    @Query("UPDATE inventory_items SET isEquipped = 0 WHERE category = :category")
    suspend fun unequipCategory(category: String)

    @Query("DELETE FROM inventory_items")
    suspend fun clearInventory()

    // Vehicles
    @Query("SELECT * FROM vehicles ORDER BY priceCoins ASC")
    fun observeVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles")
    suspend fun getVehiclesOnce(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles WHERE vehicleId = :vehicleId")
    suspend fun getVehicleById(vehicleId: String): VehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVehicle(vehicle: VehicleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVehiclesAll(vehicles: List<VehicleEntity>)

    @Update
    suspend fun updateVehicle(vehicle: VehicleEntity)

    @Query("DELETE FROM vehicles")
    suspend fun clearVehicles()

    // Missions
    @Query("SELECT * FROM mission_progress")
    fun observeMissions(): Flow<List<MissionProgressEntity>>

    @Query("SELECT * FROM mission_progress")
    suspend fun getMissionsOnce(): List<MissionProgressEntity>

    @Query("SELECT * FROM mission_progress WHERE missionId = :missionId")
    suspend fun getMissionById(missionId: String): MissionProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMission(mission: MissionProgressEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissionsAll(missions: List<MissionProgressEntity>)

    @Query("DELETE FROM mission_progress")
    suspend fun clearMissions()

    // Achievements
    @Query("SELECT * FROM achievements ORDER BY isUnlocked DESC, rewardCoins DESC")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements")
    suspend fun getAchievementsOnce(): List<AchievementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAchievement(achievement: AchievementEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAchievementsAll(achievements: List<AchievementEntity>)

    @Query("DELETE FROM achievements")
    suspend fun clearAchievements()

    // Collectibles
    @Query("SELECT * FROM collectibles")
    fun observeCollectibles(): Flow<List<CollectibleEntity>>

    @Query("SELECT * FROM collectibles")
    suspend fun getCollectiblesOnce(): List<CollectibleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollectible(collectible: CollectibleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollectiblesAll(collectibles: List<CollectibleEntity>)

    @Query("DELETE FROM collectibles")
    suspend fun clearCollectibles()

    @Transaction
    suspend fun resetAllForNewGame(
        profile: PlayerProfileEntity,
        avatar: AvatarConfigEntity,
        inventory: List<InventoryItemEntity>,
        vehicles: List<VehicleEntity>,
        missions: List<MissionProgressEntity>,
        achievements: List<AchievementEntity>,
        collectibles: List<CollectibleEntity>
    ) {
        clearInventory()
        clearVehicles()
        clearMissions()
        clearAchievements()
        clearCollectibles()
        upsertProfile(profile)
        upsertAvatar(avatar)
        insertInventoryAll(inventory)
        insertVehiclesAll(vehicles)
        insertMissionsAll(missions)
        insertAchievementsAll(achievements)
        insertCollectiblesAll(collectibles)
    }
}
