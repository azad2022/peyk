package com.example.plugins

/**
 * Generates a specialized, copy-ready prompt for external AI assistants
 * (ChatGPT, Claude, Gemini) to author a valid, secure, offline-only `.peykplugin`
 * package conforming to the current PEYK Plugin Engine specification.
 */
object PluginAiPromptBuilder {

    val quickIdeaPresets: List<String> = listOf(
        "مدیریت انبار و موجودی فروشگاه",
        "حسابداری شخصی، دخل و خرج و بودجه",
        "چک‌لیست روزانه، عادت‌ها و یادداشت‌ها",
        "مدیریت نوبت‌دهی و پرونده مشتریان"
    )

    fun buildSpecializedPrompt(userIdea: String = ""): String {
        val trimmedIdea = userIdea.trim()
        val ideaBlock = if (trimmedIdea.isNotEmpty()) {
            """
            ایده افزونه مورد نظر من:
            «$trimmedIdea»
            لطفاً تمام صفحات، فرم‌ها، اعتبارسنجی‌ها، گزارش‌ها و تجربه کاربری را دقیقاً بر اساس همین ایده طراحی و پیاده‌سازی کن.
            """.trimIndent()
        } else {
            """
            ایده افزونه مورد نظر من:
            [اینجا ایده دقیق خودت را بنویس — مثلاً: مدیریت انبار فروشگاه، دخل و خرج شخصی، برنامه‌ریزی تمرین ورزشی یا لیست خرید]
            """.trimIndent()
        }

        val maxArchiveMb = PeykPluginConstants.MAX_ARCHIVE_BYTES / (1024L * 1024L)
        val maxExtractedMb = PeykPluginConstants.MAX_UNCOMPRESSED_BYTES / (1024L * 1024L)
        val maxStorageMb = PeykPluginConstants.MAX_PLUGIN_STORAGE_BYTES / (1024L * 1024L)
        val maxRecordKb = PeykPluginConstants.MAX_RECORD_PAYLOAD_BYTES / 1024

        return """
تو یک مهندس ارشد فرانت‌اند و معمار افزونه‌های پلتفرم آفلاین «پیک» (PEYK) هستی.
می‌خواهم یک افزونه کامل، حرفه‌ای، کاملاً آفلاین، بدون باگ و آماده نصب با فرمت استاندارد `.peykplugin` (یک فایل ZIP با پسوند `.peykplugin`) برایم بسازی.

$ideaBlock

────────────────────────
۱) ساختار الزامی فایل‌های بسته (.peykplugin)
تمام فایل‌ها باید مستقیم در ریشه آرشیو ZIP (بدون پوشه والد اضافه) قرار گیرند:
- `manifest.json`
- `index.html`
- `styles.css`
- `app.js`
- `assets/icon.png` (اختیاری، PNG مربعی)

────────────────────────
۲) استاندارد دقیق `manifest.json`
```json
{
  "schemaVersion": ${PeykPluginConstants.PLUGIN_SCHEMA_VERSION},
  "pluginId": "ir.user.myplugin",
  "name": "نام کوتاه فارسی افزونه",
  "description": "توضیح کوتاه کاربرد افزونه",
  "version": "1.0.0",
  "author": "نام سازنده",
  "minPeykApiVersion": ${PeykPluginConstants.PEYK_PLUGIN_API_VERSION},
  "runtime": "${PeykPluginConstants.RUNTIME_WEB}",
  "entryPoint": "index.html",
  "capabilities": [
    "storage.private",
    "files.export",
    "files.import"
  ]
}
```
قواعد مجوزها (`capabilities`) — فقط از این ۴ شناسه مجاز استفاده کن (بسته با مجوز ناشناس رد می‌شود):
- `storage.private`: خواندن و نوشتن داده اختصاصی افزونه
- `files.export`: خروجی فایل (JSON / CSV / TXT) با تأیید مستقیم کاربر
- `files.import`: ورود و بازیابی فایل انتخاب‌شده توسط کاربر
- `media.pick`: انتخاب تصویر از گالری با Android Photo Picker (فقط اگر واقعاً نیاز داری)

`pluginId` باید یکتا و فقط شامل حروف کوچک انگلیسی، عدد، نقطه، خط تیره یا زیرخط باشد (مثل `ir.user.inventory`).

────────────────────────
۳) API رسمی و اختصاصی `window.PeykPlugin` (کاملاً ناهمگام / Promise-based)
پیک به‌صورت خودکار این شیء قفل‌شده (frozen) را در صفحه تزریق می‌کند. فقط از همین متدها استفاده کن:
- `await window.PeykPlugin.getInfo()` → مشخصات افزونه و مجوزهای فعال
- `await window.PeykPlugin.getEnvironment()` → `{ isDarkTheme: boolean, ... }`
- `await window.PeykPlugin.storage.get(collection, recordId)` → `{ collection, recordId, payload, updatedAt }` یا `null`
- `await window.PeykPlugin.storage.list(collection)` → آرایه رکوردها
- `await window.PeykPlugin.storage.collections()` → لیست نام کالکشن‌ها
- `await window.PeykPlugin.storage.set(collection, recordId, payloadObject)`
- `await window.PeykPlugin.storage.delete(collection, recordId)`
- `await window.PeykPlugin.storage.clearCollection(collection)`
- `await window.PeykPlugin.storage.clearAll()`
- `await window.PeykPlugin.storage.batch({ upserts: [{ collection, recordId, payload }], deletes: [{ collection, recordId }], clearCollections: [] })`
- `await window.PeykPlugin.storage.exportBackup()` → `{ json: string }`
- `await window.PeykPlugin.storage.importBackup(jsonString)` → `{ imported: true, count: number }`
- `await window.PeykPlugin.files.exportText(fileName, content, mimeType)` → `{ saved: boolean }`
- `await window.PeykPlugin.files.importText(mimeTypes)` → `{ selected: boolean, content?: string }`
- `await window.PeykPlugin.media.pickImage()` → `{ selected: boolean, dataUrl?: string }`
- `await window.PeykPlugin.lifecycle.close()`

────────────────────────
۴) محدودیت‌های امنیتی و CSP (حیاتی — در صورت نقض، افزونه اجرا نمی‌شود!)
موتور پیک این Content-Security-Policy را روی تمام فایل‌ها اعمال می‌کند:
`default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self'; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';`

ممنوعیت‌های قطعی:
- هیچ `<script>` درون‌خطی (inline script) ننویس؛ تمام جاوااسکریپت باید در فایل‌های `.js` خارجی باشد.
- هیچ هندلر درون‌خطی مثل `onclick="..."` یا `onchange="..."` در HTML ننویس؛ فقط از `document.addEventListener` با `data-action` استفاده کن.
- هیچ `fetch`، `XMLHttpRequest`، `WebSocket`، CDN، فونت آنلاین یا لینک خارجی استفاده نکن.
- از `localStorage`، `sessionStorage`، `indexedDB` یا `eval` / `new Function` استفاده نکن.
- تمام ورودی‌های کاربر را قبل از قرار دادن در DOM با تابع `escapeHtml()` پاک‌سازی کن (ضد XSS).
- قبل از عملیات خروجی CSV، سلول‌های متنی شروع‌شده با `=`, `+`, `-`, `@` را با `'` محافظت کن (ضد Formula Injection).
- هیچ فایل اجرایی یا مسیر خطرناک (`../`) در آرشیو نباشد.

────────────────────────
۵) سهمیه فنی موتور پیک
- حداکثر حجم فایل فشرده `.peykplugin`: $maxArchiveMb مگابایت
- حداکثر حجم استخراج‌شده: $maxExtractedMb مگابایت و حداکثر ${PeykPluginConstants.MAX_ENTRY_COUNT} فایل
- حداکثر فضای ذخیره‌سازی افزونه: $maxStorageMb مگابایت (UTF-8) و ${PeykPluginConstants.MAX_PLUGIN_RECORD_COUNT} رکورد
- حداکثر حجم هر رکورد: $maxRecordKb کیلوبایت
- حداکثر تعداد عملیات در هر `storage.batch`: ${PeykPluginConstants.MAX_BATCH_OPERATIONS} عملیات (اگر بیشتر است chunked ارسال کن)

────────────────────────
۶) استانداردهای طراحی و تجربه کاربری (Production Quality)
- زبان کاملاً فارسی، جهت `dir="rtl"` و `lang="fa"`.
- پشتیبانی کامل از تم روشن و تاریک با خواندن `env.isDarkTheme` و افزودن کلاس `theme-dark` روی `body`.
- استفاده از `system-ui, -apple-system, "Segoe UI", Tahoma, sans-serif` (بدون فونت آنلاین).
- طراحی موبایل‌محور، لمس آسان (حداقل ارتفاع دکمه‌ها و چیپ‌ها `44px`)، نوار ناوبری پایین با آیکون‌های SVG تک‌رنگ (`currentColor`) و بدون تکیه بر ایموجی.
- نمایش خطاهای فرم به صورت واضح در مودال/فرم، قفل جلوگیری از دو بار کلیک (`isBusy`) روی عملیات ذخیره/حذف/خروجی، و تأیید قبل از حذف داده‌ها یا بازیابی پشتیبان.
- اگر بخش مالی یا محاسباتی دارد، فقط از **عدد صحیح** (بدون خطای اعشاری float) برای مبالغ استفاده کن و تاریخ‌ها را به صورت ISO (`YYYY-MM-DD`) ذخیره و به شمسی نمایش بده.
- قابلیت جستجو/فیلتر و پشتیبان‌گیری/بازیابی JSON (با نمایش هشدار جایگزینی) را در صورت مرتبط بودن پیاده کن.

────────────────────────
۷) قالب پاسخ مورد انتظار
1. کد کامل و بدون اختصار (بدون `...` یا TODO) برای هر فایل را به ترتیب جداگانه ارائه بده: `manifest.json`، `index.html`، `styles.css`، `app.js`.
2. در پایان، توضیح کوتاه ۲ خطی بده که چگونه فایل‌ها را مستقیم در ریشه ZIP فشرده کنم و پسوند آن را به `.peykplugin` تغییر دهم تا داخل بخش «افزونه‌ها» در پیک نصب شود.
        """.trimIndent()
    }
}
