package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.model.Task
import com.example.data.model.TaskPriority
import com.example.data.model.getEffectiveDueTimestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class CitraTasksWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val allTasks = db.taskDao().getAllTasksSync()
                val nowMillis = System.currentTimeMillis()
                val sortedPending = sortTasksForWidget(allTasks, nowMillis)

                for (appWidgetId in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_tasks)
                    buildTasksViews(context, views, sortedPending, nowMillis)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildTasksViews(
        context: Context,
        views: RemoteViews,
        pendingTasks: List<Task>,
        nowMillis: Long
    ) {
        val openTasksIntent = Intent(context, MainActivity::class.java).apply {
            action = CitraWidgetHelper.ACTION_NAVIGATE_TASKS
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openTasksPendingIntent = PendingIntent.getActivity(
            context,
            5001,
            openTasksIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_tasks_header, openTasksPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_tasks_empty, openTasksPendingIntent)

        val pendingLabel = if (pendingTasks.size == 1) "1 pend." else "${pendingTasks.size} pend."
        views.setTextViewText(R.id.widget_tasks_count_summary, pendingLabel)

        if (pendingTasks.isEmpty()) {
            views.setViewVisibility(R.id.widget_tasks_empty, View.VISIBLE)
            views.setViewVisibility(R.id.widget_tasks_list_container, View.GONE)
            return
        }

        views.setViewVisibility(R.id.widget_tasks_empty, View.GONE)
        views.setViewVisibility(R.id.widget_tasks_list_container, View.VISIBLE)

        val rowIds = listOf(R.id.task_row_1, R.id.task_row_2, R.id.task_row_3, R.id.task_row_4)
        val titleIds = listOf(R.id.task_title_1, R.id.task_title_2, R.id.task_title_3, R.id.task_title_4)
        val metaIds = listOf(R.id.task_meta_1, R.id.task_meta_2, R.id.task_meta_3, R.id.task_meta_4)
        val checkIds = listOf(R.id.task_check_1, R.id.task_check_2, R.id.task_check_3, R.id.task_check_4)

        for (i in 0 until 4) {
            if (i < pendingTasks.size) {
                val task = pendingTasks[i]
                views.setViewVisibility(rowIds[i], View.VISIBLE)

                val alertPrefix = if (task.isDisruptive) "🔔 " else ""
                views.setTextViewText(titleIds[i], "$alertPrefix${task.title}")
                views.setTextViewText(metaIds[i], formatTaskMetaLabel(task, nowMillis))
                views.setImageViewResource(checkIds[i], R.drawable.ic_widget_check_off)

                val toggleIntent = Intent(context, CitraWidgetActionReceiver::class.java).apply {
                    action = CitraWidgetHelper.ACTION_TOGGLE_TASK
                    putExtra(CitraWidgetHelper.EXTRA_TASK_ID, task.id)
                }
                val togglePendingIntent = PendingIntent.getBroadcast(
                    context,
                    5100 + (task.id.toInt() * 10) + i,
                    toggleIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(checkIds[i], togglePendingIntent)
                views.setOnClickPendingIntent(rowIds[i], openTasksPendingIntent)
            } else {
                views.setViewVisibility(rowIds[i], View.GONE)
            }
        }
    }

    companion object {
        private data class ScheduleInfo(
            val dayStartMillis: Long?,
            val exactTimestampMillis: Long?,
            val hasExplicitTime: Boolean
        )

        private fun startOfDayMillis(timeMillis: Long): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = timeMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }

        private fun extractScheduleInfo(task: Task, nowMillis: Long): ScheduleInfo {
            val ts = task.getEffectiveDueTimestamp()
            if (ts != null && ts > 0L) {
                val cal = Calendar.getInstance().apply { timeInMillis = ts }
                val hasTime = (cal.get(Calendar.HOUR_OF_DAY) != 0 || cal.get(Calendar.MINUTE) != 0) ||
                    task.dueDateText.contains(":")
                return ScheduleInfo(
                    dayStartMillis = startOfDayMillis(ts),
                    exactTimestampMillis = ts,
                    hasExplicitTime = hasTime
                )
            }

            val clean = task.dueDateText.trim().lowercase(Locale.getDefault())
            val todayStart = startOfDayMillis(nowMillis)
            return when {
                clean == "hoje" -> ScheduleInfo(todayStart, null, false)
                clean == "amanhã" || clean == "amanha" -> {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                    ScheduleInfo(cal.timeInMillis, null, false)
                }
                clean == "ontem" -> {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        add(Calendar.DAY_OF_YEAR, -1)
                    }
                    ScheduleInfo(cal.timeInMillis, null, false)
                }
                else -> ScheduleInfo(null, null, false)
            }
        }

        /**
         * Filters pending tasks (`!isCompleted && !isWontDo`) and sorts them by:
         * 1. Dated tasks before undated tasks
         * 2. Due calendar day ascending (overdue and today first)
         * 3. Priority ascending (ALTA -> MEDIA -> BAIXA)
         * 4. Exact due time ascending within the same day and priority
         * 5. Disruptive alert flag first, then newest createdAt
         */
        fun sortTasksForWidget(
            tasks: List<Task>,
            nowMillis: Long = System.currentTimeMillis()
        ): List<Task> {
            return tasks
                .filter { !it.isCompleted && !it.isWontDo }
                .sortedWith { a, b ->
                    val infoA = extractScheduleInfo(a, nowMillis)
                    val infoB = extractScheduleInfo(b, nowMillis)

                    val dayA = infoA.dayStartMillis
                    val dayB = infoB.dayStartMillis
                    when {
                        dayA != null && dayB == null -> return@sortedWith -1
                        dayA == null && dayB != null -> return@sortedWith 1
                        dayA != null && dayB != null && dayA != dayB -> {
                            return@sortedWith dayA.compareTo(dayB)
                        }
                    }

                    val prioCmp = a.priority.ordinal.compareTo(b.priority.ordinal)
                    if (prioCmp != 0) return@sortedWith prioCmp

                    val tsA = infoA.exactTimestampMillis ?: Long.MAX_VALUE
                    val tsB = infoB.exactTimestampMillis ?: Long.MAX_VALUE
                    val tsCmp = tsA.compareTo(tsB)
                    if (tsCmp != 0) return@sortedWith tsCmp

                    val disruptiveCmp = b.isDisruptive.compareTo(a.isDisruptive)
                    if (disruptiveCmp != 0) return@sortedWith disruptiveCmp

                    val createdCmp = b.createdAt.compareTo(a.createdAt)
                    if (createdCmp != 0) return@sortedWith createdCmp

                    a.id.compareTo(b.id)
                }
        }

        fun formatTaskMetaLabel(task: Task, nowMillis: Long = System.currentTimeMillis()): String {
            val info = extractScheduleInfo(task, nowMillis)
            val todayStart = startOfDayMillis(nowMillis)
            val tomorrowStart = Calendar.getInstance().apply {
                timeInMillis = todayStart
                add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis

            val timeSuffix = if (info.hasExplicitTime && info.exactTimestampMillis != null) {
                " " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(info.exactTimestampMillis))
            } else {
                ""
            }

            val datePart = when (val dayStart = info.dayStartMillis) {
                null -> "Sem prazo"
                else -> when {
                    dayStart < todayStart -> "Atrasada"
                    dayStart == todayStart -> "Hoje$timeSuffix"
                    dayStart == tomorrowStart -> "Amanhã$timeSuffix"
                    else -> SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(dayStart))
                }
            }

            val prioPart = when (task.priority) {
                TaskPriority.ALTA -> "🔴 Alta"
                TaskPriority.MEDIA -> "🟠 Média"
                TaskPriority.BAIXA -> "🟢 Baixa"
            }

            return "$datePart · $prioPart"
        }
    }
}
