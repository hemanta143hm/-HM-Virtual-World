package com.example.data.repo

import com.example.data.db.AchievementEntity
import com.example.data.db.AvatarConfigEntity
import com.example.data.db.CollectibleEntity
import com.example.data.db.InventoryItemEntity
import com.example.data.db.MissionProgressEntity
import com.example.data.db.PlayerProfileEntity
import com.example.data.db.VehicleEntity
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class RestoredWorldSave(
    val profile: PlayerProfileEntity,
    val avatar: AvatarConfigEntity,
    val inventory: List<InventoryItemEntity>,
    val vehicles: List<VehicleEntity>,
    val missions: List<MissionProgressEntity>,
    val achievements: List<AchievementEntity>,
    val collectibles: List<CollectibleEntity>
)

object SaveBackupManager {
    private const val FORMAT_VERSION = 3

    fun exportToJson(
        profile: PlayerProfileEntity,
        avatar: AvatarConfigEntity,
        inventory: List<InventoryItemEntity>,
        vehicles: List<VehicleEntity>,
        missions: List<MissionProgressEntity>,
        achievements: List<AchievementEntity>,
        collectibles: List<CollectibleEntity>
    ): String {
        val payload = JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("profile", JSONObject().apply {
                put("playerName", profile.playerName)
                put("level", profile.level)
                put("xp", profile.xp)
                put("coins", profile.coins)
                put("health", profile.health)
                put("maxHealth", profile.maxHealth)
                put("posX", profile.posX.toDouble())
                put("posY", profile.posY.toDouble())
                put("posZ", profile.posZ.toDouble())
                put("rotY", profile.rotY.toDouble())
                put("activeDistrict", profile.activeDistrict)
                put("activeVehicleId", profile.activeVehicleId ?: JSONObject.NULL)
                put("timeOfDayHours", profile.timeOfDayHours.toDouble())
                put("totalMissionsCompleted", profile.totalMissionsCompleted)
                put("totalDeliveries", profile.totalDeliveries)
                put("totalKnockouts", profile.totalKnockouts)
                put("duelsWon", profile.duelsWon)
                put("distanceDrivenMeters", profile.distanceDrivenMeters.toDouble())
                put("lastDailyRewardEpochDay", profile.lastDailyRewardEpochDay)
                put("dailyStreak", profile.dailyStreak)
                put("hasStartedGame", profile.hasStartedGame)
                put("parkourBestSec", profile.parkourBestSec?.toDouble() ?: JSONObject.NULL)
                put("cricketHighScore", profile.cricketHighScore)
                put("footballHighScore", profile.footballHighScore)
            })
            put("avatar", JSONObject().apply {
                put("gender", avatar.gender)
                put("skinToneIndex", avatar.skinToneIndex)
                put("hairStyleIndex", avatar.hairStyleIndex)
                put("hairColorHex", avatar.hairColorHex)
                put("outfitId", avatar.outfitId)
                put("outfitPrimaryColor", avatar.outfitPrimaryColor)
                put("outfitSecondaryColor", avatar.outfitSecondaryColor)
                put("shoeStyleIndex", avatar.shoeStyleIndex)
                put("accessoryId", avatar.accessoryId)
                put("bodyType", avatar.bodyType)
                put("facialExpression", avatar.facialExpression)
                put("faceStyleIndex", avatar.faceStyleIndex)
                put("eyeColorHex", avatar.eyeColorHex)
            })
            put("inventory", JSONArray().apply {
                inventory.forEach { i ->
                    put(JSONObject().apply {
                        put("itemId", i.itemId)
                        put("name", i.name)
                        put("category", i.category)
                        put("description", i.description)
                        put("quantity", i.quantity)
                        put("isEquipped", i.isEquipped)
                        put("priceCoins", i.priceCoins)
                    })
                }
            })
            put("vehicles", JSONArray().apply {
                vehicles.forEach { v ->
                    put(JSONObject().apply {
                        put("vehicleId", v.vehicleId)
                        put("name", v.name)
                        put("type", v.type)
                        put("primaryColor", v.primaryColor)
                        put("isOwned", v.isOwned)
                        put("priceCoins", v.priceCoins)
                        put("topSpeed", v.topSpeed.toDouble())
                        put("acceleration", v.acceleration.toDouble())
                        put("handling", v.handling.toDouble())
                        put("durability", v.durability)
                        put("posX", v.posX.toDouble())
                        put("posZ", v.posZ.toDouble())
                        put("rotY", v.rotY.toDouble())
                        put("engineLevel", v.engineLevel)
                        put("armorLevel", v.armorLevel)
                        put("fuel", v.fuel.toDouble())
                    })
                }
            })
            put("missions", JSONArray().apply {
                missions.forEach { m ->
                    put(JSONObject().apply {
                        put("missionId", m.missionId)
                        put("status", m.status)
                        put("currentStep", m.currentStep)
                        put("progressCount", m.progressCount)
                        put("targetCount", m.targetCount)
                        put("bestTimeSeconds", m.bestTimeSeconds?.toDouble() ?: JSONObject.NULL)
                        put("completedCount", m.completedCount)
                    })
                }
            })
            put("achievements", JSONArray().apply {
                achievements.forEach { a ->
                    put(JSONObject().apply {
                        put("achievementId", a.achievementId)
                        put("title", a.title)
                        put("description", a.description)
                        put("rewardCoins", a.rewardCoins)
                        put("rewardXp", a.rewardXp)
                        put("progress", a.progress)
                        put("target", a.target)
                        put("isUnlocked", a.isUnlocked)
                    })
                }
            })
            put("collectibles", JSONArray().apply {
                collectibles.forEach { c ->
                    put(JSONObject().apply {
                        put("collectibleId", c.collectibleId)
                        put("districtId", c.districtId)
                        put("title", c.title)
                        put("posX", c.posX.toDouble())
                        put("posZ", c.posZ.toDouble())
                        put("isCollected", c.isCollected)
                    })
                }
            })
        }
        val rawPayload = payload.toString()
        val digest = sha256(rawPayload)
        return JSONObject().apply {
            put("checksumSha256", digest)
            put("payload", rawPayload)
        }.toString(2)
    }

    fun parseAndVerifyBackup(rawJson: String): Result<RestoredWorldSave> = runCatching {
        val wrapper = JSONObject(rawJson)
        val expectedHash = wrapper.getString("checksumSha256")
        val rawPayload = wrapper.getString("payload")
        require(sha256(rawPayload) == expectedHash) {
            "Backup file integrity verification failed (checksum mismatch)."
        }

        val root = JSONObject(rawPayload)
        val pObj = root.getJSONObject("profile")
        val profile = PlayerProfileEntity(
            id = 1,
            playerName = pObj.getString("playerName").take(18),
            level = pObj.getInt("level").coerceAtLeast(1),
            xp = pObj.getInt("xp").coerceAtLeast(0),
            coins = pObj.getInt("coins").coerceAtLeast(0),
            health = pObj.getInt("health").coerceIn(1, 500),
            maxHealth = pObj.getInt("maxHealth").coerceIn(100, 500),
            posX = pObj.getDouble("posX").toFloat().coerceIn(-285f, 285f),
            posY = pObj.getDouble("posY").toFloat().coerceIn(0f, 40f),
            posZ = pObj.getDouble("posZ").toFloat().coerceIn(-285f, 285f),
            rotY = pObj.getDouble("rotY").toFloat(),
            activeDistrict = pObj.getString("activeDistrict"),
            activeVehicleId = if (pObj.isNull("activeVehicleId")) null else pObj.getString("activeVehicleId"),
            timeOfDayHours = pObj.getDouble("timeOfDayHours").toFloat().mod(24f),
            totalMissionsCompleted = pObj.optInt("totalMissionsCompleted", 0),
            totalDeliveries = pObj.optInt("totalDeliveries", 0),
            totalKnockouts = pObj.optInt("totalKnockouts", 0),
            duelsWon = pObj.optInt("duelsWon", 0),
            distanceDrivenMeters = pObj.optDouble("distanceDrivenMeters", 0.0).toFloat(),
            lastDailyRewardEpochDay = pObj.optLong("lastDailyRewardEpochDay", -1L),
            dailyStreak = pObj.optInt("dailyStreak", 0),
            hasStartedGame = pObj.optBoolean("hasStartedGame", true),
            parkourBestSec = if (pObj.isNull("parkourBestSec")) null else pObj.getDouble("parkourBestSec").toFloat(),
            cricketHighScore = pObj.optInt("cricketHighScore", 0),
            footballHighScore = pObj.optInt("footballHighScore", 0)
        )

        val aObj = root.getJSONObject("avatar")
        val avatar = AvatarConfigEntity(
            id = 1,
            gender = aObj.optString("gender", "MALE"),
            skinToneIndex = aObj.optInt("skinToneIndex", 2).coerceIn(0, 4),
            hairStyleIndex = aObj.optInt("hairStyleIndex", 1).coerceIn(0, 5),
            hairColorHex = aObj.optLong("hairColorHex", 0xFF1E1B18),
            outfitId = aObj.optString("outfitId", "outfit_kurta_saffron"),
            outfitPrimaryColor = aObj.optLong("outfitPrimaryColor", 0xFFFF9F1C),
            outfitSecondaryColor = aObj.optLong("outfitSecondaryColor", 0xFF1E293B),
            shoeStyleIndex = aObj.optInt("shoeStyleIndex", 0).coerceIn(0, 2),
            accessoryId = aObj.optString("accessoryId", "acc_none"),
            bodyType = aObj.optString("bodyType", "ATHLETIC"),
            facialExpression = aObj.optString("facialExpression", "HAPPY"),
            faceStyleIndex = aObj.optInt("faceStyleIndex", 0).coerceIn(0, 3),
            eyeColorHex = aObj.optLong("eyeColorHex", 0xFF2E1E16)
        )

        val invArr = root.getJSONArray("inventory")
        val inventory = buildList {
            for (i in 0 until invArr.length()) {
                val o = invArr.getJSONObject(i)
                add(
                    InventoryItemEntity(
                        itemId = o.getString("itemId"),
                        name = o.getString("name"),
                        category = o.getString("category"),
                        description = o.getString("description"),
                        quantity = o.getInt("quantity").coerceAtLeast(0),
                        isEquipped = o.getBoolean("isEquipped"),
                        priceCoins = o.getInt("priceCoins")
                    )
                )
            }
        }

        val vehArr = root.getJSONArray("vehicles")
        val vehicles = buildList {
            for (i in 0 until vehArr.length()) {
                val o = vehArr.getJSONObject(i)
                add(
                    VehicleEntity(
                        vehicleId = o.getString("vehicleId"),
                        name = o.getString("name"),
                        type = o.getString("type"),
                        primaryColor = o.getLong("primaryColor"),
                        isOwned = o.getBoolean("isOwned"),
                        priceCoins = o.getInt("priceCoins"),
                        topSpeed = o.getDouble("topSpeed").toFloat(),
                        acceleration = o.getDouble("acceleration").toFloat(),
                        handling = o.getDouble("handling").toFloat(),
                        durability = o.getInt("durability").coerceIn(10, 100),
                        posX = o.getDouble("posX").toFloat(),
                        posZ = o.getDouble("posZ").toFloat(),
                        rotY = o.getDouble("rotY").toFloat(),
                        engineLevel = o.optInt("engineLevel", 1).coerceIn(1, 3),
                        armorLevel = o.optInt("armorLevel", 1).coerceIn(1, 3),
                        fuel = o.optDouble("fuel", 100.0).toFloat().coerceIn(0f, 100f)
                    )
                )
            }
        }

        val misArr = root.getJSONArray("missions")
        val missions = buildList {
            for (i in 0 until misArr.length()) {
                val o = misArr.getJSONObject(i)
                add(
                    MissionProgressEntity(
                        missionId = o.getString("missionId"),
                        status = o.getString("status"),
                        currentStep = o.getInt("currentStep"),
                        progressCount = o.getInt("progressCount"),
                        targetCount = o.getInt("targetCount"),
                        bestTimeSeconds = if (o.isNull("bestTimeSeconds")) null else o.getDouble("bestTimeSeconds").toFloat(),
                        completedCount = o.optInt("completedCount", 0)
                    )
                )
            }
        }

        val achArr = root.getJSONArray("achievements")
        val achievements = buildList {
            for (i in 0 until achArr.length()) {
                val o = achArr.getJSONObject(i)
                add(
                    AchievementEntity(
                        achievementId = o.getString("achievementId"),
                        title = o.getString("title"),
                        description = o.getString("description"),
                        rewardCoins = o.getInt("rewardCoins"),
                        rewardXp = o.getInt("rewardXp"),
                        progress = o.getInt("progress"),
                        target = o.getInt("target"),
                        isUnlocked = o.getBoolean("isUnlocked")
                    )
                )
            }
        }

        val colArr = root.getJSONArray("collectibles")
        val collectibles = buildList {
            for (i in 0 until colArr.length()) {
                val o = colArr.getJSONObject(i)
                add(
                    CollectibleEntity(
                        collectibleId = o.getString("collectibleId"),
                        districtId = o.getString("districtId"),
                        title = o.getString("title"),
                        posX = o.getDouble("posX").toFloat(),
                        posZ = o.getDouble("posZ").toFloat(),
                        isCollected = o.getBoolean("isCollected")
                    )
                )
            }
        }

        RestoredWorldSave(profile, avatar, inventory, vehicles, missions, achievements, collectibles)
    }

    private fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
