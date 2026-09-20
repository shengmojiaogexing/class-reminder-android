// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Zhuang Ze
package com.zhuangze.classreminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object Notify {
    const val CHANNEL_CLASS = "class_reminder"
    const val CHANNEL_DAILY = "daily_summary"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_CLASS, "上课提醒", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "每节课开始前按配置时长提醒" }
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_DAILY, "每日汇总", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "每日定时提醒明天课程" }
            )
        }
    }

    fun openAppIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/**
 * 滚动排程：把未来 horizonDays 天内的每次上课提醒与每日汇总排入系统闹钟。
 * 所有行为参数来自 config.json；每次触发/开机/回前台都会重排（幂等）。
 */
object ReminderScheduler {
    const val EXTRA_KIND = "kind"
    const val KIND_CLASS = 1
    const val KIND_DAILY = 2
    const val EXTRA_EPOCH_DAY = "epochDay"
    const val EXTRA_START = "startTime"

    private const val REQ_CLASS_BASE = 1000
    private const val REQ_DAILY_BASE = 900
    private const val SLOTS = 32

    fun schedule(context: Context) {
        ScheduleManager.load(context)
        AppConfig.load(context)
        val cfg = AppConfig.cfg
        val am = context.getSystemService(AlarmManager::class.java)
        cancelAll(context, am)

        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val zone = ZoneId.systemDefault()
        val lead = cfg.leadMinutes.toLong()
        val (dh, dm) = cfg.dailySummaryTime.split(":").let {
            it[0].toIntOrNull() to it.getOrNull(1)?.toIntOrNull()
        }
        val summaryAt = LocalTime.of((dh ?: 20).coerceIn(0, 23), (dm ?: 0).coerceIn(0, 59))

        for (offset in 0 until cfg.horizonDays) {
            val date = today.plusDays(offset.toLong())
            val classes = ScheduleManager.classesOn(date)
            classes.forEachIndexed { idx, ci ->
                if (idx >= SLOTS) return@forEachIndexed
                val fireAt = ci.remindAt(lead)
                if (fireAt.isAfter(now)) {
                    val pi = classPendingIntent(context, reqClass(date, idx), ci)
                    setAlarm(am, pi, fireAt.atZone(zone).toInstant().toEpochMilli(), cfg.fallbackWindowMinutes.toLong())
                }
            }
            if (cfg.dailySummaryEnabled && ScheduleManager.classesOn(date.plusDays(1)).isNotEmpty()) {
                val fire = date.atTime(summaryAt)
                if (fire.isAfter(now)) {
                    val pi = dailyPendingIntent(context, REQ_DAILY_BASE + (offset % SLOTS), date)
                    // 汇总允许几分钟漂移：非精确闹钟省电且无需精确闹钟权限
                    am.setWindow(
                        AlarmManager.RTC_WAKEUP,
                        fire.atZone(zone).toInstant().toEpochMilli(),
                        10 * 60 * 1000L,
                        pi
                    )
                }
            }
        }
    }

    private fun setAlarm(am: AlarmManager, pi: PendingIntent, millis: Long, windowMin: Long) {
        val exactOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else true
        if (exactOk) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        } else {
            am.setWindow(AlarmManager.RTC_WAKEUP, millis, windowMin * 60 * 1000L, pi)
        }
    }

    private fun reqClass(date: LocalDate, idx: Int): Int =
        REQ_CLASS_BASE + ((date.toEpochDay() % 400).toInt() * SLOTS) + idx

    fun cancelAll(context: Context, am: AlarmManager = context.getSystemService(AlarmManager::class.java)) {
        val today = LocalDate.now()
        for (offset in 0 until 60) {
            val date = today.plusDays(offset.toLong())
            for (idx in 0 until SLOTS) {
                am.cancel(classPendingIntent(context, reqClass(date, idx), null))
            }
            am.cancel(dailyPendingIntent(context, REQ_DAILY_BASE + (offset % SLOTS), null))
        }
    }

    /** ci / date 可为 null：仅用于构造同 requestCode 的 PendingIntent 以便取消 */
    private fun classPendingIntent(context: Context, req: Int, ci: ClassInstance?): PendingIntent {
        val i = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_KIND, KIND_CLASS)
            if (ci != null) {
                putExtra(EXTRA_EPOCH_DAY, ci.date.toEpochDay())
                putExtra(EXTRA_START, ci.entry.start.format(ScheduleManager.TIME_FMT))
            }
        }
        return PendingIntent.getBroadcast(
            context, req, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun dailyPendingIntent(context: Context, req: Int, date: LocalDate?): PendingIntent {
        val i = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_KIND, KIND_DAILY)
            if (date != null) putExtra(EXTRA_EPOCH_DAY, date.toEpochDay())
        }
        return PendingIntent.getBroadcast(
            context, req, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduleManager.load(context)
        AppConfig.load(context)
        val kind = intent.getIntExtra(ReminderScheduler.EXTRA_KIND, 0)
        val epochDay = intent.getLongExtra(ReminderScheduler.EXTRA_EPOCH_DAY, -1)
        if (epochDay < 0) return
        val date = LocalDate.ofEpochDay(epochDay)
        val nm = NotificationManagerCompat.from(context)

        when (kind) {
            ReminderScheduler.KIND_CLASS -> {
                val startTime = intent.getStringExtra(ReminderScheduler.EXTRA_START) ?: return
                val ci = ScheduleManager.classesOn(date).firstOrNull {
                    it.entry.start.format(ScheduleManager.TIME_FMT) == startTime
                } ?: return
                val rest = ScheduleManager.classesOn(date).filter { !it.endAt.isBefore(ci.startAt) }
                val body = buildString {
                    append("⏰ ${ci.entry.start.format(ScheduleManager.TIME_FMT)} 《${ci.entry.title}》")
                    if (ci.entry.loc.isNotEmpty()) append("\n📍 ${ci.entry.loc}")
                    if (rest.size > 1) {
                        append("\n今天还有: " + rest.drop(1).joinToString("、") {
                            it.entry.start.format(ScheduleManager.TIME_FMT) + " " + it.entry.title.substringBefore(" ")
                        })
                    }
                }
                val minsLeft = java.time.Duration.between(LocalDateTime.now(), ci.startAt).toMinutes().coerceAtLeast(0)
                notify(nm, context, Notify.CHANNEL_CLASS, 500 + ci.hashCode(),
                    "${minsLeft}分钟后上课", body)
            }
            ReminderScheduler.KIND_DAILY -> {
                val tomorrow = date.plusDays(1)
                val cls = ScheduleManager.classesOn(tomorrow)
                if (cls.isEmpty()) { ReminderScheduler.schedule(context); return }
                val body = cls.joinToString("\n") {
                    "${it.entry.start.format(ScheduleManager.TIME_FMT)} ${it.entry.title}" +
                        (if (it.entry.loc.isNotEmpty()) " · ${it.entry.loc}" else "")
                }
                notify(nm, context, Notify.CHANNEL_DAILY, 700 + tomorrow.toEpochDay().toInt(),
                    "明天有 ${cls.size} 节课", body)
            }
        }

        // 触发后滚动补排窗口之外的课
        ReminderScheduler.schedule(context)
    }

    private fun notify(nm: NotificationManagerCompat, context: Context, channel: String, id: Int, title: String, body: String) {
        if (!nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(Notify.openAppIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { nm.notify(id, n) } catch (_: SecurityException) {}
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduleManager.load(context)
        AppConfig.load(context)
        ReminderScheduler.schedule(context)
    }
}
