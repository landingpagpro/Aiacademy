package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiService
import com.example.data.ChatMessage
import com.example.data.Lesson
import com.example.data.ProgressPreferences
import com.example.data.ResearchMilestone
import com.example.data.StructuredResearchBreakdown
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MainViewModel"

sealed interface ResearchAnalysisUiState {
    data object Idle : ResearchAnalysisUiState
    data object Loading : ResearchAnalysisUiState
    data class Success(val breakdown: StructuredResearchBreakdown) : ResearchAnalysisUiState
    data class Error(val message: String) : ResearchAnalysisUiState
}

sealed interface DeepDiveUiState {
    data object Idle : DeepDiveUiState
    data class Loading(val title: String) : DeepDiveUiState
    data class Streaming(val title: String, val text: String) : DeepDiveUiState
    data class Success(val title: String, val text: String) : DeepDiveUiState
    data class Error(val title: String, val message: String) : DeepDiveUiState
}

sealed interface LessonAiUiState {
    data object Idle : LessonAiUiState
    data object Loading : LessonAiUiState
    data class Streaming(val text: String) : LessonAiUiState
    data class Success(val text: String) : LessonAiUiState
    data class Error(val message: String) : LessonAiUiState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = ProgressPreferences(application.applicationContext)
    private val aiService = AiService()

    val completedLessonIds: StateFlow<Set<String>> = preferences.completedLessonIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val bookmarkedResearchIds: StateFlow<Set<String>> = preferences.bookmarkedResearchIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isTutorGenerating = MutableStateFlow(false)
    val isTutorGenerating: StateFlow<Boolean> = _isTutorGenerating.asStateFlow()

    private val _pendingBitmap = MutableStateFlow<Bitmap?>(null)
    val pendingBitmap: StateFlow<Bitmap?> = _pendingBitmap.asStateFlow()

    private val _tutorDraft = MutableStateFlow("")
    val tutorDraft: StateFlow<String> = _tutorDraft.asStateFlow()

    private val _researchAnalysisState =
        MutableStateFlow<ResearchAnalysisUiState>(ResearchAnalysisUiState.Idle)
    val researchAnalysisState: StateFlow<ResearchAnalysisUiState> =
        _researchAnalysisState.asStateFlow()

    private val _deepDiveState = MutableStateFlow<DeepDiveUiState>(DeepDiveUiState.Idle)
    val deepDiveState: StateFlow<DeepDiveUiState> = _deepDiveState.asStateFlow()

    private val _lessonAiState = MutableStateFlow<LessonAiUiState>(LessonAiUiState.Idle)
    val lessonAiState: StateFlow<LessonAiUiState> = _lessonAiState.asStateFlow()

    private var tutorJob: Job? = null
    private var lessonAiJob: Job? = null
    private var deepDiveJob: Job? = null

    fun setLessonCompleted(lessonId: String, completed: Boolean) {
        viewModelScope.launch {
            preferences.toggleLessonCompleted(lessonId, completed)
        }
    }

    fun toggleResearchBookmark(researchId: String) {
        viewModelScope.launch {
            preferences.toggleResearchBookmark(researchId)
        }
    }

    fun updateTutorDraft(text: String) {
        _tutorDraft.value = text
    }

    fun clearPendingImage() {
        _pendingBitmap.value = null
    }

