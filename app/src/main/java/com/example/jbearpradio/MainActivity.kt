package com.example.jbearpradio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.jbearpradio.ui.theme.BackgroundDark
import com.example.jbearpradio.ui.theme.BackgroundGradientTop
import com.example.jbearpradio.ui.theme.JbearpRadioTheme
import com.example.jbearpradio.ui.theme.RadioRed
import com.example.jbearpradio.ui.theme.SurfaceDark
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* sin acción */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JbearpRadioTheme {
                var showPermissionRationale by remember { mutableStateOf(needsNotificationPermission()) }

                if (showPermissionRationale) {
                    AlertDialog(
                        onDismissRequest = { showPermissionRationale = false },
                        title = { Text(stringResource(R.string.permission_rationale_title)) },
                        text = { Text(stringResource(R.string.permission_rationale_body)) },
                        confirmButton = {
                            TextButton(onClick = {
                                showPermissionRationale = false
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }) { Text(stringResource(R.string.permission_rationale_confirm)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { showPermissionRationale = false }) {
                                Text(stringResource(R.string.permission_rationale_dismiss))
                            }
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(BackgroundGradientTop, BackgroundDark)
                            )
                        )
                ) {
                    val context = LocalContext.current
                    val state by RadioService.state.collectAsState()
                    val songName by RadioService.songName.collectAsState()
                    val songHistory by RadioService.songHistory.collectAsState()
                    val volume by RadioService.volume.collectAsState()
                    val sleepTimerEndAtMillis by RadioService.sleepTimerEndAtMillis.collectAsState()

                    RadioScreen(
                        state = state,
                        songName = songName,
                        songHistory = songHistory,
                        volume = volume,
                        sleepTimerEndAtMillis = sleepTimerEndAtMillis,
                        onPlay = {
                            startService(
                                Intent(this@MainActivity, RadioService::class.java).apply { action = RadioService.ACTION_PLAY }
                            )
                        },
                        onPause = {
                            startService(
                                Intent(this@MainActivity, RadioService::class.java).apply { action = RadioService.ACTION_PAUSE }
                            )
                        },
                        onVolumeChange = { RadioService.setVolume(it) },
                        onSetSleepTimer = { minutes -> RadioService.scheduleSleepTimer(minutes) },
                        onCancelSleepTimer = { RadioService.cancelSleepTimer() },
                        onShare = {
                            val text = if (songName.isNotEmpty()) {
                                context.getString(R.string.share_text_with_song, songName)
                            } else {
                                context.getString(R.string.share_text_default)
                            }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, context.getString(R.string.share_chooser_title))
                            )
                        }
                    )
                }
            }
        }
    }

    private fun needsNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun RadioScreen(
    state: PlayerState,
    songName: String,
    songHistory: List<String>,
    volume: Float,
    sleepTimerEndAtMillis: Long?,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onShare: () -> Unit
) {
    val isStreaming = state == PlayerState.PLAYING || state == PlayerState.BUFFERING
    val isLoaded = isStreaming || state == PlayerState.PAUSED
    var showHistory by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.brand_jbearp),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = 2.sp
            )
            Text(
                text = stringResource(R.string.brand_radio),
                fontSize = 22.sp,
                fontWeight = FontWeight.Light,
                color = RadioRed,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            if (isStreaming) {
                LiveBadge()
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Album art — escala al 70% del ancho de pantalla
        Box(
            modifier = Modifier
                .fillMaxWidth(0.80f)
                .aspectRatio(1f)
                .shadow(
                    elevation = 20.dp,
                    shape = RoundedCornerShape(24.dp),
                    clip = false,
                    ambientColor = RadioRed.copy(alpha = 0.15f),
                    spotColor = RadioRed.copy(alpha = 0.40f)
                )
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(SurfaceDark, Color(0xFF161616))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (isLoaded) {
                Equalizer(isPlaying = state == PlayerState.PLAYING)
            } else {
                Box(contentAlignment = Alignment.Center) {
                    // Disco sutilmente más claro para separar el oso del fondo oscuro
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.66f)
                            .aspectRatio(1f)
                            .background(Color.White.copy(alpha = 0.06f), CircleShape)
                    )
                    Image(
                        painter = painterResource(R.drawable.ic_bear),
                        contentDescription = "jbearpRadio",
                        modifier = Modifier.fillMaxWidth(0.52f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(0.8f))

        // Song info
        val displayTitle = when (state) {
            PlayerState.BUFFERING -> stringResource(R.string.title_connecting)
            PlayerState.ERROR -> stringResource(R.string.title_error)
            PlayerState.NO_NETWORK -> stringResource(R.string.title_no_network)
            else -> songName.ifEmpty { stringResource(R.string.title_default) }
        }
        val isShowingSongName = displayTitle == songName && songName.isNotEmpty()

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = displayTitle,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                color = Color.White,
                maxLines = 1,
                modifier = if (isShowingSongName) Modifier.basicMarquee() else Modifier,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when (state) {
                    PlayerState.STOPPED -> stringResource(R.string.status_stopped)
                    PlayerState.BUFFERING -> stringResource(R.string.status_buffering)
                    PlayerState.PLAYING -> stringResource(R.string.status_playing)
                    PlayerState.PAUSED -> stringResource(R.string.status_paused)
                    PlayerState.ERROR -> stringResource(R.string.status_error)
                    PlayerState.NO_NETWORK -> stringResource(R.string.status_no_network)
                },
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.5f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.08f))
        )

        Spacer(modifier = Modifier.weight(0.8f))

        // Controls
        val buttonDescription = when {
            isStreaming -> stringResource(R.string.cd_pause)
            state == PlayerState.PAUSED -> stringResource(R.string.cd_resume)
            state == PlayerState.ERROR || state == PlayerState.NO_NETWORK -> stringResource(R.string.cd_retry)
            else -> stringResource(R.string.cd_play)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val buttonScale by animateFloatAsState(
                targetValue = if (isPressed) 0.90f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "buttonScale"
            )
            Box(contentAlignment = Alignment.Center) {
                if (isStreaming) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(RadioRed.copy(alpha = 0.25f), Color.Transparent)
                                ),
                                CircleShape
                            )
                    )
                }
                IconButton(
                    onClick = { if (isStreaming) onPause() else onPlay() },
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .scale(buttonScale)
                        .size(72.dp)
                        .background(
                            if (isStreaming) RadioRed else SurfaceDark,
                            CircleShape
                        )
                        .semantics { contentDescription = buttonDescription }
                ) {
                    if (isStreaming) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(Color.White, RoundedCornerShape(4.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (isLoaded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.volume_cd),
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.width(64.dp)
                )
                Slider(
                    value = volume,
                    onValueChange = onVolumeChange,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = RadioRed,
                        activeTrackColor = RadioRed
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextButton(onClick = onShare) { Text(stringResource(R.string.share_cd)) }
                TextButton(onClick = { showHistory = true }) { Text(stringResource(R.string.history_cd)) }
                TextButton(onClick = { showSleepTimerDialog = true }) { Text(stringResource(R.string.sleep_timer_title)) }
            }

            if (sleepTimerEndAtMillis != null) {
                var remainingText by remember { mutableStateOf("") }
                LaunchedEffect(sleepTimerEndAtMillis) {
                    while (true) {
                        val remainingMs = sleepTimerEndAtMillis - System.currentTimeMillis()
                        if (remainingMs <= 0) break
                        val minutes = remainingMs / 60_000
                        val seconds = (remainingMs / 1000) % 60
                        remainingText = "%d:%02d".format(minutes, seconds)
                        delay(1000)
                    }
                }
                Text(
                    text = stringResource(R.string.sleep_timer_active, remainingText),
                    fontSize = 12.sp,
                    color = RadioRed
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            confirmButton = {
                TextButton(onClick = { showHistory = false }) { Text(stringResource(R.string.close_cd)) }
            },
            title = { Text(stringResource(R.string.history_title)) },
            text = {
                if (songHistory.isEmpty()) {
                    Text(stringResource(R.string.history_empty))
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        songHistory.forEach { song ->
                            Text(song, modifier = Modifier.padding(vertical = 6.dp))
                        }
                    }
                }
            }
        )
    }

    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            confirmButton = {},
            title = { Text(stringResource(R.string.sleep_timer_title)) },
            text = {
                Column {
                    val options = listOf(
                        15 to R.string.sleep_timer_option_15,
                        30 to R.string.sleep_timer_option_30,
                        45 to R.string.sleep_timer_option_45,
                        60 to R.string.sleep_timer_option_60
                    )
                    options.forEach { (minutes, labelRes) ->
                        TextButton(onClick = {
                            onSetSleepTimer(minutes)
                            showSleepTimerDialog = false
                        }) { Text(stringResource(labelRes)) }
                    }
                    if (sleepTimerEndAtMillis != null) {
                        TextButton(onClick = {
                            onCancelSleepTimer()
                            showSleepTimerDialog = false
                        }) { Text(stringResource(R.string.sleep_timer_cancel)) }
                    }
                }
            }
        )
    }
}

@Composable
fun LiveBadge() {
    val transition = rememberInfiniteTransition(label = "liveDot")
    val alpha by transition.animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotAlpha"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(RadioRed.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(RadioRed.copy(alpha = alpha), CircleShape)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.live_badge),
            fontSize = 10.sp,
            color = RadioRed,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}

@Composable
fun Equalizer(isPlaying: Boolean) {
    val barCount = 5
    val transition = rememberInfiniteTransition(label = "eq")
    val speeds = listOf(400, 600, 350, 500, 450)
    val maxHeights = listOf(80.dp, 120.dp, 60.dp, 100.dp, 70.dp)

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0 until barCount) {
            val height by transition.animateFloat(
                initialValue = 12f,
                targetValue = maxHeights[i].value,
                animationSpec = infiniteRepeatable(
                    animation = tween(speeds[i], easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar$i"
            )
            EqualizerBar(height = if (isPlaying) height.dp else 12.dp)
        }
    }
}

@Composable
fun EqualizerBar(height: Dp) {
    Box(
        modifier = Modifier
            .width(14.dp)
            .height(height)
            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(RadioRed, RadioRed.copy(alpha = 0.4f))
                )
            )
    )
}
