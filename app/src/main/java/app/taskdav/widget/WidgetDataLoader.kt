package app.taskdav.widget

import android.content.Context
import app.taskdav.R
import app.taskdav.TaskDavApp
import app.taskdav.data.EventEntity
import app.taskdav.data.LocaleHelper
import app.taskdav.domain.EventRecurrence
import app.taskdav.domain.TaskTreeBuilder
import app.taskdav.ui.calendar.CalendarViewModel
import app.taskdav.ui.common.DateFormats
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class AgendaRange { WEEK, MONTH }

data class WidgetEventRow(
    val id: Long,
    val title: String,
    val timeLabel: String,
    val colorArgb: Int? = null,
)

data class WidgetTaskRow(
    val id: Long,
    val title: String,
    val dueLabel: String?,
    val overdue: Boolean,
    val colorArgb: Int? = null,
)

data class WidgetNoteRow(
    val id: Long,
    val title: String,
    val subtitle: String?,
)

data class CalendarWidgetModel(
    val headerDate: String,
    val events: List<WidgetEventRow>,
)

data class AgendaWidgetModel(
    val range: AgendaRange,
    val headerTitle: String,
    val subtitle: String,
    val events: List<WidgetEventRow>,
)

data class TasksWidgetModel(
    val openCount: Int,
    val tasks: List<WidgetTaskRow>,
)

data class NotesWidgetModel(
    val notes: List<WidgetNoteRow>,
)

data class WidgetEventEntry(
    val title: String,
    val colorArgb: Int?,
)

data class WidgetDayCell(
    val dayStart: Long,
    val label: String,
    val inRange: Boolean,
    val isToday: Boolean,
    val entries: List<WidgetEventEntry>,
)

data class AgendaRow(
    val id: Long,
    val title: String,
    val timeLabel: String,
    val colorArgb: Int?,
    val isTask: Boolean,
)

data class CalendarPageModel(
    val headerTitle: String,
    val subtitle: String,
    val weekLabels: List<String>,
    val cells: List<WidgetDayCell>,
    val rowsByDay: Map<Long, List<AgendaRow>>,
    val dayLabels: Map<Long, String>,
    val defaultDay: Long,
)

object WidgetDataLoader {
    /** Resources + dates follow the in-app language preference. */
    private fun localized(context: Context): Context = LocaleHelper.wrap(context)

    private fun locale(context: Context): Locale = LocaleHelper.localeOf(context)

    suspend fun loadCalendar(context: Context): CalendarWidgetModel {
        val strings = localized(context)
        val app = context.applicationContext as TaskDavApp
        val now = System.currentTimeMillis()
        val todayStart = CalendarViewModel.startOfDay(now)
        val tomorrowStart = todayStart + TimeUnit.DAYS.toMillis(1)
        val events = app.database.events().getActive()
        val today = EventRecurrence.expandAll(events, todayStart, tomorrowStart)
            .sortedBy { it.dtStartMillis ?: Long.MAX_VALUE }
        val loc = locale(context)
        val header = SimpleDateFormat("EEE, MMM d", loc).format(Date(todayStart))
        return CalendarWidgetModel(
            headerDate = header,
            events = today.map { event ->
                WidgetEventRow(
                    id = event.id xor (event.dtStartMillis ?: 0L),
                    title = event.summary.ifBlank {
                        strings.getString(R.string.widget_fallback_event)
                    },
                    timeLabel = when {
                        event.allDay -> strings.getString(R.string.all_day)
                        event.dtStartMillis != null -> DateFormats.time(strings, event.dtStartMillis)
                        else -> "—"
                    },
                    colorArgb = event.colorArgb,
                )
            },
        )
    }

