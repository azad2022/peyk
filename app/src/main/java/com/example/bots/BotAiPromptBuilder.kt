package com.example.bots

/**
 * Generates a comprehensive, copy-ready prompt for external AI assistants
 * (ChatGPT, Claude, Gemini) to author a valid, secure, offline-only `.peykbot`
 * package conforming 100% to the live PEYK Group Bot Engine.
 */
object BotAiPromptBuilder {

    val quickIdeaPresets: List<String> = listOf(
        "ضدهرزنامه، لینک‌گیر و اخطاردهی خودکار",
        "مسابقه معلومات عمومی با امتیازدهی پایدار",
        "قرعه‌کشی گروهی، نوبت‌دهی و تیم‌بندی تصادفی",
        "خوش‌آمدگویی حرفه‌ای، قوانین و یادداشت‌های ادمین",
        "آمار فعالیت اعضا، لیدربورد و نظرسنجی تعاملی",
        "بازی گروهی متنی با حفظ وضعیت در حافظه"
    )

    val minimalManifestTemplate: String = """
{
  "schemaVersion": 1,
  "botId": "com.custom.mybot",
  "name": "نام فارسی ربات",
  "description": "توضیح کوتاه کارکرد ربات در گروه",
  "author": "نام سازنده",
  "version": "1.0.0",
  "category": "utility",
  "entryPoint": "bot.js",
  "permissions": [
    "SEND_MESSAGE",
    "BOT_STORAGE"
  ],
  "commands": [
    { "name": "help", "description": "نمایش راهنمای دستورات" }
  ],
  "triggers": {
    "onMessage": true,
    "onCommand": true,
    "onMemberJoin": false,
    "onMemberLeave": false,
    "onPollVote": false
  }
}
    """.trimIndent()

