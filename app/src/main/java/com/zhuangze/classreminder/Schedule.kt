// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Zhuang Ze
package com.zhuangze.classreminder

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 课表里的一门课程（JSON 中的 classes 数组元素）。
 * 数据完全来自用户可编辑的 schedule.json，应用不含任何内置课程。
 */
data class ClassEntry(
    val title: String,
    val dow: Int,                 // 1=周一 … 7=周日
    val periods: String,          // 展示用节次文本，如 "3-4节"
    val start: LocalTime,
    val end: LocalTime,
    val loc: String,
    val weeks: Set<Int>           // 生效周集合
)

/** 某一天实际发生的一节课 */
class ClassInstance(
    val entry: ClassEntry,
    val date: LocalDate,
    val week: Int
) {
    val startAt: java.time.LocalDateTime get() = date.atTime(entry.start)
    val endAt: java.time.LocalDateTime get() = date.atTime(entry.end)
    fun remindAt(leadMinutes: Long): java.time.LocalDateTime =
        startAt.minus(leadMinutes, ChronoUnit.MINUTES)
}

/**
 * 课表数据加载器：读取用户数据目录里的 schedule.json，
 * 首次运行时从 assets 播种一份示例；文件被用户修改后自动重载。
 */
object ScheduleManager {
    val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val CN_DOW = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    @Volatile var anchor: LocalDate = LocalDate.of(2026, 9, 7)
        private set
    @Volatile var totalWeeks: Int = 16
        private set
    @Volatile var note: String = ""
        private set
    @Volatile var entries: List<ClassEntry> = emptyList()
        private set

    private var lastMTime = -1L
    private val lock = Any()

    fun file(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, "schedule.json")
    }

    fun load(context: Context) = synchronized(lock) {
        val f = file(context)
        if (!f.exists()) {
            try {
                context.assets.open("schedule.json").use { ins ->
                    f.outputStream().use { ins.copyTo(it) }
                }
            } catch (_: Exception) {
            }
        }
        if (f.lastModified() == lastMTime && entries.isNotEmpty()) return@synchronized
        try {
            parseInto(f.readText())
            lastMTime = f.lastModified()
        } catch (_: Exception) {
            // 解析失败：保留上一次的有效数据，不清空
        }
    }

    private fun parseInto(text: String) {
        val obj = JSONObject(text)
        val a = LocalDate.parse(obj.getString("anchorMonday"), DATE_FMT)
        val tw = obj.optInt("totalWeeks", 17)
        val arr = obj.getJSONArray("classes")
        val list = (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            ClassEntry(
                title = c.getString("title"),
                dow = c.getInt("dow"),
                periods = c.optString("periods", ""),
                start = LocalTime.parse(c.getString("start"), TIME_FMT),
                end = LocalTime.parse(c.getString("end"), TIME_FMT),
                loc = c.optString("loc", ""),
                weeks = parseWeeks(c.getString("weeks"))
            )
        }.sortedBy { it.start }
        anchor = a; totalWeeks = tw; note = obj.optString("note", ""); entries = list
    }

    /** 解析 "2-6,9-15" / "全周" / "单周" / "双周" / "odd" / "even" 这类周次串 */
    fun parseWeeks(spec: String): Set<Int> {
        val s = spec.trim()
        if (s.isEmpty()) return emptySet()
        if (s == "全周" || s.equals("all", true)) return (1..totalWeeks).toSet()
        if (s == "单周" || s == "奇数" || s.equals("odd", true))
            return (1..totalWeeks).filter { it % 2 == 1 }.toSet()
        if (s == "双周" || s == "偶数" || s.equals("even", true))
            return (1..totalWeeks).filter { it % 2 == 0 }.toSet()
        val out = mutableSetOf<Int>()
        for (part in s.split(",")) {
            val p = part.trim()
            if (p.isEmpty()) continue
            if (p.contains("-")) {
                val a = p.substringBefore("-").trim().toInt()
                val b = p.substringAfter("-").trim().toInt()
                for (w in a..b) out.add(w)
            } else {
                out.add(p.toInt())
            }
        }
        return out
    }

    /** 该日期对应第几周；不在学期范围内返回 0 */
    fun weekOf(date: LocalDate): Int {
        if (date.isBefore(anchor)) return 0
        val w = ChronoUnit.DAYS.between(anchor, date).toInt() / 7 + 1
        return if (w in 1..totalWeeks) w else 0
    }

    /** 某天实际发生的课程（按时间排序） */
    fun classesOn(date: LocalDate): List<ClassInstance> {
        val w = weekOf(date)
        if (w == 0) return emptyList()
        val dow = date.dayOfWeek.value
        return entries.filter { it.dow == dow && w in it.weeks }
            .map { ClassInstance(it, date, w) }
            .sortedBy { it.startAt }
    }
}
