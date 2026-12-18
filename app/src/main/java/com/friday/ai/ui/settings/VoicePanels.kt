package com.friday.ai.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.friday.ai.core.VoiceProfile
import com.friday.ai.service.FridayNotificationListener
import com.friday.ai.service.VoiceCalibrator
import com.friday.ai.service.VoskModelManager
import com.friday.ai.ui.theme.ArcCyan
import com.friday.ai.ui.theme.ErrorColor
import com.friday.ai.ui.theme.HudBackground
import com.friday.ai.ui.theme.HudButton
import com.friday.ai.ui.theme.HudLabelStyle
import com.friday.ai.ui.theme.HudNote
import com.friday.ai.ui.theme.HudOutlinedButton
import com.friday.ai.ui.theme.HudPanel
import com.friday.ai.ui.theme.HudReadout
import com.friday.ai.ui.theme.HudStatus
import com.friday.ai.ui.theme.HudSwitchRow
import com.friday.ai.ui.theme.HudTopBar
import com.friday.ai.ui.theme.OnBackground
import com.friday.ai.ui.theme.hudFieldColors
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/* The voice panels of Settings: wake word, calibration and the owner's voice profile. */

@Composable
internal fun VoicePanel(viewModel: SettingsViewModel, say: (String) -> Unit) {
    val context = LocalContext.current
    val wakeWordEnabled by viewModel.wakeWordEnabled.collectAsStateWithLifecycle()
    val modelState by viewModel.modelDownloadState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.all { it }) {
            if (Settings.canDrawOverlays(context)) {
                viewModel.onWakeWordToggle(true)
            } else {
                openOverlaySettings(context)
                say(OVERLAY_HINT)
            }
        }
    }

    HudPanel("Voice", index = 2) {
        VoiceModelState(modelState, onDownload = viewModel::downloadVoiceModel)
        HudSwitchRow(
            title = "Wake word (Пятница)",
            subtitle = "Listens for the wake word and opens the panel over any app",
            checked = wakeWordEnabled,
            enabled = modelState is VoskModelManager.DownloadState.Ready || wakeWordEnabled,
            onChange = { enabled ->
                when {
                    !enabled -> viewModel.onWakeWordToggle(false)
                    modelState !is VoskModelManager.DownloadState.Ready -> say("Download the voice model first")
                    !wakePermissionsGranted(context) -> permissionLauncher.launch(wakePermissions())
                    !Settings.canDrawOverlays(context) -> {
                        openOverlaySettings(context)
                        say(OVERLAY_HINT)
                    }
                    else -> {
                        viewModel.onWakeWordToggle(true)
                        // Asked once, right when it starts mattering.
                        if (isBatteryRestricted(context)) requestBatteryExemption(context)
                    }
                }
            }
        )
        WakeHealthStatus(visible = wakeWordEnabled)
        BackgroundWorkStatus(visible = wakeWordEnabled)
        HudNote(
            "Side button: select MAX as your digital assistant and long press to call it, " +
                "even when wake word detection is off. On Samsung: Advanced features → Side button → " +
                "Press and hold → Digital assistant."
        )
        HudOutlinedButton(
            onClick = { com.friday.ai.ui.openDefaultAssistantSettings(context) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Select digital assistant")
        }
    }
}

@Composable
private fun VoiceModelState(state: VoskModelManager.DownloadState, onDownload: () -> Unit) {
    when (state) {
        is VoskModelManager.DownloadState.NotDownloaded -> {
            HudReadout("Wake word model", "NOT INSTALLED", valueColor = ErrorColor)
            HudOutlinedButton(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                Text("Download voice model (~45 MB)")
            }
        }
        is VoskModelManager.DownloadState.Downloading -> {
            HudReadout("Wake word model", "DOWNLOADING ${state.progress}%")
            LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
        }
        is VoskModelManager.DownloadState.Extracting -> {
            HudReadout("Wake word model", "EXTRACTING")
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        is VoskModelManager.DownloadState.Ready -> HudReadout("Wake word model", "READY", valueColor = ArcCyan)
        is VoskModelManager.DownloadState.Error -> {
            HudReadout("Wake word model", "ERROR", valueColor = ErrorColor)
            HudNote(state.message)
            HudOutlinedButton(onClick = onDownload, modifier = Modifier.fillMaxWidth()) { Text("Retry download") }
        }
    }
}

@Composable
internal fun CalibrationPanel(viewModel: SettingsViewModel) {
    val phase by viewModel.calibrationPhase.collectAsStateWithLifecycle()
    val energy by viewModel.calibrationEnergy.collectAsStateWithLifecycle()
    val isCalibrated by viewModel.isCalibrated.collectAsStateWithLifecycle()
    val result by viewModel.calibrationResult.collectAsStateWithLifecycle()
    val message by viewModel.calibrationMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Without the microphone the run would only report it unavailable; asking first is kinder.
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.startCalibration()
    }

    HudPanel("Calibration", index = 3) {
        HudNote("Adjusts MAX to your voice and ambient noise for reliable wake word detection.")
        val current = phase
        if (current != null) {
            Text(phaseText(current), style = MaterialTheme.typography.titleMedium, color = ArcCyan)
            LinearProgressIndicator(progress = { phaseProgress(current) }, modifier = Modifier.fillMaxWidth())
            HudReadout("Level", "%.0f".format(energy))
            HudOutlinedButton(onClick = viewModel::cancelCalibration, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        } else {
            message?.let { HudNote(it) }
            HudButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.startCalibration() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isCalibrated || message != null) "Recalibrate" else "Calibrate")
            }
        }
        val r = result
        if (isCalibrated && current == null && r != null) {
            HudReadout("Background noise", "%.0f".format(r.ambientNoise))
            HudReadout("Your voice", "%.0f".format(r.speechEnergy))
            HudReadout("Wake word threshold", "%.0f".format(r.wakeWordThreshold))
            HudReadout("Speech threshold", "%.0f".format(r.whisperThreshold))
        } else if (isCalibrated && current == null) {
            HudReadout("Status", "CALIBRATED", valueColor = ArcCyan)
        }
    }
}

