package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.OratorVoice
import com.example.audio.FallbackArabicTtsController
import com.example.audio.OratorWavePlayer
import com.example.data.AiVideoLesson
import com.example.data.CourseRepository
import com.example.data.VideoCategory
import com.example.data.VideoScene
import com.example.data.VisualStageType
import com.example.ui.CustomVideoUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(
    customVideoState: CustomVideoUiState,
    selectedOratorVoice: OratorVoice,
    onSelectOratorVoice: (OratorVoice) -> Unit,
    onSynthesizeOratorAudio: suspend (String, OratorVoice) -> ByteArray?,
    onPrefetchOratorAudio: (String, OratorVoice) -> Unit,
    onGenerateCustomVideo: (String) -> Unit,
    onClearCustomVideo: () -> Unit,
    onAskTutorAboutVideo: (AiVideoLesson) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedCategory by rememberSaveable { mutableStateOf(VideoCategory.ALL) }
    var activeVideo by remember { mutableStateOf<AiVideoLesson?>(null) }
    var customTopicInput by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(customVideoState) {
        if (customVideoState is CustomVideoUiState.Ready) {
            activeVideo = customVideoState.lesson
            onClearCustomVideo()
        }
    }

    val filteredVideos = remember(selectedCategory) {
        if (selectedCategory == VideoCategory.ALL) {
            CourseRepository.videoLessons
        } else {
            CourseRepository.videoLessons.filter { it.category == selectedCategory }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OndemandVideo,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "أفلامٌ تعليميةٌ ومشاهدُ معرفية",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    text = "مشاهدُ مصوّرةٌ بصوتٍ بشريٍّ بليغٍ يُلقي الفكرة بأداء كبار المتحدّثين وبأسلوبٍ عربيٍّ أصيل.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Custom AI Video Lesson Generator
        item {
            CustomVideoGeneratorCard(
                topic = customTopicInput,
                onTopicChange = { customTopicInput = it },
                state = customVideoState,
                onGenerate = { onGenerateCustomVideo(customTopicInput) },
                onQuickTopic = { preset ->
                    customTopicInput = preset
                    onGenerateCustomVideo(preset)
                },
                modifier = Modifier.widthIn(max = 720.dp)
            )
        }

        item {
            Row(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("video_filter_${cat.name}")
                    )
                }
            }
        }

        items(filteredVideos, key = { it.id }) { video ->
            VideoLessonCard(
                video = video,
                onPlayInApp = { activeVideo = video },
                modifier = Modifier.widthIn(max = 720.dp)
            )
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    val currentPlaying = activeVideo
    if (currentPlaying != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeVideo = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            InAppVideoPlayerSheet(
                video = currentPlaying,
                selectedOratorVoice = selectedOratorVoice,
                onSelectOratorVoice = onSelectOratorVoice,
                onSynthesizeOratorAudio = onSynthesizeOratorAudio,
                onPrefetchOratorAudio = onPrefetchOratorAudio,
                onClose = { activeVideo = null },
                onAskTutor = {
                    val v = currentPlaying
                    activeVideo = null
                    onAskTutorAboutVideo(v)
                }
            )
        }
    }
}

