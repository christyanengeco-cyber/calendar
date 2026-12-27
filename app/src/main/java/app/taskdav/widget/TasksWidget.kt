package app.taskdav.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.taskdav.TaskDavApp
import app.taskdav.data.AppearanceStore
import app.taskdav.data.LocaleHelper
import app.taskdav.sync.CalDavSyncWorker
import kotlinx.coroutines.flow.first

private val TaskIdKey = ActionParameters.Key<Long>("task_id")

class TasksWidget : GlanceAppWidget() {
    // Glance may reuse a live session on update (provideGlance doesn't re-run),
    // so rows are also published into state by [publishAll] and read below.
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val localized = LocaleHelper.wrap(context)
        val colors = WidgetTheme.colors(context)
        val preloaded = WidgetDataLoader.loadTasks(context)
        val app = context.applicationContext as? TaskDavApp
        val spacing = runCatching { app?.appearanceStore?.widgetTaskSpacing?.first() }
            .getOrNull() ?: AppearanceStore.DEFAULT_WIDGET_TASK_SPACING
        val openTasks = actionStartActivity(WidgetIntents.openTab(context, "tasks"))
        provideContent {
            val prefs = currentState<Preferences>()
            val model = latest ?: prefs[DataKey]?.let { rows ->
                val tasks = decodeRows(rows)
                TasksWidgetModel(
                    openCount = prefs[CountKey] ?: tasks.size,
                    tasks = tasks,
                )
            } ?: preloaded
            GlanceTheme {
                TasksWidgetContent(localized, colors, model, openTasks, spacing)
            }
        }
    }

    companion object {
        private const val SEP = '\u0001'
        val DataKey = stringPreferencesKey("tasks_rows")
        val CountKey = intPreferencesKey("tasks_open_count")

        // Newest model for this process; survives the live-session state snapshot.
        @Volatile
        private var latest: TasksWidgetModel? = null

        private fun encodeRow(row: WidgetTaskRow): String = listOf(
            row.id,
            row.title.replace(SEP, ' ').replace('\n', ' '),
            row.dueLabel.orEmpty().replace('\n', ' '),
            row.overdue,
            row.colorArgb?.toString().orEmpty(),
        ).joinToString(SEP.toString())

        private fun encodeRows(tasks: List<WidgetTaskRow>): String =
            tasks.joinToString("\n") { encodeRow(it) }

        private fun decodeRow(raw: String): WidgetTaskRow? {
            val parts = raw.split(SEP)
            if (parts.size < 5) return null
            return WidgetTaskRow(
                id = parts[0].toLongOrNull() ?: return null,
                title = parts[1],
                dueLabel = parts[2].ifBlank { null },
                overdue = parts[3].toBoolean(),
                colorArgb = parts[4].toIntOrNull(),
            )
        }

        private fun decodeRows(raw: String): List<WidgetTaskRow> =
            raw.split('\n').mapNotNull(::decodeRow)

        /** Writes the current task list into every widget's Glance state before an update. */
        suspend fun publishAll(context: Context) {
            val model = WidgetDataLoader.loadTasks(context)
            latest = model
            val rows = encodeRows(model.tasks)
            GlanceAppWidgetManager(context)
                .getGlanceIds(TasksWidget::class.java)
                .forEach { id ->
                    updateAppWidgetState(context, id) { prefs ->
                        prefs[DataKey] = rows
                        prefs[CountKey] = model.openCount
                    }
                }
        }
    }
}

@Composable
private fun TasksWidgetContent(
    context: Context,
    colors: WidgetColors,
    model: TasksWidgetModel,
    openTasks: androidx.glance.action.Action,
    spacingDp: Int,
) {
    WidgetShell(
        colors = colors,
        title = context.getString(app.taskdav.R.string.widget_title_tasks),
        subtitle = context.getString(app.taskdav.R.string.widget_subtitle_open, model.openCount),
        headerAction = openTasks,
        headerTrailing = {
            Text(
                text = "+",
                modifier = GlanceModifier
                    .cornerRadius(10.dp)
                    .background(colors.primaryContainer)
                    .clickable(
                        actionStartActivity(
                            WidgetIntents.openQuickAdd(
                                context,
                                System.currentTimeMillis(),
                                "task",
                            ),
                        ),
                    )
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                style = TextStyle(
                    color = colors.onPrimaryContainer,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        },
    ) {
        if (model.tasks.isEmpty()) {
            WidgetEmptyLine(colors, context.getString(app.taskdav.R.string.widget_empty_tasks))
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(model.tasks) { task ->
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(vertical = spacingDp.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "○",
                            modifier = GlanceModifier
                                .padding(horizontal = 6.dp, vertical = 0.dp)
                                .clickable(
                                    actionRunCallback<CompleteTaskAction>(
                                        actionParametersOf(TaskIdKey to task.id),
                                    ),
                                ),
                            style = TextStyle(
                                color = colors.onSurfaceVariant,
                                fontSize = 48.sp,
                            ),
                            maxLines = 1,
                        )
                        Spacer(modifier = GlanceModifier.width(2.dp))
                        WidgetItemDot(colorArgb = task.colorArgb, fallback = colors.primary)
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .clickable(openTasks),
                        ) {
                            Text(
                                text = task.title,
                                style = TextStyle(
                                    color = if (task.overdue) {
                                        colors.primary
                                    } else {
                                        colors.onSurface
                                    },
                                    fontSize = 16.sp,
                                    fontWeight = if (task.overdue) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Medium
                                    },
                                ),
                                maxLines = 2,
                            )
                            if (task.dueLabel != null) {
                                Text(
                                    text = if (task.overdue) {
                                        context.getString(
                                            app.taskdav.R.string.widget_overdue_prefix,
                                            task.dueLabel,
                                        )
                                    } else {
                                        task.dueLabel
                                    },
                                    style = TextStyle(
                                        color = colors.onSurfaceVariant,
                                        fontSize = 12.sp,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val taskId = parameters[TaskIdKey] ?: return
        val app = context.applicationContext as? TaskDavApp ?: return
        val result = runCatching { app.repository.toggleComplete(taskId) }
        if (result.isFailure) {
            android.util.Log.w("CompleteTaskAction", "toggle failed for $taskId", result.exceptionOrNull())
        }
        CalDavSyncWorker.enqueueNow(context)
        WidgetUpdater.updateAllNow(context)
    }
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}