private fun phaseText(phase: VoiceCalibrator.Phase): String = when (phase) {
    VoiceCalibrator.Phase.MEASURING_SILENCE -> "Stay quiet… measuring ambient noise"
    VoiceCalibrator.Phase.WAITING_FOR_SPEECH -> "Now say something, for example: open the camera"
    VoiceCalibrator.Phase.MEASURING_SPEECH -> "Keep speaking… measuring your voice"
    VoiceCalibrator.Phase.DONE -> "Done"
}

private fun phaseProgress(phase: VoiceCalibrator.Phase): Float = when (phase) {
    VoiceCalibrator.Phase.MEASURING_SILENCE -> 0.25f
    VoiceCalibrator.Phase.WAITING_FOR_SPEECH -> 0.5f
    VoiceCalibrator.Phase.MEASURING_SPEECH -> 0.75f
    VoiceCalibrator.Phase.DONE -> 1f
}

@Composable
internal fun VoiceProfilePanel(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val profile by viewModel.voiceProfile.collectAsStateWithLifecycle()
    val enrolment by viewModel.enrolment.collectAsStateWithLifecycle()
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.enrollVoice()
    }

    HudPanel("Voice profile", index = 4) {
        val current = profile
        HudReadout(
            "Access",
            when {
                current == null -> "ANY VOICE"
                !current.coversCommands -> "WAKE WORD ONLY"
                else -> "ONLY YOU"
            },
            valueColor = if (current?.coversCommands == true) ArcCyan else ErrorColor
        )
        HudNote(profileText(current))
        // The last checks, so a rejection has a reason: the score against the bar.
        val checks by com.friday.ai.service.voice.VoiceChecks.recent.collectAsStateWithLifecycle()
        checks.take(3).forEach { c ->
            HudReadout(
                if (c.what == "wake word") "Wake word (Пятница)" else "Command",
                "%.2f / %.2f %s".format(c.score, c.threshold, if (c.passed) "✓" else "✗"),
                valueColor = if (c.passed) ArcCyan else ErrorColor
            )
        }
        if (enrolment.total > 0) {
            LinearProgressIndicator(
                progress = { enrolment.recorded.toFloat() / enrolment.total },
                modifier = Modifier.fillMaxWidth()
            )
            Text("${enrolment.recorded} / ${enrolment.total}", style = HudLabelStyle, color = ArcCyan)
        }
        enrolment.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enrolment.recording) ArcCyan else OnBackground
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.enrollVoice() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                enabled = !enrolment.recording,
                modifier = Modifier.weight(1f)
            ) { Text(if (current == null) "Enroll voice" else "Re-enroll") }
            if (current != null) {
                HudOutlinedButton(onClick = viewModel::clearVoiceProfile, enabled = !enrolment.recording) {
                    Text("Reset")
                }
            }
        }
        HudNote(
            "Enroll where you normally use MAX: a profile recorded in silence may not recognize you in a car."
        )
    }
}

private fun profileText(profile: VoiceProfile.Profile?): String = when {
    profile == null ->
        "MAX currently responds to any voice. Enroll your voice with " +
            "${VoiceProfile.ENROLMENT_PHRASES.size} short phrases to restrict responses to your voice."
    !profile.coversCommands ->
        "The profile covers only the wake word, so only wake-up is verified. " +
            "Re-enroll to verify subsequent commands as well."
    else ->
        "Both wake-up and commands are verified. Phrases: ${profile.sampleCount}, " +
            "threshold %.2f, recording similarity %.2f.".format(profile.threshold, profile.cohesion)
}

private const val OVERLAY_HINT = "Allow display over other apps and enable again"

private fun wakePermissions(): Array<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

private fun wakePermissionsGranted(context: Context): Boolean = wakePermissions().all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

private fun openOverlaySettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
    )
}
