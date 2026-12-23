package com.example.p2p

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface PeykQrTarget {
    val wifiDeviceName: String
    val wifiMac: String
    val lanIp: String

    data class AccountQr(
        val peerId: String,
        val displayName: String,
        override val wifiDeviceName: String = "",
        override val wifiMac: String = "",
        override val lanIp: String = "",
        val publicKeyBase64: String = ""
    ) : PeykQrTarget

    data class RoomQr(
        val chatId: String,
        val chatType: ChatType,
        val title: String,
        val description: String = "",
        val inviteLink: String = "",
        val ownerPeerId: String = "",
        val hostPeerId: String = "",
        val hostName: String = "",
        val isPublic: Boolean = true,
        val slowModeSec: Int = 0,
        val onlyAdminsCanPost: Boolean = false,
        val signMessages: Boolean = false,
        override val wifiDeviceName: String = "",
        override val wifiMac: String = "",
        override val lanIp: String = ""
    ) : PeykQrTarget

    data class InviteSlugQr(
        val inviteLink: String
    ) : PeykQrTarget {
        override val wifiDeviceName: String = ""
        override val wifiMac: String = ""
        override val lanIp: String = ""
    }
}

data class QrShareHint(
    val localPeerId: String,
    val wifiDeviceName: String,
    val wifiMac: String,
    val lanIp: String,
    val publicKeyBase64: String
)

data class ExtractedInviteLink(
    val start: Int,
    val endExclusive: Int,
    val rawText: String,
    val normalizedLink: String
)

object PeykInviteLinkParser {
    private val INVITE_LINK_REGEX = Regex(
        pattern = """(peyk://v1/room\?[^\s\u200c<>،؛!؟»\]]+|(?:https?://)?peyk\.offline/[A-Za-z0-9._-]+)""",
        option = RegexOption.IGNORE_CASE
    )
    private val TRAILING_PUNCT_CHARS = charArrayOf('.', ',', '،', ';', '؛', '!', '؟', '?', ')', ']', '»', ':', '"', '\'')

    fun normalizeInviteSlug(raw: String): String {
        var s = raw.trim().trimEnd(*TRAILING_PUNCT_CHARS)
        if (s.startsWith("peyk://v1/room?", ignoreCase = true)) {
            return s
        }
        s = s.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        val idx = s.indexOf("peyk.offline/", ignoreCase = true)
        if (idx >= 0) {
            val slug = s.substring(idx + "peyk.offline/".length)
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore('/')
                .trimEnd(*TRAILING_PUNCT_CHARS)
            if (slug.isNotEmpty()) {
                return "peyk.offline/$slug"
            }
        }
        return s
    }

    fun matchesInviteLink(storedInviteLink: String, candidateLink: String): Boolean {
        if (storedInviteLink.isBlank() || candidateLink.isBlank()) return false
        return normalizeInviteSlug(storedInviteLink).equals(
            normalizeInviteSlug(candidateLink),
            ignoreCase = true
        )
    }

    fun findInviteLinks(text: String): List<ExtractedInviteLink> {
        if (text.isBlank()) return emptyList()
        val hasCandidate = text.contains("peyk.offline/", ignoreCase = true) ||
            text.contains("peyk://v1/room?", ignoreCase = true)
        if (!hasCandidate) return emptyList()
        return INVITE_LINK_REGEX.findAll(text).mapNotNull { match ->
            val rawTrimmed = match.value.trimEnd(*TRAILING_PUNCT_CHARS)
            if (rawTrimmed.isBlank()) return@mapNotNull null
            val norm = normalizeInviteSlug(rawTrimmed)
            val isValid = norm.startsWith("peyk://v1/room?", ignoreCase = true) ||
                (norm.startsWith("peyk.offline/", ignoreCase = true) && norm.length > "peyk.offline/".length)
            if (!isValid) return@mapNotNull null
            ExtractedInviteLink(
                start = match.range.first,
                endExclusive = match.range.first + rawTrimmed.length,
                rawText = rawTrimmed,
                normalizedLink = norm
            )
        }.toList()
    }
}

object PeykQrCodec {

    private const val SCHEME = "peyk"
    private const val HOST = "v1"

    fun encodeAccount(
        peerId: String,
        displayName: String,
        hint: QrShareHint? = null
    ): String {
        val builder = Uri.Builder()
            .scheme(SCHEME)
            .authority(HOST)
            .appendPath("account")
            .appendQueryParameter("id", peerId.trim())
            .appendQueryParameter("n", displayName.trim().take(48))
        hint?.let { h ->
            if (h.wifiDeviceName.isNotBlank()) builder.appendQueryParameter("wd", h.wifiDeviceName.trim().take(48))
            if (isUsableMac(h.wifiMac)) builder.appendQueryParameter("wm", h.wifiMac.trim())
            if (h.lanIp.isNotBlank()) builder.appendQueryParameter("ip", h.lanIp.trim())
            if (h.publicKeyBase64.isNotBlank()) builder.appendQueryParameter("pk", h.publicKeyBase64.trim())
        }
        return builder.build().toString()
    }

