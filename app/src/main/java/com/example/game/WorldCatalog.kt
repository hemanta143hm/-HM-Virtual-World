package com.example.game

import com.example.data.db.AchievementEntity
import com.example.data.db.CollectibleEntity
import com.example.data.db.InventoryItemEntity
import com.example.data.db.MissionProgressEntity
import com.example.data.db.VehicleEntity
import com.example.model.DistrictId
import com.example.model.ItemCategory
import com.example.model.MissionCategory
import com.example.model.MissionStatus
import com.example.model.VehicleType

data class ShopItemDef(
    val itemId: String,
    val name: String,
    val category: ItemCategory,
    val description: String,
    val priceCoins: Int,
    val healAmount: Int = 0,
    val primaryColorHex: Long = 0xFFFF9F1C,
    val secondaryColorHex: Long = 0xFF1E293B
)

enum class ObjectiveKind {
    REACH_ZONE,
    TALK_NPC,
    ENTER_VEHICLE,
    PASS_CHECKPOINTS,
    BUY_ITEM,
    DANCE_DURATION,
    ARCADE_SCORE,
    CRICKET_SCORE,
    FOOTBALL_GOALS,
    QUIZ_PASS,
    PARKOUR_GOAL,
    DEFEAT_ENEMIES,
    WIN_DUEL,
    COLLECT_NEARBY
}

data class MissionStepDef(
    val description: String,
    val kind: ObjectiveKind,
    val targetX: Float,
    val targetZ: Float,
    val radius: Float = 6.5f,
    val targetCount: Int = 1,
    val npcId: String? = null
)

data class MissionDef(
    val missionId: String,
    val title: String,
    val category: MissionCategory,
    val giverNpcName: String,
    val giverDistrict: DistrictId,
    val summary: String,
    val rewardCoins: Int,
    val rewardXp: Int,
    val timeLimitSeconds: Float? = null,
    val prerequisiteMissionId: String? = null,
    val steps: List<MissionStepDef>
) {
    val targetCount: Int get() = steps.sumOf { it.targetCount }
}

object WorldCatalog {

    val shopItems: List<ShopItemDef> = listOf(
        // Outfits
        ShopItemDef(
            itemId = "outfit_kurta_saffron",
            name = "Saffron Festive Kurta",
            category = ItemCategory.OUTFIT,
            description = "Classic breathable cotton kurta in warm marigold saffron.",
            priceCoins = 0,
            primaryColorHex = 0xFFFF9F1C,
            secondaryColorHex = 0xFF1E293B
        ),
        ShopItemDef(
            itemId = "outfit_teal_ethnic",
            name = "Jaipur Teal Ensemble",
            category = ItemCategory.OUTFIT,
            description = "Tailored peacock-teal traditional tunic with ivory trim.",
            priceCoins = 220,
            primaryColorHex = 0xFF14B8A6,
            secondaryColorHex = 0xFFF8FAFC
        ),
        ShopItemDef(
            itemId = "outfit_royal_sherwani",
            name = "Rajwada Crimson Sherwani",
            category = ItemCategory.OUTFIT,
            description = "Regal crimson & gold embroidered jacket for City Centre nights.",
            priceCoins = 450,
            primaryColorHex = 0xFFBE123C,
            secondaryColorHex = 0xFFFBBF24
        ),
        ShopItemDef(
            itemId = "outfit_street_denim",
            name = "Mumbai Street Bomber",
            category = ItemCategory.OUTFIT,
            description = "Urban cobalt denim jacket built for fast highway cruising.",
            priceCoins = 320,
            primaryColorHex = 0xFF2563EB,
            secondaryColorHex = 0xFF0F172A
        ),
        ShopItemDef(
            itemId = "outfit_emerald_sport",
            name = "Akhaada Pro Tracksuit",
            category = ItemCategory.OUTFIT,
            description = "Lightweight emerald athletic gear for arena duels.",
            priceCoins = 380,
            primaryColorHex = 0xFF16A34A,
            secondaryColorHex = 0xFF1E293B
        ),
        ShopItemDef(
            itemId = "outfit_campus_blazer",
            name = "Nalanda Varsity Blazer",
            category = ItemCategory.OUTFIT,
            description = "Smart navy academic blazer worn by Nalanda honours scholars.",
            priceCoins = 420,
            primaryColorHex = 0xFF1E3A8A,
            secondaryColorHex = 0xFFFACC15
        ),
        // Accessories
        ShopItemDef(
            itemId = "acc_sunglasses",
            name = "Desi Aviator Shades",
            category = ItemCategory.ACCESSORY,
            description = "Sleek dark-tinted shades for sunny afternoons in HM City.",
            priceCoins = 150
        ),
        ShopItemDef(
            itemId = "acc_scarf",
            name = "Banarasi Silk Stole",
            category = ItemCategory.ACCESSORY,
            description = "Golden-threaded festive scarf draped over the shoulders.",
            priceCoins = 240
        ),
        ShopItemDef(
            itemId = "acc_backpack",
            name = "Courier Messenger Pack",
            category = ItemCategory.ACCESSORY,
            description = "Sturdy city explorer backpack for deliveries & adventures.",
            priceCoins = 200
        ),
        ShopItemDef(
            itemId = "acc_crown",
            name = "Champion Headband",
            category = ItemCategory.ACCESSORY,
            description = "Golden Akhaada champion crest worn by duel victors.",
            priceCoins = 500
        ),
        // Consumables
        ShopItemDef(
            itemId = "food_masala_chai",
            name = "Cutting Masala Chai",
            category = ItemCategory.CONSUMABLE,
            description = "Steaming cardamom & ginger chai. Restores +25 HP.",
            priceCoins = 35,
            healAmount = 25
        ),
        ShopItemDef(
            itemId = "food_samosa",
            name = "Crispy Punjabi Samosa",
            category = ItemCategory.CONSUMABLE,
            description = "Fresh from Chandni Bazaar with mint chutney. Restores +40 HP.",
            priceCoins = 55,
            healAmount = 40
        ),
        ShopItemDef(
            itemId = "food_mango_lassi",
            name = "Alphonso Mango Lassi",
            category = ItemCategory.CONSUMABLE,
            description = "Chilled rich mango lassi. Restores +65 HP.",
            priceCoins = 90,
            healAmount = 65
        ),
        ShopItemDef(
            itemId = "food_gulab_jamun",
            name = "Royal Gulab Jamun Box",
            category = ItemCategory.CONSUMABLE,
            description = "Warm saffron syrup sweets. Restores full +100 HP.",
            priceCoins = 140,
            healAmount = 100
        ),
        ShopItemDef(
            itemId = "food_nimbu_pani",
            name = "Bikaneri Nimbu Soda",
            category = ItemCategory.CONSUMABLE,
            description = "Zesty spiced lemonade boost for parkour runners. Restores +30 HP.",
            priceCoins = 40,
            healAmount = 30
        )
    )