@Composable
private fun CustomVideoGeneratorCard(
    topic: String,
    onTopicChange: (String) -> Unit,
    state: CustomVideoUiState,
    onGenerate: () -> Unit,
    onQuickTopic: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val quickTopics = listOf(
        "كيف أصنع موقعاً إلكترونياً بالذكاء الاصطناعي وأبيعه؟",
        "ما أهم الأدوات لبناء التطبيقات والمواقع والربح منها؟",
        "كيف أربح من الأتمتة وبناء الأدوات الذكية؟",
        "ماذا أستطيع أن أصنع بالذكاء الاصطناعي وأبيع منه؟"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = "أعِدّ فيلماً مصوّراً من فكرتك",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "دوّن الفكرة التي تشغل بالك، ليُصاغ لك فيلمٌ من أربعة مشاهدَ متماسكةٍ بصوتٍ خطابيٍّ بشريٍّ وبلاغةٍ واضحة.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickTopics.forEach { preset ->
                    SuggestionChip(
                        onClick = { onQuickTopic(preset) },
                        label = { Text(preset) }
                    )
                }
            }

            OutlinedTextField(
                value = topic,
                onValueChange = onTopicChange,
                placeholder = { Text("مثال: اشرح لي كيف يولّد الذكاء الاصطناعي الصور والمقاطع...") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_video_topic_input")
            )

            Button(
                onClick = onGenerate,
                enabled = topic.isNotBlank() && state !is CustomVideoUiState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("generate_video_button")
            ) {
                if (state is CustomVideoUiState.Loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("جارٍ إعداد المشاهد والصوت...")
                } else {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("أنشئ الدرس المرئي وشغّله")
                }
            }

            if (state is CustomVideoUiState.Error) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun VideoLessonCard(
    video: AiVideoLesson,
    onPlayInApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("video_card_${video.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            // Stylized 16:9 interactive preview header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(155.dp)
                    .clickable(onClick = onPlayInApp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0B132B),
                                Color(0xFF1E3A8A),
                                Color(0xFF0F766E)
                            )
                        )
                    )
            ) {
                AnimatedStageCanvas(
                    stageType = video.scenes.firstOrNull()?.stageType ?: VisualStageType.NEURAL_NODES,
                    isAnimating = false,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                )

                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(50.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                ) {
                    Text(
                        text = video.languageBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFBBF24),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(50.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Text(
                        text = video.durationLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "تشغيل الشرح المرئي",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = video.creator,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = video.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onPlayInApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("play_in_app_${video.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("شاهد الدرس الآن")
                }
            }
        }
    }
}

