package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.PeerChatEntity
import com.example.ui.components.PeerAvatar
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberCreateRoomSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateRoomScreen(
    isChannel: Boolean,
    directPeers: List<PeerChatEntity>,
    onBack: () -> Unit,
    onCreate: (
        title: String,
        description: String,
        isPublic: Boolean,
        signMessages: Boolean,
        slowModeSec: Int,
        onlyAdminsCanPost: Boolean,
        avatarUri: Uri?,
        selectedPeers: List<PeerChatEntity>
    ) -> Unit,
    completedSpotlightSections: Set<String> = emptySet(),
    isPreferencesHydrated: Boolean = false,
    onCompleteSpotlightSection: (String) -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val scope = rememberCoroutineScope()
    val spotlightSteps = rememberCreateRoomSpotlightSteps()
    val spotlightState = rememberSpotlightTourState(
        steps = spotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(PeykSpotlightSections.CREATE_ROOM) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = PeykSpotlightSections.CREATE_ROOM,
        spotlightState = spotlightState,
        completedSections = completedSpotlightSections,
        isPreferencesHydrated = isPreferencesHydrated
    )
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(true) }
    var signMessages by remember { mutableStateOf(true) }
    var slowModeSec by remember { mutableIntStateOf(0) }
    var onlyAdminsCanPost by remember { mutableStateOf(false) }
    var avatarUri by remember { mutableStateOf<Uri?>(null) }
    val selectedPeerIds = remember { mutableStateListOf<String>() }

    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    val imagePicker = com.example.media.rememberPeykMediaLauncher(
        onUriSelected = { uri -> avatarUri = uri },
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    val submit = {
        if (title.trim().isNotEmpty()) {
            val selected = directPeers.filter { selectedPeerIds.contains(it.peerId) }
            onCreate(
                title,
                description,
                isPublic,
                signMessages,
                slowModeSec,
                onlyAdminsCanPost,
                avatarUri,
                selected
            )
        }
    }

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
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = {
                    Text(
                        text = if (isChannel) "کانال جدید" else "گروه جدید",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (isPreferencesHydrated && PeykSpotlightSections.CREATE_ROOM !in completedSpotlightSections) {
                        IconButton(
                            onClick = { scope.launch { spotlightState.startIfReady(force = true) } },
                            modifier = Modifier.testTag("create_room_spotlight_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TipsAndUpdates,
                                contentDescription = stringResource(R.string.spotlight_button_cd)
                            )
                        }
                    }
                    IconButton(
                        onClick = submit,
                        enabled = title.trim().isNotEmpty(),
                        modifier = Modifier
                            .spotlightTarget(spotlightState, "confirm_create_room_icon")
                            .testTag("confirm_create_room_icon")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "ایجاد")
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
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                            .border(2.dp, palette.accent.copy(alpha = 0.35f), CircleShape)
                            .clickable {
                                imagePicker.launchImagePicker()
                            }
                            .spotlightTarget(spotlightState, "pick_room_avatar_button")
                            .testTag("pick_room_avatar_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarUri != null) {
                            AsyncImage(
                                model = avatarUri,
                                contentDescription = "تصویر",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AddAPhoto,
                                contentDescription = "انتخاب عکس",
                                tint = palette.onAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(if (isChannel) "نام کانال" else "نام گروه") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .spotlightTarget(spotlightState, "room_title_input")
                            .testTag("room_title_input")
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("توضیحات / بیوگرافی (اختیاری)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_description_input")
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .spotlightTarget(spotlightState, "create_room_settings_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isChannel) Icons.Filled.Campaign else Icons.Filled.Groups,
                                contentDescription = null,
                                tint = palette.accent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isChannel) "تنظیمات کانال تلگرامی" else "تنظیمات گروه تلگرامی",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (isPublic) "عمومی (Public)" else "خصوصی (Private)")
                                Text(
                                    text = if (isPublic) "دارای لینک دعوت عمومی و قابل مشاهده" else "فقط با دعوت مدیر",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                        }

                        if (isChannel) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("امضای پیام‌ها (Sign Messages)")
                                    Text(
                                        text = "نام مدیر نویسنده زیر پست‌های کانال نمایش داده شود",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(checked = signMessages, onCheckedChange = { signMessages = it })
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("فقط ادمین‌ها پیام ارسال کنند")
                                    Text(
                                        text = "اعضا فقط امکان خواندن و واکنش دارند",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = onlyAdminsCanPost,
                                    onCheckedChange = { onlyAdminsCanPost = it }
                                )
                            }

                            Text(
                                text = "حالت کند (Slow Mode)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            val slowOptions = listOf(0 to "خاموش", 10 to "۱۰ ثانیه", 30 to "۳۰ ثانیه", 60 to "۱ دقیقه")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                slowOptions.forEach { (sec, label) ->
                                    FilterChip(
                                        selected = slowModeSec == sec,
                                        onClick = { slowModeSec = sec },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.16f),
                                            selectedLabelColor = palette.accent,
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "افزودن اعضا از دستگاه‌های همگام‌شده (${selectedPeerIds.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (directPeers.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "هنوز مخاطب Wi-Fi Direct ذخیره نشده است. می‌توانید همین الان بسازید و بعداً اعضا را اضافه کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(directPeers, key = { it.peerId }) { peer ->
                    val checked = selectedPeerIds.contains(peer.peerId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (checked) selectedPeerIds.remove(peer.peerId) else selectedPeerIds.add(peer.peerId)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PeerAvatar(
                            name = peer.displayName,
                            colorIndex = peer.avatarColorIndex,
                            avatarPath = peer.avatarPath,
                            size = 44.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = peer.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                if (checked) selectedPeerIds.remove(peer.peerId) else selectedPeerIds.add(peer.peerId)
                            }
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = submit,
                    enabled = title.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("create_room_submit_button")
                ) {
                    Text(if (isChannel) "ایجاد کانال" else "ایجاد گروه")
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    com.example.ui.components.PeykCenterNoticeHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.Center)
    )

    SpotlightTourOverlay(state = spotlightState)
    }
}