    // 36 Genuinely Distinct Missions across all 12 districts
    val missions: List<MissionDef> = listOf(
        // 1..16 Core HM City Missions
        MissionDef(
            missionId = "m01_welcome",
            title = "Welcome to HM City",
            category = MissionCategory.STORY,
            giverNpcName = "Uncle Sharma",
            giverDistrict = DistrictId.RESIDENTIAL,
            summary = "Head down the avenue from Shanti Nagar to Rajpath Chowk and check in at the Heritage Gate.",
            rewardCoins = 200,
            rewardXp = 100,
            steps = listOf(
                MissionStepDef("Walk or drive to Rajpath Chowk Fountain", ObjectiveKind.REACH_ZONE, 0f, 0f, 12f),
                MissionStepDef("Speak with Guide Kabir at Heritage Gate", ObjectiveKind.TALK_NPC, 14f, 6f, 7f, npcId = "npc_guide_kabir")
            )
        ),
        MissionDef(
            missionId = "m02_chai_express",
            title = "Chai Express Delivery",
            category = MissionCategory.DELIVERY,
            giverNpcName = "Chaiwala Raju",
            giverDistrict = DistrictId.INDIAN_BAZAAR,
            summary = "Pick up a fresh kettle of Masala Chai in Chandni Bazaar and deliver it hot to Shanti Nagar Apartments.",
            rewardCoins = 260,
            rewardXp = 130,
            timeLimitSeconds = 85f,
            steps = listOf(
                MissionStepDef("Collect hot Chai crate at Raju's Tea Stall", ObjectiveKind.REACH_ZONE, -22f, -107f, 7f),
                MissionStepDef("Deliver Chai to Shanti Nagar Apartments", ObjectiveKind.REACH_ZONE, -118f, -128f, 8.5f)
            )
        ),
        MissionDef(
            missionId = "m03_bazaar_spree",
            title = "Bazaar Shopping Spree",
            category = MissionCategory.SHOP,
            giverNpcName = "Meera Boutique",
            giverDistrict = DistrictId.INDIAN_BAZAAR,
            summary = "Support local Chandni Bazaar merchants by purchasing any snack, outfit, or accessory from the shop.",
            rewardCoins = 220,
            rewardXp = 110,
            steps = listOf(
                MissionStepDef("Visit Chandni Bazaar Market Lane", ObjectiveKind.REACH_ZONE, 8f, -115f, 11f),
                MissionStepDef("Buy any item in the Bazaar Shop", ObjectiveKind.BUY_ITEM, 8f, -115f, 15f)
            )
        ),
        MissionDef(
            missionId = "m04_rickshaw_rush",
            title = "Rickshaw Rush Taxi",
            category = MissionCategory.TAXI,
            giverNpcName = "Commuter Priya",
            giverDistrict = DistrictId.GREEN_PARK,
            summary = "Pick up Priya near Green Park Gate in any vehicle and drop her off at Masti Hub before her show starts.",
            rewardCoins = 340,
            rewardXp = 160,
            timeLimitSeconds = 90f,
            steps = listOf(
                MissionStepDef("Board a vehicle and pick up Priya at Green Park", ObjectiveKind.REACH_ZONE, -92f, 92f, 8.5f),
                MissionStepDef("Drop Priya at Masti Hub Entrance", ObjectiveKind.REACH_ZONE, 102f, -92f, 9.5f)
            )
        ),
        MissionDef(
            missionId = "m05_raftar_test_drive",
            title = "Raftar Test Drive",
            category = MissionCategory.RACE,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.VEHICLE_DISTRICT,
            summary = "Get behind the wheel in Raftar Zone and hit 3 checkpoints around the Vehicle District test loop.",
            rewardCoins = 300,
            rewardXp = 150,
            steps = listOf(
                MissionStepDef("Hit Track Checkpoint 1 (East Curve)", ObjectiveKind.REACH_ZONE, 28f, 115f, 8.5f),
                MissionStepDef("Hit Track Checkpoint 2 (South Straight)", ObjectiveKind.REACH_ZONE, 0f, 142f, 8.5f),
                MissionStepDef("Hit Track Checkpoint 3 (West Finish)", ObjectiveKind.REACH_ZONE, -28f, 115f, 8.5f)
            )
        ),
        MissionDef(
            missionId = "m06_heritage_tour",
            title = "Rangoli Heritage Tour",
            category = MissionCategory.EXPLORATION,
            giverNpcName = "Guide Kabir",
            giverDistrict = DistrictId.CITY_CENTRE,
            summary = "Inspect the 4 iconic landmarks of Rajpath Chowk: Rangoli Fountain, Heritage Gate, Ashoka Pillar, and Notice Board.",
            rewardCoins = 250,
            rewardXp = 140,
            steps = listOf(
                MissionStepDef("Inspect Rangoli Fountain", ObjectiveKind.REACH_ZONE, 0f, 0f, 8f),
                MissionStepDef("Visit Ashoka Heritage Pillar", ObjectiveKind.REACH_ZONE, -18f, -18f, 8f),
                MissionStepDef("Walk under the Heritage Gate", ObjectiveKind.REACH_ZONE, 0f, -28f, 8f),
                MissionStepDef("Visit East Plaza Notice Board", ObjectiveKind.REACH_ZONE, 24f, 14f, 8f)
            )
        ),
        MissionDef(
            missionId = "m07_masti_dance",
            title = "Masti Dance Fever",
            category = MissionCategory.EXPLORATION,
            giverNpcName = "DJ Aarohi",
            giverDistrict = DistrictId.ENTERTAINMENT,
            summary = "Step onto the neon-lit Masti Hub Dance Floor and groove with the Dance emote!",
            rewardCoins = 280,
            rewardXp = 145,
            steps = listOf(
                MissionStepDef("Reach Masti Hub Neon Dance Floor", ObjectiveKind.REACH_ZONE, 115f, -108f, 9f),
                MissionStepDef("Perform Dance moves on the stage", ObjectiveKind.DANCE_DURATION, 115f, -108f, 12f, targetCount = 1)
            )
        ),
        MissionDef(
            missionId = "m08_arcade_champ",
            title = "Neon Arcade Champion",
            category = MissionCategory.TIME_CHALLENGE,
            giverNpcName = "Gamer Dev",
            giverDistrict = DistrictId.ENTERTAINMENT,
            summary = "Head into the Masti Neon Arcade and score at least 120 points in the Rhythm Reflex challenge.",
            rewardCoins = 320,
            rewardXp = 165,
            steps = listOf(
                MissionStepDef("Enter Masti Neon Arcade", ObjectiveKind.REACH_ZONE, 130f, -120f, 8f),
                MissionStepDef("Score 120+ in Arcade Mini-Game", ObjectiveKind.ARCADE_SCORE, 130f, -120f, 12f, targetCount = 120)
            )
        ),
        MissionDef(
            missionId = "m09_spice_express",
            title = "Dhaba Spice Run",
            category = MissionCategory.DELIVERY,
            giverNpcName = "Chef Harpreet",
            giverDistrict = DistrictId.INDIAN_BAZAAR,
            summary = "Deliver fresh tandoori platters from Masala Dhaba to the Akhaada Arena spectators before they cool down.",
            rewardCoins = 380,
            rewardXp = 185,
            timeLimitSeconds = 80f,
            prerequisiteMissionId = "m02_chai_express",
            steps = listOf(
                MissionStepDef("Pick up platter at Masala Dhaba", ObjectiveKind.REACH_ZONE, 18f, -108f, 7f),
                MissionStepDef("Deliver to Akhaada Spectator Stand", ObjectiveKind.REACH_ZONE, 98f, 112f, 9f)
            )
        ),
        MissionDef(
            missionId = "m10_akhaada_warmup",
            title = "Akhaada Warmup",
            category = MissionCategory.STORY,
            giverNpcName = "Coach Baldev",
            giverDistrict = DistrictId.COMBAT_ARENA,
            summary = "Prove your reflexes in Combat Arena Training Mode by knocking out 3 practice rivals.",
            rewardCoins = 350,
            rewardXp = 190,
            steps = listOf(
                MissionStepDef("Enter Akhaada Combat Ring", ObjectiveKind.REACH_ZONE, 115f, 110f, 11f),
                MissionStepDef("Knock out 3 Arena Challengers", ObjectiveKind.DEFEAT_ENEMIES, 115f, 110f, 22f, targetCount = 3)
            )
        ),
        MissionDef(
            missionId = "m11_street_circuit",
            title = "Raftar Time Trial",
            category = MissionCategory.TIME_CHALLENGE,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.VEHICLE_DISTRICT,
            summary = "Clock a flying lap around the Raftar Driving Circuit in under 55 seconds!",
            rewardCoins = 420,
            rewardXp = 220,
            timeLimitSeconds = 55f,
            prerequisiteMissionId = "m05_raftar_test_drive",
            steps = listOf(
                MissionStepDef("Gate 1: North Straight", ObjectiveKind.REACH_ZONE, 0f, 88f, 9f),
                MissionStepDef("Gate 2: East Hairpin", ObjectiveKind.REACH_ZONE, 34f, 115f, 9f),
                MissionStepDef("Gate 3: South Straight", ObjectiveKind.REACH_ZONE, 0f, 144f, 9f),
                MissionStepDef("Gate 4: Finish Arch", ObjectiveKind.REACH_ZONE, -32f, 115f, 9f)
            )
        ),
        MissionDef(
            missionId = "m12_bazaar_guardian",
            title = "Guardian of Chandni Bazaar",
            category = MissionCategory.STORY,
            giverNpcName = "Chaiwala Raju",
            giverDistrict = DistrictId.INDIAN_BAZAAR,
            summary = "Rowdy street toughs are blocking the Bazaar lane. Use cartoon takedowns to clear the street!",
            rewardCoins = 440,
            rewardXp = 230,
            prerequisiteMissionId = "m10_akhaada_warmup",
            steps = listOf(
                MissionStepDef("Patrol South Bazaar Entrance", ObjectiveKind.REACH_ZONE, -6f, -94f, 10f),
                MissionStepDef("Knock out 2 Challengers", ObjectiveKind.DEFEAT_ENEMIES, 0f, -110f, 45f, targetCount = 2)
            )
        ),
        MissionDef(
            missionId = "m13_park_lotus",
            title = "Green Park Lotus Hunt",
            category = MissionCategory.COLLECTIBLE,
            giverNpcName = "Botanist Ananya",
            giverDistrict = DistrictId.GREEN_PARK,
            summary = "Inspect the 3 serene garden pavilions in Bagh Garden to catalog rare lotus blooms.",
            rewardCoins = 310,
            rewardXp = 160,
            steps = listOf(
                MissionStepDef("Inspect North Banyan Pavilion", ObjectiveKind.REACH_ZONE, -128f, 88f, 8.5f),
                MissionStepDef("Inspect Cricket Sports Field", ObjectiveKind.REACH_ZONE, -86f, 142f, 10.5f),
                MissionStepDef("Inspect Playground Swings", ObjectiveKind.REACH_ZONE, -155f, 127f, 8.5f)
            )
        ),
        MissionDef(
            missionId = "m14_grand_rally",
            title = "HM City Grand Rally",
            category = MissionCategory.RACE,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.VEHICLE_DISTRICT,
            summary = "Race across 4 iconic districts of HM City before the rally clock runs out!",
            rewardCoins = 600,
            rewardXp = 320,
            timeLimitSeconds = 110f,
            prerequisiteMissionId = "m11_street_circuit",
            steps = listOf(
                MissionStepDef("Rally Point 1: Rajpath Chowk", ObjectiveKind.REACH_ZONE, 0f, 0f, 12f),
                MissionStepDef("Rally Point 2: Shanti Nagar", ObjectiveKind.REACH_ZONE, -110f, -100f, 12f),
                MissionStepDef("Rally Point 3: Masti Hub", ObjectiveKind.REACH_ZONE, 110f, -100f, 12f),
                MissionStepDef("Finish Line: Akhaada Gate", ObjectiveKind.REACH_ZONE, 105f, 95f, 12f)
            )
        ),
        MissionDef(
            missionId = "m15_duel_champion",
            title = "Champion of HM Akhaada",
            category = MissionCategory.STORY,
            giverNpcName = "Coach Baldev",
            giverDistrict = DistrictId.COMBAT_ARENA,
            summary = "Enter the isolated 1v1 Duel Arena and defeat Champion Vikram in a fair knockout duel!",
            rewardCoins = 750,
            rewardXp = 400,
            prerequisiteMissionId = "m12_bazaar_guardian",
            steps = listOf(
                MissionStepDef("Enter Akhaada Duel Arena", ObjectiveKind.REACH_ZONE, 128f, 122f, 10f),
                MissionStepDef("Win 1v1 Duel Match", ObjectiveKind.WIN_DUEL, 128f, 122f, 25f, targetCount = 1)
            )
        ),
        MissionDef(
            missionId = "m16_daily_hustle",
            title = "Daily City Hustle",
            category = MissionCategory.DAILY,
            giverNpcName = "City Notice Board",
            giverDistrict = DistrictId.CITY_CENTRE,
            summary = "Repeatable daily offline hustle: tour City Centre, Vehicle District, and Green Park.",
            rewardCoins = 250,
            rewardXp = 120,
            steps = listOf(
                MissionStepDef("Check in at Rajpath Notice Board", ObjectiveKind.REACH_ZONE, 20f, 14f, 8f),
                MissionStepDef("Cruise through Raftar Garage", ObjectiveKind.REACH_ZONE, 0f, 110f, 10f),
                MissionStepDef("Relax at Green Park Pitch", ObjectiveKind.REACH_ZONE, -115f, 110f, 10f)
            )
        ),

        // 17..36 Advanced Upgrade Missions (Transit, Hospital, Police, Campus, Sports, Parkour, Championship, Riverfront)
        MissionDef(
            missionId = "m17_rail_express",
            title = "Shatabdi Platform Dispatch",
            category = MissionCategory.STORY,
            giverNpcName = "Station Master Verma",
            giverDistrict = DistrictId.TRANSIT_HUB,
            summary = "Pick up passenger manifests at HM Junction Railway Station and hand them over at the ISBT Bus Terminal.",
            rewardCoins = 340,
            rewardXp = 180,
            steps = listOf(
                MissionStepDef("Check in at HM Junction Concourse", ObjectiveKind.REACH_ZONE, -206f, -14f, 9f),
                MissionStepDef("Deliver manifests to ISBT Bus Terminal", ObjectiveKind.REACH_ZONE, -176f, 22f, 9f)
            )
        ),
        MissionDef(
            missionId = "m18_bus_commuter_shuttle",
            title = "ISBT Commuter Shuttle",
            category = MissionCategory.TAXI,
            giverNpcName = "Station Master Verma",
            giverDistrict = DistrictId.TRANSIT_HUB,
            summary = "Ferry arriving passengers from the ISBT Bus Terminal straight to Nalanda Tech University.",
            rewardCoins = 410,
            rewardXp = 210,
            timeLimitSeconds = 95f,
            steps = listOf(
                MissionStepDef("Board passengers at ISBT Bus Terminal", ObjectiveKind.REACH_ZONE, -176f, 22f, 9f),
                MissionStepDef("Drop passengers at Nalanda University Gate", ObjectiveKind.REACH_ZONE, -202f, -184f, 10f)
            )
        ),
        MissionDef(
            missionId = "m19_med_emergency",
            title = "Sanjeevani Med-Express",
            category = MissionCategory.DELIVERY,
            giverNpcName = "Dr. Kavita",
            giverDistrict = DistrictId.CIVIC_SERVICES,
            summary = "Rush an urgent first-aid kit from Sanjeevani Hospital to Shanti Nagar Safehouse before time runs out!",
            rewardCoins = 430,
            rewardXp = 220,
            timeLimitSeconds = 100f,
            steps = listOf(
                MissionStepDef("Collect Medical Kit at Sanjeevani Hospital", ObjectiveKind.REACH_ZONE, 182f, -14f, 9f),
                MissionStepDef("Deliver Kit to Shanti Nagar Safehouse", ObjectiveKind.REACH_ZONE, -132f, -100f, 9f)
            )
        ),
        MissionDef(
            missionId = "m20_police_patrol",
            title = "HM Police Highway Watch",
            category = MissionCategory.STORY,
            giverNpcName = "Inspector Rana",
            giverDistrict = DistrictId.CIVIC_SERVICES,
            summary = "Assist Inspector Rana by checking traffic intersections across East Flyover, Rajpath, and River Bridge.",
            rewardCoins = 450,
            rewardXp = 240,
            steps = listOf(
                MissionStepDef("Report to HM Police HQ", ObjectiveKind.REACH_ZONE, 182f, 15f, 9f),
                MissionStepDef("Inspect Eastern Flyover Ramp", ObjectiveKind.REACH_ZONE, 58f, -58f, 10f),
                MissionStepDef("Inspect Rajpath Suspension Bridge", ObjectiveKind.REACH_ZONE, 240f, 0f, 11f)
            )
        ),
        MissionDef(
            missionId = "m21_campus_scholar",
            title = "Nalanda University Honors Quiz",
            category = MissionCategory.STORY,
            giverNpcName = "Prof. Iyer",
            giverDistrict = DistrictId.UNIVERSITY_CAMPUS,
            summary = "Visit Nalanda Tech University and pass Prof. Iyer's rapid Trivia Lecture Challenge.",
            rewardCoins = 360,
            rewardXp = 230,
            steps = listOf(
                MissionStepDef("Walk into Nalanda University Hall", ObjectiveKind.REACH_ZONE, -206f, -186f, 9f),
                MissionStepDef("Pass the University Trivia Challenge", ObjectiveKind.QUIZ_PASS, -206f, -186f, 15f)
            )
        ),
        MissionDef(
            missionId = "m22_gully_cricket_over",
            title = "Gully Cricket Super Over",
            category = MissionCategory.SPORTS,
            giverNpcName = "Botanist Ananya",
            giverDistrict = DistrictId.GREEN_PARK,
            summary = "Step up to the Bagh Garden crease and smash at least 18 runs in the 6-ball Super Over challenge!",
            rewardCoins = 380,
            rewardXp = 200,
            steps = listOf(
                MissionStepDef("Visit Bagh Gully Cricket Pitch", ObjectiveKind.REACH_ZONE, -86f, 142f, 10.5f),
                MissionStepDef("Score 18+ Runs in Super Over Cricket", ObjectiveKind.CRICKET_SCORE, -86f, 142f, 16f, targetCount = 18)
            )
        ),
        MissionDef(
            missionId = "m23_campus_football_ace",
            title = "Nalanda Penalty Shootout",
            category = MissionCategory.SPORTS,
            giverNpcName = "Prof. Iyer",
            giverDistrict = DistrictId.UNIVERSITY_CAMPUS,
            summary = "Take 5 penalty kicks on the Campus Football Ground and score at least 3 goals past the keeper!",
            rewardCoins = 390,
            rewardXp = 210,
            steps = listOf(
                MissionStepDef("Reach Campus Football Ground", ObjectiveKind.REACH_ZONE, -182f, -168f, 10f),
                MissionStepDef("Score 3+ Goals in Penalty Shootout", ObjectiveKind.FOOTBALL_GOALS, -182f, -168f, 16f, targetCount = 3)
            )
        ),
        MissionDef(
            missionId = "m24_shanti_parkour",
            title = "Shanti Sky-Step Parkour",
            category = MissionCategory.PARKOUR,
            giverNpcName = "Uncle Sharma",
            giverDistrict = DistrictId.RESIDENTIAL,
            summary = "Leap across all 4 glowing floating Parkour platforms in Shanti Nagar and land on the golden summit!",
            rewardCoins = 420,
            rewardXp = 250,
            steps = listOf(
                MissionStepDef("Start near Parkour Step 1", ObjectiveKind.REACH_ZONE, -125f, -88f, 6f),
                MissionStepDef("Climb to the Parkour Summit Platform", ObjectiveKind.PARKOUR_GOAL, -139f, -73f, 8f)
            )
        ),
        MissionDef(
            missionId = "m25_campus_parkour",
            title = "Nalanda Rooftop Vault",
            category = MissionCategory.PARKOUR,
            giverNpcName = "Prof. Iyer",
            giverDistrict = DistrictId.UNIVERSITY_CAMPUS,
            summary = "Scale the Nalanda Campus elevated obstacle steps without touching the ground!",
            rewardCoins = 460,
            rewardXp = 270,
            prerequisiteMissionId = "m24_shanti_parkour",
            steps = listOf(
                MissionStepDef("Reach Campus Parkour Start", ObjectiveKind.REACH_ZONE, -178f, -178f, 6.5f),
                MissionStepDef("Reach Top Campus Platform", ObjectiveKind.PARKOUR_GOAL, -168f, -168f, 8f)
            )
        ),
        MissionDef(
            missionId = "m26_flyover_sprint",
            title = "Eastern Flyover Stunt Run",
            category = MissionCategory.RACE,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.ENTERTAINMENT,
            summary = "Drive up the Eastern Express Flyover ramp and race cleanly to the East Suburbs boulevard!",
            rewardCoins = 450,
            rewardXp = 235,
            timeLimitSeconds = 60f,
            steps = listOf(
                MissionStepDef("Enter West Flyover Ramp", ObjectiveKind.REACH_ZONE, 20f, -58f, 8f),
                MissionStepDef("Clear Mid-Span Flyover Deck", ObjectiveKind.REACH_ZONE, 58f, -58f, 8f),
                MissionStepDef("Exit towards Kaveri Enclave", ObjectiveKind.REACH_ZONE, 174f, -176f, 12f)
            )
        ),
        MissionDef(
            missionId = "m27_fuel_convoy",
            title = "Bharat Fuel Station Run",
            category = MissionCategory.DELIVERY,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.CIVIC_SERVICES,
            summary = "Transport reserve fuel canisters from the South Bharat Fuel Pump to the East Highway Fuel Station.",
            rewardCoins = 380,
            rewardXp = 195,
            timeLimitSeconds = 95f,
            steps = listOf(
                MissionStepDef("Load canisters at South Fuel Pump", ObjectiveKind.REACH_ZONE, -42f, 118f, 8f),
                MissionStepDef("Deliver to East Highway Fuel Station", ObjectiveKind.REACH_ZONE, 152f, -12f, 9f)
            )
        ),
        MissionDef(
            missionId = "m28_river_ghat_walk",
            title = "Nadi Ghat Sunset Stroll",
            category = MissionCategory.EXPLORATION,
            giverNpcName = "Boatman Hari",
            giverDistrict = DistrictId.RIVERFRONT,
            summary = "Explore both Suspension Bridges and walk the sacred stone steps of Nadi Ghat Promenade.",
            rewardCoins = 330,
            rewardXp = 175,
            steps = listOf(
                MissionStepDef("Walk onto Rajpath Suspension Bridge", ObjectiveKind.REACH_ZONE, 240f, 0f, 10f),
                MissionStepDef("Visit Nadi Ghat Promenade Steps", ObjectiveKind.REACH_ZONE, 214f, 195f, 10f),
                MissionStepDef("Cross Ghat Arch Bridge", ObjectiveKind.REACH_ZONE, 240f, 195f, 10f)
            )
        ),
        MissionDef(
            missionId = "m29_kaveri_parcel",
            title = "Kaveri Suburbs Courier",
            category = MissionCategory.DELIVERY,
            giverNpcName = "Meera Boutique",
            giverDistrict = DistrictId.EAST_SUBURBS,
            summary = "Deliver luxury festive boxes from Vastra Kendra Boutique to Kaveri Towers A & Saffron Villa.",
            rewardCoins = 420,
            rewardXp = 215,
            timeLimitSeconds = 95f,
            steps = listOf(
                MissionStepDef("Pick up parcel at Vastra Kendra", ObjectiveKind.REACH_ZONE, 24f, -120f, 8f),
                MissionStepDef("Deliver to Kaveri Towers A", ObjectiveKind.REACH_ZONE, 180f, -214f, 11f),
                MissionStepDef("Drop final box at Saffron Enclave Villa", ObjectiveKind.REACH_ZONE, 174f, -176f, 10f)
            )
        ),
        MissionDef(
            missionId = "m30_championship_heat1",
            title = "HM Championship: West Circuit",
            category = MissionCategory.RACE,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.TRANSIT_HUB,
            summary = "Qualifying Heat 1 of the HM City Racing Championship linking Raftar Zone, Green Park & HM Junction!",
            rewardCoins = 550,
            rewardXp = 280,
            timeLimitSeconds = 90f,
            prerequisiteMissionId = "m14_grand_rally",
            steps = listOf(
                MissionStepDef("Gate 1: Green Park Corner", ObjectiveKind.REACH_ZONE, -115f, 58f, 11f),
                MissionStepDef("Gate 2: HM Junction Station", ObjectiveKind.REACH_ZONE, -195f, 0f, 11f),
                MissionStepDef("Gate 3: Nalanda Avenue", ObjectiveKind.REACH_ZONE, -195f, -140f, 11f),
                MissionStepDef("Finish: Chandni Bazaar North", ObjectiveKind.REACH_ZONE, 0f, -115f, 11f)
            )
        ),
        MissionDef(
            missionId = "m31_championship_finale",
            title = "HM Championship: Grand Finale",
            category = MissionCategory.RACE,
            giverNpcName = "Mechanic Bunty",
            giverDistrict = DistrictId.CITY_CENTRE,
            summary = "The ultimate perimeter race across all 4 corners of HM City under 125 seconds!",
            rewardCoins = 900,
            rewardXp = 480,
            timeLimitSeconds = 125f,
            prerequisiteMissionId = "m30_championship_heat1",
            steps = listOf(
                MissionStepDef("Sector 1: Nalanda NW Corner", ObjectiveKind.REACH_ZONE, -195f, -195f, 13f),
                MissionStepDef("Sector 2: Kaveri NE Corner", ObjectiveKind.REACH_ZONE, 195f, -195f, 13f),
                MissionStepDef("Sector 3: Nadi Ghat SE Corner", ObjectiveKind.REACH_ZONE, 195f, 195f, 13f),
                MissionStepDef("Sector 4: Green Park SW Finish", ObjectiveKind.REACH_ZONE, -115f, 115f, 13f)
            )
        ),
        MissionDef(
            missionId = "m32_school_book_drive",
            title = "HM Public School Book Drive",
            category = MissionCategory.DELIVERY,
            giverNpcName = "Uncle Sharma",
            giverDistrict = DistrictId.UNIVERSITY_CAMPUS,
            summary = "Pick up donated textbooks from Rajpath Notice Board and deliver them to HM Public School.",
            rewardCoins = 340,
            rewardXp = 180,
            steps = listOf(
                MissionStepDef("Collect books at Rajpath Plaza", ObjectiveKind.REACH_ZONE, 20f, 14f, 8f),
                MissionStepDef("Drop off at HM Public School", ObjectiveKind.REACH_ZONE, -175f, -200f, 11f)
            )
        ),
        MissionDef(
            missionId = "m33_river_night_taxi",
            title = "Ghat Express Night Taxi",
            category = MissionCategory.TAXI,
            giverNpcName = "Boatman Hari",
            giverDistrict = DistrictId.RIVERFRONT,
            summary = "Pick up Boatman Hari from Nadi Ghat Promenade and drive him comfortably to HM Junction Railway.",
            rewardCoins = 490,
            rewardXp = 250,
            timeLimitSeconds = 105f,
            steps = listOf(
                MissionStepDef("Pick up Boatman Hari at Nadi Ghat", ObjectiveKind.REACH_ZONE, 212f, 192f, 10f),
                MissionStepDef("Drop off at HM Junction Station", ObjectiveKind.REACH_ZONE, -206f, -14f, 11f)
            )
        ),
        MissionDef(
            missionId = "m34_akhaada_ironman",
            title = "Akhaada Ironman Gauntlet",
            category = MissionCategory.STORY,
            giverNpcName = "Coach Baldev",
            giverDistrict = DistrictId.COMBAT_ARENA,
            summary = "Endurance training: knock out 5 Challengers in the Akhaada Arena and recover HP at Sanjeevani Hospital.",
            rewardCoins = 580,
            rewardXp = 310,
            prerequisiteMissionId = "m10_akhaada_warmup",
            steps = listOf(
                MissionStepDef("Knock out 5 Challengers", ObjectiveKind.DEFEAT_ENEMIES, 115f, 110f, 30f, targetCount = 5),
                MissionStepDef("Report to Sanjeevani Hospital Checkup", ObjectiveKind.REACH_ZONE, 182f, -14f, 10f)
            )
        ),
        MissionDef(
            missionId = "m35_city_12_grand_tour",
            title = "Master of All 12 Districts",
            category = MissionCategory.EXPLORATION,
            giverNpcName = "Guide Kabir",
            giverDistrict = DistrictId.CITY_CENTRE,
            summary = "Check in at the 4 outer corner hubs of expanded HM City: Transit, Civic, University, and Kaveri.",
            rewardCoins = 620,
            rewardXp = 350,
            steps = listOf(
                MissionStepDef("Visit HM Junction Transit Hub", ObjectiveKind.REACH_ZONE, -195f, 0f, 14f),
                MissionStepDef("Visit Nalanda University Campus", ObjectiveKind.REACH_ZONE, -195f, -195f, 14f),
                MissionStepDef("Visit Kaveri East Suburbs", ObjectiveKind.REACH_ZONE, 195f, -195f, 14f),
                MissionStepDef("Visit Hospital & Police Civic Hub", ObjectiveKind.REACH_ZONE, 195f, 0f, 14f)
            )
        ),
        MissionDef(
            missionId = "m36_daily_stadium_double",
            title = "Daily Sports & Arcade Double",
            category = MissionCategory.DAILY,
            giverNpcName = "DJ Aarohi",
            giverDistrict = DistrictId.ENTERTAINMENT,
            summary = "Repeatable daily offline sports challenge: play Gully Cricket and Campus Football!",
            rewardCoins = 360,
            rewardXp = 190,
            steps = listOf(
                MissionStepDef("Score 12+ Runs at Bagh Gully Cricket", ObjectiveKind.CRICKET_SCORE, -86f, 142f, 16f, targetCount = 12),
                MissionStepDef("Score 2+ Goals at Campus Football", ObjectiveKind.FOOTBALL_GOALS, -182f, -168f, 16f, targetCount = 2)
            )
        )
    )

