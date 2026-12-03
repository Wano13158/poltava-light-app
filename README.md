# ⚡ Poltava Light (UA) — Power Outage Schedule Android App

> **[🇺🇦 Українська версія (Ukrainian)](README.uk.md)**

An **Android** application built with **Kotlin & Jetpack Compose** (`ua.poltava.light`, v2.0.2) for tracking hourly power outage schedules in **Poltava & Poltava Oblast, Ukraine** (JSC "POLTAVAOBLENERGO"), complete with a home-screen widget and background outage alerts.

- 📥 **Download APK:** [GitHub Releases](https://github.com/Wano13158/poltava-light-app/releases/latest)
- 🤖 **Telegram Update Bot:** [@Poltava_light_app_bot](https://t.me/Poltava_light_app_bot)

---

## ✨ Features

- **Live Outage Schedules (`PoltavaScheduleProvider`):** Displays current power status, hourly outage slots, and queue details.
- **Address & Queue Lookup (`AddressRepository`):** Find your outage queue quickly by street/address or select manually.
- **Home Screen Widget (`OutageWidgetProvider`):** Glanceable Android widget showing your queue and current/upcoming status.
- **Smart Background Alerts (`OutageCheckWorker`, `OutageAlarmReceiver`, `BootReceiver`):** WorkManager + AlarmManager notifications before scheduled outages/restorations, persisting across reboots.

---

## 🛠️ Build from Source

Open in **Android Studio** or build via Gradle:

```bash
./gradlew assembleDebug
```

---
> 🌐 **[Перейти до українського опису →](README.uk.md)**
