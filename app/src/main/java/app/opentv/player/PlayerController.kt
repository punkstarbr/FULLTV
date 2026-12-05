/*
 * This file is part of OpenTV.
 * Copyright (C) 2026 The OpenTV Contributors
 * Licensed under the GNU General Public License v3.0 or later.
 */
package app.opentv.player

import android.content.Context
import android.provider.DocumentsContract
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import app.opentv.R
import app.opentv.core.SafeNetworkDiagnostics
import app.opentv.data.remote.NetworkDestinationPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import okhttp3.OkHttpClient

/**
 * Owns the single [ExoPlayer] instance and everything about switching what it is playing.
 *
 * ## Why one player, reused
 *
 * The obvious implementation of "change channel" is release the player and build a new one.
 * On a low-end TV box that takes long enough that a user pressing channel-up four times in a
 * row can queue four constructions and four teardowns, and the codec ends up in a state where
 * nothing plays until the app is killed. That is the "changing channels too quickly causes
 * streams to fail" class of bug, and it is entirely self-inflicted.
 *
 * OpenTV keeps exactly one player for the lifetime of the screen and only ever swaps its
 * media item. Requests are debounced, and an in-flight switch is cancelled the moment a newer
 * one arrives, so holding channel-up costs one actual tune — the one the user stopped on.
 */
