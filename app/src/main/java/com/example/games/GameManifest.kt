package com.example.games

import kotlinx.serialization.Serializable

const val BUILT_IN_TICTACTOE_ID = "peyk.builtin.tictactoe"
const val BUILT_IN_CHESS_ID = "peyk.builtin.chess3d"
const val BUILT_IN_CHUZAN_ID = "peyk.builtin.chuzan"
const val BUILT_IN_LIGHT_WARS_AR_ID = "peyk.builtin.lightwars_ar"
const val BUILT_IN_LASERTAG_AR_ID = "peyk.builtin.lasertag_ar"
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
    val capabilities: List<String> = emptyList(), // "storage", "haptics", "audio", "privateState", "fullscreen", "camera", "motionSensors", "bodyTracking", "markerTracking", "spatialTracking", "arCore"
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
هدف: ساخت یک مینی‌بازی حرفه‌ای ۲D یا ۳D، روان (۶۰ FPS)، زیبا و کاملاً آفلاین برای موتور نسل جدید بازی‌های پیام‌رسان اندرویدی «پیک» (Peyk Game Engine V2) مطابق استاندارد `.peykgame`.

==================================================
۱. ساختار دقیق بسته (`.peykgame` یعنی فایل ZIP استاندارد)
==================================================
تمام فایل‌ها باید در ریشه آرشیو (یا نهایتاً یک پوشه ریشه) قرار بگیرند:
- `manifest.json` (اجباری)
- `index.html` (اجباری - نقطه ورود بازی)
- فایل‌های جانبی مجاز با مسیر نسبی: JS/MJS، CSS، WASM، مدل‌های سه‌بعدی `.glb` / `.gltf` / `.obj` / `.bin`، شیدرهای `.glsl` / `.vert` / `.frag` / `.wgsl`، تکسچرهای `.png` / `.webp` / `.ktx2` / `.hdr`، صوت `.ogg` / `.mp3` / `.wav` / `.m4a`، ویدیو `.mp4` / `.webm` و فونت محلی `.woff2` / `.ttf`.
- محدودیت‌های بسته: حداکثر ۵۰۰ فایل و ۶۰ مگابایت بدون کاراکتر `..`، بدون مسیر مطلق `/` و بدون پسوند اجرایی مثل `.apk`, `.dex`, `.jar`, `.so`, `.sh`.
- امکان همراه کردن کتابخانه‌های آفلاین (مثل Three.js، PixiJS، Matter.js، Box2D/Ammo WASM) درون خود بسته وجود دارد.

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
  "minPlayers": 2,
  "maxPlayers": 4,
  "syncMode": "realtime_state",
  "renderer": "webgl2",
  "orientation": "landscape",
  "fullscreen": true,
  "keepScreenOn": true,
  "supportsPrivateState": true,
  "targetFps": 60,
  "category": "action3d",
  "capabilities": ["storage", "haptics", "audio", "privateState"],
  "minApiVersion": 2,
  "entryPoint": "index.html",
  "icon": "icon.png"
}

قوانین اعتبارسنجی:
- `gameId`: بین ۳ تا ۶۴ کاراکتر انگلیسی، عدد، نقطه `.`، زیرخط `_` یا خط‌تیره `-`.
- `syncMode`: `"turn_based"` یا `"realtime_state"`.
- `renderer`: `"canvas2d"` | `"webgl"` | `"webgl2"` | `"wasm"` | `"dom"`.
- `orientation`: `"portrait"` | `"landscape"` | `"any"`.
- `minPlayers` و `maxPlayers`: بین ۱ تا ۱۶ و `maxPlayers >= minPlayers`.

