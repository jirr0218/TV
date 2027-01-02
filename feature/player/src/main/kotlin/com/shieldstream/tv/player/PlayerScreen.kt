package com.shieldstream.tv.player

import com.shieldstream.tv.ui.theme.AppShapes
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset

import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.strings.rememberTexts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextOverflow
import com.shieldstream.tv.model.PlaybackVideoInfo
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.shieldstream.tv.ui.component.AppIcons
import com.shieldstream.tv.ui.component.PlaybackMediaBadges
import com.shieldstream.tv.ui.component.onBackKey
import com.shieldstream.tv.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onSleepTimerFinished: () -> Unit = onBack,
    viewModel: PlayerViewModel = hiltViewModel(),
    episodePanel: EpisodePanelViewModel = hiltViewModel(),
    pause: PauseInfoViewModel = hiltViewModel(),
    handoff: HandoffViewModel = hiltViewModel(),
) {
    val player by viewModel.player.collectAsStateWithLifecycle()
    val videoInfo by viewModel.videoInfo.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val externalSubs by viewModel.externalSubs.collectAsStateWithLifecycle()
    val activeExternal by viewModel.activeExternal.collectAsStateWithLifecycle()
    val subtitleTiming by viewModel.subtitleTiming.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val subtitleAppearance by viewModel.subtitleAppearance.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val videoFit by viewModel.videoFit.collectAsStateWithLifecycle()
    val tracksPanelCard by viewModel.tracksPanelCard.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()
    val sleepTimerRemainingMinutes by viewModel.sleepTimerRemainingMinutes.collectAsStateWithLifecycle()
    val thumbnailsEnabled by viewModel.seekThumbnails.collectAsStateWithLifecycle()
    val nextUp by viewModel.nextUp.collectAsStateWithLifecycle()
    val ratingPrompt by viewModel.ratingPrompt.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val skipPrompt by viewModel.skipPrompt.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val audioDelayMs by viewModel.audioDelayMs.collectAsStateWithLifecycle()
    val hdrVideo = videoInfo.isHdr()
    val texts = rememberTexts()
    LaunchedEffect(Unit) { viewModel.goNext.collect { onBack() } }
    // Reproductor externo: se espera a que vuelva para guardar por dónde se quedó (VLC y MX Player lo devuelven).
    val externalLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val extras = result.data?.extras
        fun number(vararg keys: String): Long? =
            keys.firstNotNullOfOrNull { k -> (extras?.get(k) as? Number)?.toLong() }
        val position = number("extra_position", "position") // VLC, MX Player
        val duration = number("extra_duration", "duration")
        val completed = extras?.getString("end_by") == "playback_completion"
        viewModel.onExternalPlaybackResult(position, duration, completed)
        onBack()
    }
    LaunchedEffect(Unit) {
        viewModel.openExternally.collect { ext ->
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                .setDataAndType(android.net.Uri.parse(ext.url), "video/*")
                .putExtra("title", ext.title)
                .putExtra("position", ext.positionMs.toInt()) // VLC / MX Player: seguir en ese punto
                .putExtra("return_result", true) // MX Player: devolver la posición al terminar
            val chooser = android.content.Intent.createChooser(intent, ext.title)
            viewModel.externalPlaybackLaunched()
            runCatching { externalLauncher.launch(chooser) }
                .onFailure {
                    android.util.Log.w("PlayerScreen", "Sin reproductor externo: ${it.message}")
                    onBack()
                }
        }
    }
    LaunchedEffect(Unit) { viewModel.backToSources.collect { onBack() } }
    LaunchedEffect(Unit) {
        viewModel.sleepTimerFinished.collect {
            delay(1_500)
            onSleepTimerFinished()
        }
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_500)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(Unit) { viewModel.start() }
    ImmersiveWhilePlaying()
    BackHandler(onBack = onBack)

    var tracksOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = tracksOpen) { tracksOpen = false }
    var syncOpen by remember { mutableStateOf(false) }
    var handoffOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = syncOpen) { syncOpen = false }
    var episodesOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = episodesOpen) { episodesOpen = false }
    LaunchedEffect(activeExternal) { if (activeExternal == null) syncOpen = false }

    LaunchedEffect(externalSubs) {
        if (externalSubs is ExternalSubsState.Attached) {
            tracksOpen = false
            viewModel.resetExternalSubtitles()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onStart()
                Lifecycle.Event.ON_STOP -> viewModel.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: android.content.Intent?) = viewModel.onScreenOff()
        }
        context.registerReceiver(receiver, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF))
        onDispose { context.unregisterReceiver(receiver) }
    }

    val playback = rememberPlaybackState(player)
    var controlsVisible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(900)
            seekFeedback = null
        }
    }

    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var resumeAfterScrub by remember { mutableStateOf(false) }
    val scrubbing = scrubMs != null
    val storyboardSource by viewModel.storyboardSource.collectAsStateWithLifecycle()
    val storyboard = rememberStoryboard(player, storyboardSource.takeIf { thumbnailsEnabled }, viewModel.dataSourceFactory, scrubbing)
    DisposableEffect(storyboard, scrubbing) {
        viewModel.holdLoading(storyboard != null && scrubbing)
        onDispose { viewModel.holdLoading(false) }
    }

    // Saltos de 10 s: al mantener la tecla solo se mueve la barra y se busca una vez, al soltar. Buscar en cada
    // repetición (veinte por segundo) vaciaba el decodificador sin parar y congelaba las cajas lentas.
    var pendingSeekMs by remember { mutableStateOf<Long?>(null) }

    // En pausa, qué se está viendo. Se espera un momento: pausar y seguir no tiene que enseñar nada.
    val pauseInfo by pause.info.collectAsStateWithLifecycle()
    val pauseInfoEnabled by pause.enabled.collectAsStateWithLifecycle()
    var pausedLong by remember { mutableStateOf(false) }
    // Recién llegado de otra tele, hasta que se le da a seguir.
    var played by remember { mutableStateOf(false) }
    if (playback.isPlaying && !played) played = true
    val arrivedFrom = pause.from.takeIf { !played }
    val pauseInfoVisible = pausedLong && pauseInfoEnabled && pauseInfo != null && !scrubbing && controlsVisible && pendingSeekMs == null
    LaunchedEffect(playback.paused, scrubbing) {
        pausedLong = false
        if (!playback.paused || scrubbing) return@LaunchedEffect
        pause.load()
        delay(PAUSE_INFO_DELAY_MS)
        pausedLong = true
    }
    // De antemano, para que al pausar esté ya y para saber si hay escena poscréditos.
    LaunchedEffect(Unit) {
        delay(PAUSE_INFO_PRELOAD_MS)
        pause.load()
    }
    val creditScene = pauseInfo?.creditScene
    val creditsAt = remember(creditScene, chapters, playback.durationMs) {
        creditScene?.let { creditsStart(playback.durationMs, chapters) }
    }
    var creditSceneShown by remember { mutableStateOf(false) }
    var creditSceneVisible by remember { mutableStateOf(false) }
    LaunchedEffect(creditsAt) {
        if (creditsAt == null || creditSceneShown) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { playback.positionMs }.first { it >= creditsAt }
        creditSceneShown = true
        creditSceneVisible = true
        delay(CREDIT_SCENE_VISIBLE_MS)
        creditSceneVisible = false
    }
    var seekFromMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(pendingSeekMs) {
        val target = pendingSeekMs ?: return@LaunchedEffect
        delay(SEEK_COMMIT_MS)
        player?.seekTo(target)
        delay(SEEK_SETTLE_MS) // que la barra no vuelva un instante a donde estaba
        pendingSeekMs = null
    }

    // Bandas negras grabadas dentro de un vídeo 16:9 (remux): el reproductor no las ve, así que se miden en unos
    // fotogramas la primera vez que se pide Ampliar/Estirar con ese archivo y se amplía la superficie de vídeo.
    var videoSize by remember(player) { mutableStateOf(player?.videoSize ?: androidx.media3.common.VideoSize.UNKNOWN) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                videoSize = size
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    val frameIs16x9 = videoSize.width > 0 && videoSize.height > 0 &&
        kotlin.math.abs(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height - 16f / 9f) < 0.03f
    val itemUri = player?.currentMediaItem?.localConfiguration?.uri
    var letterboxScale by remember(itemUri) { mutableStateOf<Float?>(null) }
    val wantsNoBars = videoFit != com.shieldstream.tv.model.VideoFit.FIT
    LaunchedEffect(itemUri, wantsNoBars, frameIs16x9) {
        val p = player
        if (!wantsNoBars || !frameIs16x9 || letterboxScale != null || itemUri == null || p == null) return@LaunchedEffect
        val duration = androidx.compose.runtime.snapshotFlow { playback.durationMs }.first { it > 0 }
        delay(1_500)
        letterboxScale = LetterboxDetector.measureScale(viewModel.dataSourceFactory, itemUri, duration)
    }
    val barScale = if (frameIs16x9) letterboxScale ?: 1f else 1f
    LaunchedEffect(player) {
        scrubMs = null
        pendingSeekMs = null
        // De vuelta en pausa: se ven los controles, para que no parezca que se ha quedado colgado.
        if (player != null && viewModel.startPaused) controlsVisible = true
    }

    fun showControls() {
        controlsVisible = true
        interactions++
    }

    /** Botón con el foco en la fila de debajo de la barra; `null` = el foco está en la barra (◀ ▶ buscan). */
    var focusedButton by remember { mutableStateOf<Int?>(null) }
    /** Alto de la barra y los botones, medido: lo flotante se pone encima, tenga el tamaño que tenga. */
    var controlsHeightPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(controlsVisible) { if (!controlsVisible) focusedButton = null }

    LaunchedEffect(controlsVisible, interactions, playback.isPlaying, focusedButton) {
        if (controlsVisible && playback.isPlaying) {
            // En los botones se deja algo más de tiempo para leer y elegir.
            delay(if (focusedButton != null) 8_000 else 4_000)
            controlsVisible = false
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(tracksOpen, episodesOpen) { if (!tracksOpen && !episodesOpen) runCatching { focusRequester.requestFocus() } }

    val skipTarget = (skipPrompt as? SkipPromptUiState.Showing)?.targetMs
    var skipExpired by remember { mutableStateOf(false) }
    LaunchedEffect(skipTarget) {
        skipExpired = false
        if (skipTarget != null) {
            delay(SKIP_VISIBLE_MS)
            skipExpired = true
        }
    }
    val skipVisible = skipPrompt is SkipPromptUiState.Showing && (!skipExpired || controlsVisible) &&
        nextUp !is NextUpUiState.Showing

    // Botón flotante (omitir o siguiente episodio): el foco lo lleva el reproductor, como en la fila de abajo.
    val pill = when {
        nextUp is NextUpUiState.Showing -> PlayerPillKind.NEXT
        skipVisible -> PlayerPillKind.SKIP
        else -> null
    }
    var pillFocused by remember { mutableStateOf(false) }
    LaunchedEffect(pill) { pillFocused = false }
    val pillSelected = isPillSelected(pill, pillFocused, controlsVisible)
    fun pressPill() {
        when (pill) {
            PlayerPillKind.NEXT -> viewModel.playNextNow()
            PlayerPillKind.SKIP -> viewModel.skipSegment()
            null -> Unit
        }
        pillFocused = false
    }

    val glassButtons by episodePanel.glass.collectAsStateWithLifecycle()
    val buttons = buildList {
        if (episodePanel.available) {
            add(PlayerButton(texts.get(StringsR.string.player_episodes)) {
                controlsVisible = false
                episodesOpen = true
            })
        }
        add(PlayerButton(texts.get(StringsR.string.player_button_tracks)) {
            controlsVisible = false
            tracksOpen = true
        })
        add(PlayerButton(texts.get(StringsR.string.player_speed) + " · " + speedLabel(playbackSpeed)) { viewModel.cyclePlaybackSpeed() })
        add(
            PlayerButton(
                texts.get(StringsR.string.player_button_sleep) + " · " + when (val timer = sleepTimer) {
                    SleepTimer.Off -> texts.get(StringsR.string.player_button_off)
                    SleepTimer.EndOfEpisode -> texts.get(StringsR.string.player_button_end_of_episode)
                    is SleepTimer.Minutes -> texts.get(StringsR.string.player_episodes_minutes, sleepTimerRemainingMinutes ?: timer.minutes)
                },
            ) { viewModel.cycleSleepTimer() },
        )
        add(
            PlayerButton(
                texts.get(StringsR.string.player_button_fit) + " · " + when (videoFit) {
                    com.shieldstream.tv.model.VideoFit.FIT -> texts.get(StringsR.string.player_button_fit_original)
                    com.shieldstream.tv.model.VideoFit.ZOOM -> texts.get(StringsR.string.player_button_fit_zoom)
                    com.shieldstream.tv.model.VideoFit.STRETCH -> texts.get(StringsR.string.player_button_fit_stretch)
                },
            ) { viewModel.cycleVideoFit() },
        )
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (event.key == Key.MediaStop) {
            if (event.nativeKeyEvent.repeatCount == 0) onBack()
            return true
        }
        // Con OK mantenido (o si se entra al vídeo sin soltarlo) llegan muchas pulsaciones: pausaba y seguía sin parar.
        if (event.nativeKeyEvent.repeatCount > 0 && !tracksOpen && event.key in NO_REPEAT_KEYS) return true
        val p = player ?: return false

        fun seekDirectly(stepMs: Long) {
            val from = pendingSeekMs ?: p.currentPosition.also { seekFromMs = it }
            val target = seekTarget(from, stepMs, p.duration)
            pendingSeekMs = target
            val moved = (target - seekFromMs) / 1000
            seekFeedback = if (moved < 0) "« ${-moved} s" else "$moved s »"
            showControls()
        }

        if (tracksOpen || syncOpen || episodesOpen) {
            return when (event.key) {
                Key.DirectionLeft -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(-SUBTITLE_FINE_STEP_MS)
                    true
                } else false
                Key.DirectionRight -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(SUBTITLE_FINE_STEP_MS)
                    true
                } else false
                Key.DirectionDown -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(-1_000)
                    true
                } else false
                Key.DirectionUp -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(1_000)
                    true
                } else false
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (syncOpen) {
                    viewModel.autoSyncNow()
                    true
                } else false
                Key.MediaPlayPause, Key.Spacebar -> {
                    if (p.playWhenReady) p.pause() else p.play()
                    true
                }
                Key.MediaPlay -> { p.play(); true }
                Key.MediaPause -> { p.pause(); true }
                Key.MediaRewind -> { seekDirectly(-seekStepMs(event.nativeKeyEvent.repeatCount)); true }
                Key.MediaFastForward -> { seekDirectly(seekStepMs(event.nativeKeyEvent.repeatCount)); true }
                else -> false
            }
        }
        val okKey = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        // Fila de botones: ◀ ▶ se mueven entre ellos, OK pulsa, ▲ (o Atrás, más abajo) vuelve a la barra (◀ ▶ buscan otra vez).
        val onButton = focusedButton
        if (onButton != null && controlsVisible && scrubMs == null) {
            when {
                event.key == Key.DirectionLeft -> { focusedButton = (onButton - 1).coerceAtLeast(0); showControls(); return true }
                event.key == Key.DirectionRight -> { focusedButton = (onButton + 1).coerceAtMost(buttons.lastIndex); showControls(); return true }
                event.key == Key.DirectionUp -> { focusedButton = null; showControls(); return true }
                event.key == Key.DirectionDown -> { showControls(); return true }
                okKey -> { buttons.getOrNull(onButton)?.onClick?.invoke(); showControls(); return true }
            }
        }
        // Tarjeta de puntuar en Trakt: ◀ ▶ cambian la nota y OK la guarda; el resto de teclas siguen igual.
        if (ratingPrompt is RatingPromptState.Showing && scrubMs == null && !syncOpen && !tracksOpen) {
            when {
                event.key == Key.DirectionLeft -> { viewModel.changeRating(-1); return true }
                event.key == Key.DirectionRight -> { viewModel.changeRating(1); return true }
                okKey -> { viewModel.saveRating(); return true }
            }
        }
        // Omitir o siguiente episodio: OK solo lo pulsa si está marcado; si no, pausa como siempre. ▲ lo marca.
        if (pill != null && scrubMs == null) {
            when {
                okKey && pillSelected -> { pressPill(); return true }
                event.key == Key.DirectionUp && !pillFocused -> { pillFocused = true; showControls(); return true }
                event.key == Key.DirectionDown && pillFocused -> { pillFocused = false; showControls(); return true }
                event.key == Key.DirectionLeft || event.key == Key.DirectionRight -> pillFocused = false
            }
        }
        fun scrub(deltaMs: Long) {
            val from = scrubMs ?: run {
                resumeAfterScrub = p.playWhenReady
                p.pause()
                p.currentPosition
            }
            val snapped = Math.round((from + deltaMs).toDouble() / THUMB_SLOT_MS) * THUMB_SLOT_MS
            scrubMs = seekTarget(from, snapped - from, p.duration)
            showControls()
        }
        val target = scrubMs
        if (target != null) {
            when (event.key) {
                // OK / Play: saltar al punto elegido y seguir viendo.
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar, Key.MediaPlay -> {
                    p.seekTo(target)
                    p.play()
                    scrubMs = null
                    showControls()
                    return true
                }
                Key.DirectionUp, Key.DirectionDown, Key.MediaPause -> return true
                else -> Unit
            }
        }
        return when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> {
                if (p.playWhenReady) p.pause() else p.play()
                showControls()
                true
            }
            Key.MediaPlay -> { p.play(); showControls(); true }
            Key.MediaPause -> { p.pause(); showControls(); true }
            Key.DirectionLeft, Key.MediaRewind -> {
                val step = seekStepMs(event.nativeKeyEvent.repeatCount)
                if (thumbnailsEnabled) {
                    scrub(-step)
                } else {
                    seekDirectly(-step)
                }
                true
            }
            Key.DirectionRight, Key.MediaFastForward -> {
                val step = seekStepMs(event.nativeKeyEvent.repeatCount)
                if (thumbnailsEnabled) {
                    scrub(step)
                } else {
                    seekDirectly(step)
                }
                true
            }
            Key.DirectionDown -> {
                // Con los controles a la vista, ▼ baja a la fila de botones; si no, los enseña.
                if (controlsVisible && buttons.isNotEmpty()) focusedButton = 0
                showControls()
                true
            }
            Key.Menu, Key.Captions -> {
                controlsVisible = false
                tracksOpen = true
                true
            }
            Key.DirectionUp, Key.Info -> { showControls(); true }
            else -> false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onBackKey(enabled = scrubMs != null) {
                scrubMs = null
                if (resumeAfterScrub) player?.play()
                showControls()
            }
            .onBackKey(enabled = tracksOpen) { tracksOpen = false }
            .onBackKey(enabled = syncOpen) { syncOpen = false }
            .onBackKey(enabled = episodesOpen) { episodesOpen = false }
            .onBackKey(enabled = focusedButton != null && controlsVisible && !tracksOpen && !episodesOpen) {
                focusedButton = null
                showControls()
            }
            .onBackKey(enabled = nextUp is NextUpUiState.Showing && !tracksOpen && !syncOpen && scrubMs == null) {
                viewModel.dismissNextUp()
            }
            .onBackKey(enabled = ratingPrompt is RatingPromptState.Showing && !tracksOpen && !syncOpen && scrubMs == null) {
                viewModel.dismissRating()
            }
            .focusRequester(focusRequester)
            .onKeyEvent(::handleKey)
            .focusable()
            // Tablets y móviles: un toque enseña los controles; con ellos a la vista, pausa o sigue.
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        val p = player
                        if (!controlsVisible || p == null) {
                            showControls()
                        } else {
                            if (p.playWhenReady) p.pause() else p.play()
                            showControls()
                        }
                    },
                )
            },
    ) {
        player?.let { exoPlayer ->
            val displayModeRequest = remember(exoPlayer, viewModel.earlyFrameRate) {
                viewModel.earlyFrameRate?.let { rate ->
                    context.findActivity()?.let { activity -> EarlyDisplayModeRequest(activity, rate) }
                }
            }
            LaunchedEffect(displayModeRequest, exoPlayer) {
                displayModeRequest?.applyAndWait()
                viewModel.onEarlyDisplayModeReady(exoPlayer)
            }
            DisposableEffect(displayModeRequest) {
                onDispose { displayModeRequest?.restore() }
            }
            val playerView = remember(exoPlayer) {
                PlayerView(context).apply {
                    useController = false
                    // Sin pista de vídeo enseñaría la portada incrustada en el archivo.
                    artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_OFF
                    keepScreenOn = true
                    isFocusable = false
                }
            }
            // En pausa la pantalla dejaba de apagarse para siempre, con la imagen fija: a los minutos se deja descansar.
            LaunchedEffect(playerView, playback.playWhenReady) {
                playerView.keepScreenOn = true
                if (!playback.playWhenReady) {
                    delay(KEEP_AWAKE_PAUSED_MS)
                    playerView.keepScreenOn = false
                }
            }
            // MediaSession estándar (#22): el sistema, los mandos y otras apps ven y controlan la reproducción.
            DisposableEffect(exoPlayer) {
                val session = runCatching {
                    androidx.media3.session.MediaSession.Builder(context, exoPlayer)
                        .setId("bambi-${System.identityHashCode(exoPlayer)}")
                        .build()
                }.onFailure { android.util.Log.w("Player", "MediaSession no disponible: ${it.message}") }.getOrNull()
                onDispose { session?.release() }
            }
            DisposableEffect(playerView, exoPlayer) {
                val matcher = ContentFrameRateMatcher(
                    playerView = playerView,
                    player = exoPlayer,
                    enabled = viewModel.matchContentFrameRate,
                    initialFrameRate = viewModel.earlyFrameRate,
                )
                matcher.attach()
                onDispose { matcher.detach() }
            }
            AndroidView(
                factory = { playerView },
                update = { view ->
                    view.player = exoPlayer
                    view.resizeMode = when (videoFit) {
                        com.shieldstream.tv.model.VideoFit.FIT -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        com.shieldstream.tv.model.VideoFit.ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        com.shieldstream.tv.model.VideoFit.STRETCH -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                    }
                    view.videoSurfaceView?.let { surface ->
                        val (sx, sy) = when (videoFit) {
                            com.shieldstream.tv.model.VideoFit.FIT -> 1f to 1f
                            com.shieldstream.tv.model.VideoFit.ZOOM -> barScale to barScale
                            com.shieldstream.tv.model.VideoFit.STRETCH -> 1f to barScale
                        }
                        surface.scaleX = sx
                        surface.scaleY = sy
                    }
                    val evaluating = (externalSubs as? ExternalSubsState.Results)?.evaluating == true
                    view.placeSubtitles(fullScreen = subtitleAppearance.screenEdge)
                    view.subtitleView?.applySubtitleAppearance(subtitleAppearance, hdrVideo)
                    view.subtitleView?.visibility = if (activeExternal != null || evaluating) View.GONE else View.VISIBLE
                },
                modifier = Modifier.fillMaxSize(),
            )
            activeExternal?.let { ExternalSubtitleOverlay(exoPlayer, it, subtitleTiming, subtitleAppearance, hdrVideo) }
        }

        // Lo flotante va por encima de la barra y los botones cuando se ven.
        val aboveControls = with(androidx.compose.ui.platform.LocalDensity.current) { controlsHeightPx.toDp() }
            .let { if (it > 0.dp) it + CONTROLS_BOTTOM + 14.dp else 176.dp }
        val pillBottom by animateDpAsState(if (controlsVisible) aboveControls else 48.dp, label = "pillBottom")
        if (state == PlayerUiState.Playing) {
            AnimatedVisibility(visible = controlsVisible && !syncOpen, enter = fadeIn(), exit = fadeOut()) {
                ControlsOverlay(
                    title = title,
                    videoInfo = videoInfo,
                    playback = playback,
                    scrubMs = scrubMs,
                    pendingMs = pendingSeekMs,
                    storyboard = storyboard,
                    thumbnailsEnabled = thumbnailsEnabled,
                    chapters = chapters,
                    speed = playbackSpeed,
                    buttons = buttons,
                    focusedButton = focusedButton,
                    glass = glassButtons,
                    onBottomHeight = { controlsHeightPx = it },
                    onButtonTap = { index ->
                        buttons.getOrNull(index)?.onClick?.invoke()
                        showControls()
                    },
                    pauseInfo = pauseInfo.takeIf { pauseInfoVisible }?.let { shown ->
                        { PauseInfo(pause.title, pause.chapter, shown, arrivedFrom) }
                    },
                )
            }
            CreditSceneCard(
                scene = creditScene,
                visible = creditSceneVisible && !scrubbing && !pauseInfoVisible && !tracksOpen && !syncOpen,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = pillBottom),
            )
            seekFeedback?.let {
                Text(
                    text = it,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.55f), AppShapes.Small)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        if (syncOpen && state == PlayerUiState.Playing) {
            SubtitleSyncBar(timing = subtitleTiming, status = syncStatus, modifier = Modifier.align(Alignment.TopCenter))
        }

        if (state == PlayerUiState.Playing && !syncOpen) {
            notice?.let {
                Text(
                    text = it,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 40.dp)
                        .clip(AppShapes.Dialog)
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        if (arrivedFrom != null && playback.paused && !pauseInfoVisible && !scrubbing && !tracksOpen) {
            Text(
                text = localizedStringResource(StringsR.string.handoff_arrived, arrivedFrom),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.7f), AppShapes.Dialog)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        if (handoffOpen) {
            HandoffPanel(
                viewModel = handoff,
                snapshot = viewModel::snapshotForHandoff,
                onClose = { handoffOpen = false },
                onDone = onBack,
            )
        }

        if (tracksOpen && state == PlayerUiState.Playing) {
            player?.let {
                TracksPanel(
                    player = it,
                    external = externalSubs,
                    onSearchExternal = { lang -> viewModel.searchExternalSubtitles(lang) },
                    onPickExternal = { sub -> viewModel.downloadExternalSubtitle(sub) },
                    onCloseExternal = { viewModel.resetExternalSubtitles() },
                    externalLabel = activeExternal?.label,
                    syncDetail = syncStatus.describe(texts).ifBlank { subtitleTiming.describe(texts) },
                    appearance = subtitleAppearance,
                    onAppearanceChange = viewModel::setSubtitleAppearance,
                    onExternalOff = { viewModel.disableExternalSubtitle() },
                    onManualSubtitleSelection = viewModel::onManualSubtitleSelection,
                    onOpenSync = {
                        tracksOpen = false
                        syncOpen = true
                    },
                    playbackSpeed = playbackSpeed,
                    videoFit = videoFit,
                    onCycleVideoFit = viewModel::cycleVideoFit,
                    cardStyle = tracksPanelCard,
                    onCycleSpeed = viewModel::cyclePlaybackSpeed,
                    sleepTimer = sleepTimer,
                    sleepTimerRemainingMinutes = sleepTimerRemainingMinutes,
                    onCycleSleepTimer = viewModel::cycleSleepTimer,
                    onAudioSelected = viewModel::rememberAudioLanguage,
                    onSubtitleSelected = viewModel::rememberSubtitleLanguage,
                    onSubtitlesOff = viewModel::rememberSubtitlesOff,
                    onHandoff = {
                        tracksOpen = false
                        player?.pause()
                        handoffOpen = true
                    },
                    audioDelayMs = audioDelayMs,
                    onShiftAudioDelay = viewModel::shiftAudioDelay,
                    chapters = chapters,
                    onChapter = { chapter ->
                        it.seekTo(chapter.startMs)
                        tracksOpen = false
                        showControls()
                    },
                    hdr = hdrVideo,
                )
            }
        }

        if (episodesOpen && state == PlayerUiState.Playing) {
            EpisodePanel(
                viewModel = episodePanel,
                onPick = { next ->
                    episodesOpen = false
                    viewModel.openEpisode(next)
                },
                onClose = { episodesOpen = false },
            )
        }

        val pillModifier = Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = pillBottom)
        // Mientras se busca con las miniaturas no se enseña: OK salta a ese punto.
        if (state == PlayerUiState.Playing && !tracksOpen && !episodesOpen && scrubMs == null) {
            (nextUp as? NextUpUiState.Showing)?.let { next ->
                val target = if (next.secondsLeft <= NEXT_FILL_SECONDS) 1f - next.secondsLeft / NEXT_FILL_SECONDS.toFloat() else 0f
                val fill by animateFloatAsState(target, animationSpec = tween(500, easing = LinearEasing), label = "nextFill")
                PlayerPill(localizedStringResource(StringsR.string.player_next_episode), AppIcons.SkipNext, fill, pillSelected, ::pressPill, pillModifier)
            }
            if (skipVisible) {
                (skipPrompt as? SkipPromptUiState.Showing)?.let { skip ->
                    PlayerPill(skip.label, AppIcons.FastForward, null, pillSelected, ::pressPill, pillModifier)
                }
            }
        }
        if (state == PlayerUiState.Playing && !tracksOpen && !syncOpen && !episodesOpen) {
            RatingCard(ratingPrompt, Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = pillBottom))
        }

        if (state == PlayerUiState.Playing && playback.buffering && scrubMs == null) {
            var slow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(SLOW_BUFFER_MS)
                slow = true
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center),
            ) {
                CircularProgressIndicator(color = AppColors.Accent, modifier = Modifier.size(48.dp))
                if (slow) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        localizedStringResource(StringsR.string.player_slow_connection),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        when (val s = state) {
            is PlayerUiState.Resolving -> StatusOverlay(title = title, message = s.message, loading = true)
            is PlayerUiState.Error -> StatusOverlay(title = title, message = s.message, loading = false)
            PlayerUiState.Playing -> Unit
        }
        // Con pantalla táctil no hay botón Atrás en el mando: uno arriba a la izquierda para salir del vídeo.
        val touch = androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Touch
        if (touch && (controlsVisible || state !is PlayerUiState.Playing)) {
            Text(
                "←",
                color = Color.White,
                fontSize = 34.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape)
                    .pointerInput(Unit) { detectTapGestures(onTap = { onBack() }) }
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

private val CONTROLS_BOTTOM = 32.dp

internal enum class PlayerPillKind { NEXT, SKIP }

/**
 * Si OK pulsa el botón flotante. «Siguiente episodio» hay que marcarlo antes con ▲: quien quería pausar en los créditos
 * se iba al capítulo siguiente. «Omitir» sale ya marcado, salvo con los controles a la vista, donde OK es pausa.
 */
internal fun isPillSelected(pill: PlayerPillKind?, focused: Boolean, controlsVisible: Boolean): Boolean = when (pill) {
    null -> false
    PlayerPillKind.NEXT -> focused
    PlayerPillKind.SKIP -> focused || !controlsVisible
}

private const val NEXT_FILL_SECONDS = 10
private const val SKIP_VISIBLE_MS = 10_000L
private const val SLOW_BUFFER_MS = 8_000L

@Composable
private fun PlayerPill(
    text: String,
    icon: ImageVector,
    fill: Float?,
    selected: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    val content = if (selected) Color.Black else Color.White
    val press by androidx.compose.runtime.rememberUpdatedState(onTap)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(if (selected) Color.White else Color.Black.copy(alpha = 0.62f))
            .drawBehind {
                if (fill != null && fill > 0f) drawRect(content.copy(alpha = 0.28f), size = size.copy(width = size.width * fill))
            }
            .border(1.5.dp, Color.White.copy(alpha = 0.9f), shape)
            .pointerInput(Unit) { detectTapGestures(onTap = { press() }) }
            .padding(start = 14.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
    ) {
        // Sin marcar, la flecha dice cómo llegar a él con el mando.
        if (!selected) {
            Text("▲", color = content.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(8.dp))
        }
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = content, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
    }
}

/**
 * A dónde lleva mover [from] en [step]. Hacia delante se queda unos segundos antes del final: llegar al final exacto
 * daba el capítulo por visto y saltaba al siguiente (o cerraba el vídeo) sin querer.
 */
internal fun seekTarget(from: Long, step: Long, durationMs: Long): Long {
    if (durationMs <= 0) return (from + step).coerceAtLeast(0L)
    val last = maxOf(from.coerceAtMost(durationMs), durationMs - SEEK_END_MARGIN_MS)
    return (from + step).coerceIn(0L, last.coerceAtLeast(0L))
}

private const val SEEK_END_MARGIN_MS = 5_000L
private const val SEEK_COMMIT_MS = 300L
private val NO_REPEAT_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar)
private const val SEEK_SETTLE_MS = 450L
private const val KEEP_AWAKE_PAUSED_MS = 5 * 60_000L
private const val PAUSE_INFO_DELAY_MS = 600L
private const val PAUSE_INFO_PRELOAD_MS = 9_000L
private const val CREDIT_SCENE_VISIBLE_MS = 15_000L

private fun seekStepMs(repeatCount: Int): Long = when {
    repeatCount > 20 -> 60_000L
    repeatCount > 5 -> 30_000L
    else -> 10_000L
}

@Stable
private class PlaybackState {
    var isPlaying by mutableStateOf(false)
    /** Lo que se quiere: en marcha aunque ahora espere datos (con poca red isPlaying es falso y no es una pausa). */
    var playWhenReady by mutableStateOf(false)
    var buffering by mutableStateOf(false)

    /** Parado a propósito, no porque esté cargando. */
    var paused by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
}

private fun Player.isPaused() = !playWhenReady && playbackState == Player.STATE_READY

@Composable
private fun rememberPlaybackState(player: ExoPlayer?): PlaybackState {
    val state = remember { PlaybackState() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.isPlaying = isPlaying
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                state.playWhenReady = playWhenReady
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                state.buffering = playbackState == Player.STATE_BUFFERING
            }
            override fun onEvents(player: Player, events: Player.Events) {
                state.paused = player.isPaused()
            }
        }
        player?.addListener(listener)
        state.isPlaying = player?.isPlaying == true
        state.playWhenReady = player?.playWhenReady == true
        state.buffering = player?.playbackState == Player.STATE_BUFFERING
        state.paused = player?.isPaused() == true
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            player?.let {
                state.positionMs = it.currentPosition
                state.durationMs = it.duration.coerceAtLeast(0L)
                state.bufferedMs = it.bufferedPosition
            }
            delay(500)
        }
    }
    return state
}

