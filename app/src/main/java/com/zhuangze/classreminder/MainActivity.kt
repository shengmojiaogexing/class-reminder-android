// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Zhuang Ze
package com.zhuangze.classreminder

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.time.LocalDate
import java.time.LocalDateTime

class MainActivity : AppCompatActivity() {

    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        ScheduleManager.load(this)
        AppConfig.load(this)
        Notify.ensureChannels(this)

        findViewById<RecyclerView>(R.id.rvToday).layoutManager = LinearLayoutManager(this)
        findViewById<RecyclerView>(R.id.rvTomorrow).layoutManager = LinearLayoutManager(this)

        findViewById<View>(R.id.btnNotif).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        findViewById<View>(R.id.btnExact).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        .setData(Uri.fromParts("package", packageName, null)))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", packageName, null)))
                }
            }
        }

        render()
    }

    override fun onResume() {
        super.onResume()
        ScheduleManager.load(this)   // 用户可能外部改过 schedule.json
        AppConfig.load(this)         // 或改过 config.json
        ReminderScheduler.schedule(this)
        rebuildLeadChips()
        render()
    }

    private fun rebuildLeadChips() {
        val group = findViewById<ChipGroup>(R.id.leadGroup)
        group.setOnCheckedStateChangeListener(null)
        group.removeAllViews()
        val cur = AppConfig.cfg.leadMinutes
        AppConfig.cfg.leadOptions.forEach { m ->
            val chip = Chip(this)
            chip.text = "$m 分钟"
            chip.isCheckable = true
            chip.id = View.generateViewId()
            chip.isChecked = m == cur
            group.addView(chip)
        }
        group.setOnCheckedStateChangeListener { g, ids ->
            if (ids.isEmpty()) return@setOnCheckedStateChangeListener
            val chip = g.findViewById<Chip>(ids[0])
            val m = chip.text.toString().filter { it.isDigit() }.toIntOrNull()
                ?: return@setOnCheckedStateChangeListener
            AppConfig.setLeadMinutes(this, m)
            ReminderScheduler.schedule(this)
            render()
        }
    }

    private fun render() {
        val today = LocalDate.now()
        val now = LocalDateTime.now()

        val wToday = ScheduleManager.weekOf(today)
        findViewById<TextView>(R.id.tvWeekInfo).text =
            if (wToday == 0) "当前不在课程安排范围内（第1-${ScheduleManager.totalWeeks}周）"
            else "现在是第 $wToday 周（$today ${ScheduleManager.CN_DOW[today.dayOfWeek.value - 1]}）"
        findViewById<TextView>(R.id.tvNote).text = ScheduleManager.note
        findViewById<TextView>(R.id.tvLeadDesc).text =
            buildString {
                append("课前 ${AppConfig.cfg.leadMinutes} 分钟提醒")
                if (AppConfig.cfg.dailySummaryEnabled) append(" · 每日 ${AppConfig.cfg.dailySummaryTime} 汇总明日课程")
            }

        bindList(R.id.rvToday, R.id.tvEmptyToday, today, ScheduleManager.classesOn(today), now)
        bindList(R.id.rvTomorrow, R.id.tvEmptyTomorrow, today.plusDays(1), ScheduleManager.classesOn(today.plusDays(1)), now)

        val exactOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        } else true
        findViewById<TextView>(R.id.tvExactHint).visibility = if (exactOk) View.GONE else View.VISIBLE
        findViewById<View>(R.id.btnExact).visibility =
            if (exactOk || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) View.GONE else View.VISIBLE
    }

    private fun bindList(rvId: Int, emptyId: Int, date: LocalDate, items: List<ClassInstance>, now: LocalDateTime) {
        val rv = findViewById<RecyclerView>(rvId)
        val empty = findViewById<TextView>(emptyId)
        if (items.isEmpty()) {
            rv.visibility = View.GONE
            empty.visibility = View.VISIBLE
            empty.text = if (ScheduleManager.weekOf(date) == 0) "不在课程范围内" else "无课"
        } else {
            rv.visibility = View.VISIBLE
            empty.visibility = View.GONE
            rv.adapter = ClassAdapter(items, now)
        }
    }

    private class ClassAdapter(val items: List<ClassInstance>, val now: LocalDateTime) :
        RecyclerView.Adapter<ClassAdapter.VH>() {
        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val time: TextView = v.findViewById(R.id.itemTime)
            val title: TextView = v.findViewById(R.id.itemTitle)
            val loc: TextView = v.findViewById(R.id.itemLoc)
            val status: TextView = v.findViewById(R.id.itemStatus)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_class, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val ci = items[pos]
            h.time.text = buildString {
                append(ci.entry.start.format(ScheduleManager.TIME_FMT))
                append(" - ")
                append(ci.entry.end.format(ScheduleManager.TIME_FMT))
                if (ci.entry.periods.isNotEmpty()) append("\n").append(ci.entry.periods)
            }
            h.title.text = ci.entry.title
            h.loc.text = if (ci.entry.loc.isNotEmpty()) "📍 ${ci.entry.loc}" else ""
            h.loc.visibility = if (ci.entry.loc.isEmpty()) View.GONE else View.VISIBLE
            val s = ci.startAt; val e = ci.endAt
            when {
                now.isBefore(s) -> { h.status.text = ""; h.status.visibility = View.GONE }
                !now.isAfter(e) -> { h.status.text = "进行中"; h.status.visibility = View.VISIBLE }
                else -> { h.status.text = "已结束"; h.status.visibility = View.VISIBLE }
            }
        }
    }
}
