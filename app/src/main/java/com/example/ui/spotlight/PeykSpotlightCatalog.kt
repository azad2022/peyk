package com.example.ui.spotlight

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.delay

object PeykSpotlightSections {
    const val HOME_CHATS = "home_chats"
    const val HOME_NEARBY = "home_nearby"
    const val HOME_CALLS = "home_calls"
    const val CHAT_ROOM = "chat_room"
    const val CHAT_INFO = "chat_info"
    const val CREATE_ROOM = "create_room"
    const val GAMES_HUB = "games_hub"
    const val PLUGINS_HUB = "plugins_hub"
    const val USER_GUIDE = "user_guide"
}

@Composable
fun rememberHomeSectionSpotlightSteps(sectionId: String): List<SpotlightStep> {
    val menuTitle = stringResource(R.string.spotlight_home_menu_title)
    val menuDesc = stringResource(R.string.spotlight_home_menu_desc)
    val searchTitle = stringResource(R.string.spotlight_home_search_title)
    val searchDesc = stringResource(R.string.spotlight_home_search_desc)
    val foldersTitle = stringResource(R.string.spotlight_home_folders_title)
    val foldersDesc = stringResource(R.string.spotlight_home_folders_desc)
    val nearbyTabTitle = stringResource(R.string.spotlight_home_nearby_title)
    val nearbyTabDesc = stringResource(R.string.spotlight_home_nearby_desc)
    val callsTabTitle = stringResource(R.string.spotlight_home_calls_tab_title)
    val callsTabDesc = stringResource(R.string.spotlight_home_calls_tab_desc)
    val homeFabTitle = stringResource(R.string.spotlight_home_fab_title)
    val homeFabDesc = stringResource(R.string.spotlight_home_fab_desc)

    val nearbyStageTitle = stringResource(R.string.spotlight_nearby_stage_title)
    val nearbyStageDesc = stringResource(R.string.spotlight_nearby_stage_desc)
    val nearbyPermTitle = stringResource(R.string.spotlight_nearby_perm_title)
    val nearbyPermDesc = stringResource(R.string.spotlight_nearby_perm_desc)
    val nearbyScanTitle = stringResource(R.string.spotlight_nearby_scan_title)
    val nearbyScanDesc = stringResource(R.string.spotlight_nearby_scan_desc)
    val nearbyHostTitle = stringResource(R.string.spotlight_nearby_host_title)
    val nearbyHostDesc = stringResource(R.string.spotlight_nearby_host_desc)

    val callsHistTitle = stringResource(R.string.spotlight_calls_history_title)
    val callsHistDesc = stringResource(R.string.spotlight_calls_history_desc)
    val callsClearTitle = stringResource(R.string.spotlight_calls_clear_title)
    val callsClearDesc = stringResource(R.string.spotlight_calls_clear_desc)
    val callsChatsTitle = stringResource(R.string.spotlight_calls_chats_title)
    val callsChatsDesc = stringResource(R.string.spotlight_calls_chats_desc)

    return remember(
        sectionId,
        menuTitle, menuDesc,
        searchTitle, searchDesc,
        foldersTitle, foldersDesc,
        nearbyTabTitle, nearbyTabDesc,
        callsTabTitle, callsTabDesc,
        homeFabTitle, homeFabDesc,
        nearbyStageTitle, nearbyStageDesc,
        nearbyPermTitle, nearbyPermDesc,
        nearbyScanTitle, nearbyScanDesc,
        nearbyHostTitle, nearbyHostDesc,
        callsHistTitle, callsHistDesc,
        callsClearTitle, callsClearDesc,
        callsChatsTitle, callsChatsDesc
    ) {
        when (sectionId) {
            PeykSpotlightSections.HOME_NEARBY -> listOf(
                SpotlightStep(
                    id = "nearby_3d_stage",
                    targetId = "nearby_3d_stage",
                    title = nearbyStageTitle,
                    description = nearbyStageDesc,
                    cutoutPadding = 4.dp,
                    cutoutCornerRadius = 20.dp
                ),
                SpotlightStep(
                    id = "nearby_perm",
                    targetId = "grant_wifi_permission_button",
                    title = nearbyPermTitle,
                    description = nearbyPermDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 18.dp
                ),
                SpotlightStep(
                    id = "nearby_scan",
                    targetId = "discover_peers_button",
                    title = nearbyScanTitle,
                    description = nearbyScanDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 18.dp
                ),
                SpotlightStep(
                    id = "nearby_host",
                    targetId = "host_or_disconnect_button",
                    title = nearbyHostTitle,
                    description = nearbyHostDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 18.dp
                )
            )
            PeykSpotlightSections.HOME_CALLS -> listOf(
                SpotlightStep(
                    id = "calls_history",
                    targetId = "calls_tab_area",
                    title = callsHistTitle,
                    description = callsHistDesc,
                    cutoutPadding = 8.dp,
                    cutoutCornerRadius = 20.dp
                ),
                SpotlightStep(
                    id = "calls_clear",
                    targetId = "calls_clear_button",
                    title = callsClearTitle,
                    description = callsClearDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 16.dp
                ),
                SpotlightStep(
                    id = "calls_chats_tab",
                    targetId = "tab_chats",
                    title = callsChatsTitle,
                    description = callsChatsDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 20.dp
                )
            )
            else -> listOf(
                SpotlightStep(
                    id = "step_drawer_menu",
                    targetId = "drawer_menu_button",
                    title = menuTitle,
                    description = menuDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 24.dp
                ),
                SpotlightStep(
                    id = "step_search_chats",
                    targetId = "home_search_button",
                    title = searchTitle,
                    description = searchDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 24.dp
                ),
                SpotlightStep(
                    id = "step_chat_folders",
                    targetId = "home_folder_chips",
                    title = foldersTitle,
                    description = foldersDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 18.dp
                ),
                SpotlightStep(
                    id = "step_nearby_tab",
                    targetId = "tab_nearby",
                    title = nearbyTabTitle,
                    description = nearbyTabDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 20.dp
                ),
                SpotlightStep(
                    id = "step_calls_tab",
                    targetId = "tab_calls",
                    title = callsTabTitle,
                    description = callsTabDesc,
                    cutoutPadding = 6.dp,
                    cutoutCornerRadius = 20.dp
                ),
                SpotlightStep(
                    id = "step_quick_fab",
                    targetId = "scan_peers_fab",
                    title = homeFabTitle,
                    description = homeFabDesc,
                    cutoutPadding = 8.dp,
                    cutoutCornerRadius = 28.dp
                )
            )
        }
    }
}

