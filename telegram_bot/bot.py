#!/usr/bin/env python3
"""
Telegram Bot for "Світло Полтава" (Poltava Light App)
Handles /start, /app, sends the latest APK, broadcasts new releases to all users,
and provides an interactive Support & Bug Reporting system with screenshot uploads.
Bot username: @Poltava_light_app_bot
"""

import os
import sys
import re
import json
import time
import logging
from pathlib import Path
from datetime import datetime
import requests

# Set up paths
BASE_DIR = Path(__file__).resolve().parent.parent
TELEGRAM_DIR = Path(__file__).resolve().parent
SUBSCRIBERS_FILE = TELEGRAM_DIR / "subscribers.json"
BUG_REPORTS_FILE = TELEGRAM_DIR / "bug_reports.json"
REPLY_MAP_FILE = TELEGRAM_DIR / "admin_reply_map.json"
RELEASES_DIR = BASE_DIR / "releases"
LATEST_APK = RELEASES_DIR / "PoltavaLight_latest.apk"
GRADLE_FILE = BASE_DIR / "app" / "build.gradle.kts"

# Configuration
BOT_TOKEN = os.getenv("BOT_TOKEN", "YOUR_BOT_TOKEN_HERE")
API_URL = f"https://api.telegram.org/bot{BOT_TOKEN}"
ADMIN_CHAT_ID = 7412382403  # Larp / @OfficialGrut123

logging.basicConfig(
    format="%(asctime)s [%(levelname)s] %(message)s",
    level=logging.INFO
)
logger = logging.getLogger("PoltavaLightBot")

# In-memory user state tracking (chat_id -> state)
USER_STATES = {}


def get_app_version():
    """Extract versionName and versionCode from build.gradle.kts"""
    try:
        if GRADLE_FILE.exists():
            content = GRADLE_FILE.read_text(encoding="utf-8")
            vcode = re.search(r'versionCode\s*=\s*(\d+)', content)
            vname = re.search(r'versionName\s*=\s*"([^"]+)"', content)
            code = vcode.group(1) if vcode else "15"
            name = vname.group(1) if vname else "1.9.5"
            return name, code
    except Exception as e:
        logger.error(f"Error reading gradle file: {e}")
    return "1.9.5", "15"


