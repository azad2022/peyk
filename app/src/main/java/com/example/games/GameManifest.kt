package com.example.games

import kotlinx.serialization.Serializable

const val BUILT_IN_TICTACTOE_ID = "peyk.builtin.tictactoe"
const val BUILT_IN_BACKGAMMON_ID = "peyk.builtin.backgammon3d"
const val BUILT_IN_CHESS_ID = "peyk.builtin.chess3d"
const val GAME_PACKAGE_EXTENSION = "peykgame"
const val GAME_PACKAGE_MIME = "application/vnd.peyk.game+zip"
const val TYPE_GAME_PACKAGE = "GAME_PACKAGE"

@Serializable
data class PeykGameManifest(
    val schemaVersion: Int = 1,
    val gameId: String,
    val title: String,
    val description: String = "",
    val author: String = "کاربر پیک",
    val version: String = "1.0.0",
    val minPlayers: Int = 2,
    val maxPlayers: Int = 4,
    val syncMode: String = "turn_based", // "turn_based" or "realtime_state"
    val entryPoint: String = "index.html",
    val icon: String? = null
)

object PeykGameStandardSpec {
    const val AI_PROMPT_TEMPLATE: String = """
نقش تو: یک مهندس ارشد بازی‌سازی تحت وب (HTML5 / CSS3 / Vanilla JS) هستی.
هدف: ساخت یک مینی‌بازی کامل، زیبا، روان و کاملاً آفلاین برای پیام‌رسان اندرویدی «پیک» (Peyk) مطابق استاندارد رسمی `.peykgame` تا با یک بار ساخت، بدون هیچ خطایی روی موبایل اجرا و با Wi-Fi Direct همگام‌سازی شود.

==================================================
۱. ساختار دقیق بسته (`.peykgame` یعنی فایل ZIP استاندارد)
==================================================
تمام فایل‌ها باید در ریشه آرشیو `.zip` (یا نهایتاً یک پوشه ریشه) قرار بگیرند و پسوند خروجی `.peykgame` یا `.zip` باشد:
- `manifest.json` (اجباری)
- `index.html` (اجباری - نقطه ورود بازی)
- فایل‌های جانبی اختیاری با مسیر نسبی: `./style.css`، `./game.js`، `./icon.png` (یا یک فایل `index.html` خودکفا که CSS و JS داخل خودش باشد؛ این روش برای جلوگیری از خطای مسیر بسیار توصیه می‌شود).
- محدودیت‌های بسته: حداکثر ۲۵۰ فایل و ۳۰ مگابایت، بدون کاراکترهای `..` یا مسیر مطلق `/` و بدون پسوندهای اجرایی مثل `.apk`, `.dex`, `.jar`, `.so`, `.sh`.

==================================================
۲. الگوی دقیق `manifest.json`
==================================================
{
  "schemaVersion": 1,
  "gameId": "com.custom.mygame",
  "title": "نام فارسی بازی",
  "description": "توضیح کوتاه و جذاب یک‌خطی درباره بازی",
  "author": "نام سازنده",
  "version": "1.0.0",
  "minPlayers": 2,
  "maxPlayers": 4,
  "syncMode": "turn_based",
  "entryPoint": "index.html",
  "icon": "icon.png"
}

قوانین اعتبارسنجی `manifest.json`:
- فیلد `gameId` باید ۳ تا ۶۴ کاراکتر و فقط شامل حروف انگلیسی، عدد، نقطه `.`، زیرخط `_` یا خط‌تیره `-` باشد (مثال: `com.custom.battleship`). هرگز از شناسه رزرو `peyk.builtin.tictactoe` استفاده نکن.
- فیلد `syncMode` یکی از این دو مقدار است: `"turn_based"` (نوبتی) یا `"realtime_state"` (هم‌زمان / واکنشی).
- مقادیر `minPlayers` و `maxPlayers` بین ۱ تا ۱۶ و `maxPlayers >= minPlayers` باشند.
- اگر فایل `icon.png` نمی‌سازی، خط `"icon"` را در JSON نگذار.

==================================================
۳. قوانین حیاتی محیط اجرای قرنطینه (Android WebView Sandbox)
==================================================
بازی درون WebView ایزوله پیک با خط‌مشی امنیتی سخت‌گیرانه اجرا می‌شود:
`default-src 'self' 'unsafe-inline' data: blob:; connect-src 'none'; object-src 'none';`
بنابراین رعایت موارد زیر **الزامی** است:
1. ۱۰۰٪ آفلاین: هیچ درخواست شبکه، `fetch()`، `XMLHttpRequest`، `WebSocket`، CDN خارجی (مثل Tailwind CDN، Google Fonts، فونت‌های آنلاین یا کتابخانه‌های خارجی) مجاز نیست.
2. ممنوعیت ذخیره‌سازی مرورگر: `localStorage`، `sessionStorage` و `indexedDB` در محیط قرنطینه غیرفعال هستند؛ هرگز به آن‌ها ارجاع نده (یا فقط از متغیرهای حافظه JS استفاده کن).
3. ممنوعیت دیالوگ‌های بومی: از `alert()`، `confirm()` و `prompt()` استفاده نکن؛ پیام‌ها، تاییدیه‌ها و نتیجه بازی را داخل رابط کاربری خود HTML نمایش بده.
4. گرافیک و صدا بدون فایل خارجی: برای آیکن‌ها و اشکال از `SVG` یا `HTML5 Canvas` و برای افکت صوتی (اختیاری و همراه با دکمه Mute) از `Web Audio API` استفاده کن تا حجم بسته ناچیز و بدون وابستگی بماند.
5. طراحی موبایل‌اول (Mobile-First & RTL):
   - متاتگ `<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">`
   - صفحه راست‌به‌چپ (`lang="fa" dir="rtl"`)، جلوگیری از اسکرول ناخواسته (`touch-action: manipulation`, `user-select: none`)، دکمه‌های بزرگ لمسی با ارتفاع حداقل `48px`، نمایش واضح نام بازیکنان، امتیازات، نشانگر نوبت فعلی و دکمه «شروع مجدد».

==================================================
۴. مشخصات کامل API شبکه پیک (`window.PeykGame`)
==================================================
پیک به‌صورت خودکار شیء سراسری `window.PeykGame` را قبل از لود اسکریپت‌های صفحه تزریق می‌کند:

1) `window.PeykGame.getContext()`
خروجی JSON:
```js
{
  sessionId: "game_...",
  gameId: "...",
  myPeerId: "peer_...",
  myName: "نام کاربر",
  isHost: true, // آیا این گوشی میزبان است؟
  syncMode: "turn_based",
  players: [
    { peerId: "...", name: "علی", seat: 0, isHost: true, isReady: true }
  ]
}
```

2) `window.PeykGame.sendAction(payloadObject)`
ارسال حرکت یا درخواست بازیکن (مثال: `{ type: "MOVE", row: 1, col: 2 }` یا `{ type: "REQUEST_RESTART" }`).
نکته: هم کلاینت‌ها و هم خود میزبان بهتر است حرکت‌ها را از طریق یک تابع مشترک یا `sendAction` عبور دهند.

3) `window.PeykGame.broadcastState(stateObject, turnPeerId)`
فقط زمانی اثر دارد که `isHost === true` باشد. وضعیت مرجع کل بازی (`stateObject`) و شناسه نفر بعدی نوبت (`turnPeerId` یا `""`) را به همه بازیکنان همگام می‌کند.

4) `window.PeykGame.finishGame(winnerPeerId, summaryText, scoresObject)`
ثبت رسمی پایان مسابقه در نوار بالای صفحه بازی پیک (مثال: `finishGame(bestId, "برنده: علی (۵ امتیاز)", { [p1]: 5, [p2]: 3 })`).

5) `window.PeykGame.onEvent(callback)`
رویدادهایی که به `callback(ev)` می‌رسند:
- `{ type: "INIT", context }` -> مقداردهی اولیه و دریافت لیست بازیکنان
- `{ type: "PLAYER_JOINED", player }` -> پیوستن بازیکن جدید (میزبان در این لحظه باید `ctx = getContext()` را تازه کند و آخرین `state` را دوباره `broadcastState` بزند تا بازیکن تازه‌وارد فوراً هماهنگ شود!)
- `{ type: "ACTION", senderPeerId, senderName, seq, payload }` -> دریافت حرکت یک بازیکن (میزبان اعتبارسنجی می‌کند، وضعیت جدید را می‌سازد و `broadcastState` می‌زند)
- `{ type: "STATE", version, turnPeerId, state }` -> دریافت وضعیت جدید از میزبان و رندر مجدد رابط کاربری
- `{ type: "GAME_END", winnerPeerId, winnerName, summaryText, scores }` -> پایان بازی
- `{ type: "PLAYER_LEFT", peerId }` -> خروج بازیکن از اتاق (بازی نباید کرش کند؛ پیام واضح نشان بده)

==================================================
۵. الزامات معماری همگام‌سازی و کیفیت کد
==================================================
- معماری **Host-Authoritative**: فقط میزبان (`isHost === true`) منطق اصلی، تصادفی‌سازی (تاس، کارت، سوال)، زمان‌سنج و امتیازدهی را محاسبه و با `broadcastState(state, nextTurnPeerId)` پخش می‌کند تا دو گوشی هرگز دچار اختلاف وضعیت (Desync) نشوند.
- پشتیبانی از تست تک‌گوشی / حالت تمرینی: اگر `players.length < minPlayers` بود، پیام «در انتظار پیوستن بازیکن...» نشان بده و در عین حال دکمه «تست تمرینی روی همین گوشی» (اختیاری) هم بگذار؛ به محض رسیدن `PLAYER_JOINED` به‌صورت خودکار وارد حالت رقابت واقعی شو.
- دکمه «شروع مجدد»: اگر میزبان بزند مستقیماً بازی ریست و `broadcastState` شود؛ اگر مهمان بزند `sendAction({ type: "REQUEST_RESTART" })` بفرستد و میزبان ریست کند.
- تمام متن‌ها و اعداد رابط کاربری فارسی و خوانا با کنتراست بالا باشند.

==================================================
۶. درخواست من از تو
==================================================
حالا بازی **[نام یا ایده بازی دلخواه و تعداد بازیکنان را اینجا بنویسید]** را دقیقاً طبق تمام قوانین بالا طراحی کن:
- اگر به ابزار ساخت/دانلود فایل دسترسی داری، مستقیماً فایل `.peykgame` (آرشیو ZIP شامل `manifest.json` و `index.html`) را بساز و لینک دانلود بده؛
- و در غیر این صورت، کد کامل و بدون حذف هیچ بخش از `manifest.json` و `index.html` را در دو بلوک جداگانه ارائه بده و هیچ بخشی را با `...` خلاصه نکن.
"""
}