==================================================
۳. محیط اجرای قرنطینه (Hardened WebView Sandbox + WebGL2 + WASM)
==================================================
هر بازی روی Origin ایزوله اختصاصی (`https://<gameLabel>.peykgame.local/`) با شتاب سخت‌افزاری (Hardware Acceleration) اجرا می‌شود:
`default-src 'self' 'unsafe-inline' 'wasm-unsafe-eval' data: blob:; connect-src 'none'; object-src 'none';`
1. ۱۰۰٪ آفلاین: هیچ `fetch()` خارجی، CDN، Google Fonts آنلاین یا WebSocket مجاز نیست. (فایل‌های خود بسته با `fetch('./models/hero.glb')` خوانده می‌شوند).
2. برای ذخیره‌سازی دائمی (رکورد، مراحل، تنظیمات) به جای `localStorage` حتماً از `window.PeykGame.storage` استفاده کن.
3. از `alert()`، `confirm()` و `prompt()` استفاده نکن؛ همه‌چیز داخل UI بازی باشد.
4. برای بازی‌های سه‌بعدی، حتماً `webglcontextlost` و `webglcontextrestored` را مدیریت کن، `devicePixelRatio` را روی حداکثر `2` سقف بگذار و با `deltaTime` ثابت (fixed timestep) انیمیشن بزن.

==================================================
۴. مشخصات کامل SDK شبکه و سخت‌افزار (`window.PeykGame` V2)
==================================================
تمام APIهای نسخه ۱ حفظ شده‌اند و قابلیت‌های حرفه‌ای نسخه ۲ اضافه شده‌اند:

اطلاعات جلسه و API:
- `PeykGame.getApiVersion()` -> `2`
- `PeykGame.getContext()` -> `{ sessionId, gameId, myPeerId, myName, isHost, isLocalOnly, isBotMode, minPlayers, maxPlayers, syncMode, renderer, orientation, rttMs, players: [{ peerId, name, seat, isHost, isReady, isBot, isDisconnected }] }`

همگام‌سازی چندنفره (Host-Authoritative):
- `PeykGame.sendAction(payloadObj)` -> اکشن قابل اعتماد با ACK (مناسب حرکات نوبتی و مهم)
- `PeykGame.sendActionFast(payloadObj)` -> اکشن سریع بدون صف ACK (مناسب کنترل پیوسته 3D، جوی‌استیک و هدف‌گیری)
- `PeykGame.broadcastState(stateObj, turnPeerId)` -> فقط میزبان؛ وضعیت عمومی کل بازی
- `PeykGame.sendStatePatch(patchObj, turnPeerId)` -> فقط میزبان؛ ارسال تغییر تفاضلی سبک برای بازی‌های سریع
- `PeykGame.sendPrivateState(targetPeerId, privateObj)` -> فقط میزبان؛ ارسال اطلاعات **محرمانه** (کارت دست، نقش مافیا/جاسوس، کشتی‌ها) صرفاً به یک بازیکن!
- `PeykGame.finishGame(winnerPeerId, summaryText, scoresObj)` -> فقط میزبان؛ ثبت نتیجه و آمار برد/باخت در دیتابیس
- `PeykGame.requestRematch()` / `PeykGame.setReady(isReady)` / `PeykGame.requestSync()`

ذخیره‌سازی دائمی (Room-backed، حداکثر ۲MB و ۲۵۶ کلید):
- `await PeykGame.storage.get(key)`
- `await PeykGame.storage.set(key, value)`
- `await PeykGame.storage.remove(key)`
- `await PeykGame.storage.keys()`
- `await PeykGame.storage.clear()`
- `await PeykGame.stats.get()` -> `{ playedCount, winCount, lossCount, drawCount, bestScore }`

حس بازی و نمایشگر (Haptics & Display):
- `PeykGame.haptics.impact("light" | "medium" | "heavy")`
- `PeykGame.haptics.success()` / `.error()` / `.tick()`
- `PeykGame.display.setKeepScreenOn(true | false)`
- `PeykGame.display.setOrientation("portrait" | "landscape" | "any")`
- `PeykGame.display.setFullscreen(true | false)`
- `PeykGame.log("LOG" | "WARN" | "ERROR", message)` -> نمایش در کنسول Debug پیک

