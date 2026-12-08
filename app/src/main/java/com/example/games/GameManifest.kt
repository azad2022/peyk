package com.example.games

import kotlinx.serialization.Serializable

const val BUILT_IN_TICTACTOE_ID = "peyk.builtin.tictactoe"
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
یک مینی‌بازی تحت وب کاملاً آفلاین برای پیام‌رسان اندروید «پیک» (Peyk) با استاندارد بسته .peykgame بساز.

قوانین و ساختار بسته (.peykgame که یک فایل ZIP استاندارد است):
1. فایل‌های خروجی باید داخل یک آرشیو ZIP (با پسوند .peykgame یا .zip) و دارای این ساختار در ریشه باشند:
   - manifest.json (اجباری)
   - index.html (اجباری - نقطه ورود بازی)
   - سایر فایل‌های JS/CSS/تصاویر/صداها با مسیر نسبی (مثل ./style.css و ./game.js)

2. ساختار دقیق manifest.json:
{
  "schemaVersion": 1,
  "gameId": "com.custom.mygame",
  "title": "نام بازی",
  "description": "توضیح کوتاه بازی",
  "author": "نام سازنده",
  "version": "1.0.0",
  "minPlayers": 2,
  "maxPlayers": 4,
  "syncMode": "turn_based",
  "entryPoint": "index.html",
  "icon": "icon.png"
}
- syncMode می‌تواند "turn_based" (نوبتی) یا "realtime_state" (هم‌زمان) باشد.
- فقط از حروف انگلیسی، عدد، نقطه، خط‌تیره و زیرخط در gameId استفاده شود.

3. قوانین بسیار مهم محیط اجرا (کاملاً آفلاین و قرنطینه):
- هیچ درخواست اینترنتی، CDN خارجی (مثل Tailwind CDN، Google Fonts یا فونت آنلاین)، fetch یا WebSocket خارجی مجاز نیست؛ همه کدها و استایل‌ها باید ۱۰۰٪ آفلاین و محلی باشند.
- برای رابط کاربری، متناسب با موبایل (Viewport واکنش‌گرا، دکمه‌های بزرگ لمسی و ترجیحاً طراحی جذاب) پیاده‌سازی شود.

4. API استاندارد شبکه دو و چندنفره پیک (window.PeykGame):
برنامه پیک شیء سراسری window.PeykGame را به‌صورت خودکار تزریق می‌کند:
- window.PeykGame.getContext()
  خروجی: { sessionId, myPeerId, myName, isHost, syncMode, players: [{ peerId, name, seat, isHost }] }
- window.PeykGame.sendAction(payloadObject)
  برای ارسال حرکت/عمل بازیکن (مثلاً { row: 1, col: 2 } یا { type: "ROLL_DICE", value: 6 }).
- window.PeykGame.broadcastState(stateObject)
  فقط توسط میزبان (isHost === true) برای ارسال وضعیت مرجع و همگام‌سازی تمام بازیکنان صدا زده می‌شود.
- window.PeykGame.finishGame(winnerPeerId, summaryText, scoresObject)
  اعلام پایان بازی و ثبت نتیجه رسمی.
- window.PeykGame.onEvent(callback)
  ثبت شنونده رویدادها با ساختار:
  { type: "INIT", context: ... }
  { type: "PLAYER_JOINED", player: ... }
  { type: "ACTION", senderPeerId, senderName, seq, payload }
  { type: "STATE", version, turnPeerId, state }
  { type: "GAME_END", winnerPeerId, winnerName, summaryText, scores }
  { type: "PLAYER_LEFT", peerId }

الگوی پیشنهادی چندنفره:
هر بازیکن با window.PeykGame.sendAction(...) حرکت خود را می‌فرستد. میزبان (isHost) حرکت‌ها را دریافت و اعتبارسنجی می‌کند، وضعیت جدید بازی را می‌سازد و با window.PeykGame.broadcastState(newState) به همه ارسال می‌کند تا تمام گوشی‌ها هم‌زمان به‌روز شوند.

لطفاً بازی [نام یا ایده بازی دلخواه خود را اینجا بنویسید] را دقیقاً طبق این استاندارد همراه با manifest.json و index.html کامل تولید کن.
"""
}