@Composable
private fun ControlsOverlay(
    title: String,
    videoInfo: PlaybackVideoInfo?,
    playback: PlaybackState,
    scrubMs: Long?,
    pendingMs: Long?,
    storyboard: Storyboard?,
    thumbnailsEnabled: Boolean,
    chapters: List<com.shieldstream.tv.media.mkv.MediaChapter>,
    speed: Float,
    buttons: List<PlayerButton> = emptyList(),
    focusedButton: Int? = null,
    glass: Boolean = true,
    onBottomHeight: (Int) -> Unit = {},
    onButtonTap: (Int) -> Unit = {},
    /** En pausa: qué se está viendo y el reparto, encima de la barra y en lugar del título de arriba. */
    pauseInfo: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? = null,
) {
    val texts = rememberTexts()
    val shownMs = scrubMs ?: pendingMs ?: playback.positionMs
    Box(Modifier.fillMaxSize()) {
        // La última se queda mientras se apaga: si no, los datos desaparecían de golpe.
        var lastPauseInfo by remember { mutableStateOf(pauseInfo) }
        if (pauseInfo != null) lastPauseInfo = pauseInfo
        val pauseAlpha by animateFloatAsState(if (pauseInfo != null) 1f else 0f, tween(if (pauseInfo != null) 260 else 120), label = "pauseInfo")
        if (pauseAlpha > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = pauseAlpha }.background(PauseShade))
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))),
        )
        if (pauseInfo == null) Column(
            Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 28.dp, end = 48.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            videoInfo?.let {
                Spacer(Modifier.height(8.dp))
                PlaybackMediaBadges(it)
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = CONTROLS_BOTTOM),
        ) {
            if (pauseAlpha > 0f && scrubMs == null) {
                Column(Modifier.graphicsLayer { alpha = pauseAlpha }) { lastPauseInfo?.invoke(this) }
            }
            if (scrubMs != null) {
                SeekThumbnailStrip(storyboard = storyboard, targetMs = scrubMs, durationMs = playback.durationMs)
                Spacer(Modifier.height(18.dp))
            }
            Column(Modifier.onSizeChanged { onBottomHeight(it.height) }) {
                SeekBar(playback, shownMs, chapters)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (playback.playWhenReady) AppIcons.Pause else AppIcons.Play,
                        contentDescription = if (playback.playWhenReady) localizedStringResource(StringsR.string.player_pause) else localizedStringResource(StringsR.string.player_play),
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = formatTime(shownMs),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    chapterTitle(chapters, chapterIndexAt(chapters, shownMs), texts).takeIf { it.isNotBlank() }?.let {
                        Text(
                            text = "  ·  $it",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = when {
                            scrubMs != null -> localizedStringResource(StringsR.string.player_ok_jump_here_back_return)
                            focusedButton != null -> localizedStringResource(StringsR.string.player_buttons_hint)
                            thumbnailsEnabled -> localizedStringResource(StringsR.string.player_ok_pause_seek_audio_subtitles)
                            else -> localizedStringResource(StringsR.string.player_ok_pause_10_s_audio_subtitles)
                        },
                        color = Color.White.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.width(24.dp))
                    Text(
                        text = if (playback.durationMs > 0) "-" + formatTime(playback.durationMs - shownMs) else "",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    com.shieldstream.tv.ui.component.rememberEndsAt(((playback.durationMs - shownMs) / speed).toLong())?.let {
                        Text(
                            text = "  ·  " + localizedStringResource(StringsR.string.details_ends_at, it),
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (buttons.isNotEmpty() && scrubMs == null) {
                    Spacer(Modifier.height(14.dp))
                    PlayerButtonRow(buttons, focusedButton, glass, onButtonTap)
                }
            }
        }
    }
}

/** Un botón de la fila de debajo de la barra de reproducción. */
internal data class PlayerButton(val label: String, val onClick: () -> Unit)

/**
 * Fila de botones de cristal (o opacos con «Interfaz ligera»). El foco lo lleva el reproductor con las flechas, no
 * el sistema: así ◀ ▶ siguen buscando en la barra hasta que se baja a la fila. En pantallas táctiles se tocan.
 */
@Composable
private fun PlayerButtonRow(buttons: List<PlayerButton>, focused: Int?, glass: Boolean, onTap: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        buttons.forEachIndexed { index, button ->
            val isFocused = index == focused
            val shape = RoundedCornerShape(50)
            val fill = when {
                glass && isFocused -> Color.White.copy(alpha = 0.38f)
                glass -> Color.White.copy(alpha = 0.14f)
                isFocused -> Color.White
                else -> Color(0xFF2A2A2A)
            }
            val borderColor = when {
                glass && isFocused -> Color.White.copy(alpha = 0.75f)
                glass -> Color.White.copy(alpha = 0.28f)
                else -> Color.Transparent
            }
            Text(
                text = button.label,
                color = if (!glass && isFocused) Color.Black else Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Normal),
                maxLines = 1,
                modifier = Modifier
                    .clip(shape)
                    .background(fill)
                    .border(1.dp, borderColor, shape)
                    .pointerInput(index) { detectTapGestures(onTap = { onTap(index) }) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

private val PauseShade = Brush.horizontalGradient(
    0f to Color.Black.copy(alpha = 0.78f),
    0.6f to Color.Black.copy(alpha = 0.5f),
    1f to Color.Black.copy(alpha = 0.3f),
)

/**
 * Fraction of [durationMs] covered by [ms], or null while the duration is unknown (0 or less).
 * Without this guard an unknown duration made any position render as a full bar.
 */
internal fun seekFraction(ms: Long, durationMs: Long): Float? =
    if (durationMs > 0) (ms.toFloat() / durationMs).coerceIn(0f, 1f) else null

@Composable
private fun SeekBar(playback: PlaybackState, positionMs: Long, chapters: List<com.shieldstream.tv.media.mkv.MediaChapter>) {
    val played = seekFraction(positionMs, playback.durationMs)
    val buffered = seekFraction(playback.bufferedMs, playback.durationMs)
    BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f)))
        if (played != null && buffered != null) {
            Box(Modifier.fillMaxWidth(buffered).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.45f)))
            Box(Modifier.fillMaxWidth(played).height(4.dp).clip(RoundedCornerShape(2.dp)).background(AppColors.Accent))
            // Un corte fino en la barra donde empieza cada capítulo.
            chapters.drop(1).forEach { chapter ->
                seekFraction(chapter.startMs, playback.durationMs)?.let { at ->
                    Box(Modifier.offset(x = maxWidth * at - 1.dp).width(2.dp).height(4.dp).background(Color.Black.copy(alpha = 0.75f)))
                }
            }
            Box(
                Modifier
                    .offset(x = maxWidth * played - 7.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(AppColors.Accent),
            )
        }
    }
}

