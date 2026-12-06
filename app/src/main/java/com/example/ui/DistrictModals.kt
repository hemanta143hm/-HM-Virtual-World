package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.example.viewmodel.PersistentUiState
import kotlin.random.Random

@Composable
internal fun HospitalModal(viewModel: HmWorldViewModel, persistent: PersistentUiState) {
    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("Sanjeevani City Hospital", "24/7 Emergency Medical Care", onClose = { viewModel.closeModal() })
        Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocalHospital, contentDescription = null, tint = CoralCrimson, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Dr. Kavita on Duty", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text("Health: ${persistent.profile.health} / ${persistent.profile.maxHealth} HP", style = MaterialTheme.typography.bodyMedium, color = TealBazaar)
                    }
                }
            }
            Button(
                onClick = { viewModel.healAtHospital() },
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("hospital_heal_button"),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealth, contentColor = IndigoNight)
            ) { Text("Complete Medical Checkup (Free Full Heal)") }
            OutlinedButton(onClick = { viewModel.acceptMission("m19_med_emergency") }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Start Mission: Sanjeevani Med-Express")
            }
            OutlinedButton(onClick = { viewModel.closeModal() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Step Outside")
            }
        }
    }
}

@Composable
internal fun PoliceStationModal(viewModel: HmWorldViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("HM Police Headquarters", "City Traffic & Public Safety Briefing", onClose = { viewModel.closeModal() })
        Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocalPolice, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Inspector Rana — City Watch", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text("Patrol jeeps & constables are active across Chandni Bazaar, Rajpath Chowk, and East Flyover.", style = MaterialTheme.typography.bodyMedium, color = TealBazaar)
                    }
                }
            }
            Button(
                onClick = { viewModel.acceptMission("m20_police_patrol") },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight)
            ) { Text("Start Mission: HM Police Highway Watch") }
            OutlinedButton(onClick = { viewModel.closeModal() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Return to Street")
            }
        }
    }
}

@Composable
internal fun RailwayStationModal(viewModel: HmWorldViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("HM Junction Railway Station", "Shatabdi Express & ISBT Commuter Concourse", onClose = { viewModel.closeModal() })
        Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Train, contentDescription = null, tint = TealBazaar, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Platform 1: Shatabdi Express", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text("Station Master Verma reports all regional commuter trains running on time.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Button(
                onClick = { viewModel.acceptMission("m17_rail_express") },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight)
            ) { Text("Start Mission: Shatabdi Platform Dispatch") }
            OutlinedButton(onClick = { viewModel.acceptMission("m18_bus_commuter_shuttle") }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Start Mission: ISBT Commuter Shuttle")
            }
            OutlinedButton(onClick = { viewModel.closeModal() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Exit Concourse")
            }
        }
    }
}

@Composable
internal fun PetrolPumpModal(viewModel: HmWorldViewModel, persistent: PersistentUiState) {
    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("Bharat Highway Fuel Station", "Refuel & Repair Owned Vehicles (25 Coins)", onClose = { viewModel.closeModal() })
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Available Coins: ${persistent.profile.coins}", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
            persistent.vehicles.filter { it.isOwned }.forEach { v ->
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text("Fuel: ${v.fuel.toInt()}% • Condition: ${v.durability}%", style = MaterialTheme.typography.bodyMedium, color = TealBazaar)
                        }
                        Button(
                            onClick = { viewModel.refuelVehicle(v.vehicleId) },
                            enabled = persistent.profile.coins >= 25
                        ) {
                            Icon(Icons.Filled.LocalGasStation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Refuel (25)")
                        }
                    }
                }
            }
            OutlinedButton(onClick = { viewModel.openModal(GameModal.GARAGE) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Filled.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Visit Raftar Customs Garage")
            }
        }
    }
}

@Composable
internal fun UniversityQuizModal(viewModel: HmWorldViewModel) {
    val questions = remember {
        listOf(
            Triple("Which river flows past Nadi Ghat on HM City's east side?", listOf("HM Sacred River", "Nile", "Thames"), 0),
            Triple("Which central landmark stands in the middle of Rajpath Chowk?", listOf("Ski Resort", "Rangoli Fountain", "Ice Rink"), 1),
            Triple("Which hub hosts the Shatabdi Express & ISBT buses?", listOf("HM Junction", "Akhaada Ring", "Bagh Pitch"), 0)
        )
    }
    var qIndex by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("Nalanda Tech University Quiz", "Pass 2/3 questions to earn +180 Coins & +130 XP", onClose = { viewModel.closeModal() })
        Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!finished) {
                val (prompt, options, correctIdx) = questions[qIndex]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.School, contentDescription = null, tint = EmeraldHealth, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Question ${qIndex + 1} of ${questions.size} • Score: $score", style = MaterialTheme.typography.titleMedium, color = SaffronGold)
                }
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Text(prompt, style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.padding(16.dp))
                }
                options.forEachIndexed { idx, opt ->
                    Button(
                        onClick = {
                            if (idx == correctIdx) score++
                            if (qIndex + 1 < questions.size) qIndex++ else finished = true
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) { Text(opt) }
                }
            } else {
                Text("Final Quiz Score: $score / ${questions.size}", style = MaterialTheme.typography.headlineMedium, color = SaffronGold)
                if (score >= 2) {
                    Button(
                        onClick = { viewModel.submitQuizPass() },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealth, contentColor = IndigoNight)
                    ) { Text("Claim Honors Reward (+180 Coins)") }
                } else {
                    Button(
                        onClick = { qIndex = 0; score = 0; finished = false },
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) { Text("Retry Lecture Quiz") }
                }
            }
        }
    }
}

