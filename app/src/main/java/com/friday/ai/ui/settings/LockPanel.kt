package com.friday.ai.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.friday.ai.command.LockPolicy
import com.friday.ai.service.lock.LockScreen
import com.friday.ai.ui.theme.ArcCyan
import com.friday.ai.ui.theme.ErrorColor
import com.friday.ai.ui.theme.HudNote
import com.friday.ai.ui.theme.HudOutlinedButton
import com.friday.ai.ui.theme.HudPanel
import com.friday.ai.ui.theme.HudReadout
import com.friday.ai.ui.theme.HudSwitchRow
import org.koin.androidx.compose.koinViewModel

private val choices = listOf(
    Triple(
        LockPolicy.Level.SAFE_ONLY, "Safe actions only",
        "Music, alarms, flashlight and weather. Calls and messages require unlocking."
    ),
    Triple(
        LockPolicy.Level.VOICE, "After voice verification",
        "Your enrolled voice profile verifies you; otherwise Android requests unlocking."
    ),
    Triple(
        LockPolicy.Level.UNLOCK, "Only after unlocking",
        "Calls and messages always require fingerprint, face or PIN first."
    )
)

@Composable
fun LockPanel(viewModel: LockLevelViewModel = koinViewModel()) {
    val context = LocalContext.current
    val level by viewModel.level.collectAsStateWithLifecycle()
    var fullScreen by remember { mutableStateOf(LockScreen.fullScreenAllowed(context)) }
    var notifications by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val outcome by LockScreen.lastOutcome.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        fullScreen = LockScreen.fullScreenAllowed(context)
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }

    HudPanel("Lock screen", index = 14) {
        HudNote(
            "Choose what MAX can do while the phone is locked. Unlocking uses Android itself: " +
                "MAX does not see or store your PIN."
        )
        choices.forEach { (option, title, note) ->
            HudSwitchRow(
                title = title,
                subtitle = note,
                checked = level == option,
                enabled = true,
                onChange = { on -> if (on) viewModel.choose(option) }
            )
        }
        HudNote(
            "The lock screen only shows MAX activity: listening, processing or responding. " +
                "Your words and reply appear only after unlocking for details."
        )
        HudReadout(
            "Notifications",
            if (notifications) "ALLOWED" else "DISABLED",
            valueColor = if (notifications) ArcCyan else ErrorColor
        )
        HudReadout(
            "Full-screen notifications",
            if (fullScreen) "ALLOWED" else "NOT ALLOWED",
            valueColor = if (fullScreen) ArcCyan else ErrorColor
        )
        HudReadout("Last display", outcomeText(outcome))
        if (!fullScreen || !notifications) {
            HudNote(
                "To display replies and the unlock screen over the lock screen, " +
                    "allow MAX full-screen notifications."
            )
            HudOutlinedButton(onClick = { openFullScreenSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                Text("Allow full-screen notifications")
            }
        }
    }
}

/** What the last attempt really showed — an allowed permission alone proves nothing. */
private fun outcomeText(outcome: LockScreen.Outcome?): String = when (outcome) {
    null -> "NOT YET"
    LockScreen.Outcome.ACTIVITY_VISIBLE -> "PANEL VISIBLE"
    LockScreen.Outcome.NOTIFICATION_ONLY -> "NOTIFICATION ONLY"
    LockScreen.Outcome.FSI_DENIED -> "NOTIFICATION (NO FULL SCREEN)"
    LockScreen.Outcome.NOTIFICATIONS_BLOCKED -> "VOICE ONLY"
    LockScreen.Outcome.FAILED -> "FAILED"
}

private fun openFullScreenSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
    } else {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