    suspend fun loadAgenda(context: Context, range: AgendaRange): AgendaWidgetModel {
        val strings = localized(context)
        val loc = locale(context)
        val app = context.applicationContext as TaskDavApp
        val now = System.currentTimeMillis()
        val (rangeEnd, header, subtitle) = when (range) {
            AgendaRange.WEEK -> {
                val weekStart = CalendarViewModel.startOfWeek(now)
                val end = weekStart + TimeUnit.DAYS.toMillis(7)
                val endLabel = SimpleDateFormat("MMM d", loc)
                    .format(Date(end - TimeUnit.DAYS.toMillis(1)))
                val startLabel = SimpleDateFormat("MMM d", loc).format(Date(now))
                AgendaBounds(
                    end,
                    strings.getString(R.string.widget_subtitle_this_week),
                    "$startLabel – $endLabel",
                )
            }
            AgendaRange.MONTH -> {
                val monthStart = CalendarViewModel.startOfMonth(now)
                val cal = Calendar.getInstance().apply {
                    timeInMillis = monthStart
                    add(Calendar.MONTH, 1)
                }
                val end = cal.timeInMillis
                val monthLabel = SimpleDateFormat("MMMM yyyy", loc).format(Date(monthStart))
                AgendaBounds(
                    end,
                    monthLabel,
                    strings.getString(R.string.widget_subtitle_this_month),
                )
            }
        }
        val events = app.database.events().getActive()
        // From now forward only — skip earlier days this week/month and events that already ended.
        val expanded = EventRecurrence.expandAll(events, now, rangeEnd)
            .filter { event -> eventStillRelevant(event, now) }
            .sortedBy { it.dtStartMillis ?: Long.MAX_VALUE }
        val dayFmt = SimpleDateFormat("EEE d", loc)
        return AgendaWidgetModel(
            range = range,
            headerTitle = header,
            subtitle = subtitle,
            events = expanded.map { event ->
                val startMillis = event.dtStartMillis
                val day = startMillis?.let { dayFmt.format(Date(it)) } ?: ""
                val time = when {
                    event.allDay -> strings.getString(R.string.all_day)
                    startMillis != null -> DateFormats.time(strings, startMillis)
                    else -> "—"
                }
                WidgetEventRow(
                    id = event.id xor (startMillis ?: 0L),
                    title = event.summary.ifBlank {
                        strings.getString(R.string.widget_fallback_event)
                    },
                    timeLabel = if (day.isBlank()) time else "$day · $time",
                    colorArgb = event.colorArgb,
                )
            },
        )
    }

    /** True while the occurrence has not finished (ongoing or future). */
    private fun eventStillRelevant(event: EventEntity, now: Long): Boolean {
        val start = event.dtStartMillis ?: return false
        val end = event.dtEndMillis?.takeIf { it > start }
            ?: if (event.allDay) {
                start + TimeUnit.DAYS.toMillis(1)
            } else {
                start + TimeUnit.HOURS.toMillis(1)
            }
        return end > now
    }

    suspend fun loadTasks(context: Context): TasksWidgetModel {
        val strings = localized(context)
        val app = context.applicationContext as TaskDavApp
        val todayStart = CalendarViewModel.startOfDay(System.currentTimeMillis())
        val collections = app.database.collections().getAll().associateBy { it.id }
        // Same tree as the Tasks screen (completed included), filtered only after
        // flatten so orphan re-parenting and sibling order match what the user sees.
        val forest = TaskTreeBuilder.buildForest(
            tasks = app.database.tasks().getActive(),
            collections = collections,
        )
        val ordered = TaskTreeBuilder.flatten(forest)
            .map { it.task }
            .filter { !it.isCategory && !TaskTreeBuilder.isCompleted(it) }

        return TasksWidgetModel(
            openCount = ordered.size,
            tasks = ordered.map { task ->
                val dueDay = task.dueMillis?.let(CalendarViewModel::startOfDay)
                WidgetTaskRow(
                    id = task.id,
                    title = task.summary.ifBlank {
                        strings.getString(R.string.widget_fallback_task)
                    } + (TaskTreeBuilder.repeatLabel(task)?.let { " $it" } ?: ""),
                    dueLabel = task.dueMillis?.let { DateFormats.date(strings, it) },
                    overdue = dueDay != null && dueDay < todayStart,
                    colorArgb = task.colorArgb,
                )
            },
        )
    }

    suspend fun loadNotes(context: Context): NotesWidgetModel {
        val strings = localized(context)
        val app = context.applicationContext as TaskDavApp
        val notes = app.repository.observeRecentNotes(40).first()
        return NotesWidgetModel(
            notes = notes.map { note ->
                WidgetNoteRow(
                    id = note.id,
                    title = note.summary.ifBlank {
                        strings.getString(R.string.widget_fallback_note)
                    },
                    subtitle = note.description?.takeIf { it.isNotBlank() }
                        ?.lineSequence()?.firstOrNull()?.take(80),
                )
            },
        )
    }

