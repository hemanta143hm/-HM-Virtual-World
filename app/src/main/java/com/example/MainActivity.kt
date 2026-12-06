package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AvatarCreatorScreen
import com.example.ui.GamePlayScreen
import com.example.ui.MainMenuScreen
import com.example.ui.ModalHost
import com.example.ui.theme.HmWorldTheme
import com.example.ui.theme.IndigoNight
import com.example.ui.theme.SaffronGold
import com.example.viewmodel.AppScreen
import com.example.viewmodel.HmWorldViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: HmWorldViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HmWorldTheme {
                val screen by viewModel.screen.collectAsStateWithLifecycle()
                val persistent by viewModel.persistent.collectAsStateWithLifecycle()
                val hud by viewModel.hudState.collectAsStateWithLifecycle()
                val modal by viewModel.modal.collectAsStateWithLifecycle()
                val toast by viewModel.toastMessage.collectAsStateWithLifecycle()
                val dialogueNpc by viewModel.activeDialogueNpc.collectAsStateWithLifecycle()
                val missionBanner by viewModel.missionCompleteBanner.collectAsStateWithLifecycle()
                val guestIdentity by viewModel.guestIdentity.collectAsStateWithLifecycle()
                val isOnlineEntering by viewModel.isOnlineEntering.collectAsStateWithLifecycle()
                val onlineEntryError by viewModel.onlineEntryError.collectAsStateWithLifecycle()
                val forgotPasswordStatus by viewModel.forgotPasswordStatus.collectAsStateWithLifecycle()

                Box(modifier = Modifier.fillMaxSize()) {
                    when (screen) {
                        AppScreen.MAIN_MENU -> {
                            MainMenuScreen(
                                persistent = persistent,
                                guestIdentity = guestIdentity,
                                isOnlineEntering = isOnlineEntering,
                                onlineEntryError = onlineEntryError,
                                forgotPasswordStatus = forgotPasswordStatus,
                                onPlayAsGuest = { name -> viewModel.enterWorldAsGuest(name) },
                                onCreateAccount = { name, email, pass, confirm ->
                                    viewModel.registerPermanentAccount(name, email, pass, confirm)
                                },
                                onLoginAccount = { email, pass ->
                                    viewModel.loginPermanentAccount(email, pass)
                                },
                                onEnterExistingOnlineSession = { viewModel.enterWithExistingOnlineSession() },
                                onOpenUpgradeModal = { viewModel.openModal(com.example.viewmodel.GameModal.ACCOUNT_UPGRADE) },
                                onLogoutAccount = { viewModel.logoutAccount() },
                                onForgotPassword = { email -> viewModel.forgotPassword(email) },
                                onClearForgotPasswordStatus = { viewModel.clearForgotPasswordStatus() },
                                onClearOnlineEntryError = { viewModel.clearOnlineEntryError() },
                                onContinueOffline = { viewModel.continueGame(connectOnline = false) },
                                onNewGame = { name -> viewModel.startNewGame(name, persistent.avatar) },
                                onOpenAvatarCreator = { viewModel.openAvatarCreator() },
                                onOpenSettings = { viewModel.openModal(com.example.viewmodel.GameModal.SETTINGS) },
                                onOpenAchievements = { viewModel.openModal(com.example.viewmodel.GameModal.STATS_ACHIEVEMENTS) },
                                onOpenOwnerConsole = { viewModel.openModal(com.example.viewmodel.GameModal.OWNER_CONSOLE) },
                                onClaimDailyReward = { viewModel.claimDailyReward() }
                            )
                            ModalHost(modal, viewModel, persistent, hud, dialogueNpc)
                        }
                        AppScreen.AVATAR_CREATOR -> {
                            AvatarCreatorScreen(
                                initialAvatar = persistent.avatar,
                                initialPlayerName = persistent.profile.playerName,
                                onSave = { avatar, name -> viewModel.saveAvatarAndReturn(avatar, name) },
                                onBack = { viewModel.exitToMainMenu() }
                            )
                        }
                        AppScreen.PLAYING -> {
                            GamePlayScreen(
                                viewModel = viewModel,
                                persistent = persistent,
                                hud = hud,
                                modal = modal,
                                dialogueNpc = dialogueNpc,
                                missionCompleteBanner = missionBanner
                            )
                        }
                    }

                    if (toast != null) {
                        Surface(
                            color = IndigoNight.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(99.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                        ) {
                            Text(
                                text = toast ?: "",
                                style = MaterialTheme.typography.labelLarge,
                                color = SaffronGold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppPaused()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }
}