    fun buildSpecializedPrompt(userIdea: String = ""): String {
        val trimmedIdea = userIdea.trim()
        val ideaBlock = if (trimmedIdea.isNotEmpty()) {
            """
            ایده ربات مورد نظر من:
            «$trimmedIdea»
            لطفاً تمام دستورات، منطق مدیریت رویدادها، کنترل دسترسی ادمین، ساختار حافظه پایدار، مدیریت خطا و پیام‌های فارسی را دقیقاً بر اساس همین ایده طراحی و پیاده‌سازی کن.
            """.trimIndent()
        } else {
            """
            ایده ربات مورد نظر من:
            [اینجا ایده دقیق خودت را بنویس — مثلاً: ربات ضدهرزنامه و لینک‌گیر با ۳ اخطار، ربات مسابقه چهارگزینه‌ای با لیدربورد، ربات نوبت‌دهی یا قرعه‌کشی گروهی]
            """.trimIndent()
        }

        val maxZipMb = PeykBotArchiveSecurity.MAX_UNCOMPRESSED_BYTES / (1024L * 1024L)
        val maxScriptKb = PeykBotArchiveSecurity.MAX_BOT_SCRIPT_BYTES / 1024
        val maxManifestKb = PeykBotArchiveSecurity.MAX_MANIFEST_BYTES / 1024
        val maxIconKb = PeykBotArchiveSecurity.MAX_ICON_BYTES / 1024
        val maxStorageKb = BOT_MAX_STORAGE_BYTES / 1024
        val rateWindowSec = PeykBotRuntimeEngine.RATE_LIMIT_WINDOW_MS / 1000L

        return """
تو یک مهندس ارشد جاوااسکریپت و معمار ربات‌های پیام‌رسان هستی.
می‌خواهم یک ربات گروهی کامل، سریع، امن، بدون باگ و کاملاً آفلاین مطابق استاندارد رسمی `.peykbot` برای پیام‌رسان اندرویدی «پیک» (Peyk) برایم بسازی.

$ideaBlock

==================================================
۱. سیستم ربات‌های گروهی پیک دقیقاً چگونه کار می‌کند؟
==================================================
- **مدل اجرایی میزبان‌محور (Host-Authoritative P2P):**
  - ربات‌ها داخل **گروه‌های همتابه‌همتا (Wi-Fi Direct / Mesh)** اجرا می‌شوند.
  - وقتی رویداد از طرف سایر اعضا می‌آید، **فقط گوشی مالک/میزبان گروه** ربات را اجرا می‌کند و خروجی ربات را با شناسه `bot:<botId>` برای همه اعضا پخش می‌کند تا پاسخ‌ها دو بار ارسال نشوند.
  - برای جلوگیری از حلقه بی‌نهایت، موتور پیک تمام رویدادهای تولیدشده توسط شناسه‌های `bot:*` را خودکار نادیده می‌گیرد.
- **محیط اجرای ایزوله و آفلاین (Headless WebView Sandbox):**
  - کد `bot.js` داخل یک WebView مخفی و کاملاً بدون اینترنت (`default-src 'none'; connect-src 'none'`), بدون دسترسی به فایل‌سیستم و بدون `JavascriptInterface` اجرا می‌شود.
  - اجرای هر رویداد **کاملاً همزمان (Synchronous)** و مستقل است؛ پس متغیرهای سراسری درون حافظه رم بین دو رویداد حفظ **نمی‌شوند**. هر داده ماندگار (امتیاز، اخطار، قوانین، وضعیت بازی، یادداشت‌ها) **فقط** باید در `BOT_STORAGE` ذخیره شود.
  - **تراکنش امن حافظه (Transactional Rollback):** اگر حین اجرای رویداد خطای کنترل‌نشده (`throw`) رخ دهد، یا حافظه از `$maxStorageKb` کیلوبایت رد شود، یا شیء حلقوی (`circular`) باشد، تغییرات حافظه آن رویداد **کاملاً برگردانده می‌شوند** تا وضعیت گروه خراب نشود.
- **قفل دسترسی دو لایه:**
  - ادمین گروه هنگام افزودن ربات می‌تواند هر مجوز را جداگانه فعال یا خاموش کند.
  - مجوزهای مدیریتی (`DELETE_MESSAGE`, `PIN_MESSAGE`, `MUTE_MEMBER`) علاوه بر تایید مجوز، نیازمند نقش ادمین یا مالک بودن میزبان نیز هستند و موتور پیک از **بی‌صدا کردن مالک و ادمین‌ها** و **دستکاری پیام‌های گروه‌های دیگر** به‌صورت سخت‌گیرانه جلوگیری می‌کند.

==================================================
۲. ساختار الزامی بسته `.peykbot` (فایل ZIP استاندارد)
==================================================
تمام فایل‌ها باید مستقیم در ریشه فایل `.zip` (یا نهایتاً داخل یک پوشه ریشه واحد) باشند و پسوند فایل نهایی `.peykbot` یا `.zip` باشد:
- `manifest.json` (اجباری — حداکثر $maxManifestKb کیلوبایت)
- `bot.js` (اجباری — کد منطق ربات، حداکثر $maxScriptKb کیلوبایت، پسوند `.js` یا `.mjs`)
- `icon.png` (اختیاری — تصویر مربعی `png` / `jpg` / `jpeg` / `webp`، حداکثر $maxIconKb کیلوبایت؛ هرگز `svg` نگذار!)

محدودیت‌های امنیتی آرشیو:
- حداکثر ${PeykBotArchiveSecurity.MAX_ZIP_ENTRIES} فایل و حداکثر $maxZipMb مگابایت حجم کل استخراج‌شده.
- بدون مسیرهای `..` یا `/` ابتدایی یا `:` و بدون پسوندهای مسدودشده: `.apk`, `.aab`, `.dex`, `.jar`, `.so`, `.exe`, `.bat`, `.cmd`, `.sh`, `.elf`, `.dll`, `.dylib`, `.class`, `.py`, `.php`, `.wasm`, `.vbs`, `.ps1` (از پسوند دوگانه هم استفاده نکن).

==================================================
۳. ساختار و قوانین سخت‌گیرانه `manifest.json`
==================================================
```json
$minimalManifestTemplate
```
قوانین دقیق اعتبارسنجی (در صورت نقض هر مورد، بسته هنگام نصب رد می‌شود):
- `schemaVersion`: حتماً عدد صحیح `1` (عدد `2` رد می‌شود!).
- `botId`: الگوی دقیق `^[A-Za-z0-9][A-Za-z0-9._-]{2,63}${'$'}` (۳ تا ۶۴ کاراکتر انگلیسی، با حرف یا عدد شروع شود، بدون `..` و بدون فارسی).
- `name`: غیرخالی، حداکثر ۶۰ کاراکتر.
- `description`: حداکثر ۶۰۰ کاراکتر | `author`: حداکثر ۶۴ کاراکتر | `version`: حداکثر ۳۲ کاراکتر.
- `category`: یکی از `"moderation"` (مدیریت گروه)، `"game"` (بازی و سرگرمی)، `"utility"` (ابزار و دستیار)، یا `"custom"` (سفارشی).
- `entryPoint`: فایل نسبی `.js` (پیشنهاد: `"bot.js"`). هرگز `"index.html"` نگذار.
- `commands`: **فقط نام انگلیسی ASCII** با الگوی `^[a-zA-Z0-9_]{1,24}${'$'}` بدون `/` (مثلاً `"quiz"` برای `/quiz` — **نام فارسی دستور در `manifest.json` باعث رد شدن بسته می‌شود!** حداکثر ۲۵ دستور نگهداری می‌شود).
- `permissions`: **فقط** مجوزهایی را درخواست کن که واقعاً در کد استفاده می‌شوند:
  - `SEND_MESSAGE`: ارسال پیام / ریپلای
  - `SEND_POLL`: ساخت نظرسنجی تعاملی
  - `READ_MEMBERS`: دریافت آرایه `event.members` و `api.getMembers()`
  - `BOT_STORAGE`: حافظه پایدار اختصاصی هر گروه (حداکثر $maxStorageKb کیلوبایت JSON Object)
  - `DELETE_MESSAGE`: حذف پیام [مدیریتی]
  - `PIN_MESSAGE`: سنجاق کردن پیام [مدیریتی]
  - `MUTE_MEMBER`: بی‌صدا کردن کاربر عادی [مدیریتی]
- `triggers`: پنج کلید بولی (`onMessage`, `onCommand`, `onMemberJoin`, `onMemberLeave`, `onPollVote`). فقط رویدادهایی که ربات نیاز دارد را `true` بگذار تا مصرف پردازنده کم بماند.

==================================================
۴. مرجع کامل رویدادها (`event`) برای هر ۵ نوع رویداد
==================================================
پارس دستورات توسط موتور پیک:
- پیام متنی شروع‌شده با `/command` (الگوی `^[a-z0-9_]{1,24}${'$'}`) به‌عنوان `"COMMAND"` ارسال می‌شود؛ حتی اگر چندخطی باشد.
- **هدف‌گیری دقیق ربات:** اگر کاربر بنویسد `/help@com.custom.mybot`، فقط ربات با همان `botId` رویداد را دریافت می‌کند.
- مسیرهای دارای `/` اضافی مثل `/sdcard/file.txt` به‌عنوان `"MESSAGE"` ارسال می‌شوند.

فیلدهای مشترک در همه رویدادها:
- `event.type`: یکی از `"COMMAND"` | `"MESSAGE"` | `"MEMBER_JOIN"` | `"MEMBER_LEAVE"` | `"POLL_VOTE"`
- `event.chatId`, `event.chatTitle`, `event.memberCount`, `event.timestamp`
- `event.botId`, `event.botName`
- `event.senderId`, `event.senderName`, `event.senderIsAdmin` (boolean — در تمام رویدادها شامل `POLL_VOTE` موجود است!)
- `event.members`: فقط اگر `READ_MEMBERS` فعال باشد: `[{ memberId, displayName, role, isMuted }]` که `role` یکی از `"OWNER" | "ADMIN" | "MEMBER"` است.

فیلدهای اختصاصی هر رویداد:
- `COMMAND` و `MESSAGE`: `event.messageId`, `event.text`, `event.command` (حروف کوچک بدون `/`), `event.args` (آرایه کلمات بعد از دستور), `event.argsText` (متن کامل بعد از دستور، شامل خط جدید).
- `MEMBER_JOIN` و `MEMBER_LEAVE`: `event.targetMemberId`, `event.targetMemberName` (`senderIsAdmin` برابر `false`).
- `POLL_VOTE`: `event.messageId`, `event.pollOptionIndex` (۰ تا `pollOptionCount-1`), `event.pollOptionCount`, `event.pollQuestion`, `event.pollOptionText`, `event.pollIsFromThisBot` (boolean).

==================================================
۵. مرجع کامل API قفل‌شده (`api.*`) در `bot.js`
==================================================
شیء `api` با `Object.freeze` قفل شده است. قبل از استفاده از هر قابلیت اختیاری با `api.hasPermission(...)` وضعیت مجوز را بررسی کن:

- `api.hasPermission(name)` → `boolean`
- `api.log(message)` → ثبت لاگ برای خطایابی (حداکثر ۱۰ لاگ در هر اجرا، هرکدام ۲۴۰ کاراکتر)
- `api.reply(text)` → `boolean` | ریپلای به `event.messageId` (متن خالی یا بدون مجوز `SEND_MESSAGE` مقدار `false` برمی‌گرداند و سهمیه اکشن نمی‌سوزاند)
- `api.sendMessage(text, options)` → `boolean` | `options`: `{ replyToMessageId?: string, isSilent?: boolean }`
- `api.sendPoll(question, optionsArray, allowMultiple)` → `boolean` | نیاز به `SEND_POLL` (حداقل ۲ و حداکثر ۱۰ گزینه غیرتکراری و غیرخالی؛ طول سوال ۲۴۰ و هر گزینه ۱۲۰ کاراکتر)
- `api.deleteMessage(messageId)` → `boolean` | نیاز به `DELETE_MESSAGE` (اگر `messageId` خالی باشد، روی `event.messageId` عمل می‌کند)
- `api.pinMessage(messageId, pinned)` → `boolean` | نیاز به `PIN_MESSAGE` (`pinned` پیش‌فرض `true`)
- `api.muteMember(memberId, muted)` → `boolean` | نیاز به `MUTE_MEMBER` (`muted` پیش‌فرض `true`؛ مالک و ادمین‌ها قابل بی‌صدا شدن نیستند)
- `api.getMembers()` → آرایه اعضا (در نبود `READ_MEMBERS` آرایه خالی `[]`)
- `api.getStorage(key, defaultValue)` → نیاز به `BOT_STORAGE` (کلید با `trim().slice(0, 80)` نرمال‌سازی می‌شود؛ کلیدهای `__proto__`, `constructor`, `prototype` مسدودند)
- `api.setStorage(key, value)` → `boolean` | نیاز به `BOT_STORAGE` (مقدار باید JSON-serializable و غیرحلقوی باشد؛ برای حفظ پایداری، کل حافظه باید یک Object JSON زیر $maxStorageKb کیلوبایت بماند)
- `api.removeStorage(key)` → `boolean` | نیاز به `BOT_STORAGE`
- `api.getStorageKeys()` → آرایه نام کلیدهای ذخیره‌شده

==================================================
۶. سهمیه‌ها، محدودیت‌ها و اشتباهات رایج
==================================================
1. حداکثر **$BOT_MAX_ACTIONS_PER_EVENT اکشن** در هر رویداد و حداکثر **${PeykBotRuntimeEngine.RATE_LIMIT_MAX_ACTIONS} اکشن در هر $rateWindowSec ثانیه** برای هر ربات در هر گروه.
2. حداکثر طول هر پیام ارسالی: **$BOT_MAX_MESSAGE_LENGTH کاراکتر**.
3. مهلت سخت اجرای هر رویداد: **${BOT_EXECUTION_TIMEOUT_MS / 1000.0} ثانیه** (در صورت حلقه بی‌نهایت یا کندی، WebView تخریب و ریست می‌شود). منطق ربات باید در کمتر از **۲۰۰ میلی‌ثانیه** تمام شود.
4. موارد کاملاً مسدود/ممنوع: `fetch`, `XMLHttpRequest`, `WebSocket`, `EventSource`, `Worker`, `localStorage`, `sessionStorage`, `indexedDB`, `document`, `window`, `globalThis`, `alert`, `confirm`, `prompt`, `setTimeout`, `setInterval`, `eval`, `Function`, `Reflect`, `Proxy` و توابع ناهمگام (`async`/`await`/Promise).
5. برای مقایسه اعداد ورودی کاربران ایرانی، یک تابع کوچک تبدیل ارقام فارسی (`۰-۹`) و عربی (`٠-٩`) به انگلیسی بنویس.
6. همیشه قبل از خواندن ویژگی از اشیاء داخل `BOT_STORAGE` از `Object.prototype.hasOwnProperty.call(...)` استفاده کن و از کلیدهای `__proto__`, `constructor`, `prototype` پرهیز کن.
7. برای ذخیره آمار کاربران در `BOT_STORAGE` سقف تعداد بگذار (مثلاً ۳۰ تا ۵۰ کاربر اخیر) تا حافظه هیچ‌وقت از $maxStorageKb کیلوبایت عبور نکند.

==================================================
۷. الگوی پایه و سالم `bot.js`
==================================================
```js
PeykBot.onEvent(function (event, api) {
  function isSafeKey(k) {
    return !!k && k !== "__proto__" && k !== "constructor" && k !== "prototype";
  }

  if (event.type === "MEMBER_JOIN") {
    api.sendMessage("خوش آمدی " + (event.targetMemberName || "دوست عزیز") + "!");
    return;
  }

  if (event.type === "POLL_VOTE" && event.pollIsFromThisBot) {
    if (api.hasPermission("BOT_STORAGE")) {
      var votes = api.getStorage("pollVotes", 0);
      api.setStorage("pollVotes", votes + 1);
    }
    return;
  }

  if (event.type === "COMMAND") {
    if (event.command === "help") {
      api.reply("راهنمای ربات:\n/help — نمایش این راهنما");
      return;
    }
    if (event.command === "adminonly" && !event.senderIsAdmin) {
      api.reply("این دستور فقط برای مالک و ادمین‌های گروه مجاز است.");
      return;
    }
  }
});
```

==================================================
۸. قالب خروجی مورد انتظار
==================================================
- اگر به ابزار ساخت فایل دسترسی داری، مستقیماً آرشیو ZIP با پسوند `.peykbot` شامل `manifest.json` و `bot.js` بساز و لینک دانلود بده؛
- در غیر این صورت، کد کامل، سالم و بدون حذف هیچ بخش با `...` یا TODO را در دو بلوک مجزا ارائه بده:
  1. `manifest.json`
  2. `bot.js`
- در پایان، فهرست کوتاهی از دستورات و مجوزهای استفاده‌شده بنویس و در ۲ خط بگو چطور فایل‌ها را مستقیم در ریشه ZIP قرار دهم، پسوند را به `.peykbot` تغییر دهم و از «مرکز ربات‌های گروهی» پیک وارد کنم.
        """.trimIndent()
    }
}