    /** Month grid (42 cells) or week strip (7 cells) plus the agenda of every day. */
    suspend fun loadCalendarPage(context: Context, range: AgendaRange): CalendarPageModel {
        val strings = localized(context)
        val loc = locale(context)
        val app = context.applicationContext as TaskDavApp
        val now = System.currentTimeMillis()
        val todayStart = CalendarViewModel.startOfDay(now)
        val monthStart = CalendarViewModel.startOfMonth(now)
        val monthEnd = Calendar.getInstance().apply {
            timeInMillis = monthStart
            add(Calendar.MONTH, 1)
        }.timeInMillis

        val pageStart: Long
        val dayCount: Int
        val headerTitle: String
        val subtitle: String
        if (range == AgendaRange.MONTH) {
            pageStart = CalendarViewModel.startOfWeek(monthStart)
            dayCount = 42
            headerTitle = SimpleDateFormat("MMMM yyyy", loc).format(Date(monthStart))
            subtitle = strings.getString(R.string.widget_subtitle_this_month)
        } else {
            pageStart = CalendarViewModel.startOfWeek(now)
            dayCount = 7
            val startLabel = SimpleDateFormat("MMM d", loc).format(Date(pageStart))
            val weekEnd = Calendar.getInstance().apply {
                timeInMillis = pageStart
                add(Calendar.DAY_OF_MONTH, 6)
            }.timeInMillis
            val endLabel = SimpleDateFormat("MMM d", loc).format(Date(weekEnd))
            headerTitle = "$startLabel – $endLabel"
            subtitle = strings.getString(R.string.widget_subtitle_this_week)
        }
        // Day starts via Calendar.add so DST transitions keep local midnight.
        val days = (0 until dayCount).map { i ->
            Calendar.getInstance().apply {
                timeInMillis = pageStart
                add(Calendar.DAY_OF_MONTH, i)
            }.timeInMillis
        }
        val pageEnd = Calendar.getInstance().apply {
            timeInMillis = days.last()
            add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis

        val collections = app.database.collections().getAll()
        val colorByCollection = collections.associate { it.id to it.colorArgb }
        val events = EventRecurrence.expandAll(
            app.database.events().getActive(),
            pageStart,
            pageEnd,
        )
        val tasks = app.database.tasks().getActive()
            .filter { !it.isCategory && !it.deleted && !TaskTreeBuilder.isCompleted(it) }

        val rowsByDay = days.associateWith { day ->
            val dayEnd = Calendar.getInstance().apply {
                timeInMillis = day
                add(Calendar.DAY_OF_MONTH, 1)
            }.timeInMillis
            val sorted = buildList {
                events.filter { CalendarViewModel.overlapsDay(it, day, dayEnd) }.forEach { e ->
                    val start = e.dtStartMillis
                    add(
                        (start ?: Long.MAX_VALUE) to AgendaRow(
                            id = e.id xor (start ?: 0L),
                            title = e.summary.ifBlank {
                                strings.getString(R.string.widget_fallback_event)
                            },
                            timeLabel = when {
                                e.allDay -> strings.getString(R.string.all_day)
                                start != null -> DateFormats.time(strings, start)
                                else -> "—"
                            },
                            colorArgb = e.colorArgb ?: colorByCollection[e.collectionId],
                            isTask = false,
                        ),
                    )
                }
                tasks.filter { it.dueMillis?.let(CalendarViewModel::startOfDay) == day }
                    .forEach { t ->
                        val due = t.dueMillis
                        add(
                            (due ?: Long.MAX_VALUE) to AgendaRow(
                                id = t.id,
                                title = t.summary.ifBlank {
                                    strings.getString(R.string.widget_fallback_task)
                                },
                                timeLabel = due?.let { DateFormats.date(strings, it) }.orEmpty(),
                                colorArgb = t.colorArgb ?: colorByCollection[t.collectionId],
                                isTask = true,
                            ),
                        )
                    }
            }.sortedBy { it.first }.map { it.second }
            sorted
        }

        val cells = days.map { day ->
            val rows = rowsByDay[day].orEmpty()
            WidgetDayCell(
                dayStart = day,
                label = Calendar.getInstance().apply { timeInMillis = day }
                    .get(Calendar.DAY_OF_MONTH).toString(),
                inRange = range == AgendaRange.WEEK || (day >= monthStart && day < monthEnd),
                isToday = day == todayStart,
                entries = rows.take(if (range == AgendaRange.MONTH) 2 else 3).map {
                    WidgetEventEntry(
                        title = if (it.isTask) "☐ ${it.title}" else it.title,
                        colorArgb = it.colorArgb,
                    )
                },
            )
        }

        val weekLabels = (0 until 7).map { i ->
            SimpleDateFormat("EEE", loc)
                .format(Date(pageStart + i * CalendarViewModel.DAY_MS))
                .trimEnd('.')
        }
        val dayFmt = SimpleDateFormat("EEE, d MMM", loc)
        return CalendarPageModel(
            headerTitle = headerTitle,
            subtitle = subtitle,
            weekLabels = weekLabels,
            cells = cells,
            rowsByDay = rowsByDay,
            dayLabels = days.associateWith { dayFmt.format(Date(it)) },
            defaultDay = if (todayStart in days) todayStart else pageStart,
        )
    }

    private data class AgendaBounds(
        val end: Long,
        val header: String,
        val subtitle: String,
    )
}