def load_subscribers():
    """Load subscribers dict from JSON file"""
    if not SUBSCRIBERS_FILE.exists():
        return {}
    try:
        with open(SUBSCRIBERS_FILE, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception as e:
        logger.error(f"Failed to load subscribers: {e}")
        return {}


def save_subscribers(subs):
    """Save subscribers dict to JSON file"""
    try:
        with open(SUBSCRIBERS_FILE, "w", encoding="utf-8") as f:
            json.dump(subs, f, ensure_ascii=False, indent=2)
    except Exception as e:
        logger.error(f"Failed to save subscribers: {e}")


def load_bug_reports():
    """Load list of bug reports from JSON file"""
    if not BUG_REPORTS_FILE.exists():
        return []
    try:
        with open(BUG_REPORTS_FILE, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception as e:
        logger.error(f"Failed to load bug reports: {e}")
        return []


def save_bug_reports(reports):
    """Save list of bug reports to JSON file"""
    try:
        with open(BUG_REPORTS_FILE, "w", encoding="utf-8") as f:
            json.dump(reports, f, ensure_ascii=False, indent=2)
    except Exception as e:
        logger.error(f"Failed to save bug reports: {e}")


def load_reply_map():
    """Load admin message ID -> user chat ID mapping"""
    if not REPLY_MAP_FILE.exists():
        return {}
    try:
        with open(REPLY_MAP_FILE, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception as e:
        logger.error(f"Failed to load reply map: {e}")
        return {}


def save_reply_map(m):
    """Save admin message ID -> user chat ID mapping"""
    try:
        with open(REPLY_MAP_FILE, "w", encoding="utf-8") as f:
            json.dump(m, f, ensure_ascii=False, indent=2)
    except Exception as e:
        logger.error(f"Failed to save reply map: {e}")


def register_subscriber(chat_id, user_obj):
    """Add user to subscribers list if not present or update info"""
    subs = load_subscribers()
    cid_str = str(chat_id)
    username = user_obj.get("username", "")
    first_name = user_obj.get("first_name", "")
    last_name = user_obj.get("last_name", "")
    full_name = f"{first_name} {last_name}".strip()

    is_new = cid_str not in subs
    subs[cid_str] = {
        "chat_id": chat_id,
        "username": username,
        "name": full_name,
        "updated_at": datetime.now().isoformat(),
        "created_at": subs[cid_str]["created_at"] if not is_new else datetime.now().isoformat()
    }
    save_subscribers(subs)
    if is_new:
        logger.info(f"New subscriber registered: {cid_str} (@{username}, {full_name}) (Total: {len(subs)})")
    return is_new


def send_message(chat_id, text, reply_markup=None):
    """Send text message via Telegram API"""
    url = f"{API_URL}/sendMessage"
    payload = {
        "chat_id": chat_id,
        "text": text,
        "parse_mode": "HTML",
        "disable_web_page_preview": True
    }
    if reply_markup:
        payload["reply_markup"] = json.dumps(reply_markup)

    try:
        resp = requests.post(url, json=payload, timeout=15)
        return resp.json()
    except Exception as e:
        logger.error(f"Error sending message to {chat_id}: {e}")
        return None


def send_photo_by_id(chat_id, photo_file_id, caption=None, reply_markup=None):
    """Send photo by Telegram file_id"""
    url = f"{API_URL}/sendPhoto"
    payload = {
        "chat_id": chat_id,
        "photo": photo_file_id,
        "parse_mode": "HTML"
    }
    if caption:
        payload["caption"] = caption
    if reply_markup:
        payload["reply_markup"] = json.dumps(reply_markup)

    try:
        resp = requests.post(url, json=payload, timeout=25)
        return resp.json()
    except Exception as e:
        logger.error(f"Error sending photo to {chat_id}: {e}")
        return None


def send_document_by_id(chat_id, doc_file_id, caption=None, reply_markup=None):
    """Send document by Telegram file_id"""
    url = f"{API_URL}/sendDocument"
    payload = {
        "chat_id": chat_id,
        "document": doc_file_id,
        "parse_mode": "HTML"
    }
    if caption:
        payload["caption"] = caption
    if reply_markup:
        payload["reply_markup"] = json.dumps(reply_markup)

    try:
        resp = requests.post(url, json=payload, timeout=25)
        return resp.json()
    except Exception as e:
        logger.error(f"Error sending document to {chat_id}: {e}")
        return None


def send_apk_document(chat_id, caption=None):
    """Upload and send the latest APK file directly to the user"""
    apk_path = LATEST_APK
    if not apk_path.exists():
        apks = sorted(RELEASES_DIR.glob("PoltavaLight_v*.apk"), key=lambda p: p.stat().st_mtime, reverse=True)
        if apks:
            apk_path = apks[0]
        else:
            send_message(chat_id, "⚠️ Файл APK наразі збирається. Спробуйте через хвилину!")
            return False

    v_name, v_code = get_app_version()
    size_mb = apk_path.stat().st_size / (1024 * 1024)

    if not caption:
        caption = (
            f"⚡ <b>Світло Полтава v{v_name} (Build {v_code})</b>\n\n"
            f"📦 Розмір файлу: <b>{size_mb:.1f} MB</b>\n"
            f"🕒 Оновлено: <b>{datetime.now().strftime('%d.%m.%Y %H:%M')}</b>\n\n"
            f"✨ <i>Натисніть на файл вище для завантаження та встановлення на ваш Android смартфон!</i>"
        )

    url = f"{API_URL}/sendDocument"
    logger.info(f"Sending APK ({apk_path.name}, {size_mb:.1f}MB) to {chat_id}...")
    
    send_message(chat_id, "⏳ <i>Надсилаю свіжий файл застосунку, зачекайте кілька секунд...</i>")

    try:
        with open(apk_path, "rb") as f:
            files = {
                "document": (apk_path.name, f, "application/vnd.android.package-archive")
            }
            data = {
                "chat_id": chat_id,
                "caption": caption,
                "parse_mode": "HTML"
            }
            resp = requests.post(url, data=data, files=files, timeout=60)
            res_json = resp.json()
            if res_json.get("ok"):
                logger.info(f"APK successfully sent to {chat_id}")
                return True
            else:
                logger.error(f"Telegram error sending APK: {res_json}")
                send_message(chat_id, f"❌ Помилка надсилання: {res_json.get('description')}")
                return False
    except Exception as e:
        logger.error(f"Exception sending APK to {chat_id}: {e}")
        send_message(chat_id, f"❌ Не вдалося надіслати файл: {e}")
        return False


def get_main_keyboard():
    """Main keyboard markup with Support / Bug reporting button"""
    return {
        "keyboard": [
            [{"text": "📥 Завантажити застосунок (/app)"}],
            [{"text": "🛠 Повідомити про баг / Підтримка"}],
            [{"text": "📊 Статус та версія"}, {"text": "ℹ️ Допомога"}]
        ],
        "resize_keyboard": True
    }


def get_cancel_keyboard():
    """Cancel keyboard markup during bug reporting"""
    return {
        "keyboard": [
            [{"text": "❌ Скасувати"}]
        ],
        "resize_keyboard": True
    }


def handle_update(update):
    """Process single incoming Telegram update"""
    message = update.get("message")
    if not message:
        return

    chat = message.get("chat", {})
    chat_id = chat.get("id")
    user = message.get("from", {})
    text = (message.get("text") or "").strip()
    caption = (message.get("caption") or "").strip()
    photo = message.get("photo")
    document = message.get("document")

    if not chat_id:
        return

    # Always register / update subscriber info
    register_subscriber(chat_id, user)
    v_name, v_code = get_app_version()

    # 1. ADMIN ACTIONS (Replying to bug reports or viewing /reports)
    if chat_id == ADMIN_CHAT_ID:
        # Check if admin replied to a message in Telegram chat
        reply_to = message.get("reply_to_message")
        if reply_to:
            orig_msg_id = reply_to.get("message_id")
            reply_map = load_reply_map()
            target_user_id = reply_map.get(str(orig_msg_id))
            if target_user_id:
                reply_content = text or caption or ""
                send_message(
                    int(target_user_id),
                    f"💬 <b>Відповідь від розробника «Світло Полтава»:</b>\n\n{reply_content}"
                )
                send_message(
                    ADMIN_CHAT_ID,
                    f"✅ Вашу відповідь успішно надіслано користувачу <code>{target_user_id}</code>!"
                )
                return

        # /reply command: /reply <chat_id> <text>
        if text.startswith("/reply "):
            parts = text.split(" ", 2)
            if len(parts) >= 3:
                try:
                    target_user_id = int(parts[1])
                    reply_content = parts[2]
                    send_message(
                        target_user_id,
                        f"💬 <b>Відповідь від розробника «Світло Полтава»:</b>\n\n{reply_content}"
                    )
                    send_message(
                        ADMIN_CHAT_ID,
                        f"✅ Відповідь надіслано користувачу <code>{target_user_id}</code>!"
                    )
                    return
                except ValueError:
                    send_message(ADMIN_CHAT_ID, "⚠️ Формат: <code>/reply CHAT_ID текст відповіді</code>")
                    return

        # /reports or /bugs command: show recent reports
        if text in ("/reports", "/bugs", "/tickets"):
            reports = load_bug_reports()
            if not reports:
                send_message(ADMIN_CHAT_ID, "📭 Баг-репортів поки що немає.")
                return
            last_reports = reports[-10:]
            lines = [f"📋 <b>Останні {len(last_reports)} звернень:</b>\n"]
            for r in reversed(last_reports):
                media_badge = "📸 [Скріншот]" if r.get("has_photo") or r.get("has_document") else ""
                t = r.get("timestamp", "")
                time_str = t[11:16] + " " + t[8:10] + "." + t[5:7] if len(t) >= 16 else t
                lines.append(
                    f"• <b>#{r.get('id')}</b> від <b>{r.get('name', '')}</b> (<code>{r.get('chat_id')}</code>) {media_badge}\n"
                    f"  <i>«{r.get('text', '(без тексту)')}»</i>\n"
                    f"  Час: {time_str}\n"
                )
            lines.append("<i>Щоб відповісти користувачу:</i> <code>/reply ID текст</code>")
            send_message(ADMIN_CHAT_ID, "\n".join(lines))
            return

    # 2. CANCEL ACTION
    if text in ("❌ Скасувати", "/cancel"):
        USER_STATES.pop(chat_id, None)
        send_message(
            chat_id,
            "❌ Звернення скасовано. Якщо виникнуть питання чи побажання — завжди раді допомогти!",
            reply_markup=get_main_keyboard()
        )
        return

    # 3. TRIGGER SUPPORT / BUG REPORT MODE
    is_support_trigger = (
        text.startswith("/support") or
        text.startswith("/bug") or
        text.startswith("/report") or
        text.startswith("/feedback") or
        "Повідомити про баг" in text or
        "Підтримка" in text or
        text == "/start support"
    )

    if is_support_trigger:
        USER_STATES[chat_id] = "WAITING_BUG_REPORT"
        prompt = (
            f"🛠 <b>Служба підтримки та повідомлення про баг</b>\n\n"
            f"Ви помітили неточність, помилку або баг у додатку <b>«Світло Полтава»</b>?\n\n"
            f"💡 <b>Як надіслати репорт:</b>\n"
            f"1️⃣ Вкажіть версію додатку (наприклад: <code>v{v_name}</code>)\n"
            f"2️⃣ Опишіть, що сталося (який баг або що не працює)\n"
            f"3️⃣ <b>Прикріпіть скріншот екрана</b> 📸 (це суттєво допоможе розробнику швидше все пофіксити!)\n\n"
            f"✍️ <i>Напишіть повідомлення та/або прикріпіть скріншот прямо зараз сюди 👇</i>"
        )
        send_message(chat_id, prompt, reply_markup=get_cancel_keyboard())
        return

    # 4. SUBMITTING A BUG REPORT (User in WAITING state, OR sent a photo/document)
    is_in_support_state = USER_STATES.get(chat_id) == "WAITING_BUG_REPORT"
    has_media = bool(photo or document)

    if is_in_support_state or has_media:
        USER_STATES.pop(chat_id, None)
        report_text = text if text else caption
        username = user.get("username", "")
        first_name = user.get("first_name", "")
        last_name = user.get("last_name", "")
        full_name = f"{first_name} {last_name}".strip() or "Користувач"
        uname_display = f"@{username}" if username else "без @юзернейма"
        user_link = f"<a href='tg://user?id={chat_id}'>{full_name}</a>"

        admin_caption = (
            f"🚨 <b>НОВИЙ БАГ-РЕПОРТ / ПІДТРИМКА</b>\n\n"
            f"👤 <b>Від:</b> {user_link} ({uname_display})\n"
            f"🆔 <b>ID користувача:</b> <code>{chat_id}</code>\n"
            f"🕒 <b>Час:</b> {datetime.now().strftime('%d.%m.%Y %H:%M:%S')}\n"
            f"📱 <b>Версія в боті:</b> v{v_name} (Build {v_code})\n\n"
            f"📝 <b>Повідомлення:</b>\n"
            f"<i>{report_text if report_text else '(текст відсутній, надіслано скріншот/файл)'}</i>\n\n"
            f"💬 <i>Щоб відповісти користувачу через бота:</i> зробіть <b>Reply</b> на це повідомлення або напишіть:\n"
            f"<code>/reply {chat_id} текст відповіді</code>"
        )

        admin_res = None
        if photo:
            highest_photo = photo[-1]["file_id"]
            admin_res = send_photo_by_id(ADMIN_CHAT_ID, highest_photo, caption=admin_caption)
        elif document:
            doc_id = document["file_id"]
            admin_res = send_document_by_id(ADMIN_CHAT_ID, doc_id, caption=admin_caption)
        else:
            admin_res = send_message(ADMIN_CHAT_ID, admin_caption)

        if admin_res and admin_res.get("ok"):
            admin_msg_id = admin_res["result"]["message_id"]
            reply_map = load_reply_map()
            reply_map[str(admin_msg_id)] = chat_id
            save_reply_map(reply_map)

        # Save to bug_reports.json
        reports = load_bug_reports()
        reports.append({
            "id": len(reports) + 1,
            "chat_id": chat_id,
            "name": full_name,
            "username": username,
            "text": report_text,
            "has_photo": bool(photo),
            "has_document": bool(document),
            "timestamp": datetime.now().isoformat()
        })
        save_bug_reports(reports)

        user_confirmation = (
            f"✅ <b>Дякуємо! Ваше звернення успішно передано розробнику.</b> ⚡️\n\n"
            f"Ми вже зафіксували баг-репорт та працюємо над його виправленням! 🫡\n\n"
            f"<i>Якщо у вас є додаткові деталі — ви можете надіслати їх сюди будь-коли.</i>"
        )
        send_message(chat_id, user_confirmation, reply_markup=get_main_keyboard())
        return

    # 5. STANDARD COMMANDS
    if text.startswith("/start"):
        greeting = (
            f"👋 <b>Вітаємо у боті додатку «Світло Полтава»!</b> ⚡🇺🇦\n\n"
            f"Цей бот автоматично надсилає нові оновлення, дозволяє завантажити найсвіжіший APK та повідомляти про будь-які баги напряму розробнику.\n\n"
            f"📱 <b>Поточна версія:</b> v{v_name} (Build {v_code})\n"
            f"🔔 Ви автоматично підписані на сповіщення про вихід нових версій!\n\n"
            f"Зараз я надішлю вам APK-файл для встановлення 👇"
        )
        send_message(chat_id, greeting, reply_markup=get_main_keyboard())
        send_apk_document(chat_id)

    elif text.startswith("/app") or text.startswith("/apk") or text.startswith("/download") or "Завантажити" in text:
        send_apk_document(chat_id)

    elif text.startswith("/stats") or text.startswith("/status") or "Статус" in text:
        subs = load_subscribers()
        reports = load_bug_reports()
        apk_path = LATEST_APK
        apk_status = "✅ Зібрано і готово" if apk_path.exists() else "⚠️ Не знайдено"
        msg = (
            f"📊 <b>Статус системи «Світло Полтава»:</b>\n\n"
            f"⚡ Версія додатку: <b>v{v_name} (Build {v_code})</b>\n"
            f"📦 Статус APK: <b>{apk_status}</b>\n"
            f"👥 Підписників бота: <b>{len(subs)}</b> користувачів\n"
            f"📨 Отримано баг-репортів: <b>{len(reports)}</b>\n"
            f"🕒 Серверний час: <b>{datetime.now().strftime('%d.%m.%Y %H:%M:%S')}</b>\n\n"
            f"Щоб завантажити останню версію, тисніть /app\n"
            f"Щоб повідомити про баг, тисніть «🛠 Повідомити про баг / Підтримка»"
        )
        send_message(chat_id, msg, reply_markup=get_main_keyboard())

    elif text.startswith("/grafik") or text.startswith("/schedule") or text.startswith("/cherga"):
        msg = (
            "⚡️ <b>Офіційний розклад відключень</b> відображається безпосередньо у додатку «Світло Полтава»!\n\n"
            "Додаток отримує офіційні дані напряму від АТ «Полтаваобленерго» та автоматично оновлюється щохвилини.\n\n"
            "Щоб завантажити або оновити додаток, натисніть /app або кнопку «📥 Завантажити застосунок» нижче 👇"
        )
        send_message(chat_id, msg, reply_markup=get_main_keyboard())

    elif text.startswith("/help") or "Допомога" in text:
        help_text = (
            f"ℹ️ <b>Команди бота «Світло Полтава»:</b>\n\n"
            f"🔹 <b>/app</b> — Завантажити останній APK файл\n"
            f"🔹 <b>/support</b> — Повідомити про баг та надіслати скріншот розробнику\n"
            f"🔹 <b>/status</b> — Перевірити версію та кількість користувачів\n"
            f"🔹 <b>/start</b> — Перезапустити бота та отримати застосунок\n"
            f"🔹 <b>/help</b> — Довідка\n\n"
            f"Всі користувачі бота автоматично отримують сповіщення та файл оновлення відразу при випуску нового релізу! 🚀"
        )
        send_message(chat_id, help_text, reply_markup=get_main_keyboard())

    else:
        msg = (
            f"👋 Ви написали: <i>{text}</i>\n\n"
            f"• Щоб завантажити додаток <b>«Світло Полтава» v{v_name}</b>, натисніть /app\n"
            f"• Щоб повідомити про баг або помилку зі скріншотом — натисніть <b>🛠 Повідомити про баг / Підтримка</b>"
        )
        send_message(chat_id, msg, reply_markup=get_main_keyboard())


def broadcast_new_version(custom_msg=None):
    """Broadcast latest APK to all subscribers"""
    subs = load_subscribers()
    v_name, v_code = get_app_version()
    total = len(subs)

    if total == 0:
        logger.warning("No subscribers found to broadcast to.")
        print(f"⚠️ Немає підписників для розсилки.")
        return

    logger.info(f"Starting broadcast of v{v_name} (Build {v_code}) to {total} subscribers...")
    print(f"🚀 Починаємо розсилку версії v{v_name} (Build {v_code}) для {total} користувачів...")

    apk_path = LATEST_APK
    size_mb = apk_path.stat().st_size / (1024 * 1024) if apk_path.exists() else 0

    changelog_file = TELEGRAM_DIR / "CHANGELOG.txt"
    if changelog_file.exists():
        notes = changelog_file.read_text(encoding="utf-8").strip()
    else:
        notes = "• Виправлено баг з часом включення\n• Оновлено інтерфейс"

    changelog_text = custom_msg or (
        f"🚀 <b>Нове оновлення «Світло Полтава» v{v_name} (Build {v_code})!</b>\n\n"
        f"✨ <b>Що нового в цій версії:</b>\n"
        f"{notes}\n\n"
        f"📦 Розмір: <b>{size_mb:.1f} MB</b>\n\n"
        f"Встановіть оновлений файл APK нижче 👇"
    )

    success_count = 0
    fail_count = 0

    for cid_str, info in subs.items():
        try:
            chat_id = int(cid_str)
            logger.info(f"Sending to {chat_id} ({info.get('name', '')})...")
            send_message(chat_id, changelog_text)
            time.sleep(0.3)
            ok = send_apk_document(chat_id)
            if ok:
                success_count += 1
            else:
                fail_count += 1
            time.sleep(1)
        except Exception as e:
            logger.error(f"Failed to send update to {cid_str}: {e}")
            fail_count += 1

    print(f"✅ Розсилку завершено! Успішно: {success_count}, Помилок: {fail_count} (Всього: {total})")


def send_single_user_update(chat_id, custom_msg=None):
    """Send APK and changelog message to a single specific user"""
    v_name, v_code = get_app_version()
    apk_path = LATEST_APK
    size_mb = apk_path.stat().st_size / (1024 * 1024) if apk_path.exists() else 0

    changelog_file = TELEGRAM_DIR / "CHANGELOG.txt"
    if changelog_file.exists():
        notes = changelog_file.read_text(encoding="utf-8").strip()
    else:
        notes = "• Оновлення системи та виправлення помилок"

    changelog_text = custom_msg or (
        f"🚀 <b>Оновлення «Світло Полтава» v{v_name} (Build {v_code})!</b>\n\n"
        f"✨ <b>Що нового в цій версії:</b>\n"
        f"{notes}\n\n"
        f"📦 Розмір: <b>{size_mb:.1f} MB</b>\n\n"
        f"Встановіть оновлений файл APK нижче 👇"
    )

    print(f"🚀 Відправляємо v{v_name} (Build {v_code}) користувачу {chat_id}...")
    send_message(chat_id, changelog_text)
    time.sleep(0.5)
    ok = send_apk_document(chat_id)
    if ok:
        print(f"✅ Успішно надіслано для {chat_id}!")
    else:
        print(f"❌ Помилка надсилання для {chat_id}!")


def run_polling_loop():
    """Long polling loop for updates from Telegram"""
    logger.info("Starting Telegram Bot long-polling loop for @Poltava_light_app_bot...")
    offset = 0

    try:
        me = requests.get(f"{API_URL}/getMe", timeout=10).json()
        if not me.get("ok"):
            logger.error(f"Invalid bot token: {me}")
            sys.exit(1)
        bot_user = me["result"]["username"]
        logger.info(f"Bot connected successfully: @{bot_user}")
    except Exception as e:
        logger.error(f"Cannot connect to Telegram API: {e}")
        time.sleep(3)

    while True:
        try:
            url = f"{API_URL}/getUpdates?offset={offset}&timeout=25"
            resp = requests.get(url, timeout=30)
            data = resp.json()

            if not data.get("ok"):
                logger.warning(f"getUpdates returned error: {data}")
                time.sleep(3)
                continue

            updates = data.get("result", [])
            for upd in updates:
                offset = max(offset, upd["update_id"] + 1)
                try:
                    handle_update(upd)
                except Exception as e:
                    logger.error(f"Error handling update {upd.get('update_id')}: {e}", exc_info=True)

        except requests.exceptions.Timeout:
            continue
        except requests.exceptions.ConnectionError:
            logger.warning("Network connection lost. Retrying in 5 seconds...")
            time.sleep(5)
        except Exception as e:
            logger.error(f"Polling exception: {e}")
            time.sleep(3)


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--broadcast":
        custom = sys.argv[2] if len(sys.argv) > 2 else None
        broadcast_new_version(custom)
    elif len(sys.argv) > 1 and sys.argv[1] == "--send-to":
        target_chat = int(sys.argv[2])
        custom = sys.argv[3] if len(sys.argv) > 3 else None
        send_single_user_update(target_chat, custom)
    elif len(sys.argv) > 1 and sys.argv[1] == "--status":
        v_name, v_code = get_app_version()
        subs = load_subscribers()
        reports = load_bug_reports()
        print(f"Bot: @Poltava_light_app_bot")
        print(f"App Version: v{v_name} (Build {v_code})")
        print(f"Subscribers: {len(subs)}")
        print(f"Bug Reports: {len(reports)}")
    else:
        run_polling_loop()
