package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.PeykGameStandardSpec
import com.example.ui.theme.LocalChatPalette
import kotlinx.coroutines.launch

enum class GuideCategory(val label: String) {
    ALL("همه بخش‌ها"),
    CONNECTION("اتصال آفلاین"),
    CHAT_MEDIA("چت و فایل"),
    ROOMS("گروه و کانال"),
    GAMES("بازی و استاندارد"),
    CALLS_TIPS("تماس و عیب‌یابی")
}

private data class GuideStepSection(
    val id: String,
    val stepNumber: Int,
    val category: GuideCategory,
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val subSteps: List<String>,
    val proTip: String
)

private val guideSections = listOf(
    GuideStepSection(
        id = "profile_theme",
        stepNumber = 1,
        category = GuideCategory.CONNECTION,
        title = "تنظیم پروفایل، نام نمایشی و ظاهر برنامه",
        summary = "پیش از اتصال به دیگران، نام و تصویر پروفایل خود را شخصی‌سازی کنید.",
        icon = Icons.Filled.Person,
        subSteps = listOf(
            "۱. از گوشه بالای صفحه اصلی آیکون منو (☰) را لمس کنید تا منوی کشویی باز شود.",
            "۲. روی دایره تصویر پروفایل یا آیکون مداد کنار نام خود بزنید.",
            "۳. نام نمایشی دلخواه را بنویسید؛ تصویر را از گالری یا دوربین انتخاب کنید و روی «ذخیره» بزنید.",
            "۴. پس از اتصال به دستگاه دیگر، نام و تصویر پروفایل شما به‌صورت خودکار برای طرف مقابل همگام‌سازی می‌شود.",
            "۵. از بخش «ظاهر» در منوی کشویی می‌توانید بین تم تلگرام کلاسیک و واتساپ و با آیکون ماه بین حالت شب و روز جابه‌جا شوید."
        ),
        proTip = "اگر هنوز گوشی دیگری کنار شما نیست، از «پیام‌های ذخیره شده» در لیست چت‌ها برای یادداشت‌برداری و آزمایش ارسال پیام، فایل و پیام صوتی استفاده کنید."
    ),
    GuideStepSection(
        id = "wifi_direct_connect",
        stepNumber = 2,
        category = GuideCategory.CONNECTION,
        title = "اتصال دو یا چند گوشی با Wi-Fi Direct (بدون اینترنت)",
        summary = "ارتباط مستقیم، سریع و کاملاً آفلاین بدون نیاز به مودم، روتر یا سیم‌کارت.",
        icon = Icons.Filled.WifiTethering,
        subSteps = listOf(
            "۱. روی هر دو گوشی، Wi-Fi و سرویس موقعیت مکانی (GPS) را روشن کنید و در صورت فعال بودن VPN، موقتاً آن را خاموش نمایید تا اختلالی در شبکه محلی ایجاد نشود.",
            "۲. به تب «دستگاه‌های نزدیک» در نوار پایین بروید و روی دکمه اسکن (یا «اعطای دسترسی») بزنید؛ پنجره بررسی پیش‌نیازها به‌صورت خودکار مجوز GPS/دستگاه‌های نزدیک، روشن بودن GPS و خاموش بودن VPN را تایید می‌کند.",
            "۳. پیشنهاد اصولی: روی یک گوشی دکمه «ایجاد گروه میزبان» را بزنید تا نقش میزبان (Host) بگیرد.",
            "۴. روی گوشی دوم دکمه «اسکن اطراف» را لمس کنید تا نام گوشی اول در لیست «دستگاه‌های شناسایی شده» ظاهر شود.",
            "۵. روی دکمه «اتصال» روبه‌روی نام گوشی میزبان بزنید و پیام تایید سیستم اندروید را بپذیرید.",
            "۶. به‌محض برقراری اتصال، کارت سبز «متصل و آماده گفتگو» نمایش داده می‌شود و با زدن «باز کردن چت» وارد صفحه گفتگو می‌شوید."
        ),
        proTip = "برای گروه‌های چندنفره، یک گوشی نقش «گروه میزبان» را نگه می‌دارد و گوشی‌های دیگر با اسکن و اتصال به همان میزبان وارد شبکه محلی می‌شوند تا پیام‌ها و فایل‌ها بین همه اعضا تبادل شود."
    ),
    GuideStepSection(
        id = "chat_interactions",
        stepNumber = 3,
        category = GuideCategory.CHAT_MEDIA,
        title = "گفتگو، پاسخ سریع، ویرایش، واکنش و فوروارد",
        summary = "تمامی امکانات آشنای پیام‌رسان‌ها در صفحه چت با یک لمس یا کشیدن انگشت.",
        icon = Icons.AutoMirrored.Filled.Chat,
        subSteps = listOf(
            "۱. ارسال پیام: متن را در کادر پایین بنویسید و دکمه ارسال را بزنید؛ تیک‌های پیام وضعیت ارسال، تحویل و خوانده‌شدن را نشان می‌دهند.",
            "۲. پاسخ سریع (Reply): هر حباب پیام را به چپ یا راست بکشید تا با لرزش کوتاه به حالت پاسخ برود؛ با لمس کادر نقل‌قول، صفحه روی پیام اصلی اسکرول می‌شود.",
            "۳. منوی پیام و واکنش (Reaction): روی هر پیام کمی نگه دارید (یا روی پیام متنی ضربه بزنید) تا نوار واکنش‌های سریع (❤️ 👍 😂 🔥 ...) و گزینه‌های کپی، پاسخ، ویرایش، پین کردن در بالای چت، هدایت (Forward) و حذف باز شود.",
            "۴. جستجو و حالت بی‌صدا: با آیکون ذره‌بین بالای چت در پیام‌ها جستجو کنید؛ در کانال یا گروه، با لمس آیکون زنگ داخل کادر تایپ می‌توانید پست را بدون اعلان (بی‌صدا) بفرستید."
        ),
        proTip = "در صفحه هدایت پیام (Forward)، کانال‌ها و گروه‌هایی که فقط ادمین حق ارسال در آن‌ها دارد به‌صورت هوشمند فیلتر می‌شوند تا خطای دسترسی رخ ندهد."
    ),
    GuideStepSection(
        id = "files_media_voice",
        stepNumber = 4,
        category = GuideCategory.CHAT_MEDIA,
        title = "ارسال عکس، ویدیو، فایل ZIP / APK و پیام صوتی",
        summary = "اشتراک‌گذاری مستقیم فایل‌های حجیم و رسانه‌ها با سرعت بالای Wi-Fi Direct.",
        icon = Icons.Filled.AttachFile,
        subSteps = listOf(
            "۱. روی آیکون گیره (📎) در کادر پایین چت بزنید تا منوی رسانه و فایل باز شود:",
            "   • گالری: انتخاب سریع عکس یا ویدیو (بدون نیاز به مجوز سراسری حافظه).",
            "   • فایل / ZIP / APK: انتخاب اسناد PDF، فایل‌های فشرده ZIP/RAR و فایل نصبی برنامه‌های اندروید (APK).",
            "   • دوربین و ویدیو: عکس‌برداری یا ضبط ویدیوی فوری و ارسال مستقیم در چت.",
            "   • موسیقی: انتخاب و ارسال فایل‌های صوتی و MP3.",
            "۲. برای پیام صوتی فوری، آیکون میکروفون کنار کادر متن را لمس کنید، صحبت کنید (شکل‌موج زنده نمایش داده می‌شود) و سپس دکمه ارسال را بزنید یا برای لغو، سطل زباله را لمس کنید.",
            "۳. پس از ارسال یا دریافت، با ضربه روی فایل می‌توانید آن را با برنامه‌های سیستم باز کنید و با ضربه روی عکس یا ویدیو وارد نمایشگر تمام‌صفحه با زوم و اشتراک‌گذاری شوید."
        ),
        proTip = "هنگام ارسال یا دریافت فایل‌های سنگین مثل ویدیو و APK، نوار پیشرفت درصد انتقال روی حباب پیام نمایش داده می‌شود و فایل‌ها تنها پس از تایید سلامت و تکمیل بایت‌ها ذخیره می‌شوند."
    ),
    GuideStepSection(
        id = "groups_channels",
        stepNumber = 5,
        category = GuideCategory.ROOMS,
        title = "ایجاد و مدیریت گروه و کانال تلگرامی",
        summary = "ساخت گروه گفتگو یا کانال اطلاع‌رسانی با نقش‌های مدیریتی، لینک دعوت و نظرسنجی.",
        icon = Icons.Filled.Groups,
        subSteps = listOf(
            "۱. از منوی کشویی یا دکمه شناور گوشه پایین تب چت‌ها، گزینه «گروه جدید» یا «کانال جدید» را انتخاب کنید.",
            "۲. نام، توضیحات و تصویر اتاق را تعیین کنید و وضعیت عمومی (دارای لینک دعوت) یا خصوصی بودن را برگزینید.",
            "۳. تنظیمات اختصاصی را مشخص کنید:",
            "   • در کانال: با «امضای پیام‌ها (Sign Messages)» نام نویسنده زیر پست‌ها ثبت می‌شود و پست‌ها دارای شمارنده یکتای بازدید (👁️) هستند.",
            "   • در گروه: می‌توانید گزینه «فقط ادمین‌ها پیام ارسال کنند» یا «حالت کند (Slow Mode)» با فاصله ۱۰، ۳۰ یا ۶۰ ثانیه را فعال کنید.",
            "۴. با لمس نوار بالای صفحه چت وارد «اطلاعات گروه/کانال» شوید تا اعضا را اضافه یا حذف کنید، عضو را به «ادمین» ارتقا دهید، کاربر را بی‌صدا (Mute) کنید یا آرشیو رسانه‌ها و لینک‌ها را ببینید.",
            "۵. برای ساخت نظرسنجی در گروه یا کانال، از منوی گیره (📎) گزینه «نظرسنجی» را انتخاب و پرسش و گزینه‌ها (تک‌انتخابی یا چندانتخابی) را ثبت کنید."
        ),
        proTip = "در تب چت‌ها از فیلترهای بالای لیست (همه، شخصی، گروه‌ها، کانال‌ها) برای دسترسی سریع به هر دسته استفاده کنید."
    ),
    GuideStepSection(
        id = "voice_video_calls",
        stepNumber = 6,
        category = GuideCategory.CALLS_TIPS,
        title = "تماس صوتی و تصویری زنده بدون اینترنت",
        summary = "مکالمه صوتی و ویدیویی مستقیم بر بستر شبکه محلی Wi-Fi Direct.",
        icon = Icons.Filled.Call,
        subSteps = listOf(
            "۱. پس از اتصال به مخاطب، وارد صفحه چت دو نفره شوید و از بالای صفحه آیکون تلفن (تماس صوتی) یا دوربین (تماس تصویری) را لمس کنید.",
            "۲. در صورت درخواست سیستم، دسترسی میکروفون (برای تماس صوتی) و دوربین (برای تماس تصویری) را تایید کنید.",
            "۳. در گوشی مقصد، نوار تماس ورودی با قابلیت پاسخ یا رد تماس در بالای صفحه ظاهر می‌شود.",
            "۴. حین تماس می‌توانید میکروفون را قطع/وصل کنید، صدا را بین گوشی و بلندگو جابه‌جا کنید و در تماس تصویری بین دوربین جلو و عقب سوئیچ کنید.",
            "۵. تمامی تماس‌های برقرارشده، بی‌پاسخ و ردشده همراه با مدت زمان در تب «تماس‌ها» ذخیره می‌شوند و با یک ضربه قابل تماس مجدد هستند."
        ),
        proTip = "برای بهترین کیفیت صدا و تصویر در تماس ویدیویی، فاصله دو گوشی در محدوده پوشش مستقیم Wi-Fi Direct و بدون موانع ضخیم باشد."
    ),
    GuideStepSection(
        id = "troubleshooting",
        stepNumber = 7,
        category = GuideCategory.CALLS_TIPS,
        title = "رفع اشکال سریع و نکات فنی مهم",
        summary = "راه‌حل فوری در صورت پیدانشدن دستگاه یا قطع شدن ارتباط.",
        icon = Icons.Filled.Build,
        subSteps = listOf(
            "• دستگاه در اسکن دیده نمی‌شود: مطمئن شوید هر دو گوشی وارد تب «دستگاه‌های نزدیک» شده‌اند، Wi-Fi روشن است و در اندروید ۱۲ و قبل‌تر Location فعال است.",
            "• خطا یا ماندن در حالت اتصال (Invited): در هر دو گوشی از منوی کشویی یا تب دستگاه‌های نزدیک گزینه «قطع اتصال» را بزنید، یک گوشی را به عنوان «ایجاد گروه میزبان» قرار دهید و با گوشی دیگر «اسکن اطراف» را دوباره بزنید.",
            "• کندی ارسال فایل‌های خیلی بزرگ: هنگام انتقال فایل‌های چندصد مگابایتی، صفحه را در پیش‌زمینه نگه دارید تا سیستم‌عامل فرآیند انتقال سوکت را متوقف نکند.",
            "• بازنشدن فایل نصبی (APK) یا ZIP: پیام رسان فایل را به‌صورت ایمن به اشتراک می‌گذارد؛ در اولین نصب APK از برنامه، تایید «نصب از منابع ناشناس» در تنظیمات اندروید لازم است."
        ),
        proTip = "همیشه پس از تغییر تنظیمات وای‌فای سیستم یا قطع ارتباط ناگهانی، یک بار دکمه «قطع اتصال وای‌فای دایرکت» را بزنید تا کانال شبکه کاملاً تازه شود."
    ),
    GuideStepSection(
        id = "multiplayer_games_standard",
        stepNumber = 8,
        category = GuideCategory.GAMES,
        title = "بازی‌های دو/چندنفره و استاندارد ساخت بازی (.peykgame)",
        summary = "بازی دوز پیش‌فرض + وارد کردن بازی‌های اختصاصی و ساخت بازی با هوش مصنوعی.",
        icon = Icons.Filled.SportsEsports,
        subSteps = listOf(
            "۱. بازی پیش‌فرض دوز حرفه‌ای: از منوی کشویی وارد «بازی‌های دو و چندنفره» شوید (یا آیکون دسته بازی بالای چت را بزنید). بازی دوز از جدول ۳×۳ و ۴×۴، رقابت با وای‌فای دایرکت، دونفره روی یک گوشی و ربات هوشمند پشتیبانی می‌کند.",
            "۲. استاندارد فایل بسته بازی (.peykgame): هر بازی اختصاصی یک فایل ZIP استاندارد (با پسوند .peykgame یا .zip) است که در ریشه آن فایل manifest.json و index.html همراه با فایل‌های محلی قرار دارد.",
            "۳. مشخصات manifest.json: فیلدهای الزامی شامل schemaVersion: 1، gameId (مثلاً com.custom.chess)، title، minPlayers، maxPlayers، syncMode (\"turn_based\" یا \"realtime_state\") و entryPoint (\"index.html\") هستند.",
            "۴. محیط اجرای ایزوله و آفلاین: بازی‌ها بدون اینترنت و بدون دسترسی به فایل‌های سیستم اجرا می‌شوند؛ بنابراین استفاده از CDN خارجی یا لود کد از اینترنت مجاز نیست.",
            "۵. رابط شبکه window.PeykGame: برنامه به‌طور خودکار شیء window.PeykGame را تزریق می‌کند که شامل متدهای getContext()، sendAction(payload)، broadcastState(state, turnPeerId)، finishGame(winnerPeerId, summary, scores) و onEvent(callback) برای رویدادهای INIT، PLAYER_JOINED، ACTION، STATE، GAME_END و PLAYER_LEFT است.",
            "۶. انتقال خودکار به دوستان: وقتی شما میزبان یک بازی .peykgame می‌شوید و دوستتان دعوت را می‌پذیرد، اگر بازی روی گوشی او نصب نباشد پیک به‌طور خودکار بسته بازی را با Wi-Fi Direct برایش ارسال و نصب می‌کند!"
        ),
        proTip = "کافیست پرامپت استاندارد زیر را کپی کنید و در ChatGPT، Claude یا Gemini قرار دهید تا هوش مصنوعی بازی کامل را دقیقاً مطابق ساختار پیک تولید کند؛ سپس فایل ZIP را با پسوند .peykgame یا .zip وارد بخش بازی‌ها کنید."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserGuideScreen(
    onBack: () -> Unit,
    onGoToNearbyPeers: () -> Unit = {},
    onOpenGamesHub: () -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedCategory by remember { mutableStateOf(GuideCategory.ALL) }
    var activeWalkthroughStep by remember { mutableIntStateOf(0) }
    var expandedSectionId by remember { mutableStateOf(guideSections.first().id) }

    val filteredSections = remember(selectedCategory) {
        if (selectedCategory == GuideCategory.ALL) {
            guideSections
        } else {
            guideSections.filter { it.category == selectedCategory }
        }
    }

    val currentStep = guideSections[activeWalkthroughStep.coerceIn(guideSections.indices)]

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.topBarContainer,
                    titleContentColor = palette.topBarContent,
                    navigationIconContentColor = palette.topBarContent,
                    actionIconContentColor = palette.topBarContent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("guide_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "راهنمای گام‌به‌گام پیک",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "آموزش جامع، اصولی و دقیق امکانات نرم‌افزار",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.topBarContent.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .testTag("guide_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    palette.topBarContainer,
                                    palette.accent
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "مرجع کامل پیام‌رسان آفلاین پیک",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "ارتباط مستقیم گوشی‌به‌گوشی با Wi-Fi Direct بدون نیاز به اینترنت",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "مرور گام‌به‌گام: مرحله ${currentStep.stepNumber} از ${guideSections.size}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("guide_stepper_label")
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.White.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = currentStep.category.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { (activeWalkthroughStep + 1).toFloat() / guideSections.size.toFloat() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = Color.White,
                                    trackColor = Color.White.copy(alpha = 0.25f)
                                )
                                Text(
                                    text = currentStep.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentStep.subSteps.first(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (activeWalkthroughStep > 0) {
                                                activeWalkthroughStep -= 1
                                                val target = guideSections[activeWalkthroughStep]
                                                expandedSectionId = target.id
                                                if (selectedCategory != GuideCategory.ALL && target.category != selectedCategory) {
                                                    selectedCategory = GuideCategory.ALL
                                                }
                                            }
                                        },
                                        enabled = activeWalkthroughStep > 0,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = Color.White,
                                            disabledContentColor = Color.White.copy(alpha = 0.4f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("guide_prev_step_button")
                                    ) {
                                        Text("گام قبلی", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Button(
                                        onClick = {
                                            if (activeWalkthroughStep < guideSections.lastIndex) {
                                                activeWalkthroughStep += 1
                                                val target = guideSections[activeWalkthroughStep]
                                                expandedSectionId = target.id
                                                if (selectedCategory != GuideCategory.ALL && target.category != selectedCategory) {
                                                    selectedCategory = GuideCategory.ALL
                                                }
                                            } else {
                                                onGoToNearbyPeers()
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White,
                                            contentColor = palette.topBarContainer
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("guide_next_step_button")
                                    ) {
                                        Text(
                                            text = if (activeWalkthroughStep < guideSections.lastIndex) {
                                                "گام بعدی"
                                            } else {
                                                "شروع اسکن اتصال"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                ) {
                    itemsIndexed(GuideCategory.entries, key = { _, item -> item.name }) { _, category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = {
                                selectedCategory = category
                                val firstMatch = if (category == GuideCategory.ALL) {
                                    guideSections.firstOrNull()
                                } else {
                                    guideSections.firstOrNull { it.category == category }
                                }
                                if (firstMatch != null) {
                                    expandedSectionId = firstMatch.id
                                }
                            },
                            label = { Text(category.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("guide_filter_${category.name.lowercase()}")
                        )
                    }
                }
            }

            itemsIndexed(filteredSections, key = { _, section -> section.id }) { _, section ->
                val isExpanded = expandedSectionId == section.id
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = if (isExpanded) 4.dp else 1.dp,
                    shadowElevation = if (isExpanded) 2.dp else 0.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                        .testTag("guide_section_${section.id}")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedSectionId = if (isExpanded) "" else section.id
                                    val idx = guideSections.indexOfFirst { it.id == section.id }
                                    if (idx >= 0) activeWalkthroughStep = idx
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = section.icon,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = palette.accent.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = "گام ${section.stepNumber}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.accent,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = section.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = section.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = section.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isExpanded) "بستن بخش" else "باز کردن بخش",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(
                                    thickness = 0.6.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                section.subSteps.forEach { stepLine ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier
                                                .padding(top = 3.dp)
                                                .size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stepLine,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.accent.copy(alpha = 0.09f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(11.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.TipsAndUpdates,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "نکته حرفه‌ای: ${section.proTip}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (section.id == "multiplayer_games_standard") {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "پرامپت آماده برای ChatGPT / Claude / Gemini",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.accent
                                            )
                                            Text(
                                                text = PeykGameStandardSpec.AI_PROMPT_TEMPLATE.trim().take(420) + "...",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        clipboard.setText(AnnotatedString(PeykGameStandardSpec.AI_PROMPT_TEMPLATE))
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar("پرامپت استاندارد ساخت بازی کپی شد!")
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp)
                                                        .testTag("guide_copy_ai_prompt_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.ContentCopy,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "کپی پرامپت کامل",
                                                        fontSize = 13.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = onOpenGamesHub,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("guide_open_games_button")
                                                ) {
                                                    Text(
                                                        text = "مرکز بازی‌ها",
                                                        fontSize = 13.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onGoToNearbyPeers,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .heightIn(min = 48.dp)
                        .testTag("guide_open_nearby_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.WifiTethering,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "رفتن به بخش اتصال دستگاه‌های نزدیک",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
