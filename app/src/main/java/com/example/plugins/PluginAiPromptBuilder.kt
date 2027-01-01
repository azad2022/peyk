package com.example.plugins

/**
 * Generates a comprehensive, copy-ready prompt for external AI assistants
 * (ChatGPT, Claude, Gemini) to author a valid, secure, offline-only `.peykplugin`
 * package conforming 100% to the live PEYK Plugin Engine v2 specification.
 */
object PluginAiPromptBuilder {

    val quickIdeaPresets: List<String> = listOf(
        "مدیریت انبار و موجودی فروشگاه",
        "حسابداری شخصی، دخل و خرج و بودجه",
        "چک‌لیست روزانه، عادت‌ها و یادآورها",
        "مدیریت نوبت‌دهی و پرونده مشتریان",
        "دفترچه اقساط و وام‌ها با سررسید شمسی"
    )

    fun buildSpecializedPrompt(userIdea: String = ""): String {
        val trimmedIdea = userIdea.trim()
        val ideaBlock = if (trimmedIdea.isNotEmpty()) {
            """
            ایده افزونه مورد نظر من:
            «$trimmedIdea»
            لطفاً تمام صفحات، فرم‌ها، اعتبارسنجی‌ها، گزارش‌ها، حالت‌های خالی و تجربه کاربری را دقیقاً بر اساس همین ایده طراحی و پیاده‌سازی کن.
            """.trimIndent()
        } else {
            """
            ایده افزونه مورد نظر من:
            [اینجا ایده دقیق خودت را بنویس — مثلاً: مدیریت انبار فروشگاه، دخل و خرج شخصی، برنامه‌ریزی تمرین ورزشی یا دفترچه اقساط]
            """.trimIndent()
        }

        val maxArchiveMb = PeykPluginConstants.MAX_ARCHIVE_BYTES / (1024L * 1024L)
        val maxExtractedMb = PeykPluginConstants.MAX_UNCOMPRESSED_BYTES / (1024L * 1024L)
        val maxStorageMb = PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES / (1024L * 1024L)
        val maxRecordKb = PeykPluginConstants.MAX_RECORD_PAYLOAD_BYTES / 1024
        val maxFileMb = PeykPluginConstants.MAX_FILE_TRANSFER_BYTES / (1024 * 1024)
        val maxManifestKb = PeykPluginConstants.MAX_MANIFEST_BYTES / 1024
        val maxIconKb = PeykPluginConstants.MAX_ICON_BYTES / 1024
        val chunkKb = PeykPluginConstants.BRIDGE_CHUNK_BYTES / 1024
        val eventList = PluginStandardEventTypes.all.sorted().joinToString("`, `", "`", "`")
        val intentList = PluginStandardIntentKinds.all.sorted().joinToString("`, `", "`", "`")

        return """
تو یک مهندس ارشد فرانت‌اند و معمار افزونه‌های پلتفرم کاملاً آفلاین «پیک» (PEYK) هستی.
می‌خواهم یک افزونه کامل، حرفه‌ای، زیبا، بدون باگ و آماده نصب با فرمت استاندارد `.peykplugin` (یک فایل ZIP تغییر پسوند داده شده به `.peykplugin`) برایم بسازی.

$ideaBlock

────────────────────────
۱) معماری موتور افزونه‌های پیک (چگونه کار می‌کند؟)
- افزونه‌ها داخل یک **Android WebView ایزوله** روی مبدأ مجازی `https://peykplugin.local` اجرا می‌شوند (هیچ دسترسی به اینترنت، فایل‌سیستم اندروید یا دیتابیس اصلی پیام‌رسان ندارند).
- موتور پیک پیش از نمایش `index.html` این دو فایل سیستمی را **به‌صورت خودکار** داخل `<head>` تزریق می‌کند (نیازی نیست خودت تگ `<script>` یا `<link>` آن‌ها را بنویسی):
  1. `/__peyk_sdk/peyk-ui-kit.css` (توکن‌های طراحی آماده `--peyk-bg`, `--peyk-surface`, `--peyk-surface-alt`, `--peyk-text`, `--peyk-text-muted`, `--peyk-border`, `--peyk-primary`, `--peyk-success`, `--peyk-warning`, `--peyk-danger` و کلاس‌های `.peyk-rtl`, `.peyk-card`, `.peyk-btn`, `.peyk-btn-outline`, `.peyk-btn-danger`, `.peyk-input`, `.peyk-select`, `.peyk-textarea`, `.peyk-badge`, `.peyk-notice`, `.peyk-table`, `.peyk-row`, `.peyk-grid`)
  2. `/__peyk_sdk/peyk-plugin-sdk.js` (شیء قفل‌شده و ناهمگام `window.PeykPlugin` مبتنی بر Promise و WebMessageListener امن)
- مدل اعتماد ۳ سطحی است: `OFFICIAL` (رسمی پیک)، `SIGNED` (امضاشده با ECDSA)، `UNVERIFIED` (شخص‌ثالث / ساخته‌شده با هوش مصنوعی). مجوزهای حساس در هنگام نصب **به‌صورت پیش‌فرض خاموش** هستند تا کاربر خودش فعالشان کند؛ بنابراین همیشه خطای `PERMISSION_DENIED` را با پیام فارسی مودبانه مدیریت کن و بدون کرش ادامه بده.

────────────────────────
۲) ساختار الزامی بسته `.peykplugin`
تمام فایل‌ها باید مستقیم در ریشه آرشیو ZIP (بدون پوشه والد اضافه) قرار گیرند (پیشوند `./` خروجی `zip -r` پذیرفته می‌شود ولی هرگونه `..`، مسیر مطلق یا `__MACOSX` رد یا نادیده گرفته می‌شود):
- `manifest.json` (حداکثر $maxManifestKb کیلوبایت)
- `index.html` (نقطه ورود HTML)
- `styles.css`
- `app.js` (یا چند فایل JS ماژولار)
- `assets/icon.png` (اختیاری، PNG/JPG/WEBP مربعی، حداکثر $maxIconKb کیلوبایت)

پسوندهای کاملاً مسدودشده در بسته: `.apk`, `.dex`, `.jar`, `.so`, `.exe`, `.sh`, `.bat`, `.py`, `.php`, `.wasm`, `.dll`, `.elf` (از الگوی پسوند دوگانه مثل `a.apk.png` هم خودداری کن).

────────────────────────
۳) استاندارد دقیق `manifest.json` (Engine v${PeykPluginConstants.PEYK_PLUGIN_API_VERSION})
```json
{
  "schemaVersion": ${PeykPluginConstants.PLUGIN_SCHEMA_VERSION},
  "pluginId": "ir.user.myplugin",
  "name": "نام کوتاه فارسی افزونه",
  "description": "توضیح کوتاه کاربرد افزونه",
  "version": "1.0.0",
  "author": "نام سازنده",
  "minPeykApiVersion": ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION},
  "sdkVersion": ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION},
  "runtime": "${PeykPluginConstants.RUNTIME_WEB}",
  "entryPoint": "index.html",
  "capabilities": [
    "storage.private",
    "files.export",
    "files.import"
  ]
}
```
قوانین اعتبارسنجی `manifest.json`:
- `schemaVersion`: `1` یا `2` (برای افزونه‌های جدید از `2` استفاده کن؛ اگر فقط امکانات پایه می‌خواهی می‌توانی `minPeykApiVersion: 1` بگذاری)
- `pluginId`: ۳ تا ۶۴ کاراکتر، الگوی دقیق `^[a-zA-Z0-9][a-zA-Z0-9._-]{2,63}${'$'}` (پیشنهاد: حروف کوچک مثل `ir.user.inventory`)
- `name`: ۱ تا ۶۴ کاراکتر | `description`: حداکثر ۴۰۰ کاراکتر | `author`: حداکثر ۶۴ کاراکتر
- `version`: الگوی `^[a-zA-Z0-9._+-]{1,32}${'$'}` (مثلاً `1.0.0`)
- `entryPoint`: فایل `.html` یا `.htm` نسبی | `icon`: اختیاری، فقط `png`/`jpg`/`jpeg`/`webp`
- فیلدهای اختیاری v2 (فقط اگر نیاز واقعی داری اضافه کن):
  - `events`: آرایه‌ای از رویدادهای مجاز: $eventList
  - `contributions`: `{ groupTools: [], channelTools: [], cardTypes: [], intentKinds: [] }` (انواع مجاز intent: $intentList)
  - `session`: `{ supported: true, minParticipants: 1, maxParticipants: 32, hostAuthoritative: true }` (`maxParticipants` بین `1` تا `200`)
  - `resourceLimits`: `{ maxStorageBytes, maxRecords, maxBridgeCallsPerMinute, maxPendingTasks }`

────────────────────────
۴) فهرست کامل ۱۸ مجوز رسمی (`capabilities`) — اصل حداقل دسترسی!
**فقط** مجوزهایی را درخواست کن که واقعاً در کد استفاده می‌شوند (هر مجوز ناشناس مثل `network.internet` باعث رد فوری بسته می‌شود):

الف) مجوزهای پایه (v1):
- `storage.private`: فضای ذخیره‌سازی اختصاصی و ایزوله افزونه در دستگاه
- `files.export`: خروجی فایل (JSON / CSV / TXT) با پنجره تأیید کاربر (`ACTION_CREATE_DOCUMENT`) [حساس]
- `files.import`: ورود و بازیابی فایل انتخاب‌شده توسط کاربر (`OpenDocument`) [حساس]
- `media.pick`: انتخاب تصویر از گالری با Android Photo Picker بدون مجوز ذخیره‌سازی [حساس]

ب) مجوزهای پیشرفته، گفتگو و قابلیت‌های بومی (v2):
- `storage.shared`: ذخیره محلی ایزوله مرتبط با همان گفتگو (`local_chat_scoped` — روی همین دستگاه ذخیره می‌شود و خودکار بین گوشی‌ها همگام‌سازی نمی‌شود!) [حساس، محدود به گفتگو]
- `sessions.collaborate`: جلسات مشارکتی گروهی P2P (ساخت، پیوستن، ارسال اکشن و commitState) [حساس، محدود به گفتگو]
- `events.subscribe`: دریافت رویدادهای مجاز همین گفتگو از EventBus [حساس، محدود به گفتگو]
- `cards.publish`: ارسال کارت تعاملی بومی (`PluginCard`) در گفتگو (اگر کاربر اجازه ارسال دارد) [حساس، محدود به گفتگو]
- `intents.send`: ارسال داده ساختاریافته به افزونه دیگر با تأیید مستقیم کاربر [حساس]
- `intents.receive`: دریافت داده تأییدشده توسط کاربر از افزونه‌های دیگر
- `tasks.schedule`: زمان‌بندی یادآور محلی آفلاین (حداکثر ${PeykPluginConstants.MAX_PENDING_TASKS_PER_PLUGIN} وظیفه در صف)
- `native.qr.generate`: تولید تصویر QR آفلاین به‌صورت `data:image/png;base64,...`
- `native.share`: اشتراک‌گذاری متنی با پنجره Share اندروید
- `native.notify`: نمایش اعلان محلی آفلاین (اگر اعلان‌های اندروید فعال باشد)
- `native.haptic`: بازخورد لرزشی لمسی کوتاه (`click`, `heavy`, `confirm`, `reject`)
- **توجه فنی مهم درباره ۳ مجوز رزروشده در میزبان فعلی:** مجوزهای `native.qr.scan`، `native.camera` و `native.audio.record` در اسکیمای مانیفست مجاز هستند اما در نسخه فعلی میزبان اندروید هنوز رابط کاربری آن‌ها پیاده‌سازی نشده و خطای عدم دسترس‌پذیری برمی‌گردانند؛ پس برای افزونه آماده اجرا روی آن‌ها حساب نکن و جایگزین متنی یا `media.pick` بگذار.

────────────────────────
۵) مرجع دقیق API شیء `window.PeykPlugin` (همگی Promise-based)

اطلاعات و محیط:
- `await window.PeykPlugin.getInfo()` → `{ pluginId, name, version, author, apiVersion, schemaVersion, capabilities, trustTier, isOfficial, scopeKey, chatId, sessionId, sharedStorageMode }`
- `await window.PeykPlugin.getEnvironment()` → `{ platform, hostApp, apiVersion, isDarkTheme, locale, direction, offlineOnly, chatId, chatType, chatTitle, myRole, sessionId, cardActionId, sharedStorageMode, canPublishCard }`
- `await window.PeykPlugin.lifecycle.close()`

ذخیره‌سازی اختصاصی (`storage.private`):
- `await window.PeykPlugin.storage.get(collection, recordId)` → `{ collection, recordId, payload, updatedAt }` یا `null`
- `await window.PeykPlugin.storage.list(collection)` → آرایه رکوردها
- `await window.PeykPlugin.storage.collections()` → آرایه نام کالکشن‌ها
- `await window.PeykPlugin.storage.set(collection, recordId, payloadObject)`
- `await window.PeykPlugin.storage.delete(collection, recordId)`
- `await window.PeykPlugin.storage.clearCollection(collection)`
- `await window.PeykPlugin.storage.clearAll()`
- `await window.PeykPlugin.storage.batch({ upserts: [{ collection, recordId, payload }], deletes: [{ collection, recordId }], clearCollections: [] })` (حداکثر ${PeykPluginConstants.MAX_BATCH_OPERATIONS} عملیات در هر فراخوانی)
- `await window.PeykPlugin.storage.exportBackup()` → `{ json: string }` (با `format: "peyk-plugin-backup"`, `pluginId`, `records`)
- `await window.PeykPlugin.storage.importBackup(jsonString)` → `{ imported: true, count: number }`

فایل و رسانه (`files.export` / `files.import` / `media.pick`):
- `await window.PeykPlugin.files.exportText(fileName, content, mimeType)` → `{ saved: boolean, cancelled?: boolean, uri?: string }` (برای فایل‌های بزرگ خودکار به‌صورت chunked $chunkKb کیلوبایتی تا $maxFileMb مگابایت ارسال می‌شود — **همیشه `res && res.saved` را چک کن!**)
- `await window.PeykPlugin.files.importText(mimeTypes)` → `{ selected: boolean, content?: string, fileName?: string|null, sha256?: string }`
- `await window.PeykPlugin.media.pickImage()` → `{ selected: boolean, mimeType?: string, dataUrl?: string }`

قابلیت‌های پیشرفته v2 (در صورت نیاز):
- `window.PeykPlugin.sharedStorage.{get, list, set, delete}` (فقط داخل گفتگو و محلی روی همان دستگاه)
- `window.PeykPlugin.sessions.{create, acceptInvite, declineInvite, join, leave, get, submitAction, commitState, drainActions, end}`
- `window.PeykPlugin.events.drain()`
- `window.PeykPlugin.cards.publish({ title, description, cardType, badge, details: [{ label, value }], actions: [{ id, label, actionType: "open_plugin"|"open_session", sessionId }] })`
- `window.PeykPlugin.intents.{send, receive}`
- `window.PeykPlugin.tasks.{schedule({ kind, dedupKey, scheduledAt, payload }), list(), cancel(taskId)}`
- `window.PeykPlugin.native.{generateQr(text, sizePx), shareText(title, text), notify(title, body), haptic(kind)}`

کدهای خطای استاندارد پل ارتباطی (`err.code`):
`PERMISSION_DENIED`, `INVALID_ARGUMENT`, `LIMIT_EXCEEDED`, `RUNTIME_ERROR`, `TIMEOUT`, `BRIDGE_UNAVAILABLE`

────────────────────────
۶) سیاست امنیتی CSP (دقیق و غیرقابل دورزدن!)
موتور پیک این هدر CSP را روی تمام پاسخ‌ها اعمال می‌کند:
`${PeykPluginSdkScript.CSP_POLICY}`

ممنوعیت‌های قطعی:
- هیچ `<script>` درون‌خطی (inline) و هیچ `onclick=`/`onchange=`/`onsubmit=` در HTML ننویس؛ تمام تعامل‌ها فقط با `addEventListener` و `data-action` پیاده شوند.
- هیچ `fetch`، `XMLHttpRequest`، `WebSocket`، CDN، فونت آنلاین یا URL خارجی ننویس.
- از `localStorage`، `sessionStorage`، `indexedDB`، `document.cookie`، `eval()`، `new Function()` و دیالوگ‌های `alert()` / `confirm()` / `prompt()` استفاده نکن (به‌جای آن‌ها مودال و toast داخلی بساز).
- تمام مقادیر کاربر را قبل از قرار دادن در `innerHTML` با `escapeHtml()` پاک‌سازی کن (یا از `textContent` استفاده کن) و هر `dataUrl` تصویر را با Regex دقیق `^data:image\/(png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=]+${'$'}` بررسی کن.
- برای خروجی CSV، سلول‌های متنی شروع‌شده با `=`, `+`, `-`, `@`, تب، کاراکتر return یا فضای خالی قبل از این نمادها را با `'` محافظت کن (ضد Formula Injection) و فایل را با UTF-8 BOM (`\uFEFF`) بساز تا اکسل فارسی را درست باز کند.

────────────────────────
۷) سهمیه‌ها و محدودیت‌های فنی موتور
- بسته فشرده `.peykplugin`: حداکثر $maxArchiveMb مگابایت
- فایل‌های استخراج‌شده: حداکثر $maxExtractedMb مگابایت و حداکثر ${PeykPluginConstants.MAX_ENTRY_COUNT} فایل
- فضای ذخیره‌سازی هر افزونه: حداکثر $maxStorageMb مگابایت (UTF-8) و ${PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT} رکورد
- حجم هر رکورد: حداکثر $maxRecordKb کیلوبایت | طول نام `collection`: حداکثر ${PeykPluginConstants.MAX_COLLECTION_LENGTH} کاراکتر (`^[a-zA-Z0-9._:-]+${'$'}`) | طول `recordId`: حداکثر ${PeykPluginConstants.MAX_RECORD_ID_LENGTH} کاراکتر
- سقف عملیات `storage.batch`: ${PeykPluginConstants.MAX_BATCH_OPERATIONS} عملیات (اگر بیشتر بود به‌صورت chunked ارسال کن)
- نرخ فراخوانی پل ارتباطی: حداکثر ${PeykPluginConstants.MAX_BRIDGE_CALLS_PER_MINUTE} درخواست در دقیقه (داده‌ها را در حافظه نگه دار و در حلقه به storage.set نزن!)
- سقف انتقال فایل: حداکثر $maxFileMb مگابایت

────────────────────────
۸) استانداردهای طراحی، پایداری WebView و تجربه کاربری حرفه‌ای
- زبان کاملاً فارسی، `lang="fa" dir="rtl"` و پشتیبانی کامل از تم روشن و تاریک بر اساس `env.isDarkTheme` (و در صورت نیاز انتخاب دستی کاربر).
- **پایداری کرومیوم / WebView اندروید (بسیار مهم):**
  - به هیچ وجه از `backdrop-filter: blur(...)` استفاده نکن (باعث کرش رندرر WebView در اندروید می‌شود!).
  - به جای `100dvh` از `100%` و Flexbox امن استفاده کن.
  - حداقل اندازه ناحیه لمس تمام دکمه‌ها، آیکون‌ها، چیپ‌ها و انتخابگرها **`48px`** باشد.
- فقط از `system-ui, -apple-system, "Vazirmatn", "Segoe UI", Tahoma, sans-serif` و آیکون‌های SVG تک‌رنگ (`currentColor`) استفاده کن.
- تمام اعداد ورودی (ارقام فارسی `۰-۹`، عربی `٠-٩` و جداکننده‌های `,` / `٬`) را نرمال‌سازی کن.
- برای مسائل مالی **فقط از عدد صحیح** (بدون خطای اعشاری float) استفاده کن؛ تاریخ‌ها را به‌صورت ISO (`YYYY-MM-DD`) ذخیره و به شمسی نمایش بده (با تبدیل دقیق خالص یا `Intl.DateTimeFormat('fa-IR-u-ca-persian')` به همراه fallback امن).
- روی عملیات ذخیره/حذف/خروجی/بازیابی قفل `isBusy` بگذار، خطاها را واضح داخل فرم نمایش بده، قبل از حذف یا بازیابی پشتیبان دیالوگ تأیید داخلی نشان بده، و در هنگام ویرایش یا حذف یک رکورد وضعیت فرم‌ها و یادآورهای مرتبط را تمیز همگام کن.

────────────────────────
۹) قالب خروجی مورد انتظار
1. کد کامل، واقعی و آماده اجرا (بدون `...`، placeholder یا TODO) را در بلوک‌های جداگانه تحویل بده:
   - `manifest.json`
   - `index.html`
   - `styles.css`
   - `app.js` (و در صورت نیاز ماژول‌های کمکی مثل `jalali.js` یا `domain.js`)
2. یک چک‌لیست بسیار کوتاه از قابلیت‌های استفاده‌شده و مجوزهای فعال افزونه بنویس.
3. در پایان، در ۲ خط توضیح بده چگونه فایل‌ها را مستقیم در ریشه ZIP قرار دهم، پسوند را به `.peykplugin` تغییر دهم و از بخش «افزونه‌ها» در پیک نصب کنم.
        """.trimIndent()
    }
}