@Composable
fun rememberChatSpotlightSteps(): List<SpotlightStep> {
    val headerTitle = stringResource(R.string.spotlight_chat_header_title)
    val headerDesc = stringResource(R.string.spotlight_chat_header_desc)
    val callTitle = stringResource(R.string.spotlight_chat_call_title)
    val callDesc = stringResource(R.string.spotlight_chat_call_desc)
    val gamesTitle = stringResource(R.string.spotlight_chat_games_title)
    val gamesDesc = stringResource(R.string.spotlight_chat_games_desc)
    val moreTitle = stringResource(R.string.spotlight_chat_more_title)
    val moreDesc = stringResource(R.string.spotlight_chat_more_desc)
    val attachTitle = stringResource(R.string.spotlight_chat_attach_title)
    val attachDesc = stringResource(R.string.spotlight_chat_attach_desc)
    val micTitle = stringResource(R.string.spotlight_chat_mic_title)
    val micDesc = stringResource(R.string.spotlight_chat_mic_desc)

    return remember(
        headerTitle, headerDesc,
        callTitle, callDesc,
        gamesTitle, gamesDesc,
        moreTitle, moreDesc,
        attachTitle, attachDesc,
        micTitle, micDesc
    ) {
        listOf(
            SpotlightStep(
                id = "chat_header",
                targetId = "chat_header_info_button",
                title = headerTitle,
                description = headerDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 16.dp
            ),
            SpotlightStep(
                id = "chat_calls",
                targetId = "chat_voice_call_button",
                title = callTitle,
                description = callDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "chat_games",
                targetId = "chat_games_button",
                title = gamesTitle,
                description = gamesDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "chat_more",
                targetId = "chat_more_menu",
                title = moreTitle,
                description = moreDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "chat_attach",
                targetId = "attach_button",
                title = attachTitle,
                description = attachDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "chat_mic_send",
                targetId = "mic_record_button",
                title = micTitle,
                description = micDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 26.dp
            )
        )
    }
}

