package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.multiplayer.GuestIdentity
import com.example.ui.theme.CoralCrimson
import com.example.ui.theme.EmeraldHealth
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.IndigoCard
import com.example.ui.theme.IndigoNight
import com.example.ui.theme.SaffronGold
import com.example.ui.theme.TealBazaar
import com.example.viewmodel.PersistentUiState

private enum class EntryTab(val label: String) {
    GUEST("Play as Guest"),
    SIGNUP("Create Account"),
    LOGIN("Login")
}

@Composable
fun MainMenuScreen(
    persistent: PersistentUiState,
    guestIdentity: GuestIdentity,
    isOnlineEntering: Boolean,
    onlineEntryError: String?,
    forgotPasswordStatus: String?,
    onPlayAsGuest: (String) -> Unit,
    onCreateAccount: (String, String, String, String) -> Unit,
    onLoginAccount: (String, String) -> Unit,
    onEnterExistingOnlineSession: () -> Unit,
    onOpenUpgradeModal: () -> Unit,
    onLogoutAccount: () -> Unit,
    onForgotPassword: (String) -> Unit,
    onClearForgotPasswordStatus: () -> Unit,
    onClearOnlineEntryError: () -> Unit,
    onContinueOffline: () -> Unit,
    onNewGame: (String) -> Unit,
    onOpenAvatarCreator: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenOwnerConsole: () -> Unit,
    onClaimDailyReward: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(EntryTab.GUEST) }
    var showNewGameDialog by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }

    var newPlayerName by remember(persistent.profile.playerName) {
        mutableStateOf(persistent.profile.playerName)
    }
    var guestNameInput by remember(guestIdentity.displayName, persistent.profile.playerName) {
        mutableStateOf(guestIdentity.displayName.ifBlank { persistent.profile.playerName })
    }
    var signupName by remember { mutableStateOf("") }
    var signupEmail by remember { mutableStateOf("") }
    var signupPassword by remember { mutableStateOf("") }
    var signupConfirm by remember { mutableStateOf("") }

    var loginEmail by remember { mutableStateOf(guestIdentity.email.orEmpty()) }
    var loginPassword by remember { mutableStateOf("") }
    var forgotEmail by remember { mutableStateOf(guestIdentity.email.orEmpty()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IndigoNight)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hm_city_hero_1796528673770),
            contentDescription = "HM City Skyline",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            IndigoNight.copy(alpha = 0.52f),
                            IndigoNight.copy(alpha = 0.86f),
                            IndigoNight.copy(alpha = 0.97f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = TealBazaar.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(99.dp),
                        modifier = Modifier.border(1.dp, TealBazaar.copy(alpha = 0.55f), RoundedCornerShape(99.dp))
                    ) {
                        Text(
                            text = "ONLINE + OFFLINE 3D WORLD",
                            style = MaterialTheme.typography.labelLarge,
                            color = TealBazaar,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        color = SaffronGold.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(99.dp)
                    ) {
                        Text(
                            text = "12 DISTRICTS • 36 MISSIONS",
                            style = MaterialTheme.typography.labelSmall,
                            color = SaffronGold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Title
                Column {
                    Text(
                        text = "HM WORLD",
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Explore HM City • Live Online Multiplayer or Play Offline",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Active Restored Online Identity Card (if already signed in)
                if (guestIdentity.isAuthenticated) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = IndigoCard.copy(alpha = 0.94f)),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TealBazaar.copy(alpha = 0.65f), MaterialTheme.shapes.medium)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${guestIdentity.displayName} (${guestIdentity.playerId})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (guestIdentity.isGuest) "Guest Online Identity" else "Registered Account • ${guestIdentity.email.orEmpty()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TealBazaar
                                    )
                                }
                                Surface(
                                    color = if (guestIdentity.isGuest) SaffronGold.copy(alpha = 0.18f) else EmeraldHealth.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text(
                                        text = guestIdentity.accountType.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (guestIdentity.isGuest) SaffronGold else EmeraldHealth,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = onEnterExistingOnlineSession,
                                enabled = !isOnlineEntering,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("enter_existing_online_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                if (isOnlineEntering) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = IndigoNight)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Connecting...")
                                } else {
                                    Icon(Icons.Filled.Public, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("ENTER ONLINE WORLD", fontWeight = FontWeight.Bold)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (guestIdentity.isGuest) {
                                    OutlinedButton(
                                        onClick = onOpenUpgradeModal,
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("menu_upgrade_guest_button")
                                    ) {
                                        Icon(Icons.Filled.Upgrade, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Upgrade Account", color = SaffronGold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = onLogoutAccount,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("logout_account_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = CoralCrimson, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Log Out", color = CoralCrimson)
                                }
                            }
                        }
                    }
                } else {
                    // Clean 3-Option Online Entry Card (No Server URL configuration for players)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = IndigoCard.copy(alpha = 0.92f)),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, SaffronGold.copy(alpha = 0.45f), MaterialTheme.shapes.medium)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                EntryTab.entries.forEach { tab ->
                                    FilterChip(
                                        selected = selectedTab == tab,
                                        onClick = {
                                            selectedTab = tab
                                            onClearOnlineEntryError()
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.weight(1f).testTag("entry_tab_${tab.name.lowercase()}")
                                    )
                                }
                            }

                            when (selectedTab) {
                                EntryTab.GUEST -> {
                                    Text(
                                        text = "Instant Entry — receive a unique HM-G ID automatically.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TealBazaar
                                    )
                                    OutlinedTextField(
                                        value = guestNameInput,
                                        onValueChange = { if (it.length <= 20) guestNameInput = it },
                                        label = { Text("Player Display Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("guest_name_input")
                                    )
                                    if (!onlineEntryError.isNullOrBlank()) {
                                        Text(onlineEntryError, style = MaterialTheme.typography.bodySmall, color = CoralCrimson)
                                    }
                                    Button(
                                        onClick = { onPlayAsGuest(guestNameInput) },
                                        enabled = !isOnlineEntering && guestNameInput.trim().length >= 3,
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("play_as_guest_button"),
                                        colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                                        shape = MaterialTheme.shapes.medium
                                    ) {
                                        if (isOnlineEntering) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = IndigoNight)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Joining City...")
                                        } else {
                                            Icon(Icons.Filled.Public, contentDescription = null)
                                            Spacer(Modifier.width(8.dp))
                                            Text("PLAY AS GUEST", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                EntryTab.SIGNUP -> {
                                    Text(
                                        text = "Instant registration — No OTP or email verification required.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EmeraldHealth
                                    )
                                    OutlinedTextField(
                                        value = signupName,
                                        onValueChange = { if (it.length <= 20) signupName = it },
                                        label = { Text("Display Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("signup_name_input")
                                    )
                                    OutlinedTextField(
                                        value = signupEmail,
                                        onValueChange = { signupEmail = it },
                                        label = { Text("Email Address") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("signup_email_input")
                                    )
                                    OutlinedTextField(
                                        value = signupPassword,
                                        onValueChange = { signupPassword = it },
                                        label = { Text("Password (6+ characters)") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("signup_password_input")
                                    )
                                    OutlinedTextField(
                                        value = signupConfirm,
                                        onValueChange = { signupConfirm = it },
                                        label = { Text("Confirm Password") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("signup_confirm_input")
                                    )
                                    if (!onlineEntryError.isNullOrBlank()) {
                                        Text(onlineEntryError, style = MaterialTheme.typography.bodySmall, color = CoralCrimson)
                                    }
                                    Button(
                                        onClick = { onCreateAccount(signupName, signupEmail, signupPassword, signupConfirm) },
                                        enabled = !isOnlineEntering && signupName.trim().length >= 3 && signupEmail.isNotBlank() && signupPassword.length >= 6,
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("create_account_button"),
                                        colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                                        shape = MaterialTheme.shapes.medium
                                    ) {
                                        if (isOnlineEntering) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = IndigoNight)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Creating Account...")
                                        } else {
                                            Icon(Icons.Filled.PersonAdd, contentDescription = null)
                                            Spacer(Modifier.width(8.dp))
                                            Text("CREATE ACCOUNT & PLAY", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                EntryTab.LOGIN -> {
                                    Text(
                                        text = "Restore your permanent HM-P profile, coins, garage & progress.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TealBazaar
                                    )
                                    OutlinedTextField(
                                        value = loginEmail,
                                        onValueChange = { loginEmail = it },
                                        label = { Text("Email Address") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("login_email_input")
                                    )
                                    OutlinedTextField(
                                        value = loginPassword,
                                        onValueChange = { loginPassword = it },
                                        label = { Text("Password") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("login_password_input")
                                    )
                                    if (!onlineEntryError.isNullOrBlank()) {
                                        Text(onlineEntryError, style = MaterialTheme.typography.bodySmall, color = CoralCrimson)
                                    }
                                    Button(
                                        onClick = { onLoginAccount(loginEmail, loginPassword) },
                                        enabled = !isOnlineEntering && loginEmail.isNotBlank() && loginPassword.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("login_and_play_button"),
                                        colors = ButtonDefaults.buttonColors(containerColor = SaffronGold, contentColor = IndigoNight),
                                        shape = MaterialTheme.shapes.medium
                                    ) {
                                        if (isOnlineEntering) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = IndigoNight)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Signing In...")
                                        } else {
                                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null)
                                            Spacer(Modifier.width(8.dp))
                                            Text("LOGIN AND PLAY", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(
                                            onClick = {
                                                forgotEmail = loginEmail
                                                onClearForgotPasswordStatus()
                                                showForgotDialog = true
                                            },
                                            modifier = Modifier.testTag("forgot_password_button")
                                        ) {
                                            Text("Forgot Password?", color = TealBazaar)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Local Profile Card + Offline Continue
                Card(
                    colors = CardDefaults.cardColors(containerColor = IndigoCard.copy(alpha = 0.88f)),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, IndigoBorder, MaterialTheme.shapes.medium)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = persistent.profile.playerName,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = "Level ${persistent.profile.level} • ${persistent.profile.totalMissionsCompleted} Missions • ${persistent.vehicles.count { it.isOwned }} Vehicles",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(SaffronGold.copy(alpha = 0.16f))
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Filled.Stars, contentDescription = "Coins", tint = SaffronGold, modifier = Modifier.size(18.dp))
                            Text(
                                text = "${persistent.profile.coins}",
                                style = MaterialTheme.typography.titleMedium,
                                color = SaffronGold
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onContinueOffline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("continue_game_button"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = TealBazaar)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (persistent.profile.hasStartedGame) "PLAY OFFLINE / CONTINUE STORY" else "PLAY OFFLINE MODE",
                        style = MaterialTheme.typography.titleMedium,
                        color = TealBazaar
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showNewGameDialog = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("new_game_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Game")
                    }
                    OutlinedButton(
                        onClick = onOpenAvatarCreator,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("avatar_creator_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Filled.Face, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Avatar 3D")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onClaimDailyReward,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("daily_reward_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Daily Gift")
                    }
                    OutlinedButton(
                        onClick = onOpenAchievements,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("achievements_menu_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = TealBazaar, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stats")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("settings_menu_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Settings")
                    }
                    OutlinedButton(
                        onClick = onOpenOwnerConsole,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("owner_login_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = SaffronGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Owner Login")
                    }
                }

                Text(
                    text = "Sessions are protected with AES-256-GCM encryption on this device. Offline mode works anytime with Room SQLite.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }

    if (showNewGameDialog) {
        AlertDialog(
            onDismissRequest = { showNewGameDialog = false },
            title = { Text("Start New Offline Career") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Starting a new game resets coins, missions, vehicles, and collectibles in local Room SQLite. Choose your citizen name:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = newPlayerName,
                        onValueChange = { if (it.length <= 18) newPlayerName = it },
                        label = { Text("Citizen Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_game_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewGameDialog = false
                        onNewGame(newPlayerName)
                    },
                    modifier = Modifier.testTag("confirm_new_game_button")
                ) {
                    Text("Start Fresh")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewGameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text("Reset Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter the email registered with your HM World account:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = forgotEmail,
                        onValueChange = { forgotEmail = it },
                        label = { Text("Account Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("forgot_email_input")
                    )
                    if (!forgotPasswordStatus.isNullOrBlank()) {
                        Text(
                            text = forgotPasswordStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = SaffronGold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onForgotPassword(forgotEmail) },
                    enabled = !isOnlineEntering && forgotEmail.isNotBlank()
                ) {
                    Text("Request Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}