قابلیت‌های واقعیت افزوده و دوربین (`PeykGame.ar` — فقط در صورت تعریف در `capabilities` مانیفست و رضایت کاربر؛ پردازش کاملاً آفلاین بدون ذخیره یا ارسال تصویر خام دوربین):
- `await PeykGame.ar.getCapabilities()` -> وضعیت دوربین، ARCore، Depth، Plane، PointCloud، Mesh، Pose آفلاین MediaPipe و حسگرها
- `await PeykGame.ar.requestCamera()` -> درخواست مجوز دوربین در زمان اجرا
- `await PeykGame.ar.startTracking(options)` / `PeykGame.ar.stopTracking()`
- `await PeykGame.ar.getTrackingState()` / `await PeykGame.ar.getMotionState()` / `await PeykGame.ar.getAimState()` / `await PeykGame.ar.getPose()`
- `await PeykGame.ar.hitTest(normX, normY)` / `await PeykGame.ar.getPlanes()` / `await PeykGame.ar.getDepthSummary()` / `await PeykGame.ar.sampleDepth(normX, normY)`
- `await PeykGame.ar.getPointCloud(maxPoints)` / `await PeykGame.ar.getSceneMesh()`
- `await PeykGame.ar.createAnchor(normX, normY, label)` / `await PeykGame.ar.createAnchorAtPose(poseObj, label)` / `await PeykGame.ar.moveAnchor(id, poseObj)` / `await PeykGame.ar.removeAnchor(id)` / `await PeykGame.ar.getAnchors()`
- `await PeykGame.ar.getSharedFrame()` / `await PeykGame.ar.alignSharedFrame(sessionId, markerPoseObj)` / `await PeykGame.ar.toSharedPose(localPoseObj)` / `await PeykGame.ar.toLocalPose(sharedPoseObj)`
- `await PeykGame.ar.buildShotProof(targetId)` / `PeykGame.ar.calibrate()`
- `PeykGame.ar.onTrackingUpdate(cb)` / `.onTargetDetected(cb)` / `.onTargetLost(cb)` / `.onPoseUpdate(cb)` / `.onPlanesUpdate(cb)` / `.onDepthUpdate(cb)` / `.onSharedFrameUpdate(cb)` / `.onAnchorsUpdate(cb)`

رویدادها (`PeykGame.onEvent(cb)`):
- `INIT`, `PLAYER_JOINED`, `PLAYER_LEFT`, `PLAYER_DISCONNECTED`, `PLAYER_RECONNECTED`
- `ACTION` (`senderPeerId`, `senderName`, `seq`, `actionId`, `payload`)
- `ACTION_ACK` (`actionId`, `seq`, `accepted`, `reason`)
- `STATE` (`version`, `turnPeerId`, `state`)
- `STATE_PATCH` (`version`, `turnPeerId`, `patch`)
- `PRIVATE_STATE` (`version`, `state`)
- `AR_TRACKING_UPDATE`, `AR_TARGET_DETECTED`, `AR_TARGET_LOST`, `AR_POSE_UPDATE`, `AR_PLANES_UPDATE`, `AR_DEPTH_UPDATE`, `AR_SHARED_FRAME_UPDATE`, `AR_ANCHORS_UPDATE`
- `PING_UPDATE` (`rttMs`)
- `REMATCH_REQUESTED` (`requesterPeerId`, `requesterName`)
- `GAME_END` (`winnerPeerId`, `winnerName`, `summaryText`, `scores`)

==================================================
۵. درخواست من از تو
==================================================
حالا بازی **[نام یا ایده بازی ۲D/۳D دلخواه و تعداد بازیکنان را اینجا بنویسید]** را دقیقاً طبق تمام قوانین بالا طراحی کن و `manifest.json` و `index.html` (و در صورت نیاز فایل‌های جانبی) را کامل و بدون هیچ حذفی بساز.
"""
}