    fun attachImageFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val context = getApplication<Application>().applicationContext
                val decoded = withContext(Dispatchers.IO) {
                    val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val source = ImageDecoder.createSource(context.contentResolver, uri)
                        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                    }
                    scaleDownBitmap(raw, maxDimension = 1024)
                }
                _pendingBitmap.value = decoded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to decode selected image", e)
            }
        }
    }

    private fun scaleDownBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDimension && height <= maxDimension) return bitmap
        val ratio = minOf(maxDimension.toFloat() / width, maxDimension.toFloat() / height)
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    fun startNewChat() {
        tutorJob?.cancel()
        _isTutorGenerating.value = false
        _chatMessages.value = emptyList()
        _pendingBitmap.value = null
    }

    fun sendChatMessage(promptOverride: String? = null) {
        val prompt = (promptOverride ?: _tutorDraft.value).trim()
        val image = _pendingBitmap.value
        if (prompt.isEmpty() && image == null) return
        if (_isTutorGenerating.value) return

        val historySnapshot = _chatMessages.value
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt.ifBlank { "اشرح لي هذه الصورة ببساطة." },
            attachedImage = image
        )
        val aiMsgId = UUID.randomUUID().toString()
        val placeholderAiMsg = ChatMessage(
            id = aiMsgId,
            isUser = false,
            text = "",
            isStreaming = true
        )

        if (promptOverride == null) {
            _tutorDraft.value = ""
        }
        _pendingBitmap.value = null
        _chatMessages.value = historySnapshot + userMsg + placeholderAiMsg
        _isTutorGenerating.value = true

        tutorJob = viewModelScope.launch {
            try {
                val reply = aiService.streamChatReply(
                    historyMessages = historySnapshot,
                    userPrompt = userMsg.text,
                    attachedBitmap = image,
                    onChunk = { partialText ->
                        updateAiMessage(aiMsgId, partialText, isStreaming = true, isError = false)
                    }
                )
                if (reply.isNotBlank()) {
                    updateAiMessage(aiMsgId, reply, isStreaming = false, isError = false)
                } else {
                    updateAiMessage(
                        aiMsgId,
                        "لم يُرجع النموذج أي نص. حاول إعادة صياغة السؤال.",
                        isStreaming = false,
                        isError = true
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Tutor chat timed out", e)
                updateAiMessage(
                    aiMsgId,
                    "انتهت مهلة الاتصال بالذكاء الاصطناعي. تحقق من الإنترنت وحاول مرة أخرى.",
                    isStreaming = false,
                    isError = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Tutor chat failed", e)
                updateAiMessage(
                    aiMsgId,
                    e.localizedMessage ?: "تعذر الاتصال بالمساعد الذكي.",
                    isStreaming = false,
                    isError = true
                )
            } finally {
                _isTutorGenerating.value = false
            }
        }
    }

    private fun updateAiMessage(
        id: String,
        text: String,
        isStreaming: Boolean,
        isError: Boolean
    ) {
        _chatMessages.value = _chatMessages.value.map { msg ->
            if (msg.id == id) {
                msg.copy(text = text, isStreaming = isStreaming, isError = isError)
            } else {
                msg
            }
        }
    }

    fun resetLessonAiState() {
        lessonAiJob?.cancel()
        _lessonAiState.value = LessonAiUiState.Idle
    }

    fun simplifyLessonWithAi(lesson: Lesson) {
        lessonAiJob?.cancel()
        lessonAiJob = viewModelScope.launch {
            _lessonAiState.value = LessonAiUiState.Loading
            val prompt = """
                اشرح درس "${lesson.title}" بأسلوب أبسط بعد أكثر من الشرح العادي، كأنك تحدث صديقاً لا يعرف أي شيء عن البرمجة.
                أعطني:
                1. الفكرة في سطرين.
                2. مثالاً واقعياً من الحياة اليومية أو العمل.
                3. نصيحة واحدة عملية أبدأ بها اليوم.
            """.trimIndent()
            try {
                val full = aiService.streamSimpleExplanation(prompt) { partial ->
                    _lessonAiState.value = LessonAiUiState.Streaming(partial)
                }
                if (full.isNotBlank()) {
                    _lessonAiState.value = LessonAiUiState.Success(full)
                } else {
                    _lessonAiState.value = LessonAiUiState.Error("لم يُرجع النموذج رداً.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Lesson simplify timed out", e)
                _lessonAiState.value = LessonAiUiState.Error("انتهت مهلة الاتصال. حاول مجدداً.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lesson simplify failed", e)
                _lessonAiState.value = LessonAiUiState.Error(
                    e.localizedMessage ?: "تعذر تبسيط الدرس الآن."
                )
            }
        }
    }

    fun analyzeCustomResearchTopic(topic: String) {
        val trimmed = topic.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _researchAnalysisState.value = ResearchAnalysisUiState.Loading
            try {
                val breakdown = aiService.analyzeResearchTopicStructured(trimmed)
                _researchAnalysisState.value = ResearchAnalysisUiState.Success(breakdown)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Research analysis timed out", e)
                _researchAnalysisState.value = ResearchAnalysisUiState.Error(
                    "انتهت مهلة التحليل. حاول مرة أخرى بنص أقصر أو تحقق من الاتصال."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Research analysis failed", e)
                _researchAnalysisState.value = ResearchAnalysisUiState.Error(
                    e.localizedMessage ?: "فشل تحليل الموضوع البحثي."
                )
            }
        }
    }

    fun clearResearchAnalysis() {
        _researchAnalysisState.value = ResearchAnalysisUiState.Idle
    }

    fun openResearchDeepDive(milestone: ResearchMilestone) {
        deepDiveJob?.cancel()
        deepDiveJob = viewModelScope.launch {
            _deepDiveState.value = DeepDiveUiState.Loading(milestone.title)
            try {
                val full = aiService.streamSimpleExplanation(milestone.aiDeepDivePrompt) { partial ->
                    _deepDiveState.value = DeepDiveUiState.Streaming(milestone.title, partial)
                }
                if (full.isNotBlank()) {
                    _deepDiveState.value = DeepDiveUiState.Success(milestone.title, full)
                } else {
                    _deepDiveState.value = DeepDiveUiState.Error(
                        milestone.title,
                        "لم يُرجع النموذج أي شرح."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Research deep dive timed out", e)
                _deepDiveState.value = DeepDiveUiState.Error(
                    milestone.title,
                    "انتهت مهلة الاتصال. يرجى المحاولة مرة أخرى."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Research deep dive failed", e)
                _deepDiveState.value = DeepDiveUiState.Error(
                    milestone.title,
                    e.localizedMessage ?: "تعذر تحميل الشرح المبسط."
                )
            }
        }
    }

    fun closeDeepDive() {
        deepDiveJob?.cancel()
        _deepDiveState.value = DeepDiveUiState.Idle
    }
}