@Composable
fun rememberChatInfoSpotlightSteps(): List<SpotlightStep> {
    val actionsTitle = stringResource(R.string.spotlight_info_actions_title)
    val actionsDesc = stringResource(R.string.spotlight_info_actions_desc)
    val tabsTitle = stringResource(R.string.spotlight_info_tabs_title)
    val tabsDesc = stringResource(R.string.spotlight_info_tabs_desc)
    val qrTitle = stringResource(R.string.spotlight_info_qr_title)
    val qrDesc = stringResource(R.string.spotlight_info_qr_desc)
    val editTitle = stringResource(R.string.spotlight_info_edit_title)
    val editDesc = stringResource(R.string.spotlight_info_edit_desc)

    return remember(actionsTitle, actionsDesc, tabsTitle, tabsDesc, qrTitle, qrDesc, editTitle, editDesc) {
        listOf(
            SpotlightStep(
                id = "info_actions",
                targetId = "chat_info_actions_row",
                title = actionsTitle,
                description = actionsDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 18.dp
            ),
            SpotlightStep(
                id = "info_tabs",
                targetId = "chat_info_tabs_bar",
                title = tabsTitle,
                description = tabsDesc,
                cutoutPadding = 4.dp,
                cutoutCornerRadius = 14.dp
            ),
            SpotlightStep(
                id = "info_qr",
                targetId = "chat_info_qr_button",
                title = qrTitle,
                description = qrDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "info_edit",
                targetId = "edit_room_button",
                title = editTitle,
                description = editDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            )
        )
    }
}

@Composable
fun rememberCreateRoomSpotlightSteps(): List<SpotlightStep> {
    val avatarTitle = stringResource(R.string.spotlight_create_avatar_title)
    val avatarDesc = stringResource(R.string.spotlight_create_avatar_desc)
    val titleTitle = stringResource(R.string.spotlight_create_title_title)
    val titleDesc = stringResource(R.string.spotlight_create_title_desc)
    val settingsTitle = stringResource(R.string.spotlight_create_settings_title)
    val settingsDesc = stringResource(R.string.spotlight_create_settings_desc)
    val confirmTitle = stringResource(R.string.spotlight_create_confirm_title)
    val confirmDesc = stringResource(R.string.spotlight_create_confirm_desc)

    return remember(
        avatarTitle, avatarDesc,
        titleTitle, titleDesc,
        settingsTitle, settingsDesc,
        confirmTitle, confirmDesc
    ) {
        listOf(
            SpotlightStep(
                id = "create_avatar",
                targetId = "pick_room_avatar_button",
                title = avatarTitle,
                description = avatarDesc,
                cutoutPadding = 8.dp,
                cutoutCornerRadius = 36.dp
            ),
            SpotlightStep(
                id = "create_title",
                targetId = "room_title_input",
                title = titleTitle,
                description = titleDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 14.dp
            ),
            SpotlightStep(
                id = "create_settings",
                targetId = "create_room_settings_card",
                title = settingsTitle,
                description = settingsDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 18.dp
            ),
            SpotlightStep(
                id = "create_confirm",
                targetId = "confirm_create_room_icon",
                title = confirmTitle,
                description = confirmDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            )
        )
    }
}

