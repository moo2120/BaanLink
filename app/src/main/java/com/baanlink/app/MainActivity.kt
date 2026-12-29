package com.baanlink.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.baanlink.app.service.UpdateCheckState
import com.baanlink.app.ui.BaanLinkViewModel
import com.baanlink.app.ui.HomeScreen
import com.baanlink.app.ui.OnboardingScreen
import com.baanlink.app.ui.theme.BaanLinkTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: BaanLinkViewModel by viewModels()
    private var pendingInstallAfterPermission = false

    override fun onResume() {
        super.onResume()
        if (viewModel.config.value != null && !hasMissingRuntimePermissions()) {
            viewModel.ensureMeshHealthy()
        }
        viewModel.checkUpdatesIfDue()
        if (pendingInstallAfterPermission && viewModel.updateManager.canInstallApks()) {
            pendingInstallAfterPermission = false
            val ready = viewModel.updateState.value as? UpdateCheckState.ReadyToInstall
            if (ready != null) {
                triggerApkInstall(ready.apkFile)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val darkMode by viewModel.darkMode.collectAsState()
            val fontPreset by viewModel.fontScalePreset.collectAsState()
            val fontFamilyPreset by viewModel.fontFamilyPreset.collectAsState()

            // Dynamically adapt system status/nav bar icon contrast when switching Dark <-> Light mode
            LaunchedEffect(darkMode) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkMode) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkMode) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            BaanLinkTheme(
                darkTheme = darkMode,
                fontPreset = fontPreset,
                fontFamilyPreset = fontFamilyPreset
            ) {
                val config by viewModel.config.collectAsState()
                val messages by viewModel.visibleMessages.collectAsState()
                val latestSafety by viewModel.latestSafetyUpdates.collectAsState()
                val members by viewModel.familyMembers.collectAsState()
                val selectedTargetId by viewModel.selectedTargetId.collectAsState()
                val unreadCounts by viewModel.unreadCounts.collectAsState()
                val peers by viewModel.peers.collectAsState()
                val relays by viewModel.relayStatuses.collectAsState()
                val radioHealth by viewModel.radioHealth.collectAsState()
                val oemWizardCompleted by viewModel.oemWizardCompleted.collectAsState()
                val updateState by viewModel.updateState.collectAsState()
                val isRecording by viewModel.isRecordingVoice.collectAsState()
                val recordingSec by viewModel.recordingSeconds.collectAsState()
                val playingId by viewModel.playingMessageId.collectAsState()
                val isTransmittingPtt by viewModel.isTransmittingPtt.collectAsState()
                val isPttFallback by viewModel.isPttVoiceFallback.collectAsState()
                val pttElapsedSec by viewModel.pttElapsedSeconds.collectAsState()
                val pttAudioLevel by viewModel.pttAudioLevel.collectAsState()
                val incomingSpeaker by viewModel.incomingSpeaker.collectAsState()
                val isPttMuted by viewModel.isPttMuted.collectAsState()
                val statusBanner by viewModel.statusBanner.collectAsState()
                val apkServerUrl by viewModel.apkServerUrl.collectAsState()

                var missingPerms by remember { mutableStateOf(hasMissingRuntimePermissions()) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    missingPerms = hasMissingRuntimePermissions()
                    if (config != null) {
                        viewModel.startNetworking(forceRestart = true)
                    }
                }

                LaunchedEffect(config?.groupId) {
                    if (config != null) {
                        missingPerms = hasMissingRuntimePermissions()
                        if (missingPerms) {
                            permissionLauncher.launch(requiredRuntimePermissions().toTypedArray())
                        } else {
                            viewModel.startNetworking(forceRestart = false)
                        }
                    }
                }

                val activeConfig = config
                if (activeConfig == null) {
                    OnboardingScreen(
                        darkMode = darkMode,
                        onToggleDarkMode = viewModel::toggleDarkMode,
                        onCreateFamily = { familyName, nickname ->
                            viewModel.createFamily(familyName, nickname)
                        },
                        onJoinFamily = { input, nickname, onResult ->
                            viewModel.joinFamilyByInput(input, nickname, onResult)
                        }
                    )
                } else {
                    HomeScreen(
                        config = activeConfig,
                        darkMode = darkMode,
                        messages = messages,
                        latestSafetyUpdates = latestSafety,
                        members = members,
                        selectedTargetId = selectedTargetId,
                        unreadCounts = unreadCounts,
                        peers = peers,
                        relays = relays,
                        radioHealth = radioHealth,
                        oemWizardCompleted = oemWizardCompleted,
                        updateState = updateState,
                        isRecordingVoice = isRecording,
                        recordingSeconds = recordingSec,
                        playingMessageId = playingId,
                        isTransmittingPtt = isTransmittingPtt,
                        isPttVoiceFallback = isPttFallback,
                        pttElapsedSeconds = pttElapsedSec,
                        pttAudioLevel = pttAudioLevel,
                        incomingSpeaker = incomingSpeaker,
                        isPttMuted = isPttMuted,
                        statusBanner = statusBanner,
                        apkServerUrl = apkServerUrl,
                        missingPermissions = missingPerms,
                        onToggleDarkMode = viewModel::toggleDarkMode,
                        onSetFontFamily = viewModel::setFontFamilyPreset,
                        onRemoveMember = viewModel::removeMemberAsAdmin,
                        onClearAllMessages = viewModel::clearAllMessagesAsAdmin,
                        onRenameFamily = viewModel::renameFamilyAsAdmin,
                        onRenameSelf = viewModel::updateMyNickname,
                        onRenameMember = viewModel::renameMemberAsAdmin,
                        onUpdateMyIcon = viewModel::updateMyAvatarIcon,
                        onClaimAdmin = viewModel::claimAdminForLegacyGroup,
                        onRotateFamilyKey = viewModel::rotateFamilyKeyAsAdmin,
                        onRequestPermissions = {
                            permissionLauncher.launch(requiredRuntimePermissions().toTypedArray())
                        },
                        onRequestBatteryExemption = ::requestIgnoreBatteryOptimizations,
                        onOpenOemStandbySettings = {
                            com.baanlink.app.service.OemPowerHelper.openOemStandbySettings(this@MainActivity)
                        },
                        onCompleteOemWizard = viewModel::markOemWizardCompleted,
                        onDismissKillWarning = viewModel::clearUnexpectedKillWarning,
                        onSetAlwaysActiveStandby = viewModel::setAlwaysActiveStandby,
                        onSelectChannel = viewModel::selectChannel,
                        onSendText = viewModel::sendText,
                        onSendSafe = { viewModel.sendSafeCheckIn() },
                        onSendSos = viewModel::sendSosAlert,
                        onSendImage = viewModel::sendCompressedImage,
                        onStartVoiceRecord = viewModel::startVoiceRecording,
                        onStopVoiceRecord = viewModel::stopAndSendVoiceRecording,
                        onCancelVoiceRecord = viewModel::cancelVoiceRecording,
                        onTogglePlayVoice = viewModel::togglePlayVoice,
                        onPressWalkieTalkie = viewModel::onWalkieTalkiePress,
                        onReleaseWalkieTalkie = viewModel::onWalkieTalkieRelease,
                        onTogglePttMute = viewModel::setPttMuted,
                        onSetBatterySaver = viewModel::setBatterySaver,
                        onUpdateRelays = viewModel::updateRelays,
                        onReconnectAll = viewModel::reconnectAll,
                        onToggleApkHttpServer = viewModel::toggleApkHttpServer,
                        onCheckUpdates = viewModel::checkUpdatesManually,
                        onDownloadUpdate = { info ->
                            viewModel.downloadAndInstallUpdate(info) { apkFile ->
                                triggerApkInstall(apkFile)
                            }
                        },
                        onInstallDownloadedApk = {
                            val ready = viewModel.updateState.value as? UpdateCheckState.ReadyToInstall
                            if (ready != null) triggerApkInstall(ready.apkFile)
                        },
                        onDismissUpdate = viewModel::dismissUpdateBanner,
                        onLeaveFamily = viewModel::leaveFamily,
                        onClearBanner = viewModel::clearBanner
                    )
                }
            }
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    private fun triggerApkInstall(apkFile: File) {
        val um = viewModel.updateManager
        if (!um.canInstallApks()) {
            pendingInstallAfterPermission = true
            try {
                startActivity(um.buildInstallPermissionIntent())
            } catch (_: Exception) {
            }
            return
        }
        pendingInstallAfterPermission = false
        try {
            startActivity(um.buildInstallApkIntent(apkFile))
        } catch (_: Exception) {
        }
    }

    private fun requiredRuntimePermissions(): List<String> {
        val list = mutableListOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list += Manifest.permission.BLUETOOTH_SCAN
            list += Manifest.permission.BLUETOOTH_ADVERTISE
            list += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.NEARBY_WIFI_DEVICES
            list += Manifest.permission.POST_NOTIFICATIONS
        }
        return list
    }

    private fun hasMissingRuntimePermissions(): Boolean {
        return requiredRuntimePermissions().any { perm ->
            ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
        }
    }
}
