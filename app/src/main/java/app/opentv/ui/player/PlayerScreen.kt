/*
 * This file is part of OpenTV.
 * Copyright (C) 2026 The OpenTV Contributors
 * Licensed under the GNU General Public License v3.0 or later.
 */
package app.opentv.ui.player

import android.view.ViewGroup
import android.view.WindowManager
import android.view.View
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.opentv.R
import app.opentv.core.ServiceLocator
import app.opentv.core.SleepTimer
import app.opentv.core.findActivity
import app.opentv.core.requestIgnoreBatteryOptimizations
import app.opentv.data.model.Channel
import app.opentv.data.model.Programme
import app.opentv.data.model.SourceKind
import app.opentv.data.model.shownName
import app.opentv.player.LiveAudioTap
import app.opentv.player.LiveCaptionEngine
import app.opentv.player.LiveCaptionError
import app.opentv.player.LiveCaptionPhase
import app.opentv.player.LiveCaptionState
import app.opentv.player.NetworkConnectivityObserver
import app.opentv.player.PlaybackQueue
import app.opentv.player.PlayerController
import app.opentv.player.ProvidedSubtitleTranslationEngine
import app.opentv.player.ProvidedSubtitleTranslationPhase
import app.opentv.player.ProvidedSubtitleTranslationState
import app.opentv.player.SpeechLanguage
import app.opentv.player.YouTubeChannelUrl
import app.opentv.security.ParentalAuthorization
import app.opentv.ui.RecordingBackgroundDialog
import app.opentv.ui.RecordingBackgroundPrompt
import app.opentv.ui.ParentalPinGate
import app.opentv.ui.FullTvCard
import app.opentv.ui.FullTvChrome
import app.opentv.ui.NotificationPermissionPurpose
import app.opentv.ui.fullTvFocusRing
import app.opentv.ui.interfacePalette
import app.opentv.ui.rememberNotificationPermissionGate
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen live playback.
 *
 * The video fills the screen with no chrome. A single control bar slides up from the bottom and
 * holds everything — transport (play/pause, rewind, forward), and pickers for subtitles, audio,
 * quality and aspect ratio. It hides after a few seconds and any remote button brings it back.
 * Nothing is ever left permanently painted over the picture.
 *
 * Subtitles and audio come from the actual tracks in the stream ([PlayerController.tracks]) and
 * are selected explicitly — that is the fix for "captions on but nothing shows", which happens
 * when the renderer is merely enabled and left to guess a language.
 */
