package de.frechsack.simplescanner.ui

import androidx.compose.ui.res.stringResource
import de.frechsack.simplescanner.R
import android.text.format.Formatter
import android.util.Patterns
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.frechsack.simplescanner.data.ExportOptions
import de.frechsack.simplescanner.data.PdfQuality
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Composable
fun RenameDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename)) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun PdfQuality.labelRes() = when (this) {
    PdfQuality.ORIGINAL -> R.string.quality_original
    PdfQuality.HIGH -> R.string.quality_high
    PdfQuality.MEDIUM -> R.string.quality_medium
    PdfQuality.SMALL -> R.string.quality_small
}

/** Auswahl von Qualität und Graustufen vor dem Teilen; zeigt die geschätzte Dateigröße je Stufe. */
@Composable
fun ExportDialog(
    initial: ExportOptions,
    initialRecipient: String,
    estimate: suspend (ExportOptions) -> Long,
    onDismiss: () -> Unit,
    /** [viaEmail] = true: Mail-App an [recipient] öffnen, sonst normales Teilen-Menü. */
    onConfirm: (options: ExportOptions, recipient: String, viaEmail: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var quality by remember { mutableStateOf(initial.quality) }
    var gray by remember { mutableStateOf(initial.grayscale) }
    var recipient by remember { mutableStateOf(initialRecipient) }
    val recipientValid = Patterns.EMAIL_ADDRESS.matcher(recipient.trim()).matches()
    val sizes by produceState(emptyMap<PdfQuality, Long>(), gray) {
        value = PdfQuality.entries.associateWith { estimate(ExportOptions(it, gray)) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column {
                PdfQuality.entries.forEach { q ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = quality == q, role = Role.RadioButton, onClick = { quality = q })
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = quality == q, onClick = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(stringResource(q.labelRes()))
                            sizes[q]?.let {
                                Text(
                                    stringResource(R.string.size_estimate, Formatter.formatShortFileSize(context, it)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = gray, role = Role.Switch, onValueChange = { gray = it })
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.grayscale))
                    Switch(checked = gray, onCheckedChange = null)
                }
                OutlinedTextField(
                    value = recipient,
                    onValueChange = { recipient = it },
                    label = { Text(stringResource(R.string.email_recipient)) },
                    singleLine = true,
                    isError = recipient.isNotBlank() && !recipientValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    enabled = recipientValid,
                    onClick = { onConfirm(ExportOptions(quality, gray), recipient.trim(), true) },
                ) { Text(stringResource(R.string.send_email)) }
                TextButton(onClick = { onConfirm(ExportOptions(quality, gray), recipient.trim(), false) }) {
                    Text(stringResource(R.string.share))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
