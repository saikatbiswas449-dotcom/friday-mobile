package com.friday.ai.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.friday.ai.data.backup.SettingsArchive
import com.friday.ai.data.backup.SettingsTransfer
import com.friday.ai.ui.theme.HudButton
import com.friday.ai.ui.theme.HudOutlinedButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.koin.androidx.compose.koinViewModel

/** "Transfer to another phone": export everything to one encrypted file, or import one. */
@Composable
fun TransferSection(viewModel: TransferViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Which file the passphrase dialog is for, and whether it's an export (asks twice).
    var asking by remember { mutableStateOf<Pair<Uri, Boolean>?>(null) }

    val createFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> uri?.let { asking = it to true } }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { asking = it to false }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Groq key, voice profile, memory, learned commands, history and settings in one " +
                "password-encrypted file. Save it and open it on your new phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(
                onClick = { createFile.launch("friday-${today()}.friday") },
                enabled = state !is TransferViewModel.State.Working,
                modifier = Modifier.weight(1f)
            ) { Text("Export") }
            HudOutlinedButton(
                onClick = { openFile.launch(arrayOf("*/*")) },
                enabled = state !is TransferViewModel.State.Working,
                modifier = Modifier.weight(1f)
            ) { Text("Import") }
        }
        when (val s = state) {
            TransferViewModel.State.Working -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            is TransferViewModel.State.Done ->
                Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
            is TransferViewModel.State.Failed ->
                Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            else -> Unit
        }
    }

    asking?.let { (uri, export) ->
        PassphraseDialog(
            export = export,
            onDismiss = { asking = null },
            onConfirm = { pass ->
                asking = null
                if (export) viewModel.export(uri, pass) else viewModel.open(uri, pass)
            }
        )
    }
    (state as? TransferViewModel.State.Review)?.let { review ->
        ReviewDialog(review.summary, onConfirm = viewModel::confirmImport, onDismiss = viewModel::dismiss)
    }
}

@Composable
private fun PassphraseDialog(export: Boolean, onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val longEnough = pass.length >= SettingsArchive.MIN_PASSPHRASE
    val ok = longEnough && (!export || pass == repeat)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (export) "Set file password" else "File password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (export) {
                    Text(
                        "Nobody can open the file without this password. It cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = pass, onValueChange = { pass = it }, singleLine = true,
                    label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(),
                    supportingText = if (export && pass.isNotEmpty() && !longEnough) {
                        { Text("At least ${SettingsArchive.MIN_PASSPHRASE} characters") }
                    } else null
                )
                if (export) {
                    OutlinedTextField(
                        value = repeat, onValueChange = { repeat = it }, singleLine = true,
                        label = { Text("Repeat password") }, visualTransformation = PasswordVisualTransformation(),
                        isError = repeat.isNotEmpty() && repeat != pass
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pass.toCharArray()) }, enabled = ok) {
                Text(if (export) "Save" else "Open")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ReviewDialog(summary: SettingsTransfer.Summary, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace everything on this phone?") },
        text = {
            Column {
                Text("File from ${date(summary.createdAt)}, MAX ${summary.appVersion}:")
                Spacer(Modifier.height(8.dp))
                Text("• Groq key: ${if (summary.hasApiKey) "present" else "absent"}")
                Text("• voice profile: ${if (summary.hasVoiceProfile) "present" else "absent"}")
                Text("• memory facts: ${summary.memories}")
                Text("• learned commands: ${summary.learnedCommands}")
                Text("• history messages: ${summary.chatMessages}")
                Text("• errands: ${summary.errands}")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Current settings, memory and history will be replaced. Gmail, if connected, " +
                        "may require signing in again.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Replace") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun date(millis: Long): String = SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("ru")).format(Date(millis))