@OptIn(UnstableApi::class)
class PlayerController(
    context: Context,
    private val scope: CoroutineScope,
    httpClient: OkHttpClient,
    subtitlesEnabled: Boolean = true,
    /**
     * Tunes the player for the guide's muted preview pane: a shallow start buffer so a highlighted
     * channel shows a frame quickly, and a longer switch debounce so scrolling the channel list
     * does not tune to every channel passed over. The full-screen players leave this false and keep
     * the deep buffer that rides out a twitchy IPTV source.
     */
    private val preview: Boolean = false,
    /**
     * Turns the live player into a shallow DVR: a retained back-buffer so the viewer can pause and
     * rewind live TV within the last few minutes. Off by default because holding minutes of video
     * in memory is a real cost on a cheap box; the recording player and preview never set it.
     */
    private val dvr: Boolean = false,
    /**
     * When set, `smb://` media (a recording on a NAS) is read through this source so it plays and
     * seeks in-app. Null for the live/VOD players, which never see an smb URI.
     */
    smbDataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null,
    /** Explicit FTP reader for completed recordings only; null for Live TV and general VOD routes. */
    ftpDataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null,
    /**
     * When set, `optvrec://<id>` media (a recording still being written) is read through this
     * tail-following source so it can be watched while it records. Null everywhere except the
     * recording player.
     */
    growingDataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null,
    /**
     * Playing a recording that is still being written (watch-while-recording). Playback is held a
     * cushion *behind* the file's growing edge (see the LIVE_REC_* constants) so the bursty arrival
     * of an IPTV source — worst when the recording is read back over SMB from a NAS, where each read
     * is a network round-trip — rides over the gaps instead of stalling on every one.
     */
    private val liveRecording: Boolean = false,
    /** Optional fullscreen-only PCM tee for user-activated on-device speech captions. */
    private val liveAudioTap: LiveAudioTap? = null,
) {

    private val appContext = context.applicationContext
    private val allowsSmb = smbDataSourceFactory != null
    private val allowsFtp = ftpDataSourceFactory != null
    private val allowsGrowingRecordings = growingDataSourceFactory != null

    /** Channel-surf debounce for this controller — longer for the preview so browsing is calm. */
    private val switchDebounceMillis = if (preview) PREVIEW_SWITCH_DEBOUNCE_MILLIS else SWITCH_DEBOUNCE_MILLIS

    sealed interface State {
        data object Idle : State
        data class Buffering(val title: String) : State
        data class Playing(val title: String) : State
        /** Playback stopped or timed out. [message] is localized and [networkFailure] is recoverable. */
        data class Error(
            val title: String,
            val message: String,
            val canRetry: Boolean,
            val networkFailure: Boolean = false,
        ) : State
    }

    data class Request(
        val url: String,
        val title: String,
        val userAgent: String,
        /** Live streams are never resumed; VOD is. */
        val startPositionMillis: Long = 0L,
        val isLive: Boolean = true,
        /** Cleartext HTTP is allowed only for a URL imported from an M3U source. */
        val allowCleartextM3uStream: Boolean = false,
    )

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** The current stream's tracks (audio/text/video), for the in-player pickers. */
    private val _tracks = MutableStateFlow(Tracks.EMPTY)
    val tracks: StateFlow<Tracks> = _tracks.asStateFlow()

    /** Text emitted by the currently selected stream subtitle track; never sourced from audio. */
    private val _subtitleCueTexts = MutableStateFlow<List<String>>(emptyList())
    val subtitleCueTexts: StateFlow<List<String>> = _subtitleCueTexts.asStateFlow()

    private var switchJob: Job? = null
    private var automaticRetryJob: Job? = null
    private var bufferingTimeoutJob: Job? = null
    private var firstFrameTimeoutJob: Job? = null
    private var current: Request? = null
    private var externalRecoveryAction: (() -> Unit)? = null
    private var consecutiveFailures = 0
    private var networkAvailable: Boolean? = null
    private var tuneGeneration = 0L
    private var videoTrackPresent = false
    private var renderedVideoFrame = false

    /**
     * Held so the User-Agent can be swapped per source before each tune.
     *
     * Providers commonly 403 any client whose UA they do not recognise, and the workaround —
     * "try a different User-Agent" — is useless unless the setting actually reaches the
     * player's HTTP layer. Setting it on the factory applies it to data sources created for
     * subsequent loads, which is exactly the granularity we need.
     */
    private val httpFactory = OkHttpDataSource.Factory(httpClient).apply {
        setDefaultRequestProperties(mapOf("User-Agent" to DEFAULT_USER_AGENT))
    }

    private val dataSourceFactory: androidx.media3.datasource.DataSource.Factory =
        DefaultDataSource.Factory(context, httpFactory).let { default ->
            val custom = buildMap<String, androidx.media3.datasource.DataSource.Factory> {
                if (smbDataSourceFactory != null) put("smb", smbDataSourceFactory)
                if (ftpDataSourceFactory != null) put("ftp", ftpDataSourceFactory)
                if (growingDataSourceFactory != null) put("optvrec", growingDataSourceFactory)
            }
            if (custom.isEmpty()) default else RoutingDataSourceFactory(default, custom)
        }

    /**
     * Retry policy tuned for IPTV rather than for CDNs.
     *
     * A provider under load returns 403, 429 or 500 for a few seconds and then serves the
     * stream perfectly well. ExoPlayer's default is to give up almost immediately on those,
     * which surfaces to the user as a channel that "doesn't work" but plays fine on the
     * second try. We retry them with backoff instead. 401 and 404 are not retried — those
     * genuinely will not fix themselves.
     */
    private val loadErrorPolicy = object : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val statusCode =
                (info.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode

            return when (statusCode) {
                401, 404, 410 -> C_TIME_UNSET
                403, 405, 429, 500, 502, 503, 504 -> backoffFor(info.errorCount)
                null -> backoffFor(info.errorCount) // network blips
                else -> super.getRetryDelayMsFor(info)
            }
        }

        override fun getMinimumLoadableRetryCount(dataType: Int): Int = MAX_LOAD_RETRIES

        private fun backoffFor(errorCount: Int): Long =
            if (errorCount > MAX_LOAD_RETRIES) C_TIME_UNSET
            else minOf(INITIAL_BACKOFF_MILLIS * (1L shl (errorCount - 1)), MAX_BACKOFF_MILLIS)
    }

    /**
     * Held so captions can be turned on and off at runtime. Prefer the device language when
     * captions are on; [setSubtitlesEnabled] flips the text renderer off entirely.
     */
    private val trackSelector = DefaultTrackSelector(context).apply {
        parameters = buildUponParameters()
            .setPreferredTextLanguage(java.util.Locale.getDefault().language)
            .setSelectUndeterminedTextLanguage(true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            .build()
    }

    private val exoPlayerBuilder = liveAudioTap?.let {
        ExoPlayer.Builder(context, LiveCaptionRenderersFactory(context, it))
    } ?: ExoPlayer.Builder(context)

    val player: ExoPlayer = exoPlayerBuilder
        .setSeekBackIncrementMs(SEEK_INCREMENT_MILLIS)
        .setSeekForwardIncrementMs(SEEK_INCREMENT_MILLIS)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(loadErrorPolicy),
        )
        .setTrackSelector(trackSelector)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    if (preview) PREVIEW_MIN_BUFFER_MILLIS else MIN_BUFFER_MILLIS,
                    when {
                        preview -> PREVIEW_MAX_BUFFER_MILLIS
                        dvr -> DVR_MAX_BUFFER_MILLIS
                        liveRecording -> LIVE_REC_MAX_BUFFER_MILLIS
                        else -> MAX_BUFFER_MILLIS
                    },
                    when {
                        preview -> PREVIEW_BUFFER_FOR_PLAYBACK_MILLIS
                        liveRecording -> LIVE_REC_BUFFER_FOR_PLAYBACK_MILLIS
                        else -> BUFFER_FOR_PLAYBACK_MILLIS
                    },
                    when {
                        preview -> PREVIEW_BUFFER_AFTER_REBUFFER_MILLIS
                        liveRecording -> LIVE_REC_BUFFER_AFTER_REBUFFER_MILLIS
                        else -> BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MILLIS
                    },
                )
                // Retain the last few minutes so pause/rewind of live TV has something to seek into.
                .apply { if (dvr) setBackBuffer(DVR_BACK_BUFFER_MILLIS, true) }
                .build(),
        )
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    _tracks.value = tracks
                    videoTrackPresent = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                    if (videoTrackPresent && !renderedVideoFrame && _state.value is State.Playing) {
                        val request = current ?: return
                        _state.value = State.Buffering(request.title)
                        startFirstFrameTimeout(request, tuneGeneration)
                    }
                }

                override fun onRenderedFirstFrame() {
                    renderedVideoFrame = true
                    firstFrameTimeoutJob?.cancel()
                    firstFrameTimeoutJob = null
                    val request = current ?: return
                    if (player.playbackState == Player.STATE_READY) {
                        bufferingTimeoutJob?.cancel()
                        _state.value = State.Playing(request.title)
                    }
                }

                override fun onCues(cueGroup: CueGroup) {
                    _subtitleCueTexts.value = SubtitleCueText.from(cueGroup.cues.map { it.text })
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val title = current?.title.orEmpty()
                    _state.value = when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            val request = current
                            if (request != null) startBufferingTimeout(request, tuneGeneration)
                            State.Buffering(title)
                        }
                        Player.STATE_READY -> {
                            bufferingTimeoutJob?.cancel()
                            bufferingTimeoutJob = null
                            val request = current
                            if (request != null && videoTrackPresent && !renderedVideoFrame) {
                                startFirstFrameTimeout(request, tuneGeneration)
                                State.Buffering(title)
                            } else {
                                State.Playing(title)
                            }
                        }
                        Player.STATE_IDLE -> _state.value
                        Player.STATE_ENDED -> State.Idle
                        else -> _state.value
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    SafeNetworkDiagnostics.error("PlayerController", "player-playback", error)
                    consecutiveFailures++
                    val request = current?.let(::retainPlaybackPosition)
                    if (request != null) current = request
                    val canScheduleRetry = request != null && PlaybackErrors.shouldScheduleAutomaticRetry(
                        error = error,
                        failuresSoFar = consecutiveFailures,
                        maximumRestarts = MAX_AUTO_RESTARTS,
                    )
                    _state.value = State.Error(
                        title = request?.title.orEmpty(),
                        message = PlaybackErrors.describe(appContext, error),
                        canRetry = canScheduleRetry,
                        networkFailure = PlaybackErrors.isNetworkFailure(error),
                    )
                    bufferingTimeoutJob?.cancel()
                    firstFrameTimeoutJob?.cancel()
                    // Retry only transient failures. This job preserves the failure budget: calling
                    // play() here would reset it before every attempt and could loop forever.
                    if (canScheduleRetry) scheduleAutomaticRestart(request, tuneGeneration)
                }
            })
        }

    /**
     * Switches playback.
     *
     * @param debounce when true (the default for channel surfing) the switch waits briefly so
     * that rapid presses collapse into a single tune. Pass false for a deliberate selection.
     */
    fun play(request: Request, debounce: Boolean = true) {
        // Cancelling here is what makes fast channel-changing safe: the previous switch never
        // reaches the player, so we never stack prepares.
        liveAudioTap?.clearBufferedAudio()
        switchJob?.cancel()
        automaticRetryJob?.cancel()
        bufferingTimeoutJob?.cancel()
        firstFrameTimeoutJob?.cancel()
        tuneGeneration++
        val generation = tuneGeneration
        current = request
        externalRecoveryAction = null
        consecutiveFailures = 0
        videoTrackPresent = false
        renderedVideoFrame = false
        _subtitleCueTexts.value = emptyList()

        switchJob = scope.launch {
            if (debounce) delay(switchDebounceMillis)
            if (tuneGeneration == generation && current == request) prepareRequest(request, generation)
        }
    }

    private fun prepareRequest(request: Request, generation: Long) {
        if (tuneGeneration != generation || current != request) return
        val mediaUrlAllowed = isSafeMediaUrl(request.url, request.allowCleartextM3uStream)
        val userAgentAllowed = isSafeUserAgent(request.userAgent)
        if (!mediaUrlAllowed || !userAgentAllowed) {
            SafeNetworkDiagnostics.error(
                "PlayerController",
                if (!mediaUrlAllowed) "media-url-policy-rejected" else "user-agent-policy-rejected",
                IllegalArgumentException("Media request rejected by local security policy"),
            )
            player.stop()
            player.clearMediaItems()
            _state.value = State.Error(
                request.title,
                appContext.getString(R.string.player_error_policy_rejected),
                canRetry = false,
            )
            return
        }

        httpFactory.setDefaultRequestProperties(
            mapOf(
                "User-Agent" to request.userAgent,
                NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER to request.allowCleartextM3uStream.toString(),
            ),
        )
        _state.value = State.Buffering(request.title)
        videoTrackPresent = false
        renderedVideoFrame = false

        val mediaItem = MediaItem.Builder()
            .setUri(request.url)
            .apply {
                if (request.isLive) {
                    setLiveConfiguration(
                        MediaItem.LiveConfiguration.Builder()
                            .setTargetOffsetMs(LIVE_TARGET_OFFSET_MILLIS)
                            .build(),
                    )
                }
            }
            .build()

        with(player) {
            // stop() rather than release(): keeps the codec and the surface alive.
            stop()
            clearMediaItems()
            setMediaItem(mediaItem)
            if (!request.isLive && request.startPositionMillis > 0) seekTo(request.startPositionMillis)
            playWhenReady = true
            prepare()
        }
    }

    private fun startBufferingTimeout(request: Request, generation: Long) {
        bufferingTimeoutJob?.cancel()
        bufferingTimeoutJob = scope.launch {
            delay(BUFFERING_TIMEOUT_MILLIS)
            if (tuneGeneration == generation && current == request && player.playbackState == Player.STATE_BUFFERING) {
                reportTransientTimeout(request, generation)
            }
        }
    }

    private fun startFirstFrameTimeout(request: Request, generation: Long) {
        firstFrameTimeoutJob?.cancel()
        firstFrameTimeoutJob = scope.launch {
            delay(FIRST_FRAME_TIMEOUT_MILLIS)
            if (tuneGeneration == generation && current == request &&
                videoTrackPresent && !renderedVideoFrame && player.playbackState == Player.STATE_READY
            ) {
                reportTransientTimeout(request, generation)
            }
        }
    }

    private fun reportTransientTimeout(request: Request, generation: Long) {
        if (tuneGeneration != generation || current != request) return
        val retryRequest = retainPlaybackPosition(request)
        current = retryRequest
        consecutiveFailures++
        val canRetry = PlaybackErrors.shouldRetryAfterTransientFailure(
            isTransient = true,
            failuresSoFar = consecutiveFailures,
            maximumRestarts = MAX_AUTO_RESTARTS,
        )
        _state.value = State.Error(
            title = request.title,
            message = appContext.getString(R.string.player_error_no_signal),
            canRetry = canRetry,
            networkFailure = true,
        )
        if (canRetry) scheduleAutomaticRestart(retryRequest, generation)
    }

    private fun retainPlaybackPosition(request: Request): Request =
        if (request.isLive) request else request.copy(
            startPositionMillis = maxOf(request.startPositionMillis, player.currentPosition.coerceAtLeast(0L)),
        )

    private fun scheduleAutomaticRestart(request: Request, generation: Long) {
        automaticRetryJob?.cancel()
        automaticRetryJob = scope.launch {
            delay(AUTO_RESTART_DELAY_MILLIS)
            if (tuneGeneration == generation && current == request) {
                prepareRequest(request, generation)
            }
        }
    }

    /** Called by the lifecycle-owned connectivity observer; a restored network gets one fresh tune. */
    fun onNetworkAvailabilityChanged(available: Boolean) {
        val wasAvailable = networkAvailable
        networkAvailable = available
        if (!available || wasAvailable != false) return

        val stateNow = _state.value
        val request = current
        if (request == null) {
            if (stateNow is State.Error && stateNow.networkFailure) {
                val recover = externalRecoveryAction ?: return
                val generation = tuneGeneration
                externalRecoveryAction = null
                scope.launch {
                    delay(NETWORK_RECOVERY_DELAY_MILLIS)
                    if (tuneGeneration == generation && current == null && _state.value == stateNow) recover()
                }
            }
            return
        }
        val shouldRecover = when (stateNow) {
            is State.Error -> stateNow.networkFailure
            is State.Buffering -> player.playWhenReady
            else -> false
        }
        if (!shouldRecover || (stateNow is State.Buffering && player.isPlaying)) return

        val generation = tuneGeneration
        val retryRequest = retainPlaybackPosition(request)
        current = retryRequest
        automaticRetryJob?.cancel()
        automaticRetryJob = scope.launch {
            delay(NETWORK_RECOVERY_DELAY_MILLIS)
            if (tuneGeneration == generation && current == retryRequest) {
                consecutiveFailures = 0
                prepareRequest(retryRequest, generation)
            }
        }
    }

    fun retry() {
        current?.let { play(it, debounce = false) }
    }

    private fun isSafeMediaUrl(raw: String, allowCleartextM3uStream: Boolean): Boolean {
        if (raw.isBlank() || raw.length > MAX_MEDIA_URL_CHARS || raw.any { it.code <= 0x20 || it.code == 0x7f }) {
            return false
        }
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return false
        if (uri.userInfo != null || uri.fragment != null) return false
        return when (uri.scheme?.lowercase()) {
            "https" -> !uri.host.isNullOrBlank()
            "http" -> allowCleartextM3uStream && !uri.host.isNullOrBlank()
            "smb" -> allowsSmb && !uri.host.isNullOrBlank()
            "ftp" -> allowsFtp && !uri.host.isNullOrBlank()
            "optvrec" -> allowsGrowingRecordings && !uri.host.isNullOrBlank()
            "content" -> isPersistedReadableContentUri(uri)
            "file", null -> isPrivateRecordingPath(uri.path ?: raw)
            else -> false
        }
    }

    private fun isPersistedReadableContentUri(uri: Uri): Boolean =
        runCatching {
            appContext.contentResolver.persistedUriPermissions.any { permission ->
                if (!permission.isReadPermission || permission.uri.authority != uri.authority) return@any false
                if (permission.uri == uri) return@any true
                if (!DocumentsContract.isTreeUri(permission.uri) ||
                    !DocumentsContract.isDocumentUri(appContext, uri)
                ) return@any false
                val treeId = DocumentsContract.getTreeDocumentId(permission.uri)
                val documentId = DocumentsContract.getDocumentId(uri)
                documentId == treeId || documentId.startsWith("$treeId/")
            }
        }.getOrDefault(false)

    private fun isPrivateRecordingPath(rawPath: String): Boolean {
        val candidate = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return false
        val roots = listOfNotNull(appContext.getExternalFilesDir(null), appContext.filesDir)
            .mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
        return roots.any { root -> candidate.path.startsWith(root.trimEnd(File.separatorChar) + File.separator) } &&
            candidate.isFile
    }

    private fun isSafeUserAgent(value: String): Boolean =
        value.length <= MAX_USER_AGENT_CHARS && value.none { it == '\r' || it == '\n' || it.code == 0x7f }

    /** Stops the previous tune and keeps the normal buffering UI visible while a URL is resolved. */
    fun beginExternalResolution(title: String, onNetworkRecovery: (() -> Unit)? = null) {
        switchJob?.cancel()
        automaticRetryJob?.cancel()
        bufferingTimeoutJob?.cancel()
        firstFrameTimeoutJob?.cancel()
        tuneGeneration++
        current = null
        externalRecoveryAction = onNetworkRecovery
        _subtitleCueTexts.value = emptyList()
        consecutiveFailures = 0
        player.stop()
        player.clearMediaItems()
        _state.value = State.Buffering(title)
    }

    /** Reports a resolver failure; the owning screen is responsible for retrying the resolution. */
    fun failExternalResolution(title: String, message: String, networkFailure: Boolean = false) {
        switchJob?.cancel()
        current = null
        _state.value = State.Error(title, message, canRetry = true, networkFailure = networkFailure)
    }

    /**
     * The quick captions toggle. On is *not* merely "allow the text renderer" — that leaves it
     * to the selector to guess a language, which for a lot of IPTV streams guesses nothing and
     * the user sees no captions even though they turned them on. So On explicitly selects the
     * first available subtitle track; Off disables text entirely.
     */
    fun setSubtitlesEnabled(enabled: Boolean) {
        if (!enabled) {
            disableText()
            return
        }
        val firstText = _tracks.value.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
        if (firstText != null) {
            selectTrack(firstText, firstSupportedIndex(firstText))
        } else {
            // Nothing to select yet — allow the renderer so a track that arrives later can be
            // picked up, and re-assert once tracks change.
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }
    }

    /** Force a specific audio or text track on (used by the in-player pickers). */
    fun selectTrack(group: Tracks.Group, trackIndex: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .setTrackTypeDisabled(group.type, false)
            .build()
    }

    /** Turn subtitles off entirely. */
    fun disableText() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    fun seekBackward() {
        if (player.isCurrentMediaItemSeekable) player.seekBack()
    }

    fun seekForward() {
        if (player.isCurrentMediaItemSeekable) player.seekForward()
    }

    val isSeekable: Boolean get() = player.isCurrentMediaItemSeekable

    private fun firstSupportedIndex(group: Tracks.Group): Int {
        for (i in 0 until group.length) if (group.isTrackSupported(i)) return i
        return 0
    }

    fun stop() {
        switchJob?.cancel()
        automaticRetryJob?.cancel()
        bufferingTimeoutJob?.cancel()
        firstFrameTimeoutJob?.cancel()
        tuneGeneration++
        current = null
        externalRecoveryAction = null
        _subtitleCueTexts.value = emptyList()
        player.stop()
        player.clearMediaItems()
        _state.value = State.Idle
    }

    fun release() {
        switchJob?.cancel()
        automaticRetryJob?.cancel()
        bufferingTimeoutJob?.cancel()
        firstFrameTimeoutJob?.cancel()
        tuneGeneration++
        current = null
        externalRecoveryAction = null
        player.release()
        liveAudioTap?.close()
    }

    private companion object {
        const val DEFAULT_USER_AGENT = "OpenTV/0.1 (Android)"

        /** ExoPlayer's "do not retry" sentinel. */
        const val C_TIME_UNSET = androidx.media3.common.C.TIME_UNSET

        const val SWITCH_DEBOUNCE_MILLIS = 350L
        const val SEEK_INCREMENT_MILLIS = 15_000L
        const val INITIAL_BACKOFF_MILLIS = 500L
        const val MAX_BACKOFF_MILLIS = 8_000L
        const val MAX_LOAD_RETRIES = 5
        const val MAX_AUTO_RESTARTS = 3
        const val MAX_MEDIA_URL_CHARS = 16_384
        const val MAX_USER_AGENT_CHARS = 1_024
        const val AUTO_RESTART_DELAY_MILLIS = 1_500L
        const val NETWORK_RECOVERY_DELAY_MILLIS = 750L
        const val BUFFERING_TIMEOUT_MILLIS = 30_000L
        const val FIRST_FRAME_TIMEOUT_MILLIS = 20_000L

        /**
         * Larger than ExoPlayer's defaults. IPTV sources are much twitchier than a CDN, and a
         * deeper buffer is the difference between a momentary hiccup and a visible stall.
         */
        const val MIN_BUFFER_MILLIS = 15_000
        const val MAX_BUFFER_MILLIS = 60_000
        const val BUFFER_FOR_PLAYBACK_MILLIS = 2_500
        const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MILLIS = 5_000

        // DVR mode (pause & rewind live TV): keep a couple of minutes behind the live edge to seek
        // into, and let the forward buffer grow to match so a pause of up to a couple of minutes
        // resumes cleanly. Deliberately bounded — this is memory the box has to find.
        const val DVR_BACK_BUFFER_MILLIS = 120_000
        const val DVR_MAX_BUFFER_MILLIS = 120_000

        // Watch-while-recording: hold playback a cushion *behind* the file's growing edge rather than
        // right on it. IPTV sources arrive in bursts, so a shallow buffer drains to nothing between
        // bursts and the picture stalls every second or two — worst over SMB to a NAS, where every
        // read is a network round-trip. Waiting for ~8s of reservoir before playback (and rebuilding
        // it after any stall) rides straight over those gaps; because playback and the recorder both
        // advance at 1x, that cushion holds without ever catching the edge again.
        const val LIVE_REC_MAX_BUFFER_MILLIS = 60_000
        const val LIVE_REC_BUFFER_FOR_PLAYBACK_MILLIS = 8_000
        const val LIVE_REC_BUFFER_AFTER_REBUFFER_MILLIS = 8_000

        // Guide-preview tuning: start fast and don't hoard buffer (the preview is muted and
        // low-stakes), and debounce channel-surfing harder so scrolling the list doesn't tune to
        // every channel in passing. Kept within DefaultLoadControl's constraints: min >= both
        // playback thresholds, max >= min.
        const val PREVIEW_MIN_BUFFER_MILLIS = 5_000
        const val PREVIEW_MAX_BUFFER_MILLIS = 15_000
        const val PREVIEW_BUFFER_FOR_PLAYBACK_MILLIS = 1_000
        const val PREVIEW_BUFFER_AFTER_REBUFFER_MILLIS = 1_500
        const val PREVIEW_SWITCH_DEBOUNCE_MILLIS = 700L

        const val LIVE_TARGET_OFFSET_MILLIS = 10_000L
    }
}
