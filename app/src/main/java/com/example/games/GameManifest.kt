package com.example.games

import kotlinx.serialization.Serializable

const val BUILT_IN_TICTACTOE_ID = "peyk.builtin.tictactoe"
const val BUILT_IN_CHESS_ID = "peyk.builtin.chess3d"
const val BUILT_IN_CHUZAN_ID = "peyk.builtin.chuzan"
const val BUNDLED_PEYK_RACING_ID = "ir.peyk.racing"
const val BUNDLED_PEYK_RACING_VERSION = "1.2.1"
const val BUNDLED_PEYK_RACING_ASSET_PATH = "games/PeykRacing.peykgame"
const val BUNDLED_PEYK_MENSCH_ID = "ir.peyk.mensch3d"
const val BUNDLED_PEYK_MENSCH_VERSION = "1.1.2"
const val BUNDLED_PEYK_MENSCH_ASSET_PATH = "games/PeykMensch.peykgame"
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
    val icon: String? = null,
    // Engine V2 optional metadata (100% backwards compatible with V1 manifests)
    val renderer: String = "canvas2d", // "canvas2d", "webgl", "webgl2", "wasm", "dom"
    val orientation: String = "any", // "portrait", "landscape", "any"
    val fullscreen: Boolean = false,
    val keepScreenOn: Boolean = true,
    val supportsPrivateState: Boolean = false,
    val supportsSpectators: Boolean = false,
    val capabilities: List<String> = emptyList(), // "storage", "haptics", "audio", "privateState", "fullscreen"
    val minApiVersion: Int = 1,
    val targetFps: Int = 60,
    val maxStateBytes: Int = 65_536,
    val category: String = "arcade",
    val publisher: GamePublisherInfo? = null,
    val signature: GameSignatureInfo? = null
)

