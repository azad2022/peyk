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
    val AI_PROMPT_TEMPLATE: String
        get() = BotAiPromptBuilder.buildSpecializedPrompt()
}
