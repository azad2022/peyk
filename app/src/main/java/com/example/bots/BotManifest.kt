package com.example.bots

import kotlinx.serialization.Serializable

const val BOT_PACKAGE_EXTENSION = "peykbot"
const val BOT_PACKAGE_MIME = "application/vnd.peyk.bot+zip"
const val BOT_SENDER_PREFIX = "bot:"
const val SAMPLE_GROUP_BOT_ID = "com.peyk.sample.grouphelper"
const val SAMPLE_GROUP_BOT_VERSION = "2.0.0"

enum class BotPermission(
    val id: String,
    val titleFa: String,
    val descriptionFa: String,
    val requiresAdmin: Boolean = false
) {
    SEND_MESSAGE(
        id = "SEND_MESSAGE",
        titleFa = "ارسال پیام",
        descriptionFa = "ارسال پاسخ، خوش‌آمدگویی و اعلان در گروه"
    ),
    SEND_POLL(
        id = "SEND_POLL",
        titleFa = "ساخت نظرسنجی",
        descriptionFa = "ایجاد نظرسنجی تعاملی در گروه"
    ),
    READ_MEMBERS(
        id = "READ_MEMBERS",
        titleFa = "خواندن لیست اعضا",
        descriptionFa = "مشاهده نام، نقش و وضعیت بی‌صدا بودن اعضا"
    ),
    BOT_STORAGE(
        id = "BOT_STORAGE",
        titleFa = "حافظه اختصاصی ربات",
        descriptionFa = "ذخیره امتیازها، قوانین و تنظیمات در همین گروه (حداکثر ۶۴ کیلوبایت)"
    ),
    DELETE_MESSAGE(
        id = "DELETE_MESSAGE",
        titleFa = "حذف پیام‌ها",
        descriptionFa = "حذف پیام‌های تبلیغاتی یا غیرمجاز توسط ربات",
        requiresAdmin = true
    ),
    PIN_MESSAGE(
        id = "PIN_MESSAGE",
        titleFa = "سنجاق کردن پیام",
        descriptionFa = "سنجاق کردن اطلاعیه‌ها و پیام‌های مهم گروه",
        requiresAdmin = true
    ),
    MUTE_MEMBER(
        id = "MUTE_MEMBER",
        titleFa = "بی‌صدا کردن اعضا",
        descriptionFa = "محدود کردن ارسال پیام برای اعضای خاطی",
        requiresAdmin = true
    );

    companion object {
        fun fromId(raw: String): BotPermission? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }

        fun parseCsv(csv: String): Set<BotPermission> {
            if (csv.isBlank()) return emptySet()
            return csv.split(',')
                .mapNotNull { fromId(it) }
                .toSet()
        }

        fun toCsv(permissions: Collection<BotPermission>): String =
            permissions.distinct().joinToString(",") { it.id }
    }
}

enum class BotCategory(val id: String, val labelFa: String) {
    MODERATION("moderation", "مدیریت گروه"),
    GAME("game", "بازی و سرگرمی"),
    UTILITY("utility", "ابزار و دستیار"),
    CUSTOM("custom", "سفارشی");

    companion object {
        fun fromId(raw: String): BotCategory =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) } ?: CUSTOM
    }
}

@Serializable
data class BotCommandSpec(
    val name: String,
    val description: String = ""
)

@Serializable
data class BotTriggersSpec(
    val onMessage: Boolean = true,
    val onCommand: Boolean = true,
    val onMemberJoin: Boolean = false,
    val onMemberLeave: Boolean = false,
    val onPollVote: Boolean = false
)

@Serializable
data class PeykBotManifest(
    val schemaVersion: Int = 1,
    val botId: String,
    val name: String,
    val description: String = "",
    val author: String = "کاربر پیک",
    val version: String = "1.0.0",
    val category: String = "custom",
    val entryPoint: String = "bot.js",
    val icon: String? = null,
    val permissions: List<String> = listOf("SEND_MESSAGE", "BOT_STORAGE"),
    val commands: List<BotCommandSpec> = emptyList(),
    val triggers: BotTriggersSpec = BotTriggersSpec()
)