    fun encodeRoom(
        chat: PeerChatEntity,
        localDisplayName: String,
        hint: QrShareHint
    ): String {
        val ownerId = if (chat.ownerId == "me" || chat.ownerId.isBlank()) hint.localPeerId else chat.ownerId
        val builder = Uri.Builder()
            .scheme(SCHEME)
            .authority(HOST)
            .appendPath("room")
            .appendQueryParameter("id", chat.peerId.trim())
            .appendQueryParameter("ct", chat.chatType.name)
            .appendQueryParameter("t", chat.displayName.trim().take(60))
            .appendQueryParameter("pub", if (chat.isPublic) "1" else "0")
            .appendQueryParameter("hp", hint.localPeerId)
            .appendQueryParameter("hn", localDisplayName.trim().take(40))
        if (chat.description.isNotBlank()) {
            builder.appendQueryParameter("d", chat.description.trim().take(120))
        }
        if (chat.inviteLink.isNotBlank()) {
            builder.appendQueryParameter("l", chat.inviteLink.trim())
        }
        if (ownerId.isNotBlank()) {
            builder.appendQueryParameter("ow", ownerId)
        }
        if (chat.slowModeSec > 0) {
            builder.appendQueryParameter("sm", chat.slowModeSec.toString())
        }
        if (chat.onlyAdminsCanPost) {
            builder.appendQueryParameter("oa", "1")
        }
        if (chat.signMessages) {
            builder.appendQueryParameter("sg", "1")
        }
        if (hint.wifiDeviceName.isNotBlank()) {
            builder.appendQueryParameter("wd", hint.wifiDeviceName.trim().take(48))
        }
        if (isUsableMac(hint.wifiMac)) {
            builder.appendQueryParameter("wm", hint.wifiMac.trim())
        }
        if (hint.lanIp.isNotBlank()) {
            builder.appendQueryParameter("ip", hint.lanIp.trim())
        }
        return builder.build().toString()
    }

    fun decode(raw: String): PeykQrTarget? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        if (uri != null && uri.scheme.equals(SCHEME, ignoreCase = true) && uri.host.equals(HOST, ignoreCase = true)) {
            val kind = uri.pathSegments.firstOrNull()?.lowercase().orEmpty()
            return when (kind) {
                "account" -> {
                    val peerId = uri.getQueryParameter("id")?.trim().orEmpty()
                    if (peerId.isBlank()) return null
                    PeykQrTarget.AccountQr(
                        peerId = peerId,
                        displayName = uri.getQueryParameter("n")?.trim().orEmpty().ifBlank { "کاربر پیک" },
                        wifiDeviceName = uri.getQueryParameter("wd")?.trim().orEmpty(),
                        wifiMac = uri.getQueryParameter("wm")?.trim().orEmpty(),
                        lanIp = uri.getQueryParameter("ip")?.trim().orEmpty(),
                        publicKeyBase64 = uri.getQueryParameter("pk")?.trim().orEmpty()
                    )
                }

                "room" -> {
                    val chatId = uri.getQueryParameter("id")?.trim().orEmpty()
                    val title = uri.getQueryParameter("t")?.trim().orEmpty()
                    if (chatId.isBlank() || title.isBlank()) return null
                    val rawType = uri.getQueryParameter("ct")?.trim().orEmpty()
                    val chatType = when {
                        rawType.equals(ChatType.CHANNEL.name, ignoreCase = true) -> ChatType.CHANNEL
                        rawType.equals(ChatType.GROUP.name, ignoreCase = true) -> ChatType.GROUP
                        chatId.startsWith("ch_") -> ChatType.CHANNEL
                        else -> ChatType.GROUP
                    }
                    PeykQrTarget.RoomQr(
                        chatId = chatId,
                        chatType = chatType,
                        title = title,
                        description = uri.getQueryParameter("d")?.trim().orEmpty(),
                        inviteLink = uri.getQueryParameter("l")?.trim().orEmpty(),
                        ownerPeerId = uri.getQueryParameter("ow")?.trim().orEmpty(),
                        hostPeerId = uri.getQueryParameter("hp")?.trim().orEmpty(),
                        hostName = uri.getQueryParameter("hn")?.trim().orEmpty(),
                        isPublic = uri.getQueryParameter("pub") != "0",
                        slowModeSec = uri.getQueryParameter("sm")?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        onlyAdminsCanPost = uri.getQueryParameter("oa") == "1" || chatType == ChatType.CHANNEL,
                        signMessages = uri.getQueryParameter("sg") == "1",
                        wifiDeviceName = uri.getQueryParameter("wd")?.trim().orEmpty(),
                        wifiMac = uri.getQueryParameter("wm")?.trim().orEmpty(),
                        lanIp = uri.getQueryParameter("ip")?.trim().orEmpty()
                    )
                }

                else -> null
            }
        }