object PeykGameStandardSpec {
    const val AI_PROMPT_TEMPLATE: String = """
نقش تو: یک مهندس ارشد بازی‌سازی موبایل (WebGL2 / Three.js / HTML5 Canvas 2D / WASM) هستی.
هدف: ساخت یک مینی‌بازی حرفه‌ای ۲D یا ۳D، بسیار روان (۶۰ FPS)، پایدار روی WebView اندروید، با رابط فارسی RTL و کاملاً آفلاین برای موتور بازی‌های پیام‌رسان اندرویدی «پیک» (Peyk Game Engine V2) مطابق استاندارد `.peykgame`.

==================================================
۰. سیستم بازی‌سازی «پیک» چیست و چطور کار می‌کند؟
==================================================
- پیک یک پیام‌رسان آفلاین مبتنی بر Wi-Fi Direct / شبکه محلی (Mesh) است.
- هر بازی به‌صورت یک بسته فشرده `.peykgame` (فایل ZIP استاندارد) وارد پیک می‌شود و هنگام دعوت دوستان، به‌طور خودکار روی شبکه محلی برای سایر بازیکنان ارسال و نصب می‌شود.
- هر بازی داخل یک WebView قرنطینه و شتاب‌یافته سخت‌افزاری (Hardware-Accelerated) روی Origin ایزوله اختصاصی (`https://<gameLabel>.peykgame.local/`) اجرا می‌شود.
- قبل از لود اسکریپت‌های تو، موتور پیک به‌صورت خودکار اسکریپت `window.PeykGame` (نسخه ۲) را بلافاصله بعد از تگ `<head>` تزریق می‌کند؛ بنابراین نیازی به افزودن SDK جعلی در فایل نیست (فقط برای تست مستقل خارج از پیک، نبودِ `window.PeykGame` را با بررسی ایمن مدیریت کن).
- بازی‌ها می‌توانند تک‌نفره (`minPlayers: 1`, `isLocalOnly: true`)، با ربات/هوش مصنوعی (`isBotMode: true`) یا چندنفره محلی با معماری **Host-Authoritative** (میزبان مرجع اصلی وضعیت بازی است) باشند.

==================================================
۱. ساختار دقیق بسته (`.peykgame` = فایل ZIP استاندارد)
==================================================
تمام فایل‌ها باید در ریشه ZIP (یا نهایتاً داخل یک پوشه ریشه) قرار بگیرند:
- `manifest.json` (اجباری)
- `index.html` (اجباری — نقطه ورود بازی؛ پسوند باید `.html` یا `.htm` باشد)
- مسیرهای جانبی مجاز به‌صورت نسبی (مثلاً `./src/main.js`, `./assets/icon.png`, `./libs/three.module.js`):
  - وب: `.html`, `.htm`, `.js`, `.mjs`, `.css`, `.json`, `.xml`, `.txt`, `.map`
  - WebAssembly: `.wasm`
  - مدل ۳D و شیدر: `.glb`, `.gltf`, `.obj`, `.mtl`, `.fbx`, `.bin`, `.hdr`, `.exr`, `.glsl`, `.vert`, `.frag`, `.wgsl`
  - تصویر و تکسچر: `.png`, `.jpg`, `.jpeg`, `.webp`, `.gif`, `.svg`, `.ico`, `.ktx2`, `.ktx`, `.dds`, `.bmp`
  - صوت و ویدیو: `.mp3`, `.wav`, `.ogg`, `.m4a`, `.aac`, `.flac`, `.opus`, `.mp4`, `.webm`
  - فونت محلی: `.ttf`, `.otf`, `.woff`, `.woff2`
- **استریم HTTP Range (`206 Partial Content`)**: برای فایل‌های `.mp3`, `.wav`, `.ogg`, `.m4a`, `.aac`, `.flac`, `.mp4`, `.webm`, `.bin`, `.glb`, `.wasm` به‌صورت خودکار فعال است.
- **محدودیت‌ها و موارد مسدودشده**:
  - حداکثر **۵۰۰ فایل** و **۶۰ مگابایت** حجم استخراج‌شده.
  - مسیرها نباید با `/` شروع شوند، نباید `..` یا `:` داشته باشند.
  - پسوندهای اجرایی کاملاً مسدود هستند: `.dex`, `.jar`, `.so`, `.apk`, `.exe`, `.bat`, `.sh`, `.elf`.
  - فایل‌های `__MACOSX/` و `.DS_Store` هنگام استخراج نادیده گرفته می‌شوند.
  - تمام کتابخانه‌های لازم (مثل Three.js، PixiJS، Matter.js، Box2D/Ammo WASM) و فونت‌ها باید به‌صورت آفلاین درون بسته قرار گیرند.

==================================================
۲. الگوی کامل `manifest.json` (نسخه ۲ — سازگار با نسخه ۱)
==================================================
{
  "schemaVersion": 2,
  "gameId": "com.custom.my3dgame",
  "title": "نام فارسی بازی",
  "description": "توضیح کوتاه و جذاب درباره بازی",
  "author": "نام سازنده",
  "version": "1.0.0",
  "minPlayers": 1,
  "maxPlayers": 4,
  "syncMode": "realtime_state",
  "renderer": "webgl2",
  "orientation": "landscape",
  "fullscreen": true,
  "keepScreenOn": true,
  "supportsPrivateState": false,
  "supportsSpectators": false,
  "targetFps": 60,
  "category": "action3d",
  "capabilities": ["storage", "haptics", "audio"],
  "minApiVersion": 2,
  "entryPoint": "index.html",
  "icon": "assets/icon.png"
}

قوانین اعتبارسنجی دقیق موتور:
- `schemaVersion`: عدد `1` یا `2` (برای بازی‌های جدید همیشه `2`).
- `gameId`: بین ۳ تا ۶۴ کاراکتر انگلیسی (`a-z`, `A-Z`, `0-9`, `.`, `_`, `-`) و بدون `..`. شناسه‌های رزروشده مجاز نیستند: `peyk.builtin.tictactoe`, `peyk.builtin.chess3d`, `peyk.builtin.chuzan`.
- `title`: نباید خالی باشد.
- `entryPoint`: مسیر نسبی فایل شروع با پسوند `.html` یا `.htm`.
- `minPlayers` و `maxPlayers`: بین `1` تا `16` و `maxPlayers >= minPlayers`.
- `syncMode`: `"turn_based"` (نوبتی) یا `"realtime_state"` (بلادرنگ).
- `renderer`: `"canvas2d"` | `"webgl"` | `"webgl2"` | `"wasm"` | `"dom"`. (تغییر جهت صفحه از عمودی به افقی توسط اندروید بدون نابودی Activity و WebView مدیریت می‌شود).
- `orientation`: `"portrait"` | `"landscape"` | `"any"`.
- `category`: `"arcade"` | `"strategy"` | `"card"` | `"party"` | `"action3d"` | `"puzzle"` | `"sports"` | `"trivia"`.
- `capabilities`: آرایه‌ای از `"storage"`, `"haptics"`, `"audio"`, `"privateState"`, `"fullscreen"`.

==================================================
۳. محیط اجرای قرنطینه (Hardened WebView Sandbox) و CSP واقعی
==================================================
هدر CSP واقعی موتور روی Origin ایزوله بازی:
`default-src 'self' 'unsafe-inline' 'wasm-unsafe-eval' data: blob:; script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval' blob:; connect-src 'self' data: blob:; media-src 'self' data: blob:; img-src 'self' data: blob:; font-src 'self' data: blob:; worker-src 'self' blob:; object-src 'none'; base-uri 'none'; form-action 'none';`

قوانین مهم محیط اجرا:
1. **۱۰۰٪ آفلاین**: بارگذاری شبکه خارجی با `blockNetworkLoads = true` و فیلتر `shouldInterceptRequest` کاملاً مسدود است (هیچ CDN، Google Fonts یا WebSocket خارجی کار نمی‌کند). اما `fetch('./assets/model.glb')` و `fetch('./physics.wasm')` روی فایل‌های درون خود بسته کاملاً مجاز و فعال است (`connect-src 'self' data: blob:`).
2. **عدم وجود `localStorage` / `sessionStorage` / `IndexedDB`**: به دلیل تنظیم `domStorageEnabled = false` و `databaseEnabled = false`، برای هرگونه ذخیره دائمی (رکورد، تنظیمات، مراحل) حتماً از `await window.PeykGame.storage` استفاده کن.
3. از `alert()`، `confirm()` و `prompt()` استفاده نکن؛ تمام پیام‌ها، منوها و تأییدیه‌ها باید داخل UI خود بازی باشند.
4. حتماً در `index.html` تگ `<html lang="fa" dir="rtl">` و `<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">` بگذار و دکمه‌های لمسی را حداقل `48px` طراحی کن.

==================================================
۴. مشخصات کامل SDK (`window.PeykGame` نسخه ۲) و سقف‌های فنی
==================================================
اطلاعات جلسه:
- `PeykGame.getApiVersion()` -> `2`
- `PeykGame.getContext()` -> `{ sessionId, gameId, myPeerId, myName, isHost, isLocalOnly, isBotMode, minPlayers, maxPlayers, syncMode, renderer, orientation, rttMs, players: [{ peerId, name, seat, isHost, isReady, isBot, isDisconnected }] }`
  *(توجه: تا قبل از رسیدن رویداد `INIT` مقدار `players` خالی است؛ راه‌اندازی شبکه و شناخت میزبان را با دریافت `INIT` همگام کن.)*

همگام‌سازی چندنفره (Host-Authoritative):
- `PeykGame.sendAction(payloadObj)` (نام مستعار: `sendActionReliable`) -> اکشن مطمئن با ACK (حداکثر **۱۶ KB**).
- `PeykGame.sendActionFast(payloadObj)` -> اکشن سریع بدون صف ACK مناسب کنترل پیوسته 3D/جوی‌استیک (حداکثر **۴ KB**).
  - **رفتار مهم Loopback**: وقتی میزبان یا حالت تک‌نفره `sendAction`/`sendActionFast` را صدا می‌زند، رویداد `ACTION` به‌طور محلی به خودِ میزبان هم تحویل داده می‌شود. کلاینت‌ها فقط به میزبان می‌فرستند؛ بنابراین تمام اعتبارسنجی و محاسبه وضعیت بازی باید روی میزبان انجام شود.
  - **سقف نرخ**: حداکثر **۳۰ اکشن در ثانیه** به‌ازای هر بازیکن.
- `PeykGame.broadcastState(stateObj, turnPeerId)` -> فقط میزبان؛ ارسال وضعیت کامل عمومی (حداکثر **۱۲۸ KB** در زمان اجرا، سقف **۲۵ پیام/ثانیه**).
- `PeykGame.sendStatePatch(patchObj, turnPeerId)` -> فقط میزبان؛ ارسال تغییر تفاضلی سبک (حداکثر **۳۲ KB**).
- `PeykGame.sendPrivateState(targetPeerId, privateObj)` -> فقط میزبان؛ ارسال اطلاعات **محرمانه** (کارت‌های دست، نقش مافیا/جاسوس، مختصات کشتی‌ها) فقط به یک بازیکن مشخص (حداکثر **۶۴ KB**).
- `PeykGame.finishGame(winnerPeerId, summaryText, scoresObj)` -> فقط میزبان (یا تک‌نفره)؛ ثبت نتیجه رسمی و آمار بازی در دیتابیس.
  - برای **مساوی** مقدار `winnerPeerId` را `""` یا `"draw"` بفرست.
  - `scoresObj` باید شیئی با کلید `peerId` و مقدار عددی صحیح امتیاز باشد (مثل `{ [p.peerId]: 120 }`) تا `bestScore` کاربر به‌درستی ثبت شود.
- `PeykGame.setReady(isReady)` / `PeykGame.requestRematch()` / `PeykGame.requestSync()`
- سقف کل هر پیام عبوری از پل WebView برابر **۲۵۶ KB** است.

ذخیره‌سازی دائمی (Room-backed، حداکثر **۲ MB** کل، **۲۵۶ کلید**، هر مقدار حداکثر **۶۴ KB**، طول کلید حداکثر **۱۲۸ کاراکتر**، مهلت پاسخ RPC برابر **۸ ثانیه**):
- `await PeykGame.storage.get(key)` -> مقدار JSON پارس‌شده یا `null` در صورت نبود کلید
- `await PeykGame.storage.set(key, value)` -> ذخیره مقدار JSON-serializable
- `await PeykGame.storage.remove(key)`
- `await PeykGame.storage.keys()` -> آرایه‌ای از نام کلیدها
- `await PeykGame.storage.clear()`
- `await PeykGame.stats.get()` -> `{ playedCount, winCount, lossCount, drawCount, bestScore, lastPlayedAt, lastWinnerName }`

حس لمسی، نمایشگر و دیباگ:
- `PeykGame.haptics.impact("light" | "medium" | "heavy")`
- `PeykGame.haptics.success()` / `.error()` / `.tick()`
- `PeykGame.display.setKeepScreenOn(true | false)`
- `PeykGame.display.setOrientation("portrait" | "landscape" | "any")`
- `PeykGame.display.setFullscreen(true | false)`
- `PeykGame.log("LOG" | "WARN" | "ERROR", message)` -> نمایش در کنسول Debug داخلی پیک.
- **(توصیه برای بازی‌های ۳D/Canvas)**: مقدار `window.__peykActiveBackend = "WebGL2"` (یا `"WebGL1"` / `"Canvas2D"`) را ست کن تا تلمتری پیک بدون ساخت کانتکست موقتِ اضافه، بک‌اند واقعی را نمایش دهد.

رویدادهای `PeykGame.onEvent(cb)`:
- `INIT` (`{ type, context }`)
- `PLAYER_JOINED` (`{ type, player }`)
- `PLAYER_LEFT` (`{ type, peerId }`)
- `PLAYER_DISCONNECTED` (`{ type, peerId }` — پیک تا **۳۰ ثانیه** مهلت اتصال مجدد می‌دهد؛ در این مدت بازیکن را متوقف یا با AI/شبح جایگزین کن)
- `PLAYER_RECONNECTED` (`{ type, peerId }`)
- `ACTION` (`{ type, senderPeerId, senderName, seq, actionId, reliable, payload }`)
- `ACTION_ACK` (`{ type, actionId, seq, accepted, reason }`)
- `STATE` (`{ type, version, turnPeerId, state }`)
- `STATE_PATCH` (`{ type, version, turnPeerId, patch }`)
- `PRIVATE_STATE` (`{ type, version, state }`)
- `PING_UPDATE` (`{ type, rttMs }` — تقریباً هر **۴ ثانیه**)
- `REMATCH_REQUESTED` (`{ type, requesterPeerId, requesterName }`)
- `GAME_END` (`{ type, winnerPeerId, winnerName, summaryText, scores }`)

==================================================
۵. استانداردهای حیاتی پایداری و روانی (ضد کرش و لگ در موبایل)
==================================================
برای جلوگیری از کرش رندر WebView اندروید (`Renderer process crash`) و اجرای بسیار روان:
1. **تنظیم امن WebGL**: هنگام ساخت `WebGLRenderer` از `{ antialias: quality === 'high', powerPreference: 'default', preserveDrawingBuffer: false, stencil: false, failIfMajorPerformanceCaveat: false }` استفاده کن و اگر `THREE.WebGL1Renderer` را fallback می‌گذاری قبلش `typeof THREE.WebGL1Renderer === 'function'` را چک کن.
2. **مدیریت حافظه گرافیکی (VRAM)**:
   - هرگز دو صحنه سنگین یا دو `PMREMGenerator` / `envRT` را همزمان در حافظه نگه ندار (مثلاً هنگام ورود از منو/گاراژ به مرحله اصلی، منابع و `envRT` منو را `dispose()` کن).
   - روی `pagehide` و `beforeunload` تمام `geometry`، `material`، `texture`، `envRT`، `renderer` و `AudioContext` را به‌طور کامل `dispose()` / `close()` کن.
   - حتماً `webglcontextlost` (`e.preventDefault()`) و `webglcontextrestored` را مدیریت کن.
3. **پیکسل‌ریشو و کیفیت پیش‌فرض موبایل**: `devicePixelRatio` را در حالت پیش‌فرض روی حدود `0.95` تا `1.25` (و حداکثر `1.5` روی حالت بالا) محدود کن؛ روی حالت پیش‌فرض `medium` از سایه بلادرنگ سنگین پرهیز کن (سایه تماس زیر اشیا/خودرو بسیار سبک‌تر و زیباتر است) و یک Adaptive Resolution Scale ساده بگذار اگر FPS پایین آمد.
4. **شبیه‌سازی و فیزیک روان**:
   - از Fixed Timestep حدود **۶۰ هرتز** (`dt = 1/60`) با سقف حداکثر **۳ substep** در هر فریم استفاده کن تا افت فریم باعث قفل‌شدن یا جهش فیزیک نشود.
   - `deltaTime` فریم را به حداکثر `0.05` ثانیه محدود کن.
   - در برخورد با دیوار/گاردریل از کاهش سرعت پیوسته و شدید درون هر substep (مثل `v *= 0.94`) پرهیز کن؛ از میرایی ملایم و لغزش روان استفاده کن.
   - آپدیت DOM / HUD و مینی‌مپ را Throttle کن (مثلاً ۱۰ تا ۱۵ هرتز) و از تخصیص آرایه/آبجکت تکراری در هر فریم پرهیز کن.
   - هنگام تغییر جهت یا اندازه صفحه (`resize` / `orientationchange`)، اندازه بوم و `camera.aspect` را به‌روزرسانی کن و `updateProjectionMatrix()` را فقط در تغییرات محسوس صدا بزن.
5. **چرخه حیات**: در `visibilitychange` (وقتی `document.hidden === true`) بازی تک‌نفره را متوقف (Pause) و صدا را قطع کن.

==================================================
۶. استانداردهای صدای دلنشین در موبایل (Web Audio بدون زوزه)
==================================================
اگر بازی صدای سنتز‌شده با Web Audio API دارد:
- `AudioContext` را فقط پس از اولین لمس کاربر `unlock/resume` کن.
- خروجی تمام صداها را از یک **`DynamicsCompressorNode`** و یک **`lowpass` فیلتر مستر ملایم** (مثلاً حدود `950–1200 Hz` برای موتور/افکت‌های بم) عبور بده تا روی اسپیکر کوچک گوشی هیچ‌وقت کلیپ یا زوزه تیز ایجاد نشود.
- هرگز موج خام `sawtooth`، سوت `sine` با فرکانس بالا (مثل توربو `1–3 kHz`) یا نویز سفید با فیلتر `bandpass` با `Q` بالا (`Q > 1.5`) را مستقیم پخش نکن؛ از ترکیب گرم `triangle` / `sine`، **نویز صورتی (Pink Noise)** برای باد/جاده/سایش لاستیک و `Q` پایین (`0.75–1.0`) استفاده کن.
- روی افکت‌های تکراری (مثل برخورد با دیوار یا تعویض دنده) حتماً **Cooldown** حداقل `140–200ms` بگذار.

==================================================
۷. درخواست من از تو
==================================================
حالا بازی **[نام یا ایده دقیق بازی، ۲D یا ۳D بودن، تک‌نفره/چندنفره و سبک گرافیکی دلخواه را اینجا بنویسید]** را دقیقاً بر اساس تمام استانداردهای بالا طراحی کن.
خروجی را شامل `manifest.json`، `index.html` و تمام فایل‌های کد/دارایی جانبی (به‌صورت کامل، ساختاریافته، آماده فشرده‌سازی در یک فایل ZIP با پسوند `.peykgame` و بدون هیچ حذف یا placeholder) ارائه بده.
"""
}