@Composable
private fun InAppVideoPlayerSheet(
    video: AiVideoLesson,
    selectedOratorVoice: OratorVoice,
    onSelectOratorVoice: (OratorVoice) -> Unit,
    onSynthesizeOratorAudio: suspend (String, OratorVoice) -> ByteArray?,
    onPrefetchOratorAudio: (String, OratorVoice) -> Unit,
    onClose: () -> Unit,
    onAskTutor: () -> Unit
) {
    val context = LocalContext.current
    var currentSceneIndex by remember(video.id) { mutableIntStateOf(0) }
    var isPlaying by remember(video.id) { mutableStateOf(true) }
    var isMuted by remember(video.id) { mutableStateOf(false) }
    var isPreparingAudio by remember(video.id) { mutableStateOf(false) }
    var isUsingHumanOrator by remember(video.id) { mutableStateOf(true) }
    var playbackCompleted by remember(video.id) { mutableStateOf(false) }
    var replayNonce by remember(video.id) { mutableIntStateOf(0) }
    var fallbackTtsReady by remember { mutableStateOf(false) }

    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val currentIsMuted by rememberUpdatedState(isMuted)

    val scenes = video.scenes
    val currentScene = scenes.getOrElse(currentSceneIndex) { scenes.first() }

    val wavePlayer = remember(context) { OratorWavePlayer(context) }
    val fallbackTts = remember(context) {
        FallbackArabicTtsController(context) { ready ->
            fallbackTtsReady = ready
        }
    }

    DisposableEffect(context) {
        onDispose {
            wavePlayer.cleanup()
            fallbackTts.shutdown()
        }
    }

    LaunchedEffect(isPlaying) {
        wavePlayer.setPaused(!isPlaying)
        if (!isPlaying) {
            fallbackTts.stop()
        }
    }

    LaunchedEffect(isMuted) {
        wavePlayer.setMuted(isMuted)
    }

    LaunchedEffect(video.id, currentSceneIndex, selectedOratorVoice, replayNonce) {
        playbackCompleted = false
        wavePlayer.stopAndRelease()
        fallbackTts.stop()

        scenes.getOrNull(currentSceneIndex + 1)?.let { nextScene ->
            onPrefetchOratorAudio(nextScene.spokenArabic, selectedOratorVoice)
        }

        isPreparingAudio = true
        val wavBytes = onSynthesizeOratorAudio(currentScene.spokenArabic, selectedOratorVoice)
        isPreparingAudio = false

        var neuralCompleted = false
        if (wavBytes != null) {
            isUsingHumanOrator = true
            neuralCompleted = wavePlayer.playAndAwait(
                wavBytes = wavBytes,
                shouldStartImmediately = currentIsPlaying,
                initiallyMuted = currentIsMuted
            )
            if (neuralCompleted && currentIsPlaying) {
                delay(450L)
            }
        }

        if (!neuralCompleted) {
            isUsingHumanOrator = false
            while (true) {
                while (!currentIsPlaying) {
                    delay(150L)
                }
                var finishedCleanly = false
                if (!currentIsMuted && fallbackTtsReady) {
                    val spokeOk = fallbackTts.speakAndAwait(
                        spokenText = currentScene.spokenArabic,
                        utteranceId = "scene_${video.id}_$currentSceneIndex",
                        isPlayingProvider = { currentIsPlaying && !currentIsMuted }
                    )
                    if (spokeOk && currentIsPlaying) {
                        delay(450L)
                        finishedCleanly = true
                    }
                } else {
                    val wordCount = currentScene.narrationArabic.split(" ").size.coerceAtLeast(6)
                    val durationMs = (wordCount * 520L).coerceIn(5_500L, 16_000L)
                    var elapsed = 0L
                    while (elapsed < durationMs && currentIsPlaying) {
                        delay(200L)
                        elapsed += 200L
                    }
                    finishedCleanly = elapsed >= durationMs
                }
                if (finishedCleanly) break
            }
        }

        if (currentIsPlaying) {
            if (currentSceneIndex < scenes.lastIndex) {
                currentSceneIndex += 1
            } else {
                playbackCompleted = true
                isPlaying = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "مشهد ${currentSceneIndex + 1} من ${scenes.size} · ${currentScene.sceneTitle}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onClose) {
                Icon(imageVector = Icons.Outlined.Close, contentDescription = "إغلاق المشغل")
            }
        }

        // 16:10.5 Cinema Stage for generous, bold Arabic subtitles
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10.5f)
                .clip(MaterialTheme.shapes.large)
                .background(Color(0xFF090E1A))
        ) {
            AnimatedStageCanvas(
                stageType = currentScene.stageType,
                isAnimating = isPlaying,
                modifier = Modifier.fillMaxSize()
            )

            AnimatedContent(
                targetState = currentScene,
                label = "scene_overlay",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) { scene ->
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        Text(
                            text = scene.visualCaption,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFF5EEAD4),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.84f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = scene.narrationArabic,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        LinearProgressIndicator(
            progress = { (currentSceneIndex + 1).toFloat() / scenes.size.coerceAtLeast(1) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )

        // Human Orator Voice Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.RecordVoiceOver,
                contentDescription = "نبرة المتحدّث",
                tint = if (isUsingHumanOrator) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp)
            )
            OratorVoice.entries.forEach { voice ->
                FilterChip(
                    selected = selectedOratorVoice == voice,
                    onClick = { onSelectOratorVoice(voice) },
                    label = { Text(voice.arabicLabel) },
                    modifier = Modifier.testTag("orator_voice_${voice.name}")
                )
            }
        }

        // Player Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { isMuted = !isMuted }
            ) {
                Icon(
                    imageVector = if (isMuted) {
                        Icons.AutoMirrored.Filled.VolumeOff
                    } else {
                        Icons.AutoMirrored.Filled.VolumeUp
                    },
                    contentDescription = if (isMuted) "تشغيل الصوت" else "كتم الصوت"
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (currentSceneIndex > 0) {
                            currentSceneIndex -= 1
                            isPlaying = true
                        }
                    },
                    enabled = currentSceneIndex > 0
                ) {
                    Icon(imageVector = Icons.Filled.SkipPrevious, contentDescription = "المشهد السابق")
                }

                FilledIconButton(
                    onClick = {
                        if (!isPlaying && playbackCompleted) {
                            playbackCompleted = false
                            if (currentSceneIndex == scenes.lastIndex) {
                                currentSceneIndex = 0
                            }
                            replayNonce += 1
                            isPlaying = true
                        } else {
                            isPlaying = !isPlaying
                        }
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("player_play_pause")
                ) {
                    if (isPreparingAudio) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل"
                        )
                    }
                }

                IconButton(
                    onClick = {
                        if (currentSceneIndex < scenes.lastIndex) {
                            currentSceneIndex += 1
                            isPlaying = true
                        }
                    },
                    enabled = currentSceneIndex < scenes.lastIndex
                ) {
                    Icon(imageVector = Icons.Filled.SkipNext, contentDescription = "المشهد التالي")
                }
            }

            Spacer(modifier = Modifier.size(48.dp))
        }

        Button(
            onClick = onAskTutor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("اسأل المعلم عن الدرس")
        }
    }
}