@Composable
internal fun GardenCafeModal(viewModel: HmWorldViewModel, persistent: PersistentUiState) {
    val menu = remember {
        listOf(
            Triple("Masala Chai", 25, 20),
            Triple("Madras Filter Coffee", 30, 25),
            Triple("Hot Samosa Plate", 45, 35),
            Triple("Sweet Mango Lassi", 50, 40),
            Triple("Paneer Tikka Roll", 70, 55)
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader(
            title = "Bagh Garden Chai & Snacks Café",
            subtitle = "Coins: ${persistent.profile.coins} • HP: ${persistent.profile.health}/${persistent.profile.maxHealth}",
            onClose = { viewModel.closeModal() }
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocalCafe, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Bagh Terrace Hangout", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(
                            "Grab warm chai, coffee, or snacks and share a bench by the Lotus Lake.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TealBazaar
                        )
                    }
                }
            }

            menu.forEach { (itemName, price, heal) ->
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(itemName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text("Restores +$heal HP", style = MaterialTheme.typography.bodySmall, color = EmeraldHealth)
                        }
                        Button(
                            onClick = { viewModel.orderCafeTreat(itemName, price, heal) },
                            enabled = persistent.profile.coins >= price,
                            colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                            modifier = Modifier.testTag("cafe_order_${itemName.lowercase().replace(' ', '_')}")
                        ) {
                            Text("$price Coins")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { viewModel.closeModal() },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Back to Bagh Garden") }
        }
    }
}

