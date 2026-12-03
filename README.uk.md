# ⚡ Полтава Світло (UA) — Додаток графіків відключень світла

> **[🇬🇧 English version](README.md)**

**Android-додаток** на **Kotlin та Jetpack Compose** (`ua.poltava.light`, v2.0.2) для відстеження графіків погодинних відключень електроенергії у **Полтаві та Полтавській області** (АТ «Полтаваобленерго»), із віджетом на робочий стіл, сповіщеннями та Telegram-ботом для оновлень (**[@Poltava_light_app_bot](https://t.me/Poltava_light_app_bot)**).

---

## ✨ Можливості

- **Актуальні графіки (`PoltavaScheduleProvider`):** поточний стан світла, погодинні слоти та деталі черги.
- **Пошук черги за адресою (`AddressRepository`):** швидке визначення вашої черги або вибір вручну.
- **Віджет на головний екран (`OutageWidgetProvider`):** відображення статусу та черги прямо на робочому столі Android.
- **Фонові сповіщення (`OutageCheckWorker`, `OutageAlarmReceiver`, `BootReceiver`):** нагадування перед відключенням/ввімкненням світла (працюють навіть після перезавантаження телефону).
- **Telegram-бот оновлень (`telegram_bot/bot.py`, `publish_apk.sh`):** автоматична збірка APK та розсилка нових версій підписникам через **@Poltava_light_app_bot**.

---

## 🛠️ Збірка та запуск

1. **Android-додаток:**
   Відкрийте в **Android Studio** або зберіть через Gradle:
   ```bash
   ./gradlew assembleDebug
   ```
2. **Telegram-бот оновлень (опціонально):**
   ```bash
   export BOT_TOKEN="ваш_токен_бота"
   python3 telegram_bot/bot.py
   ```