object PeykBotStandardSpec {
    const val AI_PROMPT_TEMPLATE: String = """
نقش تو: یک مهندس ارشد جاوااسکریپت و طراح ربات‌های پیام‌رسان هستی.
هدف: ساخت یک ربات کامل، سریع، امن و کاملاً آفلاین برای گروه‌های پیام‌رسان اندرویدی «پیک» (Peyk) مطابق استاندارد رسمی `.peykbot`.

==================================================
۱. ساختار دقیق بسته (`.peykbot` یعنی فایل ZIP استاندارد)
==================================================
تمام فایل‌ها باید در ریشه آرشیو `.zip` (یا نهایتاً یک پوشه ریشه) قرار بگیرند و پسوند خروجی `.peykbot` یا `.zip` باشد:
- `manifest.json` (اجباری)
- `bot.js` (اجباری - کد منطق ربات به زبان Vanilla JS / ES6)
- `icon.png` (اختیاری - آیکن مربعی سبک)
محدودیت‌های امنیتی: حداکثر ۵۰ فایل و ۵ مگابایت، بدون مسیر `..` یا مسیر مطلق `/` و بدون پسوندهای اجرایی مثل `.apk`, `.dex`, `.jar`, `.so`, `.sh`, `.exe`.

==================================================
۲. الگوی دقیق `manifest.json`
==================================================
{
  "schemaVersion": 1,
  "botId": "com.custom.mybot",
  "name": "نام فارسی ربات",
  "description": "توضیح کوتاه یک‌خطی درباره کارکرد ربات",
  "author": "نام سازنده",
  "version": "1.0.0",
  "category": "moderation",
  "entryPoint": "bot.js",
  "permissions": [
    "SEND_MESSAGE",
    "SEND_POLL",
    "READ_MEMBERS",
    "BOT_STORAGE",
    "DELETE_MESSAGE",
    "PIN_MESSAGE",
    "MUTE_MEMBER"
  ],
  "commands": [
    { "name": "help", "description": "نمایش راهنمای دستورات" },
    { "name": "rules", "description": "نمایش قوانین گروه" }
  ],
  "triggers": {
    "onMessage": true,
    "onCommand": true,
    "onMemberJoin": true,
    "onMemberLeave": false,
    "onPollVote": false
  }
}

قوانین `manifest.json`:
- `botId`: بین ۳ تا ۶۴ کاراکتر انگلیسی (حروف، عدد، نقطه `.`، `_` یا `-`).
- `category`: یکی از `"moderation"` (مدیریت گروه)، `"game"` (بازی و سرگرمی)، `"utility"` (ابزار)، یا `"custom"` (سفارشی).
- `permissions`: **فقط** دسترسی‌هایی را بنویس که ربات واقعاً لازم دارد؛ ادمین گروه هنگام افزودن ربات آن‌ها را تایید یا محدود می‌کند:
  - `SEND_MESSAGE`: ارسال پیام در گروه
  - `SEND_POLL`: ساخت نظرسنجی تعاملی
  - `READ_MEMBERS`: خواندن لیست اعضا (`event.members`)
  - `BOT_STORAGE`: حافظه پایدار اختصاصی این ربات در این گروه (حداکثر ۶۴ کیلوبایت JSON)
  - `DELETE_MESSAGE`: حذف پیام (نیاز به نقش ادمین/مالک)
  - `PIN_MESSAGE`: سنجاق کردن پیام (نیاز به نقش ادمین/مالک)
  - `MUTE_MEMBER`: بی‌صدا کردن کاربر (نیاز به نقش ادمین/مالک)
- `commands`: نام دستور بدون کاراکتر `/` (مثلاً `"quiz"` برای `/quiz`).

==================================================
۳. محیط اجرای ایزوله و امن (Zero-Network Sandbox)
==================================================
کد `bot.js` بدون دسترسی به اینترنت، فایل‌سیستم یا رابط کاربری در یک Sandbox همزمان و سریع اجرا می‌شود:
1. هیچ درخواست شبکه (`fetch`, `XMLHttpRequest`, `WebSocket`) مجاز نیست.
2. از `localStorage`, `sessionStorage`, `indexedDB`, `alert`, `confirm`, `prompt`, `setTimeout`, `setInterval` استفاده نکن.
3. تمام اجرای هر رویداد باید **همزمان (Synchronous)** و در کمتر از ۲۰۰ میلی‌ثانیه تمام شود.
4. برای ذخیره امتیاز، قوانین، اخطارها یا وضعیت بازی گروهی **فقط** از `api.getStorage` / `api.setStorage` استفاده کن.
5. هرگز با پیام‌های خود ربات حلقه ایجاد نکن (موتور پیک به‌صورت خودکار پیام‌های ربات‌ها را فیلتر می‌کند).

==================================================
۴. قرارداد رسمی API در `bot.js` (`PeykBot.onEvent`)
==================================================
تابع اصلی ربات را دقیقاً به این شکل ثبت کن:

```js
PeykBot.onEvent(function (event, api) {
  // event.type یکی از:
  // "COMMAND" | "MESSAGE" | "MEMBER_JOIN" | "MEMBER_LEAVE" | "POLL_VOTE"
  //
  // فیلدهای مشترک event:
  // event.chatId, event.chatTitle, event.memberCount, event.timestamp
  // event.botId, event.botName
  // event.senderId, event.senderName, event.senderIsAdmin
  // event.messageId, event.text
  // event.command (فقط برای COMMAND - بدون / و با حروف کوچک)
  // event.args (آرایه کلمات بعد از دستور)
  // event.argsText (متن کامل بعد از دستور)
  // event.members (فقط اگر READ_MEMBERS مجاز باشد: [{ memberId, displayName, role, isMuted }])
  // event.targetMemberId, event.targetMemberName (برای MEMBER_JOIN / MEMBER_LEAVE)
  // event.pollOptionIndex, event.pollQuestion, event.pollOptionText, event.pollIsFromThisBot (برای POLL_VOTE)

  // توابع api:
  // api.reply(text)                       -> پاسخ ریپلای به پیام فعلی (نیاز به SEND_MESSAGE)
  // api.sendMessage(text, options)        -> options: { replyToMessageId?, isSilent? }
  // api.sendPoll(question, optionsArray, allowMultiple) -> نیاز به SEND_POLL
  // api.deleteMessage(messageId)          -> نیاز به DELETE_MESSAGE
  // api.pinMessage(messageId, pinned)     -> نیاز به PIN_MESSAGE
  // api.muteMember(memberId, muted)       -> نیاز به MUTE_MEMBER
  // api.getStorage(key, defaultValue)     -> نیاز به BOT_STORAGE
  // api.setStorage(key, value)            -> نیاز به BOT_STORAGE
  // api.removeStorage(key)                -> نیاز به BOT_STORAGE
  // api.getStorageKeys()                  -> آرایه کلیدهای ذخیره‌شده (نیاز به BOT_STORAGE)
  // api.getMembers()                      -> آرایه اعضا (نیاز به READ_MEMBERS)
  // api.hasPermission(name)               -> بررسی مجوز فعال ربات (boolean)
  // api.log(message)                      -> ثبت لاگ سبک برای خطایابی

  if (event.type === "COMMAND" && event.command === "ping") {
    api.reply("پونگ! ربات فعال است.");
  }
});
```

نکات مهم:
- اگر کاربر چند عمل پشت سر هم بخواهد، حداکثر ۸ اکشن در هر رویداد پذیرفته می‌شود.
- کل متن پیام‌های خروجی فارسی، خوانا، دقیق و بدون ایموجی اضافه باشند.
- اگر ربات بازی یا آزمون گروهی است، وضعیت فعلی بازی و امتیازات را در `BOT_STORAGE` نگه دار تا بعد از بستن برنامه هم حفظ شوند.

==================================================
۵. درخواست من از تو
==================================================
حالا ربات **[ایده ربات دلخواه خود را اینجا بنویسید — مثلاً ربات ضدهرزنامه و خوش‌آمدگویی، ربات مسابقه‌ی معلومات عمومی، ربات نوبت‌دهی، ربات قرعه‌کشی گروهی و...]** را دقیقاً طبق قوانین بالا طراحی کن:
- اگر به ابزار ساخت فایل دسترسی داری، مستقیماً فایل `.peykbot` (آرشیو ZIP شامل `manifest.json` و `bot.js`) را بساز و لینک دانلود بده؛
- در غیر این صورت، کد کامل `manifest.json` و `bot.js` را بدون حذف هیچ بخشی با `...` در دو بلوک جداگانه ارائه بده.
"""
}