@Composable
private fun AnimatedStageCanvas(
    stageType: VisualStageType,
    isAnimating: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "stage_motion")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val activePhase = if (isAnimating) phase else 0.35f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Ambient glow background
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1E3A8A).copy(alpha = 0.55f), Color(0xFF090E1A)),
                center = Offset(w * 0.5f, h * 0.42f),
                radius = w * 0.7f
            )
        )

        when (stageType) {
            VisualStageType.NEURAL_NODES -> {
                val cols = listOf(0.22f, 0.5f, 0.78f)
                val rows = listOf(0.28f, 0.5f, 0.72f)
                val points = cols.flatMap { cx -> rows.map { cy -> Offset(w * cx, h * cy) } }
                for (i in 0 until 3) {
                    for (j in 3 until 6) {
                        drawLine(
                            color = Color(0xFF38BDF8).copy(alpha = 0.3f),
                            start = points[i],
                            end = points[j],
                            strokeWidth = 2f
                        )
                    }
                }
                for (i in 3 until 6) {
                    for (j in 6 until 9) {
                        drawLine(
                            color = Color(0xFFFBBF24).copy(alpha = 0.35f),
                            start = points[i],
                            end = points[j],
                            strokeWidth = 2f
                        )
                    }
                }
                points.forEachIndexed { idx, pt ->
                    val pulse = ((activePhase + idx * 0.11f) % 1f)
                    drawCircle(
                        color = if (idx % 2 == 0) Color(0xFF5EEAD4) else Color(0xFFFBBF24),
                        radius = 8f + pulse * 7f,
                        center = pt,
                        alpha = 0.7f
                    )
                }
            }
            VisualStageType.TOKEN_FLOW -> {
                val blockW = w * 0.16f
                val blockH = h * 0.14f
                val y = h * 0.42f
                for (i in 0..3) {
                    val shift = ((activePhase + i * 0.25f) % 1f) * 14f
                    val x = w * (0.12f + i * 0.21f)
                    drawRoundRect(
                        color = if (i == 3) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                        topLeft = Offset(x, y - shift * 0.4f),
                        size = Size(blockW, blockH),
                        cornerRadius = CornerRadius(14f, 14f),
                        alpha = 0.72f
                    )
                }
            }
            VisualStageType.PROMPT_TO_ANSWER -> {
                drawRoundRect(
                    color = Color(0xFF38BDF8),
                    topLeft = Offset(w * 0.14f, h * 0.34f),
                    size = Size(w * 0.24f, h * 0.24f),
                    cornerRadius = CornerRadius(20f, 20f),
                    alpha = 0.55f
                )
                val dashOffset = activePhase * 40f
                drawLine(
                    color = Color(0xFFFBBF24),
                    start = Offset(w * 0.40f, h * 0.46f),
                    end = Offset(w * 0.60f, h * 0.46f),
                    strokeWidth = 5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), dashOffset)
                )
                drawRoundRect(
                    color = Color(0xFF2DD4BF),
                    topLeft = Offset(w * 0.62f, h * 0.30f),
                    size = Size(w * 0.26f, h * 0.32f),
                    cornerRadius = CornerRadius(20f, 20f),
                    alpha = 0.65f
                )
            }
            VisualStageType.AGENT_PIPELINE -> {
                val centers = listOf(
                    Offset(w * 0.2f, h * 0.45f),
                    Offset(w * 0.5f, h * 0.45f),
                    Offset(w * 0.8f, h * 0.45f)
                )
                drawLine(
                    color = Color(0xFF94A3B8).copy(alpha = 0.5f),
                    start = centers[0],
                    end = centers[2],
                    strokeWidth = 4f
                )
                val activeIdx = (activePhase * 3).toInt().coerceIn(0, 2)
                centers.forEachIndexed { idx, c ->
                    drawCircle(
                        color = if (idx == activeIdx) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                        radius = if (idx == activeIdx) 28f else 20f,
                        center = c,
                        alpha = 0.85f
                    )
                }
            }
        }
    }
}
