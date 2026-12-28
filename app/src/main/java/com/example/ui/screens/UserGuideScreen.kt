package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.games.PeykGameStandardSpec
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.rememberUserGuideSpotlightSteps
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.launch

private val GuideHeroTop = Color(0xFF0A1628)
private val GuideHeroBottom = Color(0xFF132642)
private val GuideCyan = Color(0xFF38BDF8)
private val GuideTipAmber = Color(0xFFF59E0B)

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
        title = "تنظیم پروفایل و ظاهر برنامه",
        summary = "نام نمایشی، عکس پروفایل و تم روشن/تاریک خود را آماده کنید.",
        icon = Icons.Filled.Person,
        subSteps = listOf(
            "منوی کشویی (☰) بالای صفحه را باز کرده و روی تصویر پروفایل یا آیکون مداد بزنید.",
            "نام دلخواه و تصویر پروفایل را از گالری یا دوربین انتخاب و ذخیره کنید؛ این اطلاعات هنگام اتصال برای طرف مقابل همگام می‌شود.",
            "از بخش «ظاهر» بین تم تلگرام یا واتساپ و با آیکون ماه/خورشید بین حالت شب و روز جابه‌جا شوید."
        ),
        proTip = "بدون نیاز به گوشی دوم، در «پیام‌های ذخیره شده» می‌توانید یادداشت، فایل و پیام صوتی را آزمایش کنید."
    ),
    GuideStepSection(
        id = "wifi_direct_connect",
        stepNumber = 2,
        category = GuideCategory.CONNECTION,
        title = "اتصال با Wi-Fi Direct بدون اینترنت",
        summary = "ارتباط مستقیم گوشی‌به‌گوشی بدون مودم، روتر یا سیم‌کارت.",
        icon = Icons.Filled.WifiTethering,
        subSteps = listOf(
            "روی هر دو گوشی Wi-Fi و GPS را روشن کنید و در صورت فعال بودن VPN آن را خاموش نمایید.",
            "در تب «دستگاه‌های نزدیک»، روی هر دو گوشی دکمه «پویش هوایی» را بزنید تا یکدیگر را ببینند (یا برای اتصال چند گوشی، یکی «ایجاد میزبان» و بقیه «پویش هوایی» را بزنند).",
            "روی نام گوشی مقابل «اتصال» بزنید و پنجره «تایید / Accept» سیستم را در گوشی دوم بپذیرید تا کارت سبز ظاهر شود."
        ),
        proTip = "روش «پویش هوایی در هر دو گوشی» بالاترین سازگاری را بین برندهای مختلف (سامسونگ، ایسوس، شیائومی و...) دارد."
    ),
    GuideStepSection(
        id = "chat_interactions",
        stepNumber = 3,
        category = GuideCategory.CHAT_MEDIA,
        title = "ارسال پیام، پاسخ سریع و واکنش",
        summary = "سوایپ برای پاسخ، واکنش‌های ایموجی، ویرایش و پین کردن پیام‌ها.",
        icon = Icons.AutoMirrored.Filled.Chat,
        subSteps = listOf(
            "برای پاسخ سریع (Reply)، هر حباب پیام را به چپ یا راست بکشید.",
            "با لمس طولانی روی پیام، نوار واکنش‌ها (❤️ 👍 😂 🔥) و گزینه‌های کپی، ویرایش، پین، هدایت (Forward) و حذف باز می‌شود.",
            "برای جستجو در گفتگو از آیکون ذره‌بین در نوار بالا و در تنظیمات گروه/کانال از ارسال بی‌صدا استفاده کنید."
        ),
        proTip = "در صفحه هدایت پیام (Forward)، اتاق‌های فقط-ادمین به‌طور خودکار فیلتر می‌شوند تا خطایی رخ ندهد."
    ),
    GuideStepSection(
        id = "files_media_voice",
        stepNumber = 4,
        category = GuideCategory.CHAT_MEDIA,
        title = "ارسال عکس، ویدیو، فایل و پیام صوتی",
        summary = "اشتراک‌گذاری مستقیم تصاویر، فایل‌های ZIP/APK و ویس با سرعت بالا.",
        icon = Icons.Filled.AttachFile,
        subSteps = listOf(
            "آیکون گیره (📎) کنار کادر متن، دسترسی سریع به گالری، دوربین، موسیقی و فایل‌های سند/ZIP/APK را باز می‌کند.",
            "برای ضبط پیام صوتی، آیکون میکروفون را لمس کنید تا شکل‌موج زنده ضبط شود و سپس ارسال یا لغو کنید.",
            "با ضربه روی هر عکس یا ویدیو، نمایشگر تمام‌صفحه با بزرگ‌نمایی و اشتراک‌گذاری باز می‌شود."
        ),
        proTip = "هنگام انتقال فایل‌های حجیم، نوار پیشرفت درصد روی حباب پیام وضعیت دقیق انتقال را نشان می‌دهد."
    ),
    GuideStepSection(
        id = "groups_channels",
        stepNumber = 5,
        category = GuideCategory.ROOMS,
        title = "ساخت و مدیریت گروه و کانال",
        summary = "تنظیم ادمین‌ها، لینک دعوت، حالت کند (Slow Mode) و نظرسنجی.",
        icon = Icons.Filled.Groups,
        subSteps = listOf(
            "با لمس آیکون مداد شناور در تب چت‌ها، «گروه جدید» یا «کانال جدید» را انتخاب کنید.",
            "در کانال‌ها می‌توانید امضای پیام و شمارنده بازدید و در گروه‌ها حالت کند (۱۰ تا ۶۰ ثانیه) یا ارسال فقط توسط ادمین را فعال کنید.",
            "با لمس نوار بالای اتاق وارد «اطلاعات» شوید تا اعضا و ادمین‌ها را مدیریت کرده و از منوی گیره نظرسنجی بسازید."
        ),
        proTip = "از فیلترهای بالای لیست گفتگوها برای دسترسی سریع به چت‌های شخصی، گروه‌ها یا کانال‌ها استفاده کنید."
    ),
    GuideStepSection(
        id = "voice_video_calls",
        stepNumber = 6,
        category = GuideCategory.CALLS_TIPS,
        title = "تماس صوتی و تصویری آفلاین",
        summary = "مکالمه مستقیم و رایگان بر بستر شبکه محلی Wi-Fi Direct.",
        icon = Icons.Filled.Call,
        subSteps = listOf(
            "پس از اتصال به مخاطب، داخل صفحه چت روی آیکون تلفن (صوتی) یا دوربین (تصویری) بزنید.",
            "دسترسی میکروفون و دوربین را تایید کنید؛ در گوشی مقابل نوار تماس ورودی ظاهر می‌شود.",
            "حین مکالمه می‌توانید میکروفون را قطع کنید، بین بلندگو و گوشی جابه‌جا شوید یا دوربین جلو و عقب را تغییر دهید."
        ),
        proTip = "تمام تماس‌ها همراه با مدت زمان در تب «تماس‌ها» ثبت شده و با یک لمس قابل شماره‌گیری مجدد هستند."
    ),
    GuideStepSection(
        id = "troubleshooting",
        stepNumber = 7,
        category = GuideCategory.CALLS_TIPS,
        title = "رفع اشکال سریع اتصال",
        summary = "راه‌حل فوری در صورت پیدانشدن گوشی یا ماندن در حالت اتصال.",
        icon = Icons.Filled.Build,
        subSteps = listOf(
            "اگر دستگاهی در حالت «ایجاد میزبان» توسط گوشی دیگر دیده نشد، هر دو گوشی «قطع اتصال» را بزنند و با دکمه «پویش هوایی» هم‌زمان یکدیگر را پیدا کنند.",
            "اگر در وضعیت Invited ماندید، «لغو» یا «قطع اتصال» را روی هر دو گوشی بزنید و دوباره تلاش کنید (و مطمئن شوید صفحه هر دو گوشی روشن است).",
            "برای نصب فایل‌های APK اشتراکی در اولین بار، تایید «نصب از منابع ناشناس» در تنظیمات اندروید لازم است."
        ),
        proTip = "در انتهای صفحه دستگاه‌های نزدیک، بخش «گزارش زنده عیب‌یابی شبکه» وضعیت دقیق مرحله اتصال را نمایش می‌دهد."
    ),
    GuideStepSection(
        id = "multiplayer_games_standard",
        stepNumber = 8,
        category = GuideCategory.GAMES,
        title = "مرکز بازی‌ها و استاندارد .peykgame",
        summary = "بازی کردی چوزان، شطرنج سه‌بعدی، دوز حرفه‌ای و ساخت بازی دلخواه.",
        icon = Icons.Filled.SportsEsports,
        subSteps = listOf(
            "بازی‌های «چوزان»، «شطرنج سه‌بعدی» و «دوز حرفه‌ای» به‌صورت پیش‌فرض با پشتیبانی از ربات هوشمند، دونفره محلی و رقابت Wi-Fi Direct آماده هستند.",
            "بسته‌های اختصاصی .peykgame فایل‌های ZIP شامل manifest.json و index.html هستند که کاملاً آفلاین و ایزوله اجرا می‌شوند.",
            "هنگام دعوت دوستان به بازی اختصاصی، اگر بسته روی گوشی آن‌ها نباشد به‌صورت خودکار با Wi-Fi Direct ارسال و نصب می‌شود."
        ),
        proTip = "پرامپت آماده زیر را کپی کنید و در ChatGPT، Claude یا Gemini قرار دهید تا بازی دلخواهتان دقیقاً مطابق استاندارد پیک ساخته شود."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserGuideScreen(
    onBack: () -> Unit,
    onGoToNearbyPeers: () -> Unit = {},
    onOpenGamesHub: () -> Unit = {},
    completedSpotlightSections: Set<String> = emptySet(),
    isPreferencesHydrated: Boolean = false,
    onCompleteSpotlightSection: (String) -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedCategory by remember { mutableStateOf(GuideCategory.ALL) }
    var activeWalkthroughStep by remember { mutableIntStateOf(0) }
    var expandedSectionId by remember { mutableStateOf("") }
    var spotlightRestartTrigger by remember { mutableLongStateOf(0L) }

    val spotlightSteps = rememberUserGuideSpotlightSteps()
    val spotlightState = rememberSpotlightTourState(
        steps = spotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(PeykSpotlightSections.USER_GUIDE) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = PeykSpotlightSections.USER_GUIDE,
        spotlightState = spotlightState,
        completedSections = completedSpotlightSections,
        isPreferencesHydrated = isPreferencesHydrated,
        restartTrigger = spotlightRestartTrigger
    )

    val filteredSections = remember(selectedCategory) {
        if (selectedCategory == GuideCategory.ALL) {
            guideSections
        } else {
            guideSections.filter { it.category == selectedCategory }
        }
    }

    val currentStep = guideSections[activeWalkthroughStep.coerceIn(guideSections.indices)]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .spotlightOverlayRoot(spotlightState)
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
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
                            text = "راهنمای سریع پیک",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "۸ قدم ساده برای تسلط بر ارتباط آفلاین",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.topBarContent.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (isPreferencesHydrated && PeykSpotlightSections.USER_GUIDE !in completedSpotlightSections) {
                        IconButton(
                            onClick = { spotlightRestartTrigger++ },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("user_guide_spotlight_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TipsAndUpdates,
                                contentDescription = stringResource(R.string.spotlight_button_cd)
                            )
                        }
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Sleek Interactive Step-by-Step Spotlight Navigator Card (Zero duplicated wall-of-text!)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .spotlightTarget(spotlightState, "guide_walkthrough_hero")
                ) {
                    GuideWalkthroughHeroCard(
                    currentStep = currentStep,
                    activeIndex = activeWalkthroughStep,
                    totalSteps = guideSections.size,
                    accent = palette.accent,
                    onPrevious = {
                        if (activeWalkthroughStep > 0) {
                            activeWalkthroughStep -= 1
                            val target = guideSections[activeWalkthroughStep]
                            if (selectedCategory != GuideCategory.ALL && target.category != selectedCategory) {
                                selectedCategory = GuideCategory.ALL
                            }
                        }
                    },
                    onNextOrFinish = {
                        if (activeWalkthroughStep < guideSections.lastIndex) {
                            activeWalkthroughStep += 1
                            val target = guideSections[activeWalkthroughStep]
                            if (selectedCategory != GuideCategory.ALL && target.category != selectedCategory) {
                                selectedCategory = GuideCategory.ALL
                            }
                        } else {
                            onGoToNearbyPeers()
                        }
                    },
                    onOpenCurrentChapter = {
                        if (selectedCategory != GuideCategory.ALL && currentStep.category != selectedCategory) {
                            selectedCategory = GuideCategory.ALL
                        }
                        expandedSectionId = currentStep.id
                    }
                )
                }
            }

            // 2. Clean Category Filter Pills (Replaces clunky default FilterChips)
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .spotlightTarget(spotlightState, "guide_filter_row")
                ) {
                    itemsIndexed(GuideCategory.entries, key = { _, item -> item.name }) { _, category ->
                        val isSelected = selectedCategory == category
                        Surface(
                            onClick = {
                                selectedCategory = category
                                if (category == GuideCategory.ALL) {
                                    expandedSectionId = ""
                                } else {
                                    val firstMatch = guideSections.firstOrNull { it.category == category }
                                    if (firstMatch != null) {
                                        expandedSectionId = firstMatch.id
                                        val idx = guideSections.indexOfFirst { it.id == firstMatch.id }
                                        if (idx >= 0) activeWalkthroughStep = idx
                                    }
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) palette.accent else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) palette.accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 38.dp)
                                .testTag("guide_filter_${category.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = category.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) palette.onAccent else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 3. Compact Chapter List Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "فهرست فصل‌های آموزشی (${filteredSections.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "برای مطالعه لمس کنید",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 4. Clean Accordion Chapter Cards
            itemsIndexed(filteredSections, key = { _, section -> section.id }) { _, section ->
                val isExpanded = expandedSectionId == section.id
                val isHighlighted = currentStep.id == section.id
                GuideChapterCard(
                    section = section,
                    isExpanded = isExpanded,
                    isHighlighted = isHighlighted,
                    accent = palette.accent,
                    onToggle = {
                        expandedSectionId = if (isExpanded) "" else section.id
                        val idx = guideSections.indexOfFirst { it.id == section.id }
                        if (idx >= 0) activeWalkthroughStep = idx
                    },
                    onCopyPrompt = {
                        clipboard.setText(AnnotatedString(PeykGameStandardSpec.AI_PROMPT_TEMPLATE))
                        scope.launch {
                            snackbarHostState.showSnackbar("پرامپت استاندارد ساخت بازی کپی شد!")
                        }
                    },
                    onOpenGamesHub = onOpenGamesHub
                )
            }

            // 5. Bottom Direct Action Button
            item {
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onGoToNearbyPeers,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .heightIn(min = 50.dp)
                        .spotlightTarget(spotlightState, "guide_open_nearby_button")
                        .testTag("guide_open_nearby_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.WifiTethering,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "رفتن به بخش اتصال دستگاه‌های نزدیک",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )

        SpotlightTourOverlay(state = spotlightState)
    }
}

@Composable
private fun GuideWalkthroughHeroCard(
    currentStep: GuideStepSection,
    activeIndex: Int,
    totalSteps: Int,
    accent: Color,
    onPrevious: () -> Unit,
    onNextOrFinish: () -> Unit,
    onOpenCurrentChapter: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, GuideCyan.copy(alpha = 0.24f)),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
    ) {
        Box(
            modifier = Modifier
                .background(Brush.linearGradient(listOf(GuideHeroTop, GuideHeroBottom)))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Header Row: Stepper Progress & Category Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(GuideCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = GuideCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "مرور گام‌به‌گام: مرحله ${currentStep.stepNumber} از $totalSteps",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("guide_stepper_label")
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = OnlineGreen.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = currentStep.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = OnlineGreen,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }

                // Segmented 8-step Stepper Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (i in 0 until totalSteps) {
                        val filled = i <= activeIndex
                        val isCurrent = i == activeIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    when {
                                        isCurrent -> GuideCyan
                                        filled -> OnlineGreen.copy(alpha = 0.78f)
                                        else -> Color.White.copy(alpha = 0.16f)
                                    }
                                )
                        )
                    }
                }

                // Active Step Brief Preview (Clean animated transition, no duplicated bullets!)
                AnimatedContent(
                    targetState = currentStep,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "guide_hero_step"
                ) { step ->
                    Surface(
                        onClick = onOpenCurrentChapter,
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.07f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.24f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = step.icon,
                                    contentDescription = null,
                                    tint = GuideCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = step.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Prev / Next Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onPrevious,
                        enabled = activeIndex > 0,
                        shape = RoundedCornerShape(13.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (activeIndex > 0) Color.White.copy(alpha = 0.30f)
                            else Color.White.copy(alpha = 0.12f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White,
                            disabledContentColor = Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("guide_prev_step_button")
                    ) {
                        Text("گام قبلی", textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val onAccent = LocalChatPalette.current.onAccent
                    Button(
                        onClick = onNextOrFinish,
                        shape = RoundedCornerShape(13.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("guide_next_step_button")
                    ) {
                        Text(
                            text = if (activeIndex < totalSteps - 1) "گام بعدی" else "شروع اسکن اتصال",
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideChapterCard(
    section: GuideStepSection,
    isExpanded: Boolean,
    isHighlighted: Boolean,
    accent: Color,
    onToggle: () -> Unit,
    onCopyPrompt: () -> Unit,
    onOpenGamesHub: () -> Unit
) {
    val borderColor = when {
        isExpanded -> accent.copy(alpha = 0.50f)
        isHighlighted -> GuideCyan.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        tonalElevation = if (isExpanded) 3.dp else 1.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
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
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (isExpanded || isHighlighted) accent.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = section.icon,
                        contentDescription = null,
                        tint = if (isExpanded || isHighlighted) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "فصل ${section.stepNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = section.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = if (isExpanded) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = section.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isExpanded) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )

                    section.subSteps.forEachIndexed { index, stepLine ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                            }
                            Text(
                                text = stepLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    val palette = LocalChatPalette.current
                    val tipAccent = if (palette.isDark) GuideTipAmber else Color(0xFFB45309)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = tipAccent.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, tipAccent.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(11.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TipsAndUpdates,
                                contentDescription = null,
                                tint = tipAccent,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = section.proTip,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (section.id == "multiplayer_games_standard") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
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
                                    color = accent
                                )
                                Text(
                                    text = PeykGameStandardSpec.AI_PROMPT_TEMPLATE.trim().take(280) + "...",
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
                                        onClick = onCopyPrompt,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = palette.onAccent
                                        ),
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
                                        shape = RoundedCornerShape(12.dp),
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
