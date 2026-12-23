# راهنمای توسعه افزونه‌های پیام‌رسان پیک (`.peykplugin`)

این راهنما استاندارد رسمی ساخت، بسته‌بندی، نصب و آزمایش افزونه‌ها روی موتور **Peyk Plugin Engine (API v1)** را توضیح می‌دهد.

## ۱. ساختار بسته `.peykplugin`

هر افزونه یک آرشیو ZIP استاندارد با پسوند `.peykplugin` است که فایل `manifest.json` باید در ریشه آن قرار داشته باشد:

```text
MyPlugin.peykplugin (ZIP)
├── manifest.json
├── index.html
├── styles.css
├── app.js
└── assets/
    └── icon.png   (اختیاری: png/jpg/jpeg/webp، حداکثر 512KB)
```

> محدودیت‌های امنیتی بسته:
> - حداکثر حجم بسته فشرده: **10 MB**
> - حداکثر حجم استخراج‌شده: **20 MB**
> - حداکثر تعداد فایل: **120 فایل**
> - هرگونه فایل اجرایی (`.apk`, `.dex`, `.jar`, `.so`, `.exe`, `.sh`, `.wasm` و ...) و مسیرهای Zip Slip (`../`) مسدود می‌شوند.

## ۲. نمونه `manifest.json`

```json
{
  "schemaVersion": 1,
  "pluginId": "ir.example.myplugin",
  "name": "نام افزونه",
  "description": "توضیح کوتاه درباره عملکرد افزونه",
  "version": "1.0.0",
  "author": "نام توسعه‌دهنده",
  "minPeykApiVersion": 1,
  "runtime": "web",
  "entryPoint": "index.html",
  "icon": "assets/icon.png",
  "capabilities": [
    "storage.private",
    "files.export"
  ]
}
```

### مجوزهای مجاز (v1 Allowlist)
هر مجوز ناشناخته در زمان نصب رد می‌شود:
- `storage.private` — فضای ذخیره‌سازی ایزوله و اختصاصی افزونه
- `files.export` — خروجی گرفتن فایل (JSON / CSV / متن) با تأیید مستقیم کاربر
- `files.import` — خواندن فایل انتخاب‌شده توسط کاربر برای بازیابی پشتیبان
- `media.pick` — انتخاب تصویر از گالری با Android Photo Picker (بدون مجوز دسترسی دائمی به حافظه)

## ۳. سیاست امنیتی Runtime

- فایل‌های افزونه فقط از مبدا مجازی HTTPS (`https://peykplugin.local/...`) با `WebViewAssetLoader` بارگذاری می‌شوند.
- استفاده از `file://`، اینترنت، `fetch`، `XMLHttpRequest`، `WebSocket` و اسکریپت‌های inline (`<script>...</script>` یا `onclick="..."`) مسدود است.
- تمام کدهای جاوااسکریپت باید در فایل‌های `.js` جداگانه قرار گیرند و رویدادها با `addEventListener` متصل شوند.
- ارتباط افزونه با اندروید فقط از طریق شیء `window.PeykPlugin` (مبتنی بر `WebMessageListener` محدود به مبدا) انجام می‌شود.
- هدر `Content-Security-Policy` روی تمام پاسخ‌های داخلی (از جمله SVG) اعمال می‌شود و ناوبری فریم اصلی فقط به فایل‌های `.html` / `.htm` محدود است.

## ۴. مرجع API عمومی (`window.PeykPlugin`)

تمام متدها ناهمزمان (Promise-based) هستند:

### اطلاعات و محیط
- `await PeykPlugin.getInfo()` → اطلاعات افزونه، نسخه API، مجوزها و وضعیت رسمی/تأییدشده
- `await PeykPlugin.getEnvironment()` → تم تاریک/روشن، زبان، جهت (`rtl`)، وضعیت آفلاین

### ذخیره‌سازی اختصاصی (نیازمند `storage.private`)
> سهمیه‌ها: حداکثر **15 MB** (بر اساس بایت واقعی UTF-8)، حداکثر **10,000 رکورد**، حداکثر **512 KB** به ازای هر رکورد، و حداکثر **500 عملیات** در هر تراکنش `batch`.
- `await PeykPlugin.storage.get(collection, recordId)`
- `await PeykPlugin.storage.list(collection)`
- `await PeykPlugin.storage.collections()`
- `await PeykPlugin.storage.set(collection, recordId, payload)`
- `await PeykPlugin.storage.delete(collection, recordId)`
- `await PeykPlugin.storage.clearCollection(collection)`
- `await PeykPlugin.storage.clearAll()`
- `await PeykPlugin.storage.batch({ upserts: [...], deletes: [...], clearCollections: [...] })` — اجرای اتمیک در یک تراکنش Room
- `await PeykPlugin.storage.exportBackup()` → `{ json }`
- `await PeykPlugin.storage.importBackup(jsonString)` → `{ imported, count }`

### فایل‌ها و رسانه
- `await PeykPlugin.files.exportText(fileName, content, mimeType)` (نیازمند `files.export`)
- `await PeykPlugin.files.importText(mimeTypes)` (نیازمند `files.import`)
- `await PeykPlugin.media.pickImage()` (نیازمند `media.pick`) → `{ selected, dataUrl, mimeType }`

### چرخه حیات
- `await PeykPlugin.lifecycle.close()`

## ۵. بسته‌بندی و آزمایش

در لینوکس/مک:
```bash
cd my-plugin-folder
zip -r ../MyPlugin.peykplugin manifest.json index.html styles.css app.js assets/
```

سپس فایل `.peykplugin` را به گوشی منتقل کنید و از منوی کناری پیک ← **افزونه‌ها** ← **نصب افزونه جدید** انتخاب نمایید یا فایل را مستقیم با پیک به اشتراک بگذارید.

> توجه: نصب نسخه جدید با همان `pluginId` داده‌های اختصاصی ذخیره‌شده در `plugin_storage` را حفظ می‌کند.
