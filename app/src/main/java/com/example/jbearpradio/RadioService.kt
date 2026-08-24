package com.example.jbearpradio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import com.example.jbearpradio.widget.RadioWidgetProvider
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

enum class PlayerState { STOPPED, BUFFERING, PLAYING, PAUSED, ERROR, NO_NETWORK }

class RadioService : MediaLibraryService() {

    private var player: ExoPlayer? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var pollJob: Job? = null
    private var reconnectJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var reconnectDelayMs = 3_000L
    private var isForegroundActive = false
    private var hasNetwork = true

    private lateinit var connectivityManager: ConnectivityManager
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    companion object {
        const val ACTION_PLAY = "com.example.jbearpradio.ACTION_PLAY"
        const val ACTION_PAUSE = "com.example.jbearpradio.ACTION_PAUSE"
        const val ACTION_STOP = "com.example.jbearpradio.ACTION_STOP"
        const val STREAM_URL = "https://blog.jbearp.com/radio/stream"

        private const val ROOT_ID = "root"
        private const val LIVE_ID = "live"
        private const val CHANNEL_ID = "radio_channel"
        private const val NOTIFICATION_ID = 1

        private val _state = MutableStateFlow(PlayerState.STOPPED)
        val state: StateFlow<PlayerState> = _state

        private val _songName = MutableStateFlow("")
        val songName: StateFlow<String> = _songName

        private val _songHistory = MutableStateFlow<List<String>>(emptyList())
        val songHistory: StateFlow<List<String>> = _songHistory

        private val _volume = MutableStateFlow(1f)
        val volume: StateFlow<Float> = _volume

        private val _sleepTimerEndAtMillis = MutableStateFlow<Long?>(null)
        val sleepTimerEndAtMillis: StateFlow<Long?> = _sleepTimerEndAtMillis

        private var instance: RadioService? = null

        fun setVolume(value: Float) {
            val clamped = value.coerceIn(0f, 1f)
            _volume.value = clamped
            instance?.player?.volume = clamped
        }

        fun scheduleSleepTimer(minutes: Int) {
            instance?.startSleepTimer(minutes)
        }

        fun cancelSleepTimer() {
            instance?.stopSleepTimerInternal()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        buildPlayer()
        registerNetworkCallback()
        instance = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    private val librarySessionCallback = object : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val rootItem = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.title_default))
                        .setIsPlayable(false)
                        .setIsBrowsable(true)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = if (parentId == ROOT_ID) ImmutableList.of(liveMediaItem()) else ImmutableList.of()
            return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                if (item.localConfiguration?.uri != null) item else liveMediaItem()
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }
    }

    private fun liveMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(LIVE_ID)
            .setUri(STREAM_URL)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(getString(R.string.title_default))
                    .setArtist(_songName.value.ifEmpty { getString(R.string.notification_default_song) })
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()

    private fun buildPlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Buffer amplio para streams en vivo: prioriza estabilidad sobre latencia,
        // reduciendo cortes cuando la red fluctúa.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 20_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 5_000
            )
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .setAudioAttributes(audioAttributes, true)
            .setLoadControl(loadControl)
            .build()
        exoPlayer.volume = _volume.value
        player = exoPlayer

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    _state.value = PlayerState.PLAYING
                    reconnectDelayMs = 3_000L
                    reconnectJob?.cancel()
                    reconnectJob = null
                    ensureForegroundStarted()
                } else if (exoPlayer.playbackState == Player.STATE_READY) {
                    _state.value = PlayerState.PAUSED
                    updateNotification()
                }
                updateWidget()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        _state.value = PlayerState.BUFFERING
                        ensureForegroundStarted()
                    }
                    Player.STATE_ENDED -> reconnect()
                    else -> Unit
                }
                updateWidget()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!hasNetwork) {
                    _state.value = PlayerState.NO_NETWORK
                    updateWidget()
                    return
                }
                _state.value = PlayerState.ERROR
                updateWidget()
                reconnectJob?.cancel()
                val delayMs = reconnectDelayMs
                reconnectDelayMs = minOf(reconnectDelayMs * 2, 30_000L)
                reconnectJob = scope.launch {
                    delay(delayMs)
                    withContext(Dispatchers.Main) {
                        if (_state.value == PlayerState.ERROR) reconnect()
                    }
                }
            }
        })

        mediaLibrarySession = MediaLibrarySession.Builder(this, exoPlayer, librarySessionCallback)
            .setSessionActivity(openAppPendingIntent())
            .build()
    }

    private fun registerNetworkCallback() {
        connectivityManager = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch(Dispatchers.Main) {
                    hasNetwork = true
                    if (_state.value == PlayerState.NO_NETWORK) {
                        reconnectDelayMs = 3_000L
                        reconnect()
                    }
                }
            }

            override fun onLost(network: Network) {
                scope.launch(Dispatchers.Main) {
                    hasNetwork = false
                    if (_state.value == PlayerState.PLAYING ||
                        _state.value == PlayerState.BUFFERING ||
                        _state.value == PlayerState.ERROR
                    ) {
                        reconnectJob?.cancel()
                        reconnectJob = null
                        player?.stop()
                        _state.value = PlayerState.NO_NETWORK
                        updateWidget()
                    }
                }
            }
        }
        networkCallback = callback
        connectivityManager.registerNetworkCallback(request, callback)
    }

    private fun reconnect() {
        player?.let {
            it.setMediaItem(liveMediaItem())
            it.prepare()
            it.play()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> startPlayback()
            ACTION_PAUSE -> pausePlayback()
            ACTION_STOP -> stopPlayback()
        }
        return START_NOT_STICKY
    }

    private fun startPlayback() {
        val p = player ?: return
        if (p.isPlaying) return
        if (!hasNetwork) {
            _state.value = PlayerState.NO_NETWORK
            updateWidget()
            return
        }

        if (p.playbackState == Player.STATE_READY) {
            p.play()
        } else {
            _state.value = PlayerState.BUFFERING
            p.setMediaItem(liveMediaItem())
            p.prepare()
            p.play()
        }

        ensureForegroundStarted()
        updateWidget()
    }

    private fun ensureForegroundStarted() {
        if (isForegroundActive) {
            updateNotification()
            return
        }
        isForegroundActive = true
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startSongPolling()
    }

    private fun pausePlayback() {
        // En vivo: pausar libera el audio; al reanudar se vuelve a bufferizar.
        // El listener onIsPlayingChanged fija el estado PAUSED y refresca la notificación.
        player?.pause()
    }

    private fun stopPlayback() {
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectDelayMs = 3_000L
        stopSleepTimerInternal()
        pollJob?.cancel()
        player?.stop()
        _state.value = PlayerState.STOPPED
        _songName.value = ""
        isForegroundActive = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        updateWidget()
    }

    private fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        val endAt = System.currentTimeMillis() + minutes * 60_000L
        _sleepTimerEndAtMillis.value = endAt
        sleepTimerJob = scope.launch {
            delay(minutes * 60_000L)
            withContext(Dispatchers.Main) {
                _sleepTimerEndAtMillis.value = null
                stopPlayback()
            }
        }
    }

    private fun stopSleepTimerInternal() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerEndAtMillis.value = null
    }

    private fun startSongPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            var failCount = 0
            while (true) {
                val name = fetchSongName()
                if (name.isNotEmpty()) {
                    failCount = 0
                    if (name != _songName.value) {
                        _songName.value = name
                        addToHistory(name)
                        updateNotification()
                        updateWidget()
                    }
                } else {
                    failCount++
                }
                delay(when {
                    failCount >= 3 -> 60_000L
                    failCount >= 1 -> 40_000L
                    else -> 20_000L
                })
            }
        }
    }

    private fun addToHistory(name: String) {
        val current = _songHistory.value
        if (current.firstOrNull() == name) return
        _songHistory.value = (listOf(name) + current).take(10)
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification())
    }

    private fun updateWidget() {
        RadioWidgetProvider.updateAll(this)
    }

    private fun fetchSongName(): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(STREAM_URL).openConnection() as HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Connection", "close")
            conn.connect()
            SongNameFormatter.clean(conn.getHeaderField("X-Song-Name") ?: "")
        } catch (e: Exception) {
            ""
        } finally {
            conn?.disconnect()
        }
    }

    private fun openAppPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE
    )

    private fun buildNotification(): Notification {
        val stopIntent = servicePendingIntent(1, ACTION_STOP)
        val isActive = _state.value == PlayerState.PLAYING || _state.value == PlayerState.BUFFERING

        val toggleAction = if (isActive) {
            NotificationCompat.Action(
                android.R.drawable.ic_media_pause, getString(R.string.notification_action_pause),
                servicePendingIntent(2, ACTION_PAUSE)
            )
        } else {
            NotificationCompat.Action(
                android.R.drawable.ic_media_play, getString(R.string.notification_action_play),
                servicePendingIntent(3, ACTION_PLAY)
            )
        }
        val stopAction = NotificationCompat.Action(
            android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.notification_action_stop), stopIntent
        )

        val song = _songName.value.ifEmpty { getString(R.string.notification_default_song) }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(song)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openAppPendingIntent())
            .addAction(toggleAction)
            .addAction(stopAction)
            .setStyle(
                MediaStyleNotificationHelper.MediaStyle(mediaLibrarySession!!)
                    .setShowActionsInCompactView(0, 1)
            )
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent =
        PendingIntent.getService(
            this, requestCode,
            Intent(this, RadioService::class.java).apply { this.action = action },
            PendingIntent.FLAG_IMMUTABLE
        )

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = getString(R.string.notification_channel_desc) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onDestroy() {
        instance = null
        reconnectJob?.cancel()
        pollJob?.cancel()
        sleepTimerJob?.cancel()
        networkCallback?.let { connectivityManager.unregisterNetworkCallback(it) }
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        player?.release()
        player = null
        _state.value = PlayerState.STOPPED
        isForegroundActive = false
        updateWidget()
        super.onDestroy()
    }
}