        if (trimmed.contains("peyk.offline/", ignoreCase = true)) {
            return PeykQrTarget.InviteSlugQr(trimmed)
        }
        return null
    }

    fun isUsableMac(mac: String?): Boolean {
        val clean = mac?.trim().orEmpty()
        return clean.isNotBlank() &&
            !clean.equals("02:00:00:00:00:00", ignoreCase = true) &&
            !clean.equals("00:00:00:00:00:00", ignoreCase = true)
    }

    fun generateQrBitmap(
        content: String,
        sizePx: Int = 720,
        foregroundColor: Int = 0xFF0F172A.toInt(),
        backgroundColor: Int = 0xFFFFFFFF.toInt()
    ): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
                EncodeHintType.MARGIN to 2
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix.get(x, y)) foregroundColor else backgroundColor
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }

    fun saveQrCardPngToShareCache(
        context: Context,
        title: String,
        badgeLabel: String,
        subtitle: String,
        qrBitmap: Bitmap
    ): File? {
        return runCatching {
            val dir = File(context.cacheDir, "shared_qr").apply { mkdirs() }
            val outFile = File(dir, "peyk_qr_${System.currentTimeMillis()}.png")

            val cardWidth = 960
            val cardHeight = 1200
            val out = Bitmap.createBitmap(cardWidth, cardHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(0xFF0F172A.toInt())

            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            val cardRect = RectF(56f, 68f, cardWidth - 56f, cardHeight - 68f)
            canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0F172A.toInt()
                textSize = 46f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0284C7.toInt()
                textSize = 30f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF475569.toInt()
                textSize = 27f
                textAlign = Paint.Align.CENTER
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF64748B.toInt()
                textSize = 26f
                textAlign = Paint.Align.CENTER
            }

            canvas.drawText(badgeLabel, cardWidth / 2f, 152f, badgePaint)
            canvas.drawText(title.take(30), cardWidth / 2f, 212f, titlePaint)

            val qrLeft = (cardWidth - 680f) / 2f
            val qrTop = 264f
            val qrSize = 680f
            canvas.drawBitmap(qrBitmap, null, RectF(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize), null)

            // Draw the exact main app icon at the center of the exported QR card (safe under EC level H)
            val iconDrawable = runCatching {
                BitmapFactory.decodeResource(context.resources, com.example.R.drawable.peyk_icon_foreground)
            }.getOrNull()
            if (iconDrawable != null) {
                val centerX = qrLeft + qrSize / 2f
                val centerY = qrTop + qrSize / 2f
                val outerRadius = 60f
                val iconRadius = 52f
                val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFFFF.toInt()
                    style = Paint.Style.FILL
                }
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF0F172A.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                }
                canvas.drawCircle(centerX, centerY, outerRadius, haloPaint)
                canvas.drawCircle(centerX, centerY, outerRadius - 2f, ringPaint)

                val clipPath = android.graphics.Path().apply {
                    addCircle(centerX, centerY, iconRadius, android.graphics.Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(clipPath)
                val destRect = RectF(
                    centerX - iconRadius,
                    centerY - iconRadius,
                    centerX + iconRadius,
                    centerY + iconRadius
                )
                canvas.drawBitmap(iconDrawable, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                canvas.restore()
                iconDrawable.recycle()
            }

            if (subtitle.isNotBlank()) {
                canvas.drawText(subtitle.take(40), cardWidth / 2f, 1004f, subPaint)
            }
            canvas.drawText("پیک • پیام‌رسان آفلاین Wi-Fi Direct", cardWidth / 2f, 1068f, footerPaint)

            FileOutputStream(outFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            out.recycle()
            outFile
        }.getOrNull()
    }

    suspend fun decodeQrFromImageUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxSide / (sample * 2) >= 1200) {
                sample *= 2
            }

            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(
                    stream,
                    null,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                )
            } ?: return@runCatching null

            val rotationDeg = runCatching {
                context.contentResolver.openInputStream(uri)?.use { exifStream ->
                    when (ExifInterface(exifStream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            }.getOrDefault(0f)

            val workingBitmap = if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            try {
                decodeQrFromBitmap(workingBitmap)
            } finally {
                workingBitmap.recycle()
            }
        }.getOrNull()
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return@runCatching null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val hints = mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.CHARACTER_SET to "UTF-8"
            )
            val reader = QRCodeReader()
            fun attempt(src: LuminanceSource): String? {
                return tryDecode(reader, BinaryBitmap(HybridBinarizer(src)), hints)
                    ?: tryDecode(reader, BinaryBitmap(GlobalHistogramBinarizer(src)), hints)
            }
            attempt(source) ?: attempt(source.invert())
        }.getOrNull()
    }

    private fun tryDecode(
        reader: QRCodeReader,
        bitmap: BinaryBitmap,
        hints: Map<DecodeHintType, Any>
    ): String? {
        return try {
            reader.decode(bitmap, hints)?.text?.takeIf { it.isNotBlank() }
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }
}