@Composable
internal fun CricketMiniGameModal(viewModel: HmWorldViewModel) {
    var multiplayerMode by remember { mutableStateOf(false) }
    var ballsLeft by remember { mutableIntStateOf(6) }
    var runs by remember { mutableIntStateOf(0) }
    var lastShot by remember { mutableStateOf("Tap Bat Shot to face the delivery!") }

    val cricketState by viewModel.multiplayerCricketState.collectAsStateWithLifecycle()
    val guest by viewModel.guestIdentity.collectAsStateWithLifecycle()
    val connStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()

    fun playBall(power: Int) {
        if (ballsLeft <= 0) return
        ballsLeft--
        val roll = Random.nextInt(100)
        val scored = when (power) {
            2 -> when {
                roll < 28 -> 6
                roll < 55 -> 4
                roll < 78 -> 2
                else -> 0
            }
            else -> when {
                roll < 20 -> 4
                roll < 55 -> 2
                roll < 88 -> 1
                else -> 0
            }
        }
        runs += scored
        lastShot = when (scored) {
            6 -> "MASSIVE SIXER! (+6 Runs)"
            4 -> "CRACKING BOUNDARY! (+4 Runs)"
            2 -> "Quick brace! (+2 Runs)"
            1 -> "Sharp single! (+1 Run)"
            else -> "Dot ball — good delivery! (+0)"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("Bagh Gully Cricket Pitch", "Solo Super Over or Team Saffron vs Team Teal", onClose = { viewModel.closeModal() })
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = !multiplayerMode,
                    onClick = { multiplayerMode = false },
                    label = { Text("Solo Super Over") },
                    modifier = Modifier.weight(1f).testTag("cricket_mode_solo")
                )
                FilterChip(
                    selected = multiplayerMode,
                    onClick = { multiplayerMode = true },
                    label = { Text("Team Match (Online)") },
                    modifier = Modifier.weight(1f).testTag("cricket_mode_team")
                )
            }

            if (!multiplayerMode) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Runs: $runs", style = MaterialTheme.typography.headlineMedium, color = SaffronGold)
                    Text("Balls Left: $ballsLeft", style = MaterialTheme.typography.headlineMedium, color = TealBazaar)
                }
                Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SportsCricket, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(lastShot, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    }
                }
                if (ballsLeft > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { playBall(1) },
                            modifier = Modifier.weight(1f).height(54.dp)
                        ) { Text("Placed Shot (Safe)") }
                        Button(
                            onClick = { playBall(2) },
                            modifier = Modifier.weight(1f).height(54.dp).testTag("cricket_loft_shot"),
                            colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight)
                        ) { Text("Lofted Sixer!") }
                    }
                } else {
                    Text("Over Complete! Total Score: $runs Runs", style = MaterialTheme.typography.headlineLarge, color = SaffronGold)
                    Button(
                        onClick = { viewModel.submitCricketScore(runs) },
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("cricket_claim_button")
                    ) { Text("Claim Coins & XP") }
                }
            } else {
                if (connStatus != ConnectionStatus.ONLINE || !guest.isAuthenticated) {
                    Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Connect online as a Guest or Registered Account to join real players on the Bagh Garden Gully Cricket pitch!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralCrimson,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    val myScore = cricketState.players.firstOrNull { it.playerId == guest.playerId }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = IndigoCard),
                            modifier = Modifier.weight(1f).border(1.dp, SaffronGold, MaterialTheme.shapes.medium)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("TEAM SAFFRON", style = MaterialTheme.typography.labelLarge, color = SaffronGold)
                                Text("${cricketState.saffronRuns}", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                            }
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = IndigoCard),
                            modifier = Modifier.weight(1f).border(1.dp, TealBazaar, MaterialTheme.shapes.medium)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("TEAM TEAL", style = MaterialTheme.typography.labelLarge, color = TealBazaar)
                                Text("${cricketState.tealRuns}", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                            }
                        }
                    }

                    Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Status: ${cricketState.status}", style = MaterialTheme.typography.labelLarge, color = EmeraldHealth)
                            Text(cricketState.lastPlayText, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            cricketState.winnerTeam?.let { w ->
                                Text(w, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = SaffronGold)
                            }
                        }
                    }

                    if (myScore == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { viewModel.cricketJoinTeam("SAFFRON") },
                                colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("cricket_join_saffron")
                            ) { Text("Join Saffron") }
                            Button(
                                onClick = { viewModel.cricketJoinTeam("TEAL") },
                                colors = ButtonDefaults.buttonColors(containerColor = TealBazaar, contentColor = IndigoNight),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("cricket_join_teal")
                            ) { Text("Join Teal") }
                        }
                    } else {
                        Text(
                            text = "You: Team ${myScore.team} • ${myScore.runs} runs (${myScore.balls}/6 balls)",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (myScore.team == "SAFFRON") SaffronGold else TealBazaar
                        )
                        when (cricketState.status) {
                            "LOBBY" -> {
                                Button(
                                    onClick = { viewModel.cricketStartMatch() },
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("cricket_start_match"),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealth, contentColor = IndigoNight)
                                ) { Text("Start Team Match") }
                            }
                            "ACTIVE" -> {
                                if (myScore.balls < 6) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = { viewModel.cricketPlayShot(lofted = false) },
                                            modifier = Modifier.weight(1f).height(50.dp)
                                        ) { Text("Ground Shot") }
                                        Button(
                                            onClick = { viewModel.cricketPlayShot(lofted = true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                                            modifier = Modifier.weight(1f).height(50.dp)
                                        ) { Text("Lofted Sixer!") }
                                    }
                                } else {
                                    Text("Your over is done! Waiting for remaining batters.", style = MaterialTheme.typography.bodyMedium, color = TealBazaar)
                                }
                            }
                            "FINISHED" -> {
                                Button(
                                    onClick = { viewModel.cricketResetLobby() },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) { Text("Play Another Match") }
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.cricketLeaveLobby() },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) { Text("Leave Match Lobby") }
                    }

                    if (cricketState.players.isNotEmpty()) {
                        Text("Players on Pitch", style = MaterialTheme.typography.titleSmall, color = TealBazaar)
                        cricketState.players.forEach { p ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${p.displayName} (${p.team})", style = MaterialTheme.typography.bodySmall, color = Color.White)
                                Text("${p.runs} runs (${p.balls}/6)", style = MaterialTheme.typography.bodySmall, color = SaffronGold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FootballMiniGameModal(viewModel: HmWorldViewModel) {
    var kicksLeft by remember { mutableIntStateOf(5) }
    var goals by remember { mutableIntStateOf(0) }
    var resultText by remember { mutableStateOf("Pick Left, Center, or Right corner to shoot!") }

    fun takeKick(dir: Int) {
        if (kicksLeft <= 0) return
        kicksLeft--
        val keeperDir = Random.nextInt(3)
        if (dir != keeperDir || Random.nextInt(10) < 3) {
            goals++
            resultText = "GOAL! Screamer into the net!"
        } else {
            resultText = "SAVED! The keeper guessed the corner!"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModalHeader("Campus Football Shootout", "Score 3+ Goals out of 5 Kicks", onClose = { viewModel.closeModal() })
        Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Goals: $goals", style = MaterialTheme.typography.headlineMedium, color = EmeraldHealth)
                Text("Kicks Left: $kicksLeft", style = MaterialTheme.typography.headlineMedium, color = SaffronGold)
            }
            Card(colors = CardDefaults.cardColors(containerColor = IndigoCard), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SportsSoccer, contentDescription = null, tint = EmeraldHealth, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(resultText, style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
            }
            if (kicksLeft > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Left Top", "Center", "Right Top").forEachIndexed { idx, label ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(84.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(IndigoCard)
                                .border(1.5.dp, EmeraldHealth, MaterialTheme.shapes.medium)
                                .clickable { takeKick(idx) }
                                .testTag("football_kick_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                    }
                }
            } else {
                Text("Shootout Finished: $goals / 5 Goals!", style = MaterialTheme.typography.headlineLarge, color = SaffronGold)
                Button(
                    onClick = { viewModel.submitFootballGoals(goals) },
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("football_claim_button")
                ) { Text("Claim Coins & XP") }
            }
        }
    }
}