@Composable
fun rememberGamesHubSpotlightSteps(
    onScrollToItem: (suspend (Int) -> Unit)? = null
): List<SpotlightStep> {
    val chuzanTitle = stringResource(R.string.spotlight_games_chuzan_title)
    val chuzanDesc = stringResource(R.string.spotlight_games_chuzan_desc)
    val chessTitle = stringResource(R.string.spotlight_games_chess_title)
    val chessDesc = stringResource(R.string.spotlight_games_chess_desc)
    val tttTitle = stringResource(R.string.spotlight_games_ttt_title)
    val tttDesc = stringResource(R.string.spotlight_games_ttt_desc)
    val studioTitle = stringResource(R.string.spotlight_games_studio_title)
    val studioDesc = stringResource(R.string.spotlight_games_studio_desc)
    val libTitle = stringResource(R.string.spotlight_games_library_title)
    val libDesc = stringResource(R.string.spotlight_games_library_desc)
    val guideTitle = stringResource(R.string.spotlight_games_guide_title)
    val guideDesc = stringResource(R.string.spotlight_games_guide_desc)

    return remember(
        onScrollToItem,
        chuzanTitle, chuzanDesc,
        chessTitle, chessDesc,
        tttTitle, tttDesc,
        studioTitle, studioDesc,
        libTitle, libDesc,
        guideTitle, guideDesc
    ) {
        listOf(
            SpotlightStep(
                id = "games_studio",
                targetId = "games_studio_bar",
                title = studioTitle,
                description = studioDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 20.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(0) } }
            ),
            SpotlightStep(
                id = "games_chuzan",
                targetId = "builtin_chuzan_card",
                title = chuzanTitle,
                description = chuzanDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(3) } }
            ),
            SpotlightStep(
                id = "games_chess",
                targetId = "builtin_chess_card",
                title = chessTitle,
                description = chessDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(4) } }
            ),
            SpotlightStep(
                id = "games_ttt",
                targetId = "builtin_tictactoe_card",
                title = tttTitle,
                description = tttDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(5) } }
            ),
            SpotlightStep(
                id = "games_library",
                targetId = "games_library_header",
                title = libTitle,
                description = libDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 16.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(6) } }
            ),
            SpotlightStep(
                id = "games_guide",
                targetId = "games_hub_guide_button",
                title = guideTitle,
                description = guideDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            )
        )
    }
}

@Composable
fun rememberUserGuideSpotlightSteps(): List<SpotlightStep> {
    val heroTitle = stringResource(R.string.spotlight_guide_hero_title)
    val heroDesc = stringResource(R.string.spotlight_guide_hero_desc)
    val filtersTitle = stringResource(R.string.spotlight_guide_filters_title)
    val filtersDesc = stringResource(R.string.spotlight_guide_filters_desc)
    val nearbyTitle = stringResource(R.string.spotlight_guide_nearby_title)
    val nearbyDesc = stringResource(R.string.spotlight_guide_nearby_desc)

    return remember(
        heroTitle, heroDesc,
        filtersTitle, filtersDesc,
        nearbyTitle, nearbyDesc
    ) {
        listOf(
            SpotlightStep(
                id = "guide_hero",
                targetId = "guide_walkthrough_hero",
                title = heroTitle,
                description = heroDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "guide_filters",
                targetId = "guide_filter_row",
                title = filtersTitle,
                description = filtersDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 20.dp
            ),
            SpotlightStep(
                id = "guide_nearby",
                targetId = "guide_open_nearby_button",
                title = nearbyTitle,
                description = nearbyDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 18.dp
            )
        )
    }
}

