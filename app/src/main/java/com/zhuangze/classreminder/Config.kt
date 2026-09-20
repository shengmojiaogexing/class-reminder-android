// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Zhuang Ze
package com.zhuangze.classreminder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 应用行为配置：完全由用户可编辑的 config.json 驱动。
 * 界面操作（如切换提前时长）会写回该文件，改完即生效。
 */
object AppConfig {

    data class Config(
        val leadMinutes: Int = 15,
        val leadOptions: List<Int> = listOf(5, 10, 15, 20, 30),
        val dailySummaryEnabled: Boolean = true,
        val dailySummaryTime: String = "20:00",
        val horizonDays: Int = 14,
        val fallbackWindowMinutes: Int = 15
    )

    @Volatile var cfg: Config = Config()
        private set
    @Volatile var rawNote: String = ""
        private set

    private var lastMTime = -1L
    private val lock = Any()

    fun file(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, "config.json")
    }

    fun load(context: Context) = synchronized(lock) {
        val f = file(context)
        if (!f.exists()) {
            try {
                context.assets.open("config.json").use { ins ->
                    f.outputStream().use { ins.copyTo(it) }
                }
            } catch (_: Exception) {
            }
        }
        if (f.lastModified() == lastMTime) return@synchronized
        try {
            val o = JSONObject(f.readText())
            val summary = o.optJSONObject("dailySummary")
            val options = o.optJSONArray("leadOptions")
            cfg = Config(
                leadMinutes = o.optInt("leadMinutes", 15).coerceIn(1, 120),
                leadOptions = if (options != null && options.length() > 0)
                    (0 until options.length()).map { options.getInt(it) }
                else listOf(5, 10, 15, 20, 30),
                dailySummaryEnabled = summary?.optBoolean("enabled", true) ?: true,
                dailySummaryTime = summary?.optString("time", "20:00")?.takeIf {
                    it.matches(Regex("\\d{2}:\\d{2}"))
                } ?: "20:00",
                horizonDays = o.optInt("horizonDays", 14).coerceIn(1, 60),
                fallbackWindowMinutes = o.optInt("fallbackWindowMinutes", 15).coerceIn(5, 60)
            )
            rawNote = o.optString("note", "")
            lastMTime = f.lastModified()
        } catch (_: Exception) {
            // 解析失败保持旧配置
        }
    }

    /** 更新提前时长并写回 config.json */
    fun setLeadMinutes(context: Context, minutes: Int) = synchronized(lock) {
        val old = cfg
        cfg = old.copy(leadMinutes = minutes.coerceIn(1, 120))
        writeOut(context)
    }

    private fun writeOut(context: Context) {
        try {
            val o = JSONObject()
            o.put("leadMinutes", cfg.leadMinutes)
            o.put("leadOptions", JSONArray(cfg.leadOptions))
            o.put("dailySummary", JSONObject()
                .put("enabled", cfg.dailySummaryEnabled)
                .put("time", cfg.dailySummaryTime))
            o.put("horizonDays", cfg.horizonDays)
            o.put("fallbackWindowMinutes", cfg.fallbackWindowMinutes)
            file(context).writeText(o.toString(2))
            lastMTime = file(context).lastModified()
        } catch (_: Exception) {
        }
    }
}