    fun initialInventory(): List<InventoryItemEntity> = listOf(
        InventoryItemEntity(
            itemId = "outfit_kurta_saffron",
            name = "Saffron Festive Kurta",
            category = ItemCategory.OUTFIT.name,
            description = "Classic breathable cotton kurta in warm marigold saffron.",
            quantity = 1,
            isEquipped = true,
            priceCoins = 0
        ),
        InventoryItemEntity(
            itemId = "food_masala_chai",
            name = "Cutting Masala Chai",
            category = ItemCategory.CONSUMABLE.name,
            description = "Steaming cardamom & ginger chai. Restores +25 HP.",
            quantity = 2,
            isEquipped = false,
            priceCoins = 35
        )
    )

    fun initialVehicles(): List<VehicleEntity> = listOf(
        VehicleEntity(
            vehicleId = "veh_auto_starter",
            name = VehicleType.AUTO_RICKSHAW.displayName,
            type = VehicleType.AUTO_RICKSHAW.name,
            primaryColor = 0xFF16A34A,
            isOwned = true,
            priceCoins = 0,
            topSpeed = VehicleType.AUTO_RICKSHAW.defaultTopSpeed,
            acceleration = VehicleType.AUTO_RICKSHAW.defaultAccel,
            handling = VehicleType.AUTO_RICKSHAW.defaultHandling,
            posX = -104f,
            posZ = -86f,
            rotY = 0.2f
        ),
        VehicleEntity(
            vehicleId = "veh_scooter_chetak",
            name = VehicleType.SCOOTER.displayName,
            type = VehicleType.SCOOTER.name,
            primaryColor = 0xFF38BDF8,
            isOwned = false,
            priceCoins = VehicleType.SCOOTER.basePrice,
            topSpeed = VehicleType.SCOOTER.defaultTopSpeed,
            acceleration = VehicleType.SCOOTER.defaultAccel,
            handling = VehicleType.SCOOTER.defaultHandling,
            posX = -16f,
            posZ = 98f,
            rotY = 0f
        ),
        VehicleEntity(
            vehicleId = "veh_bike_hawk",
            name = VehicleType.BIKE.displayName,
            type = VehicleType.BIKE.name,
            primaryColor = 0xFFEF4444,
            isOwned = false,
            priceCoins = VehicleType.BIKE.basePrice,
            topSpeed = VehicleType.BIKE.defaultTopSpeed,
            acceleration = VehicleType.BIKE.defaultAccel,
            handling = VehicleType.BIKE.defaultHandling,
            posX = -6f,
            posZ = 98f,
            rotY = 0f
        ),
        VehicleEntity(
            vehicleId = "veh_car_verna",
            name = VehicleType.CAR.displayName,
            type = VehicleType.CAR.name,
            primaryColor = 0xFFFF9F1C,
            isOwned = false,
            priceCoins = VehicleType.CAR.basePrice,
            topSpeed = VehicleType.CAR.defaultTopSpeed,
            acceleration = VehicleType.CAR.defaultAccel,
            handling = VehicleType.CAR.defaultHandling,
            posX = 6f,
            posZ = 98f,
            rotY = 0f
        ),
        VehicleEntity(
            vehicleId = "veh_jeep_aravalli",
            name = VehicleType.JEEP.displayName,
            type = VehicleType.JEEP.name,
            primaryColor = 0xFF475569,
            isOwned = false,
            priceCoins = VehicleType.JEEP.basePrice,
            topSpeed = VehicleType.JEEP.defaultTopSpeed,
            acceleration = VehicleType.JEEP.defaultAccel,
            handling = VehicleType.JEEP.defaultHandling,
            posX = 18f,
            posZ = 98f,
            rotY = 0f
        )
    )