@kotlin.OptIn(ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    channelId: Long?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val notificationPermissionGate = rememberNotificationPermissionGate()
    val view = LocalView.current
    val isCompactViewport = LocalConfiguration.current.screenWidthDp < 1_100
    val graph = remember { ServiceLocator.get(context) }
    val settings = remember { graph.settings }
    val interfaceStyle by settings.interfaceStyle.collectAsState()
    val interfaceColors = interfacePalette(interfaceStyle, MaterialTheme.colorScheme)
    val controlAccent = interfaceColors.accent
    val controlOnAccent = when (interfaceStyle) {
        app.opentv.core.AppSettings.InterfaceStyle.CLASSIC_EPG,
        app.opentv.core.AppSettings.InterfaceStyle.RETRO_EPG,
        -> interfaceColors.onSelected
        else -> Color.White
    }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    val subtitlesDefault by settings.subtitlesEnabled.collectAsState()
    val translateProvidedSubtitles by settings.autoPortugueseSubtitles.collectAsState()
    val subtitleTranslationEngine = remember(translateProvidedSubtitles) {
        if (translateProvidedSubtitles) ProvidedSubtitleTranslationEngine() else null
    }
    val subtitleTranslationStateFlow = remember(subtitleTranslationEngine) {
        subtitleTranslationEngine?.state ?: MutableStateFlow(ProvidedSubtitleTranslationState())
    }
    val subtitleTranslationState by subtitleTranslationStateFlow.collectAsState()
    val liveAudioTap = remember { LiveAudioTap() }
    val liveCaptionEngine = remember(liveAudioTap) {
        LiveCaptionEngine(context, graph.streamingHttpClient, liveAudioTap)
    }
    val liveCaptionState by liveCaptionEngine.state.collectAsState()
    val controller = remember(liveAudioTap) {
        PlayerController(
            context, scope, graph.streamingHttpClient,
            subtitlesEnabled = settings.subtitlesEnabled.value,
            // Opt-in shallow DVR so the transport's pause/rewind actually holds on a live stream.
            dvr = settings.livePauseEnabled.value,
            liveAudioTap = liveAudioTap,
        )
    }
    val connectivityObserver = remember(context) { NetworkConnectivityObserver(context) }
    LaunchedEffect(connectivityObserver, controller) {
        connectivityObserver.observe().collect(controller::onNetworkAvailabilityChanged)
    }
    val state by controller.state.collectAsState()
    val tracks by controller.tracks.collectAsState()
    val detectedAudioLanguage = remember(tracks) { selectedAudioTrackSpeechLanguage(tracks) }
    val sourceSubtitleCueTexts by controller.subtitleCueTexts.collectAsState()
    LaunchedEffect(subtitleTranslationEngine, sourceSubtitleCueTexts) {
        subtitleTranslationEngine?.submitCues(sourceSubtitleCueTexts)
    }
    LaunchedEffect(detectedAudioLanguage, liveCaptionState.automaticLanguageSelection, liveCaptionState.language) {
        if (liveCaptionState.isActive && liveCaptionState.automaticLanguageSelection &&
            detectedAudioLanguage != null && detectedAudioLanguage != liveCaptionState.language
        ) {
            liveCaptionEngine.startAutomatically(detectedAudioLanguage)
        }
    }
    // What's recording right now, so the Record button can show as armed for this channel.
    val activeRecordings by graph.recordingRepository.observeActive().collectAsState(initial = emptyList())

    // Hold the screen awake while the player is on screen. A view-level keepScreenOn flag isn't
    // reliable on every TV box, so we set the window flag on the Activity directly — that's what
    // actually stops the system screensaver from firing mid-programme. keepScreenOn stays on too,
    // as a belt-and-braces backstop.
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view.keepScreenOn = true
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            view.keepScreenOn = false
        }
    }
    DisposableEffect(controller, liveCaptionEngine) {
        onDispose {
            liveCaptionEngine.close()
            controller.release()
        }
    }
    DisposableEffect(subtitleTranslationEngine) { onDispose { subtitleTranslationEngine?.close() } }
    DisposableEffect(scope) { onDispose { scope.cancel() } }

    var variants by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var currentId by remember { mutableStateOf<Long?>(null) }
    var currentChannel by remember { mutableStateOf<Channel?>(null) }
    var pendingParentalChannel by remember { mutableStateOf<Channel?>(null) }
    var nowProgramme by remember { mutableStateOf<Programme?>(null) }
    var nextProgramme by remember { mutableStateOf<Programme?>(null) }
    var infoClockMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var tuneJob by remember { mutableStateOf<Job?>(null) }
    var selectionGeneration by remember { mutableStateOf(0L) }
    var pendingChannelId by remember { mutableStateOf<Long?>(null) }
    // The channel we were on before this one — powers the "Last channel" recall in the list.
    var previousId by remember { mutableStateOf<Long?>(null) }
    // Digits typed on the remote accumulate here, then jump to that channel number after a beat.
    var numberEntry by remember { mutableStateOf("") }
    var paused by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(settings.playerResizeMode.value) }

    LaunchedEffect(state, pendingChannelId, currentChannel?.id) {
        val channelIdToSave = pendingChannelId ?: return@LaunchedEffect
        if (state is PlayerController.State.Playing && currentChannel?.id == channelIdToSave) {
            settings.lastChannelId = channelIdToSave
            pendingChannelId = null
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf(Panel.NONE) }
    var channelListVisible by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    // Offered once per session the first time the user records here while OpenTV isn't exempt from
    // battery optimisation, so the capture survives the screen sleeping. Never blocks recording.
    var showBackgroundPrompt by remember { mutableStateOf(false) }

    // Picture-in-picture is entered explicitly from the player controls; [inPip] hides chrome there.
    // Pressing Home from full-screen playback requests a pause through MainActivity.
    val inPip by app.opentv.core.PipState.inPip.collectAsState()
    val pipSupported = remember {
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE,
            )
    }
    DisposableEffect(Unit) {
        app.opentv.core.PipState.eligible = true
        onDispose {
            app.opentv.core.PipState.eligible = false
            app.opentv.core.PipState.isPlaying = false
        }
    }
    DisposableEffect(controller) {
        app.opentv.core.PipState.setPauseOnLeaveHandler {
            paused = true
            controller.player.playWhenReady = false
        }
        onDispose { app.opentv.core.PipState.setPauseOnLeaveHandler(null) }
    }
    LaunchedEffect(paused) { app.opentv.core.PipState.isPlaying = !paused }
    LaunchedEffect(inPip) {
        if (inPip) liveCaptionEngine.stop()
    }
    val barFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }

    // Consume the guide's one-use handoff. Search, resume and notification launches have no
    // browsing queue, so fall back to the database's stable source/sortIndex order.
    val queueStartId = channelId ?: settings.lastChannelId
    var queue by remember(queueStartId) {
        mutableStateOf(if (queueStartId != 0L) PlaybackQueue.consumeFor(queueStartId) else emptyList())
    }
    LaunchedEffect(queueStartId) {
        if (queue.isEmpty() && queueStartId != 0L) {
            queue = graph.catalogRepository.observeChannels().first().map { channel ->
                PlaybackQueue.Item(channel.id, channel.shownName, channel.logoUrl, channel.number)
            }
        }
    }
    val zappingCarouselState = rememberLazyListState()

    LaunchedEffect(Unit) {
        while (true) {
            infoClockMillis = System.currentTimeMillis()
            delay(30_000)
        }
    }
    LaunchedEffect(currentChannel?.id, variants) {
        val epgChannelIds = (
            variants.flatMap { it.epgCandidates } + currentChannel?.epgCandidates.orEmpty()
        ).distinct()
        nowProgramme = null
        nextProgramme = null
        if (epgChannelIds.isNotEmpty()) {
            while (true) {
                val now = System.currentTimeMillis()
                var programmes = emptyList<Programme>()
                for (epgChannelId in epgChannelIds) {
                    programmes = try {
                        graph.epgRepository.upcoming(epgChannelId, now, limit = 8)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (programmes.isNotEmpty()) break
                }
                val current = programmes.firstOrNull { it.isLiveAt(now) }
                nowProgramme = current
                nextProgramme = programmes.firstOrNull {
                    it.startUtcMillis >= (current?.endUtcMillis ?: now)
                }
                delay(60_000)
            }
        }
    }

    LaunchedEffect(currentId, interfaceStyle, queue.size) {
        if (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_ZAPPING) {
            val index = queue.indexOfFirst { it.id == currentId }
            if (index >= 0) runCatching { zappingCarouselState.animateScrollToItem(index) }
        }
    }

    fun reveal() {
        controlsVisible = true
        interaction++
    }

    fun tuneTo(channel: Channel) {
        val generation = selectionGeneration + 1L
        selectionGeneration = generation
        pendingChannelId = channel.id
        liveCaptionEngine.stop()
        tuneJob?.cancel()
        tuneJob = scope.launch {
            try {
                val hiddenCategoryIds = ParentalAuthorization.hiddenCategoryIds(
                    graph.catalogRepository.liveCategories(),
                    settings.hiddenCategories.value,
                )
                val allowed = ParentalAuthorization.mayStartPlayback(
                    channel = channel,
                    hiddenCategoryIds = hiddenCategoryIds,
                    pinIsSet = settings.pinIsSet.value,
                    hiddenUnlocked = settings.hiddenUnlocked.value,
                )
                if (generation != selectionGeneration) return@launch
                if (!allowed && !settings.pinIsSet.value) {
                    // With no configured PIN, the existing parental screen treats the unlock as a
                    // normal session preference rather than an authentication event.
                    settings.setHiddenUnlocked(true)
                } else if (!allowed) {
                    // No route, reminder, resume request or numeric entry may start a protected stream
                    // before the same parental authorization used by the guide has been satisfied.
                    controller.stop()
                    pendingChannelId = null
                    pendingParentalChannel = channel
                    return@launch
                }

                currentId = channel.id
                currentChannel = channel
                paused = false
                // Stop the previous feed before any DNS/provider/stream resolver wait. A stale
                // resolver is cancelled by tuneJob and cannot overwrite a newer channel choice.
                controller.beginExternalResolution(channel.shownName) { tuneTo(channel) }
                val source = graph.sourceRepository.byId(channel.sourceId)
                val youtubeLiveUrl = YouTubeChannelUrl.asLiveUrlOrNull(channel.streamUrl)
                val request = if (youtubeLiveUrl != null) {
                    val resolved = graph.streamlinkResolver.resolveBest(youtubeLiveUrl)
                    PlayerController.Request(
                        url = resolved.url,
                        title = channel.shownName,
                        userAgent = resolved.userAgent,
                        isLive = true,
                    )
                } else {
                    // Xtream/M3U carry ready media URLs; a Stalker URL is minted at tune time.
                    val url = graph.catalogRepository.resolvePlaybackUrl(channel, source)
                    PlayerController.Request(
                        url = url,
                        title = channel.shownName,
                        userAgent = source?.userAgent ?: "OpenTV/0.1 (Android)",
                        isLive = true,
                        allowCleartextM3uStream = source?.kind == SourceKind.M3U,
                    )
                }
                if (generation == selectionGeneration) controller.play(request, debounce = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation != selectionGeneration) return@launch
                val youtube = YouTubeChannelUrl.asLiveUrlOrNull(channel.streamUrl) != null
                val message = when {
                    youtube -> context.getString(R.string.player_youtube_unavailable)
                    error is IOException -> context.getString(R.string.player_error_no_signal)
                    else -> context.getString(R.string.player_error_generic)
                }
                controller.failExternalResolution(
                    title = channel.shownName,
                    message = message,
                    networkFailure = error is IOException,
                )
            }
        }
    }

    fun playChannelId(id: Long) {
        // Use the last queued selection as the base, so holding channel-up advances through every
        // press even while the previous provider URL is still resolving.
        val fromId = pendingChannelId ?: currentId
        if (fromId != null && fromId != id) previousId = fromId
        val generation = selectionGeneration + 1L
        selectionGeneration = generation
        pendingChannelId = id
        tuneJob?.cancel()
        scope.launch {
            val channel = graph.catalogRepository.channel(id) ?: return@launch
            if (generation != selectionGeneration) return@launch
            val loadedVariants = graph.catalogRepository.variants(channel)
            if (generation != selectionGeneration) return@launch
            variants = loadedVariants
            tuneTo(variants.firstOrNull { it.id == channel.id } ?: channel)
        }
    }

    fun zapBy(delta: Int) {
        if (queue.isEmpty()) return
        val baseId = pendingChannelId ?: currentId
        val cur = queue.indexOfFirst { it.id == baseId }.let { if (it < 0) 0 else it }
        val next = (cur + delta).coerceIn(0, queue.size - 1)
        if (next != cur) playChannelId(queue[next].id)
    }

    fun toggleRecord() {
        val active = activeRecordings.firstOrNull { it.channelId == currentId }
        if (active != null) {
            runCatching { graph.recordingEngine.stop(active.id) }
                .onFailure { Log.e("OpenTV", "Could not stop recording (${it.javaClass.simpleName})") }
        } else {
            val channel = variants.firstOrNull { it.id == currentId } ?: return
            fun startRecording() {
                scope.launch {
                    try {
                        graph.recordingEngine.startChannel(channel)
                        if (RecordingBackgroundPrompt.shouldShow(context)) {
                            RecordingBackgroundPrompt.markShown()
                            showBackgroundPrompt = true
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.e("OpenTV", "Could not start recording (${error.javaClass.simpleName})")
                        Toast.makeText(
                            context,
                            context.getString(R.string.rec_error_nothing),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
            notificationPermissionGate.requireNotifications(
                context = context,
                purpose = NotificationPermissionPurpose.RECORDING,
                onAvailable = { startRecording() },
                onUnavailable = {
                    startRecording()
                    Toast.makeText(
                        context,
                        R.string.notification_access_recording_warning,
                        Toast.LENGTH_LONG,
                    ).show()
                },
            )
        }
        interaction++
    }

    LaunchedEffect(channelId) {
        val id = channelId ?: if (settings.resumeLastChannel.value) settings.lastChannelId else 0L
        if (id == 0L) return@LaunchedEffect
        val requested = graph.catalogRepository.channel(id)
        val channel = requested ?: queue.firstOrNull { it.id != id }
            ?.let { graph.catalogRepository.channel(it.id) }
            ?: graph.catalogRepository.observeChannels(null).first().firstOrNull()
        if (channel == null) {
            pendingChannelId = null
            return@LaunchedEffect
        }
        if (requested == null) {
            Toast.makeText(context, R.string.player_saved_channel_missing, Toast.LENGTH_LONG).show()
        }
        variants = graph.catalogRepository.variants(channel)
        tuneTo(variants.firstOrNull { it.id == channel.id } ?: channel)
    }

    // Sleep timer: when the armed deadline passes, stop and leave the player. Re-arming from
    // settings restarts this effect with the new deadline.
    val sleepDeadline by SleepTimer.deadline.collectAsState()
    LaunchedEffect(sleepDeadline) {
        val d = sleepDeadline ?: return@LaunchedEffect
        val wait = d - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        SleepTimer.clear()
        controller.stop()
        onBack()
    }

    // Apply the saved captions default once the stream's tracks arrive. Only auto-selects when
    // nothing is chosen yet, so it never overrides a track the user picked by hand.
    LaunchedEffect(tracks) {
        val hasText = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }
        val textChosen = tracks.groups.any { g ->
            g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { g.isTrackSelected(it) }
        }
        if (subtitlesDefault && hasText && !textChosen) controller.setSubtitlesEnabled(true)
    }

    // Auto-hide the bar after a few seconds — but never while paused or with a picker open.
    LaunchedEffect(controlsVisible, interaction, state, paused, panel) {
        if (controlsVisible && !paused && panel == Panel.NONE &&
            state is PlayerController.State.Playing
        ) {
            delay(CONTROLS_TIMEOUT_MILLIS)
            controlsVisible = false
        }
    }

    // Focus: a picker's first row when one is open, otherwise the bar, otherwise the full-screen
    // catcher (so the next remote press brings the bar back).
    LaunchedEffect(controlsVisible, panel) {
        if (controlsVisible) {
            delay(40)
            runCatching { if (panel != Panel.NONE) panelFocus.requestFocus() else barFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    // Back steps back out one layer at a time — channel list, then picker, then the control bar —
    // and only leaves the player once nothing is on screen. From immersive it's a single press out,
    // so it never traps you, but it also no longer throws you all the way to the guide just because
    // you wanted to dismiss the bar.
    BackHandler {
        when {
            channelListVisible -> channelListVisible = false
            panel != Panel.NONE -> panel = Panel.NONE
            controlsVisible -> controlsVisible = false
            else -> {
                controller.stop()
                onBack()
            }
        }
    }

    // Number entry: once digits stop coming, jump to that channel number in the browsing list.
    LaunchedEffect(numberEntry) {
        if (numberEntry.isEmpty()) return@LaunchedEffect
        delay(NUMBER_ENTRY_TIMEOUT_MILLIS)
        val num = numberEntry.toIntOrNull()
        numberEntry = ""
        val target = num?.let { n -> queue.firstOrNull { it.number == n } }
        if (target != null) playChannelId(target.id)
    }

    // Focus the channel list when it opens; hand focus back to the video catcher when it closes.
    LaunchedEffect(channelListVisible) {
        if (channelListVisible) {
            delay(40)
            runCatching { listFocus.requestFocus() }
        } else if (!controlsVisible) {
            runCatching { rootFocus.requestFocus() }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val digit = keyToDigit(event.key)
                when {
                    // Never swallow Back/Escape — they must reach the back handler.
                    event.key == Key.Back || event.key == Key.Escape -> false
                    // Typing a channel number jumps to it, TiviMate-style.
                    digit != null -> {
                        numberEntry = (numberEntry + digit).take(4)
                        reveal(); interaction++; true
                    }
                    // A picker or the channel list owns the whole d-pad while it's up.
                    channelListVisible || panel != Panel.NONE -> {
                        interaction++
                        false
                    }
                    // With the top Info layout, vertical navigation crosses between the top tabs
                    // and lower player controls instead of zapping while the controls are visible.
                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown) && controlsVisible &&
                        (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_INFO_TOP || isCompactViewport) -> {
                        interaction++
                        false
                    }
                    // Channel up/down works whether or not the bar is showing — this remote has no
                    // CH+/CH- keys, so up/down IS the channel changer. Each zap flashes the bar as a
                    // channel banner, then it auto-hides.
                    (event.key == Key.DirectionUp || event.key == Key.ChannelUp) &&
                        !(controlsVisible && interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_ZAPPING) -> {
                        zapBy(-1); reveal(); true
                    }
                    (event.key == Key.DirectionDown || event.key == Key.ChannelDown) &&
                        !(controlsVisible && interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_ZAPPING) -> {
                        zapBy(1); reveal(); true
                    }
                    // With the bar up, left/right drive its buttons; let them through.
                    controlsVisible -> {
                        interaction++
                        false
                    }
                    // Immersive: left opens the channel list, right the quality picker.
                    event.key == Key.DirectionLeft -> {
                        if (queue.isNotEmpty()) {
                            if (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_ZAPPING) reveal()
                            else channelListVisible = true
                        }
                        true
                    }
                    event.key == Key.DirectionRight -> {
                        if (variants.size > 1) { reveal(); panel = Panel.QUALITY }; true
                    }
                    else -> { reveal(); true }
                }
            }
            .focusRequester(rootFocus)
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures { if (controlsVisible) controlsVisible = false else reveal() }
            },
    ) {
        val hideOriginalSubtitles = !inPip && (
            (liveCaptionState.isActive && liveCaptionState.caption.isNotBlank()) ||
                (liveCaptionState.phase == LiveCaptionPhase.OFF &&
                    translateProvidedSubtitles && subtitleTranslationState.caption.isNotBlank())
            )
        // Snapshot the primitive during composition so AndroidView receives an updated callback
        // when the user changes the mode and the options panel closes.
        val viewResizeMode = resizeMode
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = controller.player
                    useController = false
                    resizeMode = viewResizeMode
                    subtitleView?.setUserDefaultStyle()
                    subtitleView?.setUserDefaultTextSize()
                    subtitleView?.visibility = if (hideOriginalSubtitles) View.INVISIBLE else View.VISIBLE
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = {
                it.resizeMode = viewResizeMode
                it.subtitleView?.visibility = if (hideOriginalSubtitles) View.INVISIBLE else View.VISIBLE
            },
        )

        val topInfoChannel = currentChannel
        if (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_INFO_TOP &&
            !inPip && topInfoChannel != null
        ) {
            PlayerTopInfoOverlay(
                modifier = Modifier.align(Alignment.TopCenter),
                channel = topInfoChannel,
                current = nowProgramme,
                next = nextProgramme,
                clockMillis = infoClockMillis,
                videoWidth = controller.player.videoSize.width,
                videoHeight = controller.player.videoSize.height,
                onOpenChannels = { channelListVisible = true; reveal() },
                onOpenSubtitles = { panel = Panel.SUBTITLES; reveal() },
                onOpenAudio = { panel = Panel.AUDIO; reveal() },
            )
        }

        if (liveCaptionState.phase != LiveCaptionPhase.OFF && !inPip) {
            val liveCaptionText = liveCaptionState.caption.ifBlank {
                liveCaptionStatusText(liveCaptionState)
            }
            if (liveCaptionText.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = 28.dp,
                            end = 28.dp,
                            bottom = when {
                                controlsVisible && interfaceStyle in setOf(
                                    app.opentv.core.AppSettings.InterfaceStyle.LINEAR_AUTOHIDE,
                                    app.opentv.core.AppSettings.InterfaceStyle.BOTTOM_INFO_DRAWER,
                                ) -> 330.dp
                                controlsVisible -> 182.dp
                                else -> 56.dp
                            },
                        )
                        .widthIn(max = 1_080.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Text(
                        liveCaptionText,
                        color = Color.White,
                        style = if (liveCaptionState.caption.isNotBlank()) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (subtitleTranslationEngine != null && !inPip &&
            (!liveCaptionState.isActive || liveCaptionState.caption.isBlank())
        ) {
            val subtitleStatus = when (subtitleTranslationState.phase) {
                ProvidedSubtitleTranslationPhase.WAITING_FOR_SOURCE_SUBTITLES ->
                    stringResource(R.string.player_ai_subtitles_waiting)
                ProvidedSubtitleTranslationPhase.TRANSLATING ->
                    stringResource(R.string.player_ai_subtitles_processing)
                ProvidedSubtitleTranslationPhase.DOWNLOADING_TRANSLATION_MODEL ->
                    stringResource(R.string.player_ai_subtitles_translating)
                ProvidedSubtitleTranslationPhase.ERROR ->
                    stringResource(R.string.player_ai_subtitles_error)
                ProvidedSubtitleTranslationPhase.READY -> ""
            }
            val displayedCaption = subtitleTranslationState.caption.ifBlank { subtitleStatus }
            if (displayedCaption.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = 28.dp,
                            end = 28.dp,
                            bottom = when {
                                controlsVisible && interfaceStyle in setOf(
                                    app.opentv.core.AppSettings.InterfaceStyle.LINEAR_AUTOHIDE,
                                    app.opentv.core.AppSettings.InterfaceStyle.BOTTOM_INFO_DRAWER,
                                ) -> 330.dp
                                controlsVisible -> 182.dp
                                else -> 56.dp
                            },
                        )
                        .widthIn(max = 1_080.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Text(
                        displayedCaption,
                        color = Color.White,
                        style = if (subtitleTranslationState.caption.isNotBlank()) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // The channel number as you type it, top-right, until it resolves.
        if (numberEntry.isNotEmpty() && !inPip) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(32.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(horizontal = 28.dp, vertical = 16.dp),
            ) {
                Text(numberEntry, color = Color.White, style = MaterialTheme.typography.displaySmall)
            }
        }

        val lowerInfoStyle = interfaceStyle in setOf(
            app.opentv.core.AppSettings.InterfaceStyle.LINEAR_AUTOHIDE,
            app.opentv.core.AppSettings.InterfaceStyle.BOTTOM_INFO_DRAWER,
        )
        val lowerInfoChannel = currentChannel
        if (controlsVisible && lowerInfoStyle && lowerInfoChannel != null && !inPip) {
            val sourceHost = runCatching { URI(lowerInfoChannel.streamUrl).host }.getOrNull()
            PlayerBottomInfoOverlay(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 28.dp)
                    .padding(bottom = 220.dp),
                channel = lowerInfoChannel,
                current = nowProgramme,
                next = nextProgramme,
                clockMillis = infoClockMillis,
                videoWidth = controller.player.videoSize.width,
                videoHeight = controller.player.videoSize.height,
                sourceHost = sourceHost,
                accent = controlAccent,
                showProgress = interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.BOTTOM_INFO_DRAWER,
            )
        }

        when (val current = state) {
            is PlayerController.State.Buffering -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(current.title, color = Color.White)
                    }
                }
            }

            is PlayerController.State.Error -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(48.dp),
                    ) {
                        Text(current.title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            current.message,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = {
                            val channel = currentChannel
                            if (channel != null) tuneTo(channel) else controller.retry()
                        }) { Text(stringResource(R.string.common_try_again)) }
                    }
                }
            }

            else -> Unit
        }

        val channelTitle = when (val s = state) {
            is PlayerController.State.Buffering -> s.title
            is PlayerController.State.Playing -> s.title
            is PlayerController.State.Error -> s.title
            else -> ""
        }

        AnimatedVisibility(
            visible = controlsVisible && !inPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                    // Keep the controls clear of the phone/tablet system nav bar (and the side nav
                    // bar / display cutout in landscape). Zero on a TV, so the 10-foot layout is
                    // unchanged; the gradient above stays full-bleed to the screen edge.
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                    .padding(horizontal = 28.dp, vertical = 20.dp),
            ) {
                // The open picker sits above the transport row.
                if (panel != Panel.NONE) {
                    OptionPanel(
                        panel = panel,
                        controller = controller,
                        settings = settings,
                        liveCaptionEngine = liveCaptionEngine,
                        liveCaptionState = liveCaptionState,
                        detectedAudioLanguage = detectedAudioLanguage,
                        tracks = tracks,
                        variants = variants,
                        currentId = currentId,
                        resizeMode = resizeMode,
                        onResize = { resizeMode = it; settings.setPlayerResizeMode(it) },
                        onTune = { tuneTo(it) },
                        firstFocus = panelFocus,
                        onDone = { panel = Panel.NONE; interaction++ },
                    )
                    Spacer(Modifier.height(16.dp))
                }

                if (channelTitle.isNotEmpty()) {
                    Text(
                        channelTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(12.dp))
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (queue.isNotEmpty()) {
                        BarChip(
                            icon = Icons.Filled.List,
                            label = stringResource(R.string.common_channels),
                            selected = channelListVisible,
                            accentColor = controlAccent,
                            onAccentColor = controlOnAccent,
                        ) {
                            panel = Panel.NONE
                            channelListVisible = true
                            reveal()
                        }
                    }
                    if (controller.isSeekable) {
                        BarChip(
                            icon = Icons.Filled.FastRewind,
                            label = stringResource(R.string.player_rewind),
                            selected = false,
                            accentColor = controlAccent,
                            onAccentColor = controlOnAccent,
                        ) {
                            controller.seekBackward(); interaction++
                        }
                    }
                    BarChip(
                        icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        label = if (paused) stringResource(R.string.common_play) else stringResource(R.string.player_pause),
                        selected = false,
                        focusRequester = barFocus,
                        accentColor = controlAccent,
                        onAccentColor = controlOnAccent,
                    ) {
                        paused = !paused
                        controller.player.playWhenReady = !paused
                        interaction++
                    }
                    if (controller.isSeekable) {
                        BarChip(
                            icon = Icons.Filled.FastForward,
                            label = stringResource(R.string.player_forward),
                            selected = false,
                            accentColor = controlAccent,
                            onAccentColor = controlOnAccent,
                        ) {
                            controller.seekForward(); interaction++
                        }
                    }
                    BarChip(
                        icon = Icons.Filled.Subtitles,
                        label = stringResource(R.string.player_subtitles),
                        selected = panel == Panel.SUBTITLES,
                        accentColor = controlAccent,
                        onAccentColor = controlOnAccent,
                    ) {
                        panel = if (panel == Panel.SUBTITLES) Panel.NONE else Panel.SUBTITLES; interaction++
                    }
                    BarChip(
                        icon = Icons.Filled.Translate,
                        label = stringResource(R.string.player_live_captions),
                        selected = panel == Panel.LIVE_CAPTIONS || liveCaptionState.isActive,
                        accentColor = controlAccent,
                        onAccentColor = controlOnAccent,
                    ) {
                        panel = if (panel == Panel.LIVE_CAPTIONS) Panel.NONE else Panel.LIVE_CAPTIONS
                        interaction++
                    }
                    BarChip(
                        icon = Icons.Filled.Audiotrack,
                        label = stringResource(R.string.player_audio),
                        selected = panel == Panel.AUDIO,
                        accentColor = controlAccent,
                        onAccentColor = controlOnAccent,
                    ) {
                        panel = if (panel == Panel.AUDIO) Panel.NONE else Panel.AUDIO; interaction++
                    }
                    if (variants.size > 1) {
                        BarChip(
                            icon = Icons.Filled.HighQuality,
                            label = stringResource(R.string.player_quality),
                            selected = panel == Panel.QUALITY,
                            accentColor = controlAccent,
                            onAccentColor = controlOnAccent,
                        ) {
                            panel = if (panel == Panel.QUALITY) Panel.NONE else Panel.QUALITY; interaction++
                        }
                    }
                    BarChip(
                        icon = Icons.Filled.AspectRatio,
                        label = stringResource(R.string.player_aspect),
                        selected = panel == Panel.ASPECT,
                        accentColor = controlAccent,
                        onAccentColor = controlOnAccent,
                    ) {
                        panel = if (panel == Panel.ASPECT) Panel.NONE else Panel.ASPECT; interaction++
                    }
                    val recordingThis = activeRecordings.any { it.channelId == currentId }
                    BarChip(
                        icon = Icons.Filled.FiberManualRecord,
                        label = if (recordingThis) stringResource(R.string.common_stop) else stringResource(R.string.player_record),
                        selected = recordingThis,
                        iconTint = Color(0xFFE53935),
                        accentColor = controlAccent,
                        onAccentColor = controlOnAccent,
                    ) { toggleRecord() }
                    if (pipSupported) {
                        BarChip(
                            icon = Icons.Filled.PictureInPictureAlt,
                            label = stringResource(R.string.player_pop_out),
                            selected = false,
                            accentColor = controlAccent,
                            onAccentColor = controlOnAccent,
                        ) {
                            (context.findActivity() as? app.opentv.MainActivity)?.enterPipNow()
                            interaction++
                        }
                    }
                }
                if (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.PLAYER_ZAPPING && queue.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(queue, key = { it.id }) { item ->
                            ZappingChannelCard(
                                item = item,
                                selected = item.id == currentId,
                                accent = controlAccent,
                                onAccent = controlOnAccent,
                            ) {
                                playChannelId(item.id)
                                reveal()
                            }
                        }
                    }
                }
            }
        }

        // Shared channel picker, opened by the touch control or by d-pad Left.
        AnimatedVisibility(
            visible = channelListVisible && !inPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            val currentIndex = queue.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
            val listState = rememberLazyListState()
            LaunchedEffect(Unit) { runCatching { listState.scrollToItem(currentIndex) } }
            Column(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.9f)
                    .widthIn(
                        max = if (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.BOTTOM_INFO_DRAWER) 480.dp
                        else 380.dp,
                    )
                    .background(
                        Color.Black.copy(
                            alpha = if (interfaceStyle == app.opentv.core.AppSettings.InterfaceStyle.BOTTOM_INFO_DRAWER) 0.9f else 0.72f,
                        ),
                    )
                    .padding(vertical = 16.dp),
            ) {
                Text(
                    stringResource(R.string.common_channels),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
                // A quick "jump back to the channel you just left" pin, TiviMate-style.
                val lastItem = previousId?.let { pid -> queue.firstOrNull { it.id == pid } }
                if (lastItem != null && lastItem.id != currentId) {
                    ChannelListRow(
                        item = lastItem,
                        playing = false,
                        focusRequester = null,
                        leadingLabel = stringResource(R.string.player_last),
                        onClick = {
                            playChannelId(lastItem.id)
                            channelListVisible = false
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                }
                LazyColumn(state = listState) {
                    itemsIndexed(queue, key = { _, item -> item.id }) { index, item ->
                        ChannelListRow(
                            item = item,
                            playing = item.id == currentId,
                            focusRequester = if (index == currentIndex) listFocus else null,
                            onClick = {
                                playChannelId(item.id)
                                channelListVisible = false
                            },
                        )
                    }
                }
            }
        }
    }

    pendingParentalChannel?.let { requested ->
        ParentalPinGate(
            onCancel = {
                pendingParentalChannel = null
                onBack()
            },
            onSubmit = { entered ->
                settings.verifyPin(entered).also { valid ->
                    if (valid) {
                        settings.setHiddenUnlocked(true)
                        pendingParentalChannel = null
                        tuneTo(requested)
                    }
                }
            },
        )
    }

    if (showBackgroundPrompt) {
        RecordingBackgroundDialog(
            onAllow = {
                showBackgroundPrompt = false
                if (!context.requestIgnoreBatteryOptimizations()) {
                    Toast.makeText(context, R.string.recset_background_open_failed, Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { showBackgroundPrompt = false },
        )
    }
}

@Composable
private fun ChannelListRow(
    item: PlaybackQueue.Item,
    playing: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    leadingLabel: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val selectedDescription = stringResource(R.string.common_selected)
    val bg = when {
        focused -> MaterialTheme.colorScheme.primary
        playing -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        else -> Color.Transparent
    }
    val fg = if (focused) MaterialTheme.colorScheme.onPrimary else Color.White
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(FullTvChrome.controlShape)
            .background(bg)
            .fullTvFocusRing(focused, Color.White, FullTvChrome.controlShape)
            .semantics(mergeDescendants = true) {
                if (playing) stateDescription = selectedDescription
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A "Last" tag, or the channel number if the provider gives one — a fixed-width slot so
        // the logos and names line up down the list.
        Text(
            leadingLabel ?: item.number?.toString().orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = fg.copy(alpha = 0.7f),
            maxLines = 1,
            modifier = Modifier.width(40.dp),
        )
        AsyncImage(
            model = item.logoUrl,
            contentDescription = null,
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Text(item.name, style = MaterialTheme.typography.titleMedium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private enum class Panel { NONE, SUBTITLES, LIVE_CAPTIONS, AUDIO, QUALITY, ASPECT }

@OptIn(UnstableApi::class)
@Composable
private fun OptionPanel(
    panel: Panel,
    controller: PlayerController,
    settings: app.opentv.core.AppSettings,
    liveCaptionEngine: LiveCaptionEngine,
    liveCaptionState: LiveCaptionState,
    detectedAudioLanguage: SpeechLanguage?,
    tracks: Tracks,
    variants: List<Channel>,
    currentId: Long?,
    resizeMode: Int,
    onResize: (Int) -> Unit,
    onTune: (Channel) -> Unit,
    firstFocus: FocusRequester,
    onDone: () -> Unit,
) {
    val offLabel = stringResource(R.string.player_subtitles_off)
    val liveCaptionOffLabel = stringResource(R.string.player_live_captions_off)
    val liveCaptionAutoLabel = stringResource(R.string.player_live_captions_auto)
    val standardLabel = stringResource(R.string.player_quality_standard)
    val fitLabel = stringResource(R.string.player_aspect_fit)
    val fillLabel = stringResource(R.string.player_aspect_fill)
    val stretchLabel = stringResource(R.string.player_aspect_stretch)
    val options: List<Option> = when (panel) {
        Panel.SUBTITLES -> buildSubtitleOptions(controller, settings, tracks, offLabel, onDone)
        Panel.LIVE_CAPTIONS -> buildLiveCaptionOptions(
            liveCaptionEngine,
            liveCaptionState,
            liveCaptionOffLabel,
            liveCaptionAutoLabel,
            detectedAudioLanguage,
            onDone,
        )
        Panel.AUDIO -> buildAudioOptions(controller, tracks, onDone)
        Panel.QUALITY -> variants.map { v ->
            Option(v.qualityLabel.ifEmpty { standardLabel }, v.id == currentId) { onTune(v); onDone() }
        }
        Panel.ASPECT -> listOf(
            Option(fitLabel, resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                onResize(AspectRatioFrameLayout.RESIZE_MODE_FIT); onDone()
            },
            Option(fillLabel, resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
                onResize(AspectRatioFrameLayout.RESIZE_MODE_ZOOM); onDone()
            },
            Option(stretchLabel, resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL) {
                onResize(AspectRatioFrameLayout.RESIZE_MODE_FILL); onDone()
            },
        )
        Panel.NONE -> emptyList()
    }

    val title = when (panel) {
        Panel.SUBTITLES -> stringResource(R.string.player_subtitles)
        Panel.LIVE_CAPTIONS -> stringResource(R.string.player_live_captions_title)
        Panel.AUDIO -> stringResource(R.string.player_audio)
        Panel.QUALITY -> stringResource(R.string.player_quality)
        Panel.ASPECT -> stringResource(R.string.player_aspect_ratio_title)
        Panel.NONE -> ""
    }

    FullTvCard(
        modifier = Modifier.widthIn(max = 460.dp),
        containerColor = Color.Black.copy(alpha = 0.94f),
        shape = FullTvChrome.cardShape,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.7f))
        if (panel == Panel.LIVE_CAPTIONS) {
            Text(
                liveCaptionStatusText(liveCaptionState),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
            Text(
                stringResource(R.string.player_live_captions_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (options.isEmpty()) {
                Text(stringResource(R.string.player_none_available), color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(8.dp))
            }
            options.forEachIndexed { index, option ->
                OptionRow(
                    label = option.label,
                    selected = option.selected,
                    onClick = option.onClick,
                    focusRequester = if (index == 0) firstFocus else null,
                )
            }
        }
        }
    }
}

private data class Option(val label: String, val selected: Boolean, val onClick: () -> Unit)

private fun buildLiveCaptionOptions(
    engine: LiveCaptionEngine,
    state: LiveCaptionState,
    offLabel: String,
    autoLabel: String,
    detectedAudioLanguage: SpeechLanguage?,
    onDone: () -> Unit,
): List<Option> = buildList {
    add(Option(offLabel, !state.isActive) {
        engine.stop()
        onDone()
    })
    add(Option(autoLabel, state.isActive && state.automaticLanguageSelection) {
        engine.startAutomatically(detectedAudioLanguage)
        onDone()
    })
    SpeechLanguage.entries.forEach { language ->
        add(Option(
            language.displayName,
            state.isActive && !state.automaticLanguageSelection && state.language == language,
        ) {
            engine.start(language)
            onDone()
        })
    }
}

@Composable
private fun liveCaptionStatusText(state: LiveCaptionState): String {
    val status = when (state.phase) {
        LiveCaptionPhase.OFF -> stringResource(R.string.player_live_captions_inactive)
        LiveCaptionPhase.PREPARING_SPEECH_MODEL ->
            stringResource(R.string.player_live_captions_preparing_speech)
        LiveCaptionPhase.DOWNLOADING_SPEECH_MODEL -> state.progressPercent?.let { progress ->
            stringResource(R.string.player_live_captions_downloading_speech_progress, progress)
        } ?: stringResource(R.string.player_live_captions_downloading_speech)
        LiveCaptionPhase.LOADING_SPEECH_MODEL ->
            stringResource(R.string.player_live_captions_loading_speech)
        LiveCaptionPhase.DOWNLOADING_TRANSLATION_MODEL ->
            stringResource(R.string.player_live_captions_downloading_translation)
        LiveCaptionPhase.WAITING_FOR_AUDIO ->
            stringResource(R.string.player_live_captions_waiting_audio)
        LiveCaptionPhase.LISTENING -> when (state.error) {
            LiveCaptionError.TRANSLATION_MODEL ->
                stringResource(R.string.player_live_captions_translation_fallback)
            else -> stringResource(R.string.player_live_captions_listening)
        }
        LiveCaptionPhase.TRANSCRIBING ->
            stringResource(R.string.player_live_captions_transcribing)
        LiveCaptionPhase.TRANSLATING ->
            stringResource(R.string.player_live_captions_translating)
        LiveCaptionPhase.ERROR -> when (state.error) {
            LiveCaptionError.LOW_MEMORY ->
                stringResource(R.string.player_live_captions_error_memory)
            LiveCaptionError.SPEECH_MODEL ->
                stringResource(R.string.player_live_captions_error_speech_model)
            LiveCaptionError.TRANSLATION_MODEL ->
                stringResource(R.string.player_live_captions_error_translation_model)
            LiveCaptionError.LANGUAGE_METADATA_MISSING ->
                stringResource(R.string.player_live_captions_error_language_unknown)
            else -> stringResource(R.string.player_live_captions_error_recognition)
        }
    }

    return if (state.automaticLanguageSelection && state.phase != LiveCaptionPhase.ERROR) {
        stringResource(
            R.string.player_live_captions_auto_status,
            state.language.displayName,
            status,
        )
    } else {
        status
    }
}

@OptIn(UnstableApi::class)
private fun buildSubtitleOptions(
    controller: PlayerController,
    settings: app.opentv.core.AppSettings,
    tracks: Tracks,
    offLabel: String,
    onDone: () -> Unit,
): List<Option> {
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val anySelected = textGroups.any { g -> (0 until g.length).any { g.isTrackSelected(it) } }
    val list = mutableListOf<Option>()
    list += Option(offLabel, !anySelected) {
        controller.disableText()
        settings.setSubtitlesEnabled(false)
        onDone()
    }
    textGroups.forEach { group ->
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            list += Option(trackLabel(format.label, format.language, list.size), group.isTrackSelected(i)) {
                controller.selectTrack(group, i)
                settings.setSubtitlesEnabled(true)
                onDone()
            }
        }
    }
    return list
}

@OptIn(UnstableApi::class)
private fun buildAudioOptions(
    controller: PlayerController,
    tracks: Tracks,
    onDone: () -> Unit,
): List<Option> {
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val list = mutableListOf<Option>()
    audioGroups.forEach { group ->
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            list += Option(trackLabel(format.label, format.language, list.size), group.isTrackSelected(i)) {
                controller.selectTrack(group, i)
                onDone()
            }
        }
    }
    return list
}

@OptIn(UnstableApi::class)
private fun selectedAudioTrackSpeechLanguage(tracks: Tracks): SpeechLanguage? {
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (index in 0 until group.length) {
            if (!group.isTrackSelected(index)) continue
            SpeechLanguage.fromAudioTrackLanguageTag(group.getTrackFormat(index).language)
                ?.let { return it }
        }
    }
    return null
}

private fun trackLabel(label: String?, language: String?, index: Int): String {
    if (!label.isNullOrBlank()) return label
    if (!language.isNullOrBlank() && language != "und") {
        return runCatching { Locale(language).displayLanguage.ifBlank { language } }.getOrDefault(language)
    }
    return "Track ${index + 1}"
}

@Composable
private fun OptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    var focused by remember { mutableStateOf(false) }
    val selectedDescription = stringResource(R.string.common_selected)
    val bg = if (focused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f)
    val fg = if (focused) MaterialTheme.colorScheme.onPrimary else Color.White
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(FullTvChrome.controlShape)
            .background(bg)
            .fullTvFocusRing(focused, Color.White, FullTvChrome.controlShape)
            .semantics(mergeDescendants = true) {
                if (selected) stateDescription = selectedDescription
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = fg, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.common_selected), tint = fg)
        }
    }
}

@Composable
private fun ZappingChannelCard(
    item: PlaybackQueue.Item,
    selected: Boolean,
    accent: Color,
    onAccent: Color,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val selectedDescription = stringResource(R.string.common_selected)
    Row(
        Modifier
            .width(166.dp)
            .height(72.dp)
            .clip(FullTvChrome.controlShape)
            .background(if (selected) accent else Color.Black.copy(alpha = 0.72f))
            .then(if (selected) Modifier.border(2.dp, accent, FullTvChrome.controlShape) else Modifier)
            .fullTvFocusRing(focused, Color.White, FullTvChrome.controlShape)
            .onFocusChanged { focused = it.isFocused }
            .semantics(mergeDescendants = true) {
                if (selected) stateDescription = selectedDescription
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.logoUrl,
            contentDescription = null,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            item.number?.let {
                Text("$it", style = MaterialTheme.typography.labelMedium, color = onAccent, maxLines = 1)
            }
            Text(
                item.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) onAccent else Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BarChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    iconTint: Color? = null,
    accentColor: Color? = null,
    onAccentColor: Color? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val selectedDescription = stringResource(R.string.common_selected)
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val onAccent = onAccentColor ?: MaterialTheme.colorScheme.onPrimary
    val container = when {
        focused -> accent
        selected -> accent.copy(alpha = 0.55f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val content = if (focused) onAccent else Color.White

    Row(
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(FullTvChrome.controlShape)
            .background(container)
            .fullTvFocusRing(focused, Color.White, FullTvChrome.controlShape)
            .semantics(mergeDescendants = true) {
                if (selected) stateDescription = selectedDescription
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (focused) content else (iconTint ?: content))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

private const val CONTROLS_TIMEOUT_MILLIS = 5_000L
private const val NUMBER_ENTRY_TIMEOUT_MILLIS = 2_000L

/** Maps a remote's number keys (top row and numeric keypad) to a digit, or null for other keys. */
private fun keyToDigit(key: Key): Char? = when (key) {
    Key.Zero, Key.NumPad0 -> '0'
    Key.One, Key.NumPad1 -> '1'
    Key.Two, Key.NumPad2 -> '2'
    Key.Three, Key.NumPad3 -> '3'
    Key.Four, Key.NumPad4 -> '4'
    Key.Five, Key.NumPad5 -> '5'
    Key.Six, Key.NumPad6 -> '6'
    Key.Seven, Key.NumPad7 -> '7'
    Key.Eight, Key.NumPad8 -> '8'
    Key.Nine, Key.NumPad9 -> '9'
    else -> null
}
