package app.taskdav.ui.common

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.taskdav.R
import app.taskdav.reminder.Reminders

data class ReminderPreset(val labelRes: Int, val minutesBefore: Long)

/** Shared "how long before" presets. */
val ReminderPresets: List<ReminderPreset> = listOf(
    ReminderPreset(R.string.quick_add_reminder_at, 0),
    ReminderPreset(R.string.quick_add_reminder_5m, 5),
    ReminderPreset(R.string.quick_add_reminder_10m, 10),
    ReminderPreset(R.string.quick_add_reminder_15m, 15),
    ReminderPreset(R.string.quick_add_reminder_30m, 30),
    ReminderPreset(R.string.quick_add_reminder_1h, 60),
    ReminderPreset(R.string.quick_add_reminder_2h, 120),
    ReminderPreset(R.string.quick_add_reminder_1d, 1440),
    ReminderPreset(R.string.quick_add_reminder_2d, 2880),
    ReminderPreset(R.string.quick_add_reminder_1w, 10080),
)

private fun customMinutes(amount: String, unit: Int): Long? {
    val n = amount.toLongOrNull() ?: return null
    if (n <= 0) return null
    val factor = when (unit) {
        0 -> 1L
        1 -> 60L
        else -> 1440L
    }
    return runCatching { Math.multiplyExact(n, factor) }.getOrNull()
}

/** Human label for a set of minutes-before offsets, including values outside the presets. */
@Composable
fun reminderLabel(offsets: Set<Long>): String {
    if (offsets.isEmpty()) return stringResource(R.string.quick_add_reminder_none)
    if (offsets.size > 1) return stringResource(R.string.reminder_count, offsets.size)
    val minutes = offsets.first()
    ReminderPresets.firstOrNull { it.minutesBefore == minutes }?.let {
        return stringResource(it.labelRes)
    }
    return when {
        minutes % 1440L == 0L ->
            stringResource(R.string.reminder_before_days, minutes / 1440L)
        minutes % 60L == 0L ->
            stringResource(R.string.reminder_before_hours, minutes / 60L)
        else -> stringResource(R.string.reminder_before_minutes, minutes)
    }
}

/** Compact row that opens [ReminderPickerDialog]. */
@Composable
fun ReminderSummaryRow(
    offsets: Set<Long>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Outlined.Notifications,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
        Text(
            stringResource(R.string.quick_add_reminder),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            reminderLabel(offsets),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderPickerDialog(
    initialOffsets: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(initialOffsets) }
    var customMode by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(2) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val custom = if (customMode) customMinutes(amount, unit) else null
    val effective = selected + setOfNotNull(custom)
    val customInvalid = customMode && amount.isNotBlank() && custom == null
    val customOnly = selected.filter { value -> ReminderPresets.none { it.minutesBefore == value } }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.quick_add_reminder),
                    style = MaterialTheme.typography.titleMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selected.isEmpty() && !customMode,
                        onClick = {
                            selected = emptySet()
                            customMode = false
                            amount = ""
                        },
                        label = { Text(stringResource(R.string.quick_add_reminder_none)) },
                    )
                    ReminderPresets.forEach { preset ->
                        val value = preset.minutesBefore
                        FilterChip(
                            selected = value in selected,
                            onClick = {
                                selected = if (value in selected) {
                                    selected - value
                                } else {
                                    selected + value
                                }
                            },
                            label = { Text(stringResource(preset.labelRes)) },
                        )
                    }
                    FilterChip(
                        selected = customMode,
                        onClick = { customMode = true },
                        label = { Text(stringResource(R.string.quick_add_reminder_custom)) },
                    )
                }
                if (customOnly.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        customOnly.forEach { offset ->
                            InputChip(
                                selected = true,
                                onClick = { selected = selected - offset },
                                label = { Text(reminderLabel(setOf(offset))) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.height(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }
                if (customMode) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { raw -> amount = raw.filter { it.isDigit() }.take(12) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.quick_add_reminder_amount)) },
                        singleLine = true,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(
                            R.string.quick_add_unit_minutes,
                            R.string.quick_add_unit_hours,
                            R.string.quick_add_unit_days,
                        ).forEachIndexed { index, labelRes ->
                            FilterChip(
                                selected = unit == index,
                                onClick = { unit = index },
                                label = { Text(stringResource(labelRes)) },
                            )
                        }
                    }
                    if (customInvalid) {
                        Text(
                            stringResource(R.string.quick_add_reminder_invalid),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (custom != null) {
                        TextButton(
                            onClick = {
                                selected = selected + custom
                                amount = ""
                                customMode = false
                            },
                        ) {
                            Text(stringResource(R.string.action_add))
                        }
                    }
                }
                Text(
                    reminderLabel(effective),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(
                        onClick = {
                            if (effective.isNotEmpty() &&
                                Build.VERSION.SDK_INT >= 33 &&
                                !Reminders.canNotify(context)
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            onConfirm(effective)
                        },
                        enabled = !customInvalid,
                    ) {
                        Text(stringResource(R.string.action_ok))
                    }
                }
            }
        }
    }
}