    fun initialMissions(): List<MissionProgressEntity> = missions.map { m ->
        val status = if (m.prerequisiteMissionId == null) MissionStatus.AVAILABLE.name else MissionStatus.LOCKED.name
        MissionProgressEntity(
            missionId = m.missionId,
            status = status,
            currentStep = 0,
            progressCount = 0,
            targetCount = m.targetCount
        )
    }

    fun initialAchievements(): List<AchievementEntity> = listOf(
        AchievementEntity("ach_first_mission", "Naya Musafir", "Complete your first HM City mission", 120, 80, 0, 1),
        AchievementEntity("ach_delivery_pro", "Dabbawala Spirit", "Complete 2 delivery or taxi missions", 200, 120, 0, 2),
        AchievementEntity("ach_bazaar_shopper", "Bazaar Patron", "Purchase 3 items from Chandni Bazaar", 150, 90, 0, 3),
        AchievementEntity("ach_garage_collector", "Raftar Collector", "Unlock 2 new vehicles in Raftar Garage", 350, 200, 0, 2),
        AchievementEntity("ach_road_king", "Highway Cruiser", "Drive 800 meters across HM City", 220, 140, 0, 800),
        AchievementEntity("ach_akhaada_brawler", "Akhaada Striker", "Score 5 cartoon knockouts in combat", 240, 150, 0, 5),
        AchievementEntity("ach_duel_champion", "1v1 Arena Legend", "Win a 1v1 Duel Arena match", 400, 250, 0, 1),
        AchievementEntity("ach_treasure_hunter", "Brass Diya Seeker", "Collect 5 hidden collectibles in HM City", 300, 180, 0, 5),
        AchievementEntity("ach_city_legend", "Pride of HM City", "Complete 10 missions across all districts", 600, 400, 0, 10),
        AchievementEntity("ach_cricket_star", "Gully Cricket Sixer", "Score 18+ runs in a Super Over Cricket match", 350, 220, 0, 1),
        AchievementEntity("ach_football_ace", "Nalanda Golden Boot", "Score 3+ goals in a Campus Football shootout", 350, 220, 0, 1),
        AchievementEntity("ach_parkour_pro", "Sky-Step Acrobat", "Reach a Parkour summit platform", 400, 250, 0, 1),
        AchievementEntity("ach_explorer_12", "Grand Explorer", "Collect 12 heritage collectibles across HM City", 700, 450, 0, 12)
    )