@Composable
private fun StatusOverlay(title: String, message: String, loading: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
        }
        if (loading) {
            CircularProgressIndicator(color = AppColors.Accent, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = message,
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 640.dp),
        )
        if (!loading) {
            Spacer(Modifier.height(16.dp))
            Text(localizedStringResource(StringsR.string.player_press_back_to_pick_another_source), color = Color(0xFFB3B3B3), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun PlaybackVideoInfo?.isHdr(): Boolean = this != null && hdrType != com.shieldstream.tv.model.HdrType.SDR

/** Ajuste fino de los subtítulos con ◀ ▶ (antes 100 ms); ▼ ▲ siguen moviendo 1 s. */
private const val SUBTITLE_FINE_STEP_MS = 50L

/** Tarjeta discreta para puntuar en Trakt al terminar: no pausa ni tapa la imagen. */
@Composable
private fun RatingCard(state: RatingPromptState, modifier: Modifier = Modifier) {
    val shape = AppShapes.Card
    val visible = state !is RatingPromptState.Hidden
    if (!visible) return
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(max = 460.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.72f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            .padding(horizontal = 22.dp, vertical = 16.dp),
    ) {
        when (state) {
            is RatingPromptState.Showing -> {
                Text(
                    text = localizedStringResource(StringsR.string.player_rate_title, state.title),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (star in 1..10) {
                        Icon(
                            imageVector = AppIcons.Star,
                            contentDescription = null,
                            tint = if (star <= state.value) AppColors.Accent else Color.White.copy(alpha = 0.22f),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        state.saving -> localizedStringResource(StringsR.string.player_rate_saving)
                        state.failed -> localizedStringResource(StringsR.string.player_rate_failed)
                        else -> localizedStringResource(StringsR.string.player_rate_hint, state.value)
                    },
                    color = if (state.failed) AppColors.Error else Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            is RatingPromptState.Saved -> Text(
                text = localizedStringResource(StringsR.string.player_rate_saved, state.value),
                color = Color.White,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            RatingPromptState.Hidden -> Unit
        }
    }
}