@Composable
fun rememberPluginsHubSpotlightSteps(
    onScrollToItem: (suspend (Int) -> Unit)? = null
): List<SpotlightStep> {
    val installTitle = stringResource(R.string.spotlight_plugins_install_title)
    val installDesc = stringResource(R.string.spotlight_plugins_install_desc)
    val aiTitle = stringResource(R.string.spotlight_plugins_ai_title)
    val aiDesc = stringResource(R.string.spotlight_plugins_ai_desc)
    val listTitle = stringResource(R.string.spotlight_plugins_list_title)
    val listDesc = stringResource(R.string.spotlight_plugins_list_desc)
    val guideTitle = stringResource(R.string.spotlight_plugins_guide_title)
    val guideDesc = stringResource(R.string.spotlight_plugins_guide_desc)
    val tourTitle = stringResource(R.string.spotlight_plugins_tour_title)
    val tourDesc = stringResource(R.string.spotlight_plugins_tour_desc)

    return remember(
        onScrollToItem,
        installTitle, installDesc,
        aiTitle, aiDesc,
        listTitle, listDesc,
        guideTitle, guideDesc,
        tourTitle, tourDesc
    ) {
        listOf(
            SpotlightStep(
                id = "plugins_install",
                targetId = "plugins_install_button",
                title = installTitle,
                description = installDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 18.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(0) } }
            ),
            SpotlightStep(
                id = "plugins_ai_prompt",
                targetId = "plugins_ai_prompt_button",
                title = aiTitle,
                description = aiDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 18.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(0) } }
            ),
            SpotlightStep(
                id = "plugins_list",
                targetId = "plugins_list_section",
                title = listTitle,
                description = listDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 18.dp,
                onEnsureVisible = onScrollToItem?.let { scroller -> { scroller(1) } }
            ),
            SpotlightStep(
                id = "plugins_guide",
                targetId = "plugins_dev_guide_button",
                title = guideTitle,
                description = guideDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            ),
            SpotlightStep(
                id = "plugins_tour",
                targetId = "plugins_spotlight_button",
                title = tourTitle,
                description = tourDesc,
                cutoutPadding = 6.dp,
                cutoutCornerRadius = 24.dp
            )
        )
    }
}

/**
 * Coordinates automatic first-visit launch and manual replay of the 3D rocket
 * Spotlight Tour for any screen or tab section.
 */
@Composable
fun SectionSpotlightAutoLauncher(
    sectionId: String,
    spotlightState: SpotlightTourState,
    completedSections: Set<String>,
    isPreferencesHydrated: Boolean,
    suspendAutoStart: Boolean = false,
    restartTrigger: Long = 0L
) {
    var autoStartedCsv by rememberSaveable { mutableStateOf("") }
    var previousCompleted by remember { mutableStateOf(completedSections) }
    var handledRestartTrigger by rememberSaveable { mutableLongStateOf(0L) }

    // If the user reset tours in Settings while this screen stayed in the backstack,
    // forget previously auto-started entries so tours replay seamlessly on return.
    LaunchedEffect(completedSections) {
        val removed = previousCompleted - completedSections
        if (removed.isNotEmpty()) {
            val remaining = autoStartedCsv.split(',').filter { it.isNotBlank() && it !in removed }
            autoStartedCsv = remaining.joinToString(",")
        }
        previousCompleted = completedSections
    }

    LaunchedEffect(sectionId) {
        if (spotlightState.isActive) {
            spotlightState.dismiss()
        }
    }

    LaunchedEffect(
        sectionId,
        isPreferencesHydrated,
        completedSections,
        spotlightState.isRootLaidOut,
        restartTrigger,
        suspendAutoStart
    ) {
        if (!spotlightState.isRootLaidOut || suspendAutoStart) return@LaunchedEffect

        val autoStartedSet = autoStartedCsv.split(',').filterTo(mutableSetOf()) { it.isNotBlank() }
        val restartRequested = restartTrigger > handledRestartTrigger
        val firstVisitPending = isPreferencesHydrated &&
            sectionId !in completedSections &&
            sectionId !in autoStartedSet

        if (restartRequested) {
            handledRestartTrigger = restartTrigger
            delay(160L)
            withFrameNanos { }
            spotlightState.startIfReady(force = true)
        } else if (firstVisitPending) {
            delay(140L)
            withFrameNanos { }
            if (spotlightState.startIfReady(force = false)) {
                autoStartedSet.add(sectionId)
                autoStartedCsv = autoStartedSet.joinToString(",")
            }
        }
    }
}
