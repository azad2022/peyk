package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.PermDeviceInformation
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.DeveloperDisplayFontFamily
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.YekanBakhDisplayFontFamily

private data class PrivacyPolicyClause(
    val number: String,
    val title: String,
    val icon: ImageVector,
    val points: List<String>
)

private val PEYK_PRIVACY_CLAUSES = listOf(
    PrivacyPolicyClause(
        number = "۱",
        title = "ماهیت آفلاین، شبکه مش و عدم جمع‌آوری اطلاعات هویتی",
        icon = Icons.Filled.CloudOff,
        points = listOf(
            "نرم‌افزار «پیک» یک پیام‌رسان، ابزار تماس مستقیم و بستر بازی محلی بر پایه Wi-Fi Direct و شبکه مش محلی است و برای عملکرد خود به اینترنت، شماره تلفن، ایمیل یا حساب کاربری ابری نیازی ندارد.",
            "هیچ سرور مرکزی یا پایگاه داده ابری وجود ندارد. در صورتی که مخاطب به‌صورت مستقیم متصل نباشد، پیام‌های متنی با رمزنگاری سرتاسری (ECDH P-256 + AES-256-GCM و امضای دیجیتال ECDSA) می‌توانند از طریق گوشی‌های میانی عضو پیک در شبکه محلی یا به‌صورت ذخیره-و-انتقال موقت (تا سقف ۷۲ ساعت) به مقصد برسند؛ دستگاه‌های میانی هرگز قادر به خواندن یا تغییر محتوای پیام نیستند.",
            "نام نمایشی دلخواه، تصویر پروفایل، شناسه محلی تصادفی (Device ID) و کلیدهای رمزنگاری صرفاً روی دستگاه خودتان ساخته می‌شوند تا در ارتباط همتابه‌همتا قابل شناسایی باشید."
        )
    ),
    PrivacyPolicyClause(
        number = "۲",
        title = "داده‌های ذخیره‌شده و محل نگهداری آن‌ها",
        icon = Icons.Filled.PermDeviceInformation,
        points = listOf(
            "تمام گفتگوهای خصوصی، گروه‌ها، کانال‌ها، تاریخچه تماس‌ها، رسانه‌های دریافتی و تنظیمات شخصی منحصراً در فضای خصوصی حافظه داخلی گوشی شما ذخیره می‌شوند.",
            "بسته‌های رمزنگاری‌شده صف ارسال شبکه مش (از جمله پیام‌های در انتظار تحویل دیگران در صورت فعال بودن همکاری مش) به‌صورت موقت و حداکثر تا ۷۲ ساعت در حافظه خصوصی برنامه نگهداری و بلافاصله پس از تحویل یا انقضا حذف می‌شوند.",
            "رمزهای عبور تعریف‌شده توسط کاربر (کد PIN قفل برنامه و رمز اتصال P2P) فقط روی همین دستگاه ذخیره شده و هیچ‌گاه برای سرور یا شخص ثالثی ارسال نمی‌گردند."
        )
    ),
    PrivacyPolicyClause(
        number = "۳",
        title = "شبکه Wi-Fi Direct و دلیل دسترسی مکان",
        icon = Icons.Filled.Wifi,
        points = listOf(
            "در اندروید ۱۳ و بالاتر، پیک تنها مجوز دستگاه‌های وای‌فای نزدیک (NEARBY_WIFI_DEVICES) را برای کشف گوشی‌های اطراف درخواست می‌کند.",
            "در نسخه‌های اندروید ۱۲ و پایین‌تر، سیستم‌عامل اندروید برای اسکن دستگاه‌های Wi-Fi Direct به‌صورت سیستمی مجوز مکان (ACCESS_FINE_LOCATION) را الزامی می‌داند؛ پیک هرگز موقعیت جغرافیایی یا مختصات GPS شما را ثبت، ذخیره یا به هیچ مقصدی ارسال نمی‌کند."
        )
    ),
    PrivacyPolicyClause(
        number = "۴",
        title = "دوربین، میکروفون، فایل‌ها و اشتراک‌گذاری صفحه",
        icon = Icons.Filled.Security,
        points = listOf(
            "میکروفون (RECORD_AUDIO) فقط هنگام ضبط پیام صوتی توسط خود شما یا برقراری تماس صوتی/تصویری فعال می‌شود و جریان صدا به‌صورت مستقیم از طریق UDP به دستگاه مخاطب می‌رود.",
            "دوربین (CAMERA) منحصراً در صورت ثبت عکس/ویدیوی جدید، تغییر تصویر پروفایل یا روشن کردن دوربین در تماس تصویری به کار می‌رود.",
            "برای انتخاب عکس و فایل از گالری، پیک از انتخابگر رسمی و بدون‌مجوز اندروید (Photo Picker و Document Picker) استفاده می‌کند تا به سایر فایل‌های حافظه شما دسترسی گسترده نداشته باشد.",
            "اشتراک‌گذاری صفحه در تماس ویدیویی فقط پس از تایید صریح شما در پنجره سیستمی اندروید (MediaProjection) و همراه با نمایش اعلان فعال (Foreground Service) اجرا می‌شود و با زدن دکمه توقف یا پایان تماس فوراً متوقف می‌گردد."
        )
    ),
    PrivacyPolicyClause(
        number = "۵",
        title = "بازی‌های چندنفره و بسته‌های peykgame",
        icon = Icons.Filled.Extension,
        points = listOf(
            "بازی‌های چندنفره آفلاین وضعیت حرکت یا امتیازات را فقط در جریان همان نشست بین بازیکنان حاضر در Wi-Fi Direct همگام‌سازی می‌کنند.",
            "هنگام نصب یا اشتراک‌گذاری فایل‌های بازی (.peykgame)، صحت بسته با اثر انگشت SHA-256 بررسی می‌شود و هیچ کد اجرایی خارجی (APK/DEX) از اینترنت بارگیری نمی‌گردد."
        )
    ),
    PrivacyPolicyClause(
        number = "۶",
        title = "نبود ردیابی، تبلیغات و اشتراک‌گذاری با ثالث",
        icon = Icons.Filled.VisibilityOff,
        points = listOf(
            "پیک فاقد هرگونه کیت تبلیغاتی، ابزار تحلیل رفتار کاربر، ردیاب آماری یا گزارش‌دهنده ابری است.",
            "هیچ اطلاعاتی با شرکت‌ها، شبکه‌های تبلیغاتی یا سرویس‌های شخص ثالث به اشتراک گذاشته یا فروخته نمی‌شود."
        )
    ),
    PrivacyPolicyClause(
        number = "۷",
        title = "کنترل‌های امنیتی و حقوق حذف داده توسط کاربر",
        icon = Icons.Filled.DeleteSweep,
        points = listOf(
            "شما می‌توانید در بخش «تنظیمات» همکاری دستگاه خود در ارسال پیام‌های رمزنگاری‌شده شبکه مش را روشن یا خاموش کنید، ارتباط با دستگاه خود را با رمز عبور P2P محدود نمایید، قفل PIN بگذارید، رسید خواندن پیام‌ها و وضعیت تایپ را غیرفعال کنید یا تایید دستی پیش از ذخیره فایل‌ها را فعال نمایید.",
            "هر زمان که بخواهید از طریق ابزارهای «پاکسازی کش»، «پاکسازی رسانه‌ها»، «پاکسازی تاریخچه تماس‌ها» یا «پاکسازی کامل داده‌ها (Clear Data)» می‌توانید تمام اطلاعات و صف‌های مش را به‌صورت آنی و دائمی پاک کنید؛ حذف برنامه نیز همه داده‌های محلی را نابود می‌کند."
        )
    ),
    PrivacyPolicyClause(
        number = "۸",
        title = "به‌روزرسانی سیاست و ارتباط با توسعه‌دهنده",
        icon = Icons.Filled.Gavel,
        points = listOf(
            "در صورت افزوده شدن قابلیت‌های جدید نیازمند مجوز تازه در نسخه‌های آتی، متن این سیاست حریم خصوصی پیش از انتشار در همین بخش به‌روزرسانی خواهد شد.",
            "برای پرسش‌های حقوقی، گزارش اشکال امنیتی یا دریافت راهنمایی می‌توانید روی بخش Developer: Azad Azerakhsh کلیک کنید."
        )
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrivacyPolicyDialog(
    onDismiss: () -> Unit
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current

    fun openDeveloperTelegram() {
        val tgApp = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=azadazerakhsh"))
        val started = runCatching { context.startActivity(tgApp); true }.getOrDefault(false)
        if (!started) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/azadazerakhsh")))
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("privacy_policy_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.accent.copy(alpha = if (palette.isDark) 0.16f else 0.09f))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(palette.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PrivacyTip,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "سیاست حریم خصوصی پیک",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = YekanBakhDisplayFontFamily,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "نسخه ۱.۰ • معماری آفلاین همتابه‌همتا و شبکه مش",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("privacy_policy_close_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "بستن سیاست حریم خصوصی"
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OnlineGreen.copy(alpha = if (palette.isDark) 0.14f else 0.10f),
                        border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = if (palette.isDark) OnlineGreen else Color(0xFF0F8A47),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "تعهد بنیادین پیک به حریم خصوصی شما",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (palette.isDark) OnlineGreen else Color(0xFF0F8A47)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "پیک بدون نیاز به اینترنت و سرور مرکزی کار می‌کند؛ پیام‌های شبکه مش نیز به‌صورت سرتاسری رمزنگاری می‌شوند تا هیچ گوشی میانی یا شخص ثالثی نتواند به محتوای آن‌ها دسترسی داشته باشد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 20.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("بدون سرور ابری", "بدون ردیابی", "بدون شماره موبایل", "حذف کامل با ۱ لمس").forEach { badge ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                        border = BorderStroke(0.7.dp, OnlineGreen.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PEYK_PRIVACY_CLAUSES.forEach { clause ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(13.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = clause.icon,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${clause.number}. ${clause.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                clause.points.forEach { point ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.accent,
                                            modifier = Modifier.padding(end = 6.dp, top = 1.dp)
                                        )
                                        Text(
                                            text = point,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            lineHeight = 19.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Developer Contact Row inside Policy
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.accent.copy(alpha = 0.10f),
                        border = BorderStroke(0.8.dp, palette.accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { openDeveloperTelegram() }
                            .testTag("privacy_policy_developer_contact")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(
                                        SpanStyle(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.25.sp
                                        )
                                    ) {
                                        append("Developer: ")
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = palette.accent,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp
                                        )
                                    ) {
                                        append("Azad Azerakhsh")
                                    }
                                },
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = DeveloperDisplayFontFamily,
                                    fontSize = 14.5.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open developer page",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("privacy_policy_confirm_button")
                    ) {
                        Text("متوجه شدم", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
