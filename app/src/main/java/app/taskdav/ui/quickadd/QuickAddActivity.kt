package app.taskdav.ui.quickadd

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.taskdav.R
import app.taskdav.TaskDavApp
import app.taskdav.caldav.IcalMapper
import app.taskdav.data.LocaleHelper
import app.taskdav.domain.TaskEditorState
import app.taskdav.domain.TaskRepository
import app.taskdav.reminder.Reminders
import app.taskdav.sync.CalDavSyncWorker
import app.taskdav.ui.common.InlineDateTimePicker
import app.taskdav.ui.common.ItemColorPicker
import app.taskdav.ui.common.ProvideAppLocale
import app.taskdav.ui.theme.TaskDavTheme
import app.taskdav.widget.WidgetUpdater
import kotlinx.coroutines.launch
import java.util.Calendar

/** Small popup opened from the calendar widget to create an event or task. */
class QuickAddActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TaskDavApp
        val day = intent.getLongExtra(EXTRA_DAY, System.currentTimeMillis())
        val kind = intent.getStringExtra(EXTRA_KIND)
        setContent {
            ProvideAppLocale(language = LocaleHelper.current(app)) {
                TaskDavTheme {
                    QuickAddDialog(
                        app = app,
                        initialDay = day,
                        initialEvent = kind != "task",
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_DAY = "app.taskdav.EXTRA_QUICK_ADD_DAY"
        const val EXTRA_KIND = "app.taskdav.EXTRA_QUICK_ADD_KIND"

        fun defaultTime(dayMillis: Long): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = dayMillis
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            val now = System.currentTimeMillis()
            val todayStart = app.taskdav.ui.calendar.CalendarViewModel.startOfDay(now)
            val dayStart = app.taskdav.ui.calendar.CalendarViewModel.startOfDay(dayMillis)
            // Only nudge into the future when the chosen day is today (or past).
            return if (dayStart <= todayStart && start <= now) now + 3_600_000L else start
        }
    }
}

private data class ReminderOption(val labelRes: Int, val minutesBefore: Int?)

private val reminderOptions = listOf(
    ReminderOption(R.string.quick_add_reminder_none, null),
    ReminderOption(R.string.quick_add_reminder_at, 0),
    ReminderOption(R.string.quick_add_reminder_5m, 5),
    ReminderOption(R.string.quick_add_reminder_10m, 10),
    ReminderOption(R.string.quick_add_reminder_15m, 15),
    ReminderOption(R.string.quick_add_reminder_30m, 30),
    ReminderOption(R.string.quick_add_reminder_1h, 60),
    ReminderOption(R.string.quick_add_reminder_2h, 120),
    ReminderOption(R.string.quick_add_reminder_1d, 1440),
    ReminderOption(R.string.quick_add_reminder_2d, 2880),
    ReminderOption(R.string.quick_add_reminder_1w, 10080),
)

@Composable
private fun QuickAddDialog(
    app: TaskDavApp,
    initialDay: Long,
    initialEvent: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isEvent by remember { mutableStateOf(initialEvent) }
    var title by remember { mutableStateOf("") }
    var whenMillis by remember { mutableStateOf(QuickAddActivity.defaultTime(initialDay)) }
    var colorArgb by remember { mutableStateOf<Int?>(null) }
    var reminderMinutes by remember { mutableStateOf<Long?>(null) }
    var customSelected by remember { mutableStateOf(false) }
    var customAmount by remember { mutableStateOf("") }
    var customUnit by remember { mutableStateOf(0) } // 0 = minutos, 1 = horas, 2 = dias
    var saving by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            reminderMinutes = null
            customSelected = false
        }
    }

    fun customMinutes(): Long? {
        val amount = customAmount.toLongOrNull() ?: return null
        if (amount <= 0) return null
        val factor = when (customUnit) {
            0 -> 1L
            1 -> 60L
            else -> 1440L
        }
        return runCatching { Math.multiplyExact(amount, factor) }.getOrNull()
    }

    fun save() {
        val summary = title.trim()
        if (summary.isEmpty() || saving) return
        if (customSelected && customMinutes() == null) {
            errorRes = R.string.quick_add_reminder_invalid
            return
        }
        val minutes = if (customSelected) customMinutes() else reminderMinutes
        val reminderAt = minutes?.let { m ->
            runCatching { Math.subtractExact(whenMillis, Math.multiplyExact(m, 60_000L)) }
                .getOrNull()
        }
        if (minutes != null && reminderAt == null) {
            errorRes = R.string.quick_add_reminder_past
            return
        }
        if (reminderAt != null && reminderAt <= System.currentTimeMillis()) {
            errorRes = R.string.quick_add_reminder_past
            return
        }
        saving = true
        errorRes = null
        scope.launch {
            try {
                val collections = app.repository.getCollections().filter {
                    it.enabled && it.href != TaskRepository.PHONE_COLLECTION_HREF
                }
                val target = if (isEvent) {
                    collections.firstOrNull { it.supportsVevent }
                } else {
                    collections.firstOrNull { it.supportsVtodo }
                }
                if (target == null) {
                    errorRes = R.string.quick_add_no_list
                    saving = false
                    return@launch
                }
                if (isEvent) {
                    app.repository.createEvent(
                        collectionId = target.id,
                        summary = summary,
                        startMillis = whenMillis,
                        endMillis = whenMillis + 3_600_000L,
                        colorArgb = colorArgb,
                        reminderOffsets = minutes?.let { listOf(it) },
                    )
                } else {
                    app.repository.createOrUpdateTask(
                        TaskEditorState(
                            uid = IcalMapper.newUid(),
                            collectionId = target.id,
                            summary = summary,
                            dueMillis = whenMillis,
                            colorArgb = colorArgb,
                            reminderOffsets = minutes?.let { setOf(it) },
                        ),
                    )
                }
                CalDavSyncWorker.enqueueNow(context)
                app.repository.tryPushLocalChanges()
                WidgetUpdater.updateAllNow(context)
                onClose()
            } catch (_: Exception) {
                saving = false
                errorRes = R.string.quick_add_save_error
            }
        }
    }

    Dialog(onDismissRequest = onClose) {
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isEvent,
                        onClick = { isEvent = false },
                        label = { Text(stringResource(R.string.editor_type_task)) },
                    )
                    FilterChip(
                        selected = isEvent,
                        onClick = { isEvent = true },
                        label = { Text(stringResource(R.string.quick_add_event)) },
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.quick_add_title_field)) },
                    singleLine = true,
                )
                InlineDateTimePicker(
                    label = stringResource(R.string.event_editor_when),
                    valueMillis = whenMillis,
                    onValueChange = { whenMillis = it },
                )
                ItemColorPicker(selected = colorArgb, onSelect = { colorArgb = it })
                Text(
                    stringResource(R.string.quick_add_reminder),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    reminderOptions.forEach { option ->
                        FilterChip(
                            selected = !customSelected && reminderMinutes == option.minutesBefore?.toLong(),
                            onClick = {
                                customSelected = false
                                reminderMinutes = option.minutesBefore?.toLong()
                                if (option.minutesBefore != null &&
                                    Build.VERSION.SDK_INT >= 33 &&
                                    !Reminders.canNotify(context)
                                ) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            label = { Text(stringResource(option.labelRes)) },
                        )
                    }
                    FilterChip(
                        selected = customSelected,
                        onClick = {
                            customSelected = true
                            reminderMinutes = null
                            if (Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(context)) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        label = { Text(stringResource(R.string.quick_add_reminder_custom)) },
                    )
                }
                if (customSelected) {
                    OutlinedTextField(
                        value = customAmount,
                        onValueChange = { raw ->
                            customAmount = raw.filter { it.isDigit() }.take(12)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.quick_add_reminder_amount)) },
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            R.string.quick_add_unit_minutes,
                            R.string.quick_add_unit_hours,
                            R.string.quick_add_unit_days,
                        ).forEachIndexed { index, labelRes ->
                            FilterChip(
                                selected = customUnit == index,
                                onClick = { customUnit = index },
                                label = { Text(stringResource(labelRes)) },
                            )
                        }
                    }
                }
                if (errorRes != null) {
                    Text(
                        stringResource(errorRes!!),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onClose) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(onClick = ::save, enabled = title.isNotBlank() && !saving) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}
