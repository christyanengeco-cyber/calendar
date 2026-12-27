package app.taskdav.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.taskdav.R
import app.taskdav.data.LocaleHelper

/**
 * Week/Month toggle and selected day live in [PreferencesGlanceStateDefinition]:
 * Glance may re-run only the composition, so [provideGlance] preloads both pages
 * and every day's agenda, then the UI picks from [currentState].
 */
class AgendaCalendarWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val localized = LocaleHelper.wrap(context)
        val colors = WidgetTheme.colors(context)
        val weekModel = WidgetDataLoader.loadCalendarPage(context, AgendaRange.WEEK)
        val monthModel = WidgetDataLoader.loadCalendarPage(context, AgendaRange.MONTH)
        val openCalendar = actionStartActivity(WidgetIntents.openTab(context, "calendar"))
        provideContent {
            val prefs = currentState<Preferences>()
            val range = rangeFromPrefs(prefs)
            val model = if (range == AgendaRange.MONTH) {
                freshMonth(monthModel)
            } else {
                freshWeek(weekModel)
            }
            val stored = prefs[SelectedDayPrefKey]
            val storedAt = prefs[SelectedAtPrefKey] ?: 0L
            val stillFresh = stored != null &&
                model.rowsByDay.containsKey(stored) &&
                System.currentTimeMillis() - storedAt < RESET_AFTER_MS
            val selected = if (stillFresh) stored!! else model.defaultDay
            GlanceTheme {
                AgendaCalendarContent(
                    context = localized,
                    colors = colors,
                    model = model,
                    selectedDay = selected,
                    range = range,
                    openCalendar = openCalendar,
                )
            }
        }
    }

    companion object {
        val RangePrefKey = stringPreferencesKey("agenda_range")
        val SelectedDayPrefKey = longPreferencesKey("selected_day")
        val SelectedAtPrefKey = longPreferencesKey("selected_day_at")

        // Glance may reuse a live session (provideGlance doesn't re-run), so the
        // composition reads the newest models from here after an update.
        @Volatile
        private var latestWeek: CalendarPageModel? = null

        @Volatile
        private var latestMonth: CalendarPageModel? = null

        suspend fun publishLatest(context: Context) {
            latestWeek = WidgetDataLoader.loadCalendarPage(context, AgendaRange.WEEK)
            latestMonth = WidgetDataLoader.loadCalendarPage(context, AgendaRange.MONTH)
        }

        internal fun freshWeek(fallback: CalendarPageModel): CalendarPageModel =
            latestWeek ?: fallback

        internal fun freshMonth(fallback: CalendarPageModel): CalendarPageModel =
            latestMonth ?: fallback

        /** Drop a non-today selection after this idle time (applied on the next widget update). */
        const val RESET_AFTER_MS = 60 * 60 * 1000L

        fun rangeFromPrefs(prefs: Preferences): AgendaRange =
            if (prefs[RangePrefKey] == "month") AgendaRange.MONTH else AgendaRange.WEEK
    }
}

private val SelectDayKey = ActionParameters.Key<Long>("select_day")
private val RangeKey = ActionParameters.Key<String>("range")