    fun initialCollectibles(): List<CollectibleEntity> = listOf(
        CollectibleEntity("col_01", DistrictId.RESIDENTIAL.name, "Shanti Brass Diya", -128f, -94f),
        CollectibleEntity("col_02", DistrictId.RESIDENTIAL.name, "Terrace Peacock Lamp", -102f, -132f),
        CollectibleEntity("col_03", DistrictId.INDIAN_BAZAAR.name, "Bazaar Spice Lantern", -18f, -128f),
        CollectibleEntity("col_04", DistrictId.CITY_CENTRE.name, "Rajpath Golden Emblem", 0f, 18f),
        CollectibleEntity("col_05", DistrictId.CITY_CENTRE.name, "Heritage Sandstone Seal", 24f, -18f),
        CollectibleEntity("col_06", DistrictId.ENTERTAINMENT.name, "Masti Neon Cassette", 126f, -94f),
        CollectibleEntity("col_07", DistrictId.GREEN_PARK.name, "Bagh Golden Lotus", -124f, 94f),
        CollectibleEntity("col_08", DistrictId.GREEN_PARK.name, "Banyan Tree Charm", -100f, 128f),
        CollectibleEntity("col_09", DistrictId.VEHICLE_DISTRICT.name, "Raftar Golden Sparkplug", 28f, 128f),
        CollectibleEntity("col_10", DistrictId.COMBAT_ARENA.name, "Akhaada Valor Medal", 132f, 94f),
        // New District Collectibles
        CollectibleEntity("col_11", DistrictId.TRANSIT_HUB.name, "Shatabdi Brass Whistle", -214f, 12f),
        CollectibleEntity("col_12", DistrictId.CIVIC_SERVICES.name, "HM Civic Badge", 168f, 12f),
        CollectibleEntity("col_13", DistrictId.UNIVERSITY_CAMPUS.name, "Nalanda Scroll of Wisdom", -202f, -206f),
        CollectibleEntity("col_14", DistrictId.EAST_SUBURBS.name, "Kaveri Terracotta Lamp", 192f, -186f),
        CollectibleEntity("col_15", DistrictId.RIVERFRONT.name, "Nadi Ghat Silver Bell", 216f, 180f),
        CollectibleEntity("col_16", DistrictId.RIVERFRONT.name, "Suspension Bridge Compass", 240f, 2f)
    )
}
