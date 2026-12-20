# 上课提醒 Class Reminder

一个极简的安卓上课提醒应用：课表与全部行为参数都由 **JSON 文件**驱动，完全离线运行，无网络权限、无账号、无广告。

- 课前提醒：每节课开始前 N 分钟通知（N 可在界面或 config.json 自选）
- 每日汇总：每晚定时推送"明天有几节课"及明细（可开关、可调时间）
- 首页：今天 / 明天课程列表，自动识别当前是第几周
- 开机/改配置后自动重排未来 N 天的全部闹钟，幂等无重复

作者：**庄泽 (Zhuang Ze)** · 许可证：[GPL-3.0-or-later](LICENSE)

## 快速上手

1. 安装 APK（`允许安装未知应用`）
2. 打开 App，点「通知权限」授权；若出现黄色提示条，点「开启精确闹钟」
3. 把你的手机文件管理器打开到应用目录：

```
Android/data/com.zhuangze.classreminder/files/
├── schedule.json   ← 你的课表（首次运行自动生成示例）
└── config.json     ← 提醒参数（首次运行自动生成默认值）
```

4. 用任何文本编辑器修改 `schedule.json` 换上真实课表，回到 App 前台即自动生效（无需重启）

懒得手写 JSON？把课表拍照或复制给 AI，粘贴 [docs/ai-schedule-prompt.md](docs/ai-schedule-prompt.md) 里的提示词，让它直接生成可用的 `schedule.json`。

## schedule.json 格式

```json
{
  "anchorMonday": "2026-09-07",
  "totalWeeks": 16,
  "note": "任意备注，会显示在首页",
  "classes": [
    {"title": "高等数学", "dow": 1, "periods": "1-2节",
     "start": "08:00", "end": "09:40", "loc": "教学楼A-101", "weeks": "1-16"}
  ]
}
```

| 字段 | 含义 |
|---|---|
| `anchorMonday` | 第 1 周周一的日期 |
| `totalWeeks` | 学期总周数 |
| `dow` | 1=周一 … 7=周日 |
| `start` / `end` | 上课/下课时间 `HH:mm` |
| `weeks` | 生效周：`1-16`、`2-6,9-15` 或 `3`；数字和范围可以用英文逗号组合，`全周`、`单周`、`双周` 需单独填写 |

## config.json 格式

```json
{
  "leadMinutes": 15,
  "leadOptions": [5, 10, 15, 20, 30],
  "dailySummary": { "enabled": true, "time": "20:00" },
  "horizonDays": 14,
  "fallbackWindowMinutes": 15
}
```

| 字段 | 含义 |
|---|---|
| `leadMinutes` | 课前多少分钟提醒（界面切换会写回此文件） |
| `leadOptions` | 界面提供的可选档位，可自定义任意数组 |
| `dailySummary` | 每日汇总开关与时间 |
| `horizonDays` | 向后自动排程的天数（1–60） |
| `fallbackWindowMinutes` | 系统拒绝精确闹钟时，窗口闹钟允许的最大偏差 |

修改后可在仓库根目录用 Python 3 校验，第二个文件可省略：

```bash
python3 tools/validate_schedule.py schedule.json config.json
```

Windows 如已安装 Python Launcher，可用 `py -3` 替代 `python3`。

## 从源码构建

需要 JDK 17 和 Android SDK（Android SDK Platform 36、Build-Tools 36.0.0）。如果 Gradle 找不到 SDK，就将 [local.properties.example](local.properties.example) 复制为 `local.properties`，并把 `sdk.dir` 改成当前机器的 SDK 路径。

在仓库根目录构建：

```bash
# macOS / Linux
./gradlew :app:assembleDebug
```

```powershell
# Windows
.\gradlew.bat :app:assembleDebug
```

两个命令的产物均为 `app/build/outputs/apk/debug/app-debug.apk`。

## 隐私说明

应用不申请网络权限，不采集、不上传任何数据；课表与设置只保存在本机应用私有目录。仓库示例数据均为虚构。

## License

GPL-3.0-or-later © 2026 Zhuang Ze（庄泽）
详见 [LICENSE](LICENSE)。衍生作品须以同许可证开源。