@Composable
private fun AgendaCalendarContent(
    context: Context,
    colors: WidgetColors,
    model: CalendarPageModel,
    selectedDay: Long,
    range: AgendaRange,
    openCalendar: androidx.glance.action.Action,
) {
    WidgetShell(
        colors = colors,
        title = model.headerTitle,
        subtitle = model.subtitle,
        headerAction = openCalendar,
        headerTrailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WidgetRangeChip(
                    label = context.getString(R.string.widget_range_week),
                    selected = range == AgendaRange.WEEK,
                    colors = colors,
                    onClick = actionRunCallback<SetAgendaRangeAction>(
                        actionParametersOf(RangeKey to "week"),
                    ),
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                WidgetRangeChip(
                    label = context.getString(R.string.widget_range_month),
                    selected = range == AgendaRange.MONTH,
                    colors = colors,
                    onClick = actionRunCallback<SetAgendaRangeAction>(
                        actionParametersOf(RangeKey to "month"),
                    ),
                )
            }
        },
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            model.weekLabels.forEach { label ->
                Text(
                    text = label,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = GlanceModifier.height(2.dp))
        model.cells.chunked(7).forEach { week ->
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                week.forEach { cell ->
                    DayCell(
                        cell = cell,
                        selected = cell.dayStart == selectedDay,
                        weekMode = range == AgendaRange.WEEK,
                        colors = colors,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = model.dayLabels[selectedDay].orEmpty(),
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = "+",
                    modifier = GlanceModifier
                        .cornerRadius(12.dp)
                        .background(colors.primaryContainer)
                        .clickable(
                            actionStartActivity(WidgetIntents.openQuickAdd(context, selectedDay)),
                        )
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    style = TextStyle(
                        color = colors.onPrimaryContainer,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            val rows = model.rowsByDay[selectedDay].orEmpty()
            if (rows.isEmpty()) {
                WidgetEmptyLine(colors, context.getString(R.string.widget_empty_day))
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(rows, itemId = { it.id }) { row ->
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WidgetItemDot(colorArgb = row.colorArgb, fallback = colors.primary)
                            Spacer(modifier = GlanceModifier.width(6.dp))
                            Text(
                                text = row.timeLabel,
                                style = TextStyle(
                                    color = colors.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                                modifier = GlanceModifier.width(84.dp),
                            )
                            Spacer(modifier = GlanceModifier.width(4.dp))
                            Text(
                                text = row.title,
                                style = TextStyle(color = colors.onSurface, fontSize = 14.sp),
                                maxLines = 1,
                                modifier = GlanceModifier.defaultWeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    cell: WidgetDayCell,
    selected: Boolean,
    weekMode: Boolean,
    colors: WidgetColors,
    modifier: GlanceModifier = GlanceModifier,
) {
    val transparent = ColorProvider(day = Color.Transparent, night = Color.Transparent)
    val background = when {
        selected -> colors.primary
        cell.isToday -> colors.primaryContainer
        else -> transparent
    }
    val textColor = when {
        selected -> colors.onPrimary
        cell.isToday -> colors.onPrimaryContainer
        cell.inRange -> colors.onSurface
        else -> colors.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .padding(1.dp)
            .cornerRadius(8.dp)
            .background(background)
            .clickable(
                actionRunCallback<SelectDayAction>(
                    actionParametersOf(SelectDayKey to cell.dayStart),
                ),
            )
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = cell.label,
            style = TextStyle(
                color = textColor,
                fontSize = 14.sp,
                fontWeight = if (cell.isToday || selected) FontWeight.Bold else FontWeight.Normal,
            ),
            maxLines = 1,
        )
        cell.entries.forEach { entry ->
            val tint = entry.colorArgb?.let {
                ColorProvider(
                    day = Color(it).copy(alpha = 0.35f),
                    night = Color(it).copy(alpha = 0.35f),
                )
            } ?: colors.primaryContainer
            Text(
                text = entry.title,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .cornerRadius(3.dp)
                    .background(tint)
                    .padding(horizontal = 2.dp, vertical = 1.dp),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = if (weekMode) 11.sp else 9.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WeekHeaderLabels(model: CalendarPageModel, colors: WidgetColors) {
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        model.weekLabels.forEach { label ->
            Text(
                text = label,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
            )
        }
    }
}

class SelectDayAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val day = parameters[SelectDayKey] ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[AgendaCalendarWidget.SelectedDayPrefKey] = day
            prefs[AgendaCalendarWidget.SelectedAtPrefKey] = System.currentTimeMillis()
        }
        AgendaCalendarWidget().update(context, glanceId)
    }
}

class SetAgendaRangeAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val value = parameters[RangeKey] ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[AgendaCalendarWidget.RangePrefKey] = value
        }
        AgendaCalendarWidget().update(context, glanceId)
    }
}

class AgendaCalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaCalendarWidget()
}
