package com.example.schedule

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar

class ScheduleWidget : AppWidgetProvider() {

    data class RawLesson(val startMin: Int, val endMin: Int, val subject: String, val room: String)
    data class DisplayBlock(val startMin: Int, val endMin: Int, val title: String, val room: String) {
        fun timeText(): String = "${formatTime(startMin)}–${formatTime(endMin)}"
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) updateWidget(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.example.schedule.REFRESH") {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
            onUpdate(context, manager, ids)
        }
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget)

        val intent = Intent(context, ScheduleWidget::class.java).action = "com.example.schedule.REFRESH"
        val pIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ScheduleWidget::class.java).apply { action = "com.example.schedule.REFRESH" },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.tv_day_title, pIntent)

        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val (dayName, rawLessons) = getSchedule(cal.get(Calendar.DAY_OF_WEEK))

        views.setTextViewText(R.id.tv_day_title, dayName)

        if (rawLessons.isEmpty()) {
            views.setTextViewText(R.id.tv_subtitle, "ВЫХОДНОЙ")
            views.setViewVisibility(R.id.pill_remaining, View.GONE)
            views.setTextViewText(R.id.tv_spot_status, "ОТДЫХ")
            views.setTextViewText(R.id.tv_spot_time, "")
            views.setTextViewText(R.id.tv_spot_subject, "Уроков нет 🎉")
            views.setTextViewText(R.id.tv_spot_room, "Дома")
            views.setProgressBar(R.id.pb_spotlight, 100, 100, false)
            hideRows(views)
            manager.updateAppWidget(widgetId, views)
            return
        }

        val blocks = groupLessons(rawLessons)
        val lastEnd = blocks.last().endMin

        views.setTextViewText(R.id.tv_subtitle, "СЕГОДНЯ • ${rawLessons.size} УРОКОВ")
        views.setTextViewText(R.id.tv_footer_end, "Конец в ${formatTime(lastEnd)}")

        val activeIndex = blocks.indexOfFirst { nowMin < it.endMin }

        if (activeIndex != -1) {
            val active = blocks[activeIndex]
            views.setViewVisibility(R.id.pill_remaining, View.VISIBLE)
            views.setTextViewText(R.id.tv_spot_subject, active.title)
            views.setTextViewText(R.id.tv_spot_room, active.room.ifEmpty { "Основной" })

            if (nowMin >= active.startMin) {
                val left = active.endMin - nowMin
                val progress = (((nowMin - active.startMin).toFloat() / (active.endMin - active.startMin)) * 100).toInt().coerceIn(5, 100)
                views.setTextViewText(R.id.tv_rem_label, "Осталось")
                views.setTextViewText(R.id.tv_rem_value, "${left}м")
                views.setTextViewText(R.id.tv_spot_status, "ИДЁТ СЕЙЧАС")
                views.setTextViewText(R.id.tv_spot_time, "  •  ${active.timeText()}")
                views.setProgressBar(R.id.pb_spotlight, 100, progress, false)
            } else {
                val wait = active.startMin - nowMin
                views.setTextViewText(R.id.tv_rem_label, "Через")
                views.setTextViewText(R.id.tv_rem_value, "${wait}м")
                views.setTextViewText(R.id.tv_spot_status, "СКОРО")
                views.setTextViewText(R.id.tv_spot_time, "  •  ${active.timeText()}")
                views.setProgressBar(R.id.pb_spotlight, 100, 0, false)
            }
        } else {
            val last = blocks.last()
            views.setViewVisibility(R.id.pill_remaining, View.GONE)
            views.setTextViewText(R.id.tv_spot_status, "УРОКИ ЗАКОНЧИЛИСЬ")
            views.setTextViewText(R.id.tv_spot_time, "  •  ${last.timeText()}")
            views.setTextViewText(R.id.tv_spot_subject, last.title)
            views.setTextViewText(R.id.tv_spot_room, last.room.ifEmpty { "Финиш" })
            views.setProgressBar(R.id.pb_spotlight, 100, 100, false)
        }

        val listToShow = if (activeIndex != -1) blocks.drop(activeIndex) else blocks
        bindRows(views, listToShow, nowMin)

        manager.updateAppWidget(widgetId, views)
    }

    private fun hideRows(views: RemoteViews) {
        val rows = listOf(R.id.row_1, R.id.row_2, R.id.row_3, R.id.row_4, R.id.row_5, R.id.row_6, R.id.row_7)
        rows.forEach { views.setViewVisibility(it, View.GONE) }
    }

    private fun bindRows(views: RemoteViews, list: List<DisplayBlock>, nowMin: Int) {
        val rows = listOf(R.id.row_1, R.id.row_2, R.id.row_3, R.id.row_4, R.id.row_5, R.id.row_6, R.id.row_7)
        val times = listOf(R.id.time_1, R.id.time_2, R.id.time_3, R.id.time_4, R.id.time_5, R.id.time_6, R.id.time_7)
        val subjs = listOf(R.id.subj_1, R.id.subj_2, R.id.subj_3, R.id.subj_4, R.id.subj_5, R.id.subj_6, R.id.subj_7)
        val rooms = listOf(R.id.room_1, R.id.room_2, R.id.room_3, R.id.room_4, R.id.room_5, R.id.room_6, R.id.room_7)

        for (i in rows.indices) {
            if (i < list.size) {
                val item = list[i]
                views.setViewVisibility(rows[i], View.VISIBLE)
                views.setTextViewText(times[i], item.timeText())
                views.setTextViewText(subjs[i], item.title)
                views.setTextColor(subjs[i], if (nowMin >= item.endMin) Color.parseColor("#8E8E93") else Color.WHITE)

                if (item.room.isNotEmpty()) {
                    views.setViewVisibility(rooms[i], View.VISIBLE)
                    views.setTextViewText(rooms[i], item.room)
                } else {
                    views.setViewVisibility(rooms[i], View.GONE)
                }
            } else {
                views.setViewVisibility(rows[i], View.GONE)
            }
        }
    }

    private fun groupLessons(lessons: List<RawLesson>): List<DisplayBlock> {
        val result = mutableListOf<DisplayBlock>()
        var i = 0
        while (i < lessons.size) {
            val curr = lessons[i]
            var count = 1
            var endMin = curr.endMin
            while (i + count < lessons.size && lessons[i + count].subject == curr.subject && lessons[i + count].room == curr.room) {
                endMin = lessons[i + count].endMin
                count++
            }
            val title = if (count > 1) "${curr.subject} ($count ур.)" else curr.subject
            result.add(DisplayBlock(curr.startMin, endMin, title, curr.room))
            i += count
        }
        return result
    }

    private fun t(h: Int, m: Int) = h * 60 + m
    private fun formatTime(m: Int) = String.format("%02d:%02d", m / 60, m % 60)

    private fun getSchedule(day: Int): Pair<String, List<RawLesson>> {
        return when (day) {
            Calendar.MONDAY -> "Понедельник" to listOf(
                RawLesson(t(8, 0), t(8, 30), "Разговоры о важном", ""),
                RawLesson(t(8, 35), t(9, 15), "ОБЗР", "214"),
                RawLesson(t(9, 30), t(10, 10), "Алгебра", ""),
                RawLesson(t(10, 25), t(11, 5), "Алгебра", ""),
                RawLesson(t(11, 20), t(12, 0), "Алгебра", ""),
                RawLesson(t(12, 10), t(12, 50), "История", ""),
                RawLesson(t(13, 0), t(13, 40), "География", "407"),
                RawLesson(t(14, 0), t(14, 30), "Физкультура", "103")
            )
            Calendar.TUESDAY -> "Вторник" to listOf(
                RawLesson(t(8, 0), t(8, 40), "Информатика", "404"),
                RawLesson(t(8, 50), t(9, 30), "Информатика", "406"),
                RawLesson(t(9, 50), t(10, 30), "Русский язык", ""),
                RawLesson(t(10, 50), t(11, 30), "Русский язык", ""),
                RawLesson(t(11, 50), t(12, 30), "Черчение", "212"),
                RawLesson(t(12, 35), t(13, 15), "Геометрия", ""),
                RawLesson(t(13, 20), t(14, 0), "Геометрия", "")
            )
            Calendar.WEDNESDAY -> "Среда" to listOf(
                RawLesson(t(8, 0), t(8, 40), "Информатика", "404"),
                RawLesson(t(8, 50), t(9, 30), "Информатика", "406"),
                RawLesson(t(9, 50), t(10, 30), "Англ. яз.", "200"),
                RawLesson(t(10, 50), t(11, 30), "Англ. яз.", "307"),
                RawLesson(t(11, 50), t(12, 30), "Литература", ""),
                RawLesson(t(12, 35), t(13, 15), "Обществознание", ""),
                RawLesson(t(13, 20), t(14, 0), "Финансовая грамотность", "")
            )
            Calendar.THURSDAY -> "Четверг" to listOf(
                RawLesson(t(8, 0), t(8, 30), "Россия мои горизонты", ""),
                RawLesson(t(8, 35), t(9, 15), "Геометрия", ""),
                RawLesson(t(9, 30), t(10, 10), "Вероятность и статистика", ""),
                RawLesson(t(10, 25), t(11, 5), "Англ. яз.", "200"),
                RawLesson(t(11, 20), t(12, 0), "Литература", ""),
                RawLesson(t(12, 10), t(12, 50), "Химия", "213"),
                RawLesson(t(13, 0), t(13, 40), "Литература", ""),
                RawLesson(t(14, 0), t(14, 30), "Физкультура", "103")
            )
            Calendar.FRIDAY -> "Пятница" to listOf(
                RawLesson(t(8, 0), t(8, 40), "Физика", "211"),
                RawLesson(t(8, 50), t(9, 30), "Физика", "211"),
                RawLesson(t(9, 50), t(10, 30), "Алгебра", ""),
                RawLesson(t(10, 50), t(11, 30), "Алгебра", ""),
                RawLesson(t(11, 50), t(12, 30), "Функциональная грамотность", ""),
                RawLesson(t(12, 35), t(13, 15), "Обществознание", ""),
                RawLesson(t(13, 20), t(14, 0), "Биология", "")
            )
            else -> "Выходной" to emptyList()
        }
    }
}
